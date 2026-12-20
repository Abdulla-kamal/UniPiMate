package com.example.unimate.model.mongodb;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("skills")
public class Skill extends BaseDocument {
    @NotBlank
    private String sourceId;
    @NotBlank
    private String name;
    private String description;
    private String classification;
    private Map<String, Translation> translations = Map.of();

    public record Translation(String name, String description, List<String> aliases) {}

    public Translation translation(String language) { return translations.get(language); }

    public void setTranslations(Map<String, Translation> translations) {
        this.translations = Map.copyOf(translations);
    }

    public Skill(String sourceId, String name, String description, String classification) {
        this.sourceId = sourceId;
        this.name = name;
        this.description = description;
        this.classification = classification;
    }

    public String getSourceId() { return sourceId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getClassification() { return classification; }
    public void edit(String name, String description, String classification) {
        if (name != null) this.name = name.strip();
        if (description != null) this.description = description;
        if (classification != null) this.classification = classification;
    }
}
