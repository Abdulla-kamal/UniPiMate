package com.example.unimate.model.mongodb;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import org.springframework.data.mongodb.core.mapping.Document;

// Store the source skill and its translations together for multilingual search.
@Document("skills")
public class Skill extends BaseDocument {
    @NotBlank
    private String sourceId;
    @NotBlank
    private String name;
    private String description;
    private String classification;
    private Map<String, Translation> translations = Map.of();

    // A translation can include alternative names used in searches.
    public record Translation(String name, String description, List<String> aliases) {}

    // Look up the language code and let the response handle missing text.
    public Translation translation(String language) { return translations.get(language); }

    // Copy the language map so callers cannot add entries through the original map.
    public void setTranslations(Map<String, Translation> translations) {
        this.translations = Map.copyOf(translations);
    }

    // Preserve the external source ID alongside the original skill details.
    public Skill(String sourceId, String name, String description, String classification) {
        this.sourceId = sourceId;
        this.name = name;
        this.description = description;
        this.classification = classification;
    }

    // Read the original catalogue values, including the stable source ID.
    public String getSourceId() { return sourceId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getClassification() { return classification; }

    // Update supplied fields without changing the source ID or translations.
    public void edit(String name, String description, String classification) {
        if (name != null) this.name = name.strip();
        if (description != null) this.description = description;
        if (classification != null) this.classification = classification;
    }
}
