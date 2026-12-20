$ErrorActionPreference = 'Stop'
$script = Get-Content -Raw -LiteralPath "$PSScriptRoot/index-benchmark.js"
$uri = 'mongodb://mongo1:27017,mongo2:27018,mongo3:27019/unipimate?replicaSet=rs0'
$raw = docker compose exec -T mongo1 mongosh --quiet --norc $uri --eval $script
if ($LASTEXITCODE -ne 0) { throw 'Benchmark failed' }
$result = ($raw -join "`n") | ConvertFrom-Json
if ($result.synthetic -ne $true) { throw 'Missing synthetic benchmark report' }
New-Item -ItemType Directory -Force target | Out-Null
$raw | Set-Content -Encoding utf8 -LiteralPath target/index-results.json
foreach ($stage in 'before','after') {
    $result.profiles.$stage, $result.history.$stage | ForEach-Object {
        "$stage write ms/1000 = $($_.writeMedianMsPer1000) index bytes = $($_.indexBytes)"
        foreach ($key in 'discovery','personal','group') {
            $metric = $_.$key
            if ($metric) {
                "$key docs = $($metric.documents) keys = $($metric.keys) returned = $($metric.returned) median ms = $($metric.medianMs)"
            }
        }
    }
}
