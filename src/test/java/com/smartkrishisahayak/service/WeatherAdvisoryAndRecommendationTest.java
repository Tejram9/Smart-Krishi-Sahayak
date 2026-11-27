package com.smartkrishisahayak.service;

import com.smartkrishisahayak.dto.request.CropRecommendationRequest;
import com.smartkrishisahayak.dto.response.CropRecommendationResponse;
import com.smartkrishisahayak.dto.response.WeatherAdvisoryResponse;
import com.smartkrishisahayak.dto.weather.WeatherData;
import com.smartkrishisahayak.entity.Crop;
import com.smartkrishisahayak.repository.CropRepository;
import com.smartkrishisahayak.service.impl.FarmingAdvisoryServiceImpl;
import com.smartkrishisahayak.service.impl.WeatherServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

class WeatherAdvisoryAndRecommendationTest {

    @Test
    @DisplayName("WeatherAdvisoryEngine generates all 5 operation advisories across EN/MR/HI and flags spraying halt under high wind/rain")
    void testOperationAdvisoriesAndSprayingHalt() {
        WeatherAdvisoryEngine engine = new WeatherAdvisoryEngine();
        WeatherData stormy = new WeatherData(
                "Akola", "Maharashtra", 20.70, 77.00,
                25.0, 26.0, 22.0, 29.0,
                88, 12.5, 22.0, 210,
                1006.0, 90, 65, "Heavy Rain",
                "bi-cloud-rain-heavy-fill text-primary", "Open-Meteo Live API", true
        );

        WeatherAdvisoryResponse mr = engine.generateAdvisory(stormy, "MR");
        assertTrue(mr.isWeatherAvailable());
        assertEquals(5, mr.getOperationAdvisories().size());
        WeatherAdvisoryResponse.OperationGuidance spray = mr.getOperationAdvisories().stream()
                .filter(o -> "SPRAYING".equals(o.getOperation()))
                .findFirst().orElseThrow();
        assertEquals("AVOID", spray.getStatus());

        WeatherAdvisoryResponse hi = engine.generateAdvisory(stormy, "HI");
        assertEquals(5, hi.getOperationAdvisories().size());
    }

    @Test
    @DisplayName("WeatherService returns explicit unavailable response with null measurements when provider fails")
    void testUnavailableWeatherIsHonest() {
        WeatherClient client = Mockito.mock(WeatherClient.class);
        when(client.fetchLiveWeather("Shegaon", "Maharashtra")).thenReturn(null);
        WeatherServiceImpl service = new WeatherServiceImpl(client, new WeatherAdvisoryEngine(), 15L, "open-meteo");

        WeatherAdvisoryResponse resp = service.getWeatherAdvisory("Shegaon", "Maharashtra", "EN");
        assertFalse(resp.isWeatherAvailable());
        assertNull(resp.getTempCelsius());
        assertNull(resp.getHumidityPercent());
        assertNotNull(resp.getUnavailableReason());
        assertTrue(resp.getOperationAdvisories().isEmpty());
        assertFalse(resp.getFieldWorkRecommendations().isEmpty());
    }

    @Test
    @DisplayName("FarmingAdvisoryService evaluates climate, pH, NPK, and district with explicit rule-based limitations note")
    void testCropRecommendationClimateNpkPhAndLimitations() {
        CropRepository repo = Mockito.mock(CropRepository.class);
        Crop cotton = new Crop("Cotton", "कापूस", "कपास", "Commercial", "Kharif", "Deep black cotton soil", "Medium (500-700 mm)", "Fiber crop");
        cotton.setId(1L);
        Crop soybean = new Crop("Soybean", "सोयाबीन", "सोयाबीन", "Commercial", "Kharif", "Well-drained medium black soils", "Medium (450-650 mm)", "Oilseed crop");
        soybean.setId(2L);
        Crop jowar = new Crop("Jowar (Sorghum)", "ज्वारी", "ज्वार", "Cereals", "Kharif", "Medium black soil", "Low (400-500 mm)", "Millet");
        jowar.setId(3L);
        when(repo.findAll()).thenReturn(Arrays.asList(cotton, soybean, jowar));

        FarmingAdvisoryServiceImpl service = new FarmingAdvisoryServiceImpl(repo, Mockito.mock(WeatherService.class));
        CropRecommendationRequest req = new CropRecommendationRequest();
        req.setSeason("Kharif");
        req.setSoilType("Black Soil");
        req.setWaterAvailability("Medium");
        req.setDistrict("Akola");
        req.setLanguage("EN");
        req.setTemperatureCelsius(28.0);
        req.setHumidityPercent(70);
        req.setRainfallMm(650.0);
        req.setSoilPh(7.2);
        req.setNitrogenKgHa(110.0);
        req.setPhosphorusKgHa(55.0);
        req.setPotassiumKgHa(50.0);

        List<CropRecommendationResponse> list = service.recommendCrops(req);
        assertFalse(list.isEmpty());
        CropRecommendationResponse top = list.get(0);
        assertTrue(top.getRecommendationMethod().contains("Rule-Based"));
        assertNotNull(top.getLimitationsNote());
        assertNotNull(top.getSoilClimateCompatibility());
        assertNotNull(top.getSuitablePlantingWindow());
        assertNotNull(top.getCultivationConsiderations());
        assertNotNull(top.getBasicCropCareGuidance());
        assertEquals("Cotton", top.getNameEn());
    }
}
