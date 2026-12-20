package com.example.unimate.model.mongodb;

import jakarta.validation.constraints.NotBlank;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("courses")
public class Course extends BaseDocument {
    @NotBlank
    private String code;
    @NotBlank
    private String academicYear;
    @NotBlank
    private String name;
    private String description;
    private String sourceUrl;

    public Course(String code, String academicYear, String name, String description) {
        this.code = code;
        this.academicYear = academicYear;
        this.name = name;
        this.description = description;
    }

    public String getCode() { return code; }
    public String getAcademicYear() { return academicYear; }
    public String getName() { return name; }
    public void rename(String name) { this.name = name.strip(); }
    public String getDescription() { return description; }
    public String getSourceUrl() { return sourceUrl; }
    public void setSourceUrl(String sourceUrl) { this.sourceUrl = sourceUrl; }
    public void setDescription(String description) { this.description = description; }
}
