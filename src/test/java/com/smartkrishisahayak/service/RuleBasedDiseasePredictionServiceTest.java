package com.smartkrishisahayak.service;

import com.smartkrishisahayak.dto.response.DiseasePredictionResult;
import com.smartkrishisahayak.service.impl.RuleBasedDiseasePredictionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RuleBasedDiseasePredictionServiceTest {

    private DiseasePredictionService predictionService;

    @BeforeEach
    void setUp() {
        predictionService = new RuleBasedDiseasePredictionService();
    }

    @Test
    @DisplayName("Provider metadata indicates demonstration & symptom-guided advisory mode")
    void testProviderMetadata() {
        assertNotNull(predictionService.getProviderName());
        assertTrue(predictionService.getProviderName().contains("Demonstration"));
        assertFalse(predictionService.isTrainedModelActive());
    }

    @Test
    @DisplayName("Predicts Tomato Late Blight in demonstration mode with null confidence and CIBRC caution")
    void testTomatoLateBlightPrediction() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Tomato", "leaf_late_blight.jpg", "water-soaked black spots", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Tomato Late Blight"));
        assertEquals("HIGH", result.getSeverity());
        assertTrue(result.getPathogen().contains("Phytophthora"));
        assertNull(result.getConfidence());
        assertFalse(result.isTrainedModelActive());
        assertTrue(result.isDemonstrationMode());
        assertEquals("tomato-early-blight", result.getAdvisoryEntryId());
        assertTrue(result.getOrganicRemedies().contains("Bacillus") || result.getOrganicRemedies().contains("Remove"));
        assertTrue(result.getChemicalRemedies().contains("CIBRC"));
    }

    @Test
    @DisplayName("Predicts Cotton Leaf Curl Virus with advisory link")
    void testCottonLeafCurlPrediction() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Cotton", "cotton_curl.png", "upward leaf curl and whitefly", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Cotton Leaf Curl Disease (CLCuD)"));
        assertEquals("HIGH", result.getSeverity());
        assertNull(result.getConfidence());
        assertEquals("cotton-leaf-curl", result.getAdvisoryEntryId());
        assertTrue(result.getOrganicRemedies().contains("neem") || result.getOrganicRemedies().contains("sticky traps"));
    }

    @Test
    @DisplayName("Predicts Rice Blast Disease without fabricated chemical dosage")
    void testRiceBlastPrediction() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Rice", "rice_sample.jpg", "spindle lesions on leaves", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Rice Blast Disease"));
        assertNull(result.getConfidence());
        assertTrue(result.getChemicalRemedies().contains("CIBRC"));
    }

    @Test
    @DisplayName("Predicts Wheat Yellow Rust with advisory link")
    void testWheatYellowRustPrediction() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Wheat", "wheat.jpg", "", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Wheat Yellow / Stripe Rust"));
        assertEquals("wheat-stripe-rust", result.getAdvisoryEntryId());
        assertTrue(result.getChemicalRemedies().contains("CIBRC"));
    }

    @Test
    @DisplayName("Predicts Potato Early Blight")
    void testPotatoEarlyBlightPrediction() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Potato", "potato_leaf.jpg", "target concentric spots", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Potato Early Blight"));
        assertTrue(result.getOrganicRemedies().contains("Trichoderma"));
    }

    @Test
    @DisplayName("Predicts Grape Downy Mildew")
    void testGrapeDownyMildewPrediction() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Grapes", "grape_leaf.png", "yellow oily spots with downy growth", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Grape Downy Mildew"));
        assertTrue(result.getPathogen().contains("Plasmopara"));
    }

    @Test
    @DisplayName("Predicts Sugarcane Red Rot")
    void testSugarcaneRedRotPrediction() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Sugarcane", "sugarcane.jpg", "reddening stalk", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Sugarcane Red Rot"));
        assertEquals("sugarcane-red-rot", result.getAdvisoryEntryId());
        assertTrue(result.getSymptoms().contains("internal reddening"));
    }

    @Test
    @DisplayName("Fallback diagnosis for generic crop")
    void testGenericFallbackDiagnosis() {
        DiseasePredictionResult result = predictionService.predictDisease(
                "Papaya", "plant.jpg", "", new byte[]{1, 2, 3});

        assertNotNull(result);
        assertTrue(result.getDiseaseName().contains("Cercospora Leaf Spot / Foliar Blight"));
        assertNull(result.getConfidence());
        assertTrue(result.isDemonstrationMode());
        assertNotNull(result.getOrganicRemedies());
        assertNotNull(result.getChemicalRemedies());
        assertNotNull(result.getPreventiveMeasures());
    }
}
