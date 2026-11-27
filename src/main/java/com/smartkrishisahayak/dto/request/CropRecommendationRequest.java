package com.smartkrishisahayak.dto.request;

import jakarta.validation.constraints.NotBlank;

public class CropRecommendationRequest {

    @NotBlank(message = "Season is required (e.g. Kharif, Rabi, Zaid)")
    private String season;

    @NotBlank(message = "Soil type is required (e.g. Black Soil, Sandy Loam, Red Soil)")
    private String soilType;

    private String waterAvailability; // High, Medium, Low, Rainfed
    private String district;
    private String state;
    private String language; // EN, MR, HI

    // Optional climate and soil-test parameters
    private Double temperatureCelsius;
    private Integer humidityPercent;
    private Double rainfallMm;
    private Double soilPh;
    private Double nitrogenKgHa;
    private Double phosphorusKgHa;
    private Double potassiumKgHa;

    public CropRecommendationRequest() {}

    public CropRecommendationRequest(String season, String soilType, String waterAvailability, String district, String language) {
        this.season = season;
        this.soilType = soilType;
        this.waterAvailability = waterAvailability;
        this.district = district;
        this.language = language;
    }

    public String getSeason() { return season; }
    public void setSeason(String season) { this.season = season; }
    public String getSoilType() { return soilType; }
    public void setSoilType(String soilType) { this.soilType = soilType; }
    public String getWaterAvailability() { return waterAvailability; }
    public void setWaterAvailability(String waterAvailability) { this.waterAvailability = waterAvailability; }
    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public Double getTemperatureCelsius() { return temperatureCelsius; }
    public void setTemperatureCelsius(Double temperatureCelsius) { this.temperatureCelsius = temperatureCelsius; }
    public Integer getHumidityPercent() { return humidityPercent; }
    public void setHumidityPercent(Integer humidityPercent) { this.humidityPercent = humidityPercent; }
    public Double getRainfallMm() { return rainfallMm; }
    public void setRainfallMm(Double rainfallMm) { this.rainfallMm = rainfallMm; }
    public Double getSoilPh() { return soilPh; }
    public void setSoilPh(Double soilPh) { this.soilPh = soilPh; }
    public Double getNitrogenKgHa() { return nitrogenKgHa; }
    public void setNitrogenKgHa(Double nitrogenKgHa) { this.nitrogenKgHa = nitrogenKgHa; }
    public Double getPhosphorusKgHa() { return phosphorusKgHa; }
    public void setPhosphorusKgHa(Double phosphorusKgHa) { this.phosphorusKgHa = phosphorusKgHa; }
    public Double getPotassiumKgHa() { return potassiumKgHa; }
    public void setPotassiumKgHa(Double potassiumKgHa) { this.potassiumKgHa = potassiumKgHa; }
}
