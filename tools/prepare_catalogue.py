"""Download and normalize the public catalogues with Python 3 (standard library only)."""
import collections
import html
import json
import re
import shutil
import time
import urllib.request
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

DATA = Path(__file__).resolve().parents[1] / "data/local"
RAW = DATA / "raw"
ESCO = "https://ec.europa.eu/esco/download/ESCO%20dataset%20-%20v1.2.0%20-%20classification%20-%20%20-%20rdf.zip"
BASE = "https://www.unipi.it/en/education/courses/master-degree/"
RDF = "{http://www.w3.org/1999/02/22-rdf-syntax-ns#}"
SKOS = "{http://www.w3.org/2004/02/skos/core#}"
LANG = "{http://www.w3.org/XML/1998/namespace}lang"


# Reuse cached files and publish new downloads only after they finish.
def download(url, path):
    if path.exists():
        return
    print("Downloading", url, flush=True)
    temp = path.with_suffix(".partial")
    # Retry failed transfers with a longer pause after each failure.
    for attempt in range(4):
        try:
            with urllib.request.urlopen(url, timeout=120) as response, temp.open("wb") as out:
                shutil.copyfileobj(response, out)
            temp.replace(path)
            return
        except OSError:
            if attempt == 3:
                raise
            time.sleep(2 ** (attempt + 1))


# Collapse whitespace so catalogue values occupy one clean line.
def clean(text):
    return " ".join((text or "").split())


def skill(node, uri):
    """Keep translated labels, search aliases and descriptions under a single stable concept URI."""
    labels = {p.get(LANG): clean(p.text) for p in node.findall(SKOS + "prefLabel") if p.get(LANG)}
    # Collect descriptions by language from the nested RDF records.
    descriptions = {}
    for desc in node.findall("{http://purl.org/dc/terms/}description"):
        lang = desc.findtext("./{*}NodeLiteral/{*}language")
        text = clean(desc.findtext("./{*}NodeLiteral/{*}nodeLiteral"))
        if lang and text:
            descriptions[lang] = text
    # Remove repeated aliases and alternate names identical to the main label.
    aliases = collections.defaultdict(set)
    for alias in node.findall(SKOS + "altLabel"):
        lang = alias.get(LANG)
        value = clean(alias.text)
        if value and lang in labels and value.casefold() != labels[lang].casefold():
            aliases[lang].add(value)
    kind = node.find("{*}skillType")
    concept = kind.get(RDF + "resource") or kind.find("*").get(RDF + "about")
    # Keep English as the base text and group other names and aliases by language.
    translations = {}
    for lang in sorted(labels):
        if not re.fullmatch("[a-z]{2,3}", lang):
            raise ValueError(f"Unexpected language {lang}")
        entry = {}
        if lang != "en":
            entry["name"] = labels[lang]
            if lang in descriptions:
                entry["description"] = descriptions[lang]
        if aliases[lang]:
            entry["aliases"] = sorted(aliases[lang])
        if entry:
            translations[lang] = entry
    return dict(sourceId=uri, name=labels.get("en"), description=descriptions.get("en"),
                classification=concept.split("/")[-1], translations=translations)


def skills(stream, stats):
    # The RDF contains nested concepts. Release each subtree as soon as its record is complete.
    stack = []
    keep = {"description", "NodeLiteral", "language", "nodeLiteral", "prefLabel",
            "altLabel", "skillType", "status", "type"}
    for event, node in ET.iterparse(stream, events=("start", "end")):
        if event == "start":
            stack.append(node)
            continue
        stack.pop()
        uri = node.get(RDF + "about", "")
        # Import only released ESCO concepts that have a skill type.
        if uri.startswith("http://data.europa.eu/esco/skill/") and node.find("{*}skillType") is not None:
            if node.findtext("{*}status") == "released":
                yield skill(node, uri)
            else:
                stats["excludedInactive"] += 1
        if not stack:
            continue
        parent = stack[-1]
        # Free processed XML nodes after preserving any nested skill type reference.
        if node.tag.split("}")[-1] not in keep:
            if parent.tag.endswith("}skillType") and uri:
                parent.set(RDF + "resource", uri)
            parent.remove(node)
            node.clear()


# Extract teaching units, academic years and source URLs from the university study plans.
def courses(pages, stats):
    link = re.compile(r'<a href="(https://unipi\.coursecatalogue\.cineca\.it/corsi/\d+/\d+'
                      r'/insegnamenti/(\d+)/([\d_]+)/[^"]+)"[^>]*>([^<]+)</a>([^<]*)')
    for page in pages:
        found = link.findall(page.read_text(encoding="utf-8"))
        if not found:
            raise ValueError(f"No UniPi teaching units found in {page}")
        for url, year, identifier, title, detail in found:
            title = clean(html.unescape(title))
            # Exclude placements, final exams and other entries outside the course catalogue.
            if re.match(r"^(final (exam|examination|test|project|dissertation|thesis)|free (training )?activity|"
                        r"internship|thesis|traineeship|prova finale|tirocinio|work placement|training$|"
                        r"student's choice|knowledge of at least one foreign language|free choice|elective credits)\b", title, re.I):
                stats["excludedNonCourse"] += 1
                continue
            # The last CINECA component identifies the teaching unit across study plans.
            code = "UNIPI-" + identifier.split("_")[-1]
            yield dict(code=code, academicYear=f"{year}/{int(year) + 1}", name=title,
                       description=clean(html.unescape(detail)), sourceUrl=html.unescape(url))


# Write one JSON object per unique key and publish the file only if it contains data.
def write_records(file, records, key, stats):
    seen = {}
    count = 0
    with file.with_suffix(".tmp").open("wb") as out:
        for record in records:
            identity = key(record)
            if not record["name"] or not identity:
                raise ValueError("Missing identity or name")
            # Keep the first title and count duplicates whose titles disagree.
            if identity in seen:
                stats["duplicates"] += 1
                if seen[identity].casefold() != record["name"].casefold():
                    stats["differentTitles"] += 1
                continue
            seen[identity] = record["name"]
            line = json.dumps(record, ensure_ascii=False, separators=(",", ":"), allow_nan=False)
            out.write((line + "\n").encode())
            count += 1
    if not count:
        raise ValueError(f"No data for {file}")
    file.with_suffix(".tmp").replace(file)
    stats.update(records=count, bytes=file.stat().st_size)
    print(file.name, dict(stats), flush=True)


# Find the English master's programme pages and cache each study plan.
def download_plans():
    index = RAW / "masters.html"
    download(BASE, index)
    slugs = sorted(set(re.findall('data-slug="([a-z0-9-]+-en)"', index.read_text(encoding="utf-8"))))
    if not slugs:
        raise ValueError("No master programmes found")
    pages = []
    for slug in slugs:
        page = RAW / (slug + ".html")
        if not page.exists():
            time.sleep(0.5)
        download(BASE + slug + "/", page)
        pages.append(page)
    return pages


# Prepare both import files and record their sources, sizes and counts.
def main():
    start = time.monotonic()
    RAW.mkdir(parents=True, exist_ok=True)
    archive = RAW / "esco.zip"
    download(ESCO, archive)
    report = {}
    # Stream the RDF directly from the archive to avoid unpacking the full dataset.
    with zipfile.ZipFile(archive) as source:
        rdf = source.getinfo("esco-v1.2.0.rdf")
        stats = collections.Counter()
        with source.open(rdf) as stream:
            write_records(DATA / "skills.jsonl", skills(stream, stats), lambda s: s["sourceId"], stats)
        report["skills"] = dict(stats, url=ESCO, compressedBytes=archive.stat().st_size, rawBytes=rdf.file_size)
    # Use the course code and year together to distinguish different offerings.
    pages = download_plans()
    urls = [BASE + page.stem + "/" for page in pages]
    stats = collections.Counter()
    write_records(DATA / "courses.jsonl", courses(pages, stats), lambda c: (c["code"], c["academicYear"]), stats)
    report["courses"] = dict(stats, urls=urls, rawBytes=sum(page.stat().st_size for page in pages))
    report["programmeIndex"] = dict(url=BASE, rawBytes=(RAW / "masters.html").stat().st_size)
    report["elapsedSeconds"] = round(time.monotonic() - start, 2)
    (DATA / "sources.json").write_text(json.dumps(report, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
