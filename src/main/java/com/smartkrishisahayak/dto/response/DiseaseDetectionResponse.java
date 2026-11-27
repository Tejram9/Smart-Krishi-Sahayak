package com.smartkrishisahayak.dto.response;

import com.smartkrishisahayak.entity.DiseaseDetection;

import java.time.LocalDateTime;

public class DiseaseDetectionResponse {

    private Long id;
    private Long userId;
    private String cropName;
    private String imageFileName;
    private String originalFileName;
    private String imageUrl;
    private String diseaseName;
    private String pathogen;
    private Double confidence;
    private String severity;
    private String symptoms;
    private String organicRemedies;
    private String chemicalRemedies;
    private String preventiveMeasures;
    private String predictionProvider;
    private boolean trainedModelActive;
    private boolean demonstrationMode;
    private String advisoryEntryId;
    private String imageAnalysisSummary;
    private String modelIntegrationNote;
    private LocalDateTime detectedAt;

    public DiseaseDetectionResponse() {
    }

    public static DiseaseDetectionResponse fromEntity(DiseaseDetection entity) {
        if (entity == null) {
            return null;
        }
        DiseaseDetectionResponse response = new DiseaseDetectionResponse();
        response.setId(entity.getId());
        response.setUserId(entity.getUser() != null ? entity.getUser().getId() : null);
        response.setCropName(entity.getCropName());
        response.setImageFileName(entity.getImageFileName());
        response.setOriginalFileName(entity.getOriginalFileName());
        response.setImageUrl("/api/v1/disease/images/" + entity.getImageFileName());
        response.setDiseaseName(entity.getDiseaseName());
        response.setPathogen(entity.getPathogen());
        response.setConfidence(entity.getConfidence());
        response.setSeverity(entity.getSeverity());
        response.setSymptoms(entity.getSymptoms());
        response.setOrganicRemedies(entity.getOrganicRemedies());
        response.setChemicalRemedies(entity.getChemicalRemedies());
        response.setPreventiveMeasures(entity.getPreventiveMeasures());
        response.setPredictionProvider(entity.getPredictionProvider());
        boolean modelActive = Boolean.TRUE.equals(entity.getTrainedModelActive()) && entity.getConfidence() != null;
        response.setTrainedModelActive(modelActive);
        response.setDemonstrationMode(!modelActive);
        response.setAdvisoryEntryId(entity.getAdvisoryEntryId());
        response.setImageAnalysisSummary(entity.getImageAnalysisSummary());
        if (!modelActive) {
            response.setModelIntegrationNote(
                    "Demonstration / symptom-guided mode active because no trained CNN/MobileNet inference service is currently configured. " +
                    "Configure DISEASE_MODEL_ENABLED=true and DISEASE_MODEL_API_URL to enable live vision predictions and confidence scores."
            );
        }
        response.setDetectedAt(entity.getDetectedAt());
        return response;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getCropName() {
        return cropName;
    }

    public void setCropName(String cropName) {
        this.cropName = cropName;
    }

    public String getImageFileName() {
        return imageFileName;
    }

    public void setImageFileName(String imageFileName) {
        this.imageFileName = imageFileName;
    }

    public String getOriginalFileName() {
        return originalFileName;
    }

    public void setOriginalFileName(String originalFileName) {
        this.originalFileName = originalFileName;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getDiseaseName() {
        return diseaseName;
    }

    public void setDiseaseName(String diseaseName) {
        this.diseaseName = diseaseName;
    }

    public String getPathogen() {
        return pathogen;
    }

    public void setPathogen(String pathogen) {
        this.pathogen = pathogen;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public String getSymptoms() {
        return symptoms;
    }

    public void setSymptoms(String symptoms) {
        this.symptoms = symptoms;
    }

    public String getOrganicRemedies() {
        return organicRemedies;
    }

    public void setOrganicRemedies(String organicRemedies) {
        this.organicRemedies = organicRemedies;
    }

    public String getChemicalRemedies() {
        return chemicalRemedies;
    }

    public void setChemicalRemedies(String chemicalRemedies) {
        this.chemicalRemedies = chemicalRemedies;
    }

    public String getPreventiveMeasures() {
        return preventiveMeasures;
    }

    public void setPreventiveMeasures(String preventiveMeasures) {
        this.preventiveMeasures = preventiveMeasures;
    }

    public String getPredictionProvider() {
        return predictionProvider;
    }

    public void setPredictionProvider(String predictionProvider) {
        this.predictionProvider = predictionProvider;
    }

    public boolean isTrainedModelActive() {
        return trainedModelActive;
    }

    public void setTrainedModelActive(boolean trainedModelActive) {
        this.trainedModelActive = trainedModelActive;
    }

    public boolean isDemonstrationMode() {
        return demonstrationMode;
    }

    public void setDemonstrationMode(boolean demonstrationMode) {
        this.demonstrationMode = demonstrationMode;
    }

    public String getAdvisoryEntryId() {
        return advisoryEntryId;
    }

    public void setAdvisoryEntryId(String advisoryEntryId) {
        this.advisoryEntryId = advisoryEntryId;
    }

    public String getImageAnalysisSummary() {
        return imageAnalysisSummary;
    }

    public void setImageAnalysisSummary(String imageAnalysisSummary) {
        this.imageAnalysisSummary = imageAnalysisSummary;
    }

    public String getModelIntegrationNote() {
        return modelIntegrationNote;
    }

    public void setModelIntegrationNote(String modelIntegrationNote) {
        this.modelIntegrationNote = modelIntegrationNote;
    }

    public LocalDateTime getDetectedAt() {
        return detectedAt;
    }

    public void setDetectedAt(LocalDateTime detectedAt) {
        this.detectedAt = detectedAt;
    }
}
