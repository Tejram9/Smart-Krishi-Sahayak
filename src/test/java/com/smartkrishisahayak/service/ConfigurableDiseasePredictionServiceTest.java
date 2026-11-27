package com.smartkrishisahayak.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartkrishisahayak.dto.response.DiseasePredictionResult;
import com.smartkrishisahayak.service.impl.ConfigurableDiseasePredictionService;
import com.smartkrishisahayak.service.impl.RuleBasedDiseasePredictionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ConfigurableDiseasePredictionServiceTest {

    private byte[] createSyntheticPng(Color fill) throws Exception {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(fill);
        g.fillRect(0, 0, 64, 64);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    @Test
    @DisplayName("LeafImageAnalyzer detects healthy green foliage from real PNG image")
    void testLeafImageAnalyzerHealthyGreen() throws Exception {
        byte[] greenPng = createSyntheticPng(new Color(45, 160, 50));
        LeafImageAnalyzer.AnalysisResult res = LeafImageAnalyzer.analyze(greenPng);

        assertTrue(res.isDecoded());
        assertTrue(res.isLikelyFoliage());
        assertTrue(res.getHealthyGreenPercent() >= 68.0);
        assertTrue(res.getSummary().contains("64x64") || res.getSummary().contains("224x224") || res.getSummary().contains("green foliage"));

        RuleBasedDiseasePredictionService demo = new RuleBasedDiseasePredictionService();
        DiseasePredictionResult pred = demo.predictDisease("Cotton", "IMG_1024.png", "", greenPng);
        assertTrue(pred.getDiseaseName().contains("Healthy Foliage"));
        assertNull(pred.getConfidence());
        assertTrue(pred.isDemonstrationMode());
    }

    @Test
    @DisplayName("ConfigurableDiseasePredictionService returns external confidence when model endpoint is enabled")
    void testExternalModelPredictionSuccess() throws Exception {
        RestTemplate rt = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(rt);
        RestTemplateBuilder builder = new RestTemplateBuilder() {
            @Override
            public RestTemplateBuilder setConnectTimeout(java.time.Duration connectTimeout) {
                return this;
            }

            @Override
            public RestTemplateBuilder setReadTimeout(java.time.Duration readTimeout) {
                return this;
            }

            @Override
            public RestTemplate build() {
                return rt;
            }
        };

        ConfigurableDiseasePredictionService service = new ConfigurableDiseasePredictionService(
                new RuleBasedDiseasePredictionService(),
                builder,
                new ObjectMapper(),
                true,
                "http://localhost:9001/predict",
                "test-key",
                5000L
        );

        server.expect(requestTo("http://localhost:9001/predict"))
                .andRespond(withSuccess("""
                        {
                          "diseaseName": "Cotton Bacterial Blight",
                          "pathogen": "Xanthomonas citri pv. malvacearum",
                          "confidence": 0.912,
                          "severity": "HIGH",
                          "advisoryEntryId": "cotton-bacterial-blight",
                          "modelName": "MobileNetV3-CropPath-v1"
                        }
                        """, MediaType.APPLICATION_JSON));

        byte[] leafPng = createSyntheticPng(new Color(90, 120, 40));
        DiseasePredictionResult result = service.predictDisease("Cotton", "leaf.png", "angular dark spots", leafPng);

        assertTrue(service.isTrainedModelActive());
        assertTrue(result.isTrainedModelActive());
        assertFalse(result.isDemonstrationMode());
        assertEquals("Cotton Bacterial Blight", result.getDiseaseName());
        assertEquals(91.2, result.getConfidence());
        assertEquals("cotton-bacterial-blight", result.getAdvisoryEntryId());
        server.verify();
    }

    @Test
    @DisplayName("ConfigurableDiseasePredictionService falls back to honest Demonstration Mode if external model errors")
    void testExternalModelFallbackToDemo() throws Exception {
        RestTemplate rt = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(rt);
        RestTemplateBuilder builder = new RestTemplateBuilder() {
            @Override
            public RestTemplateBuilder setConnectTimeout(java.time.Duration connectTimeout) {
                return this;
            }

            @Override
            public RestTemplateBuilder setReadTimeout(java.time.Duration readTimeout) {
                return this;
            }

            @Override
            public RestTemplate build() {
                return rt;
            }
        };

        ConfigurableDiseasePredictionService service = new ConfigurableDiseasePredictionService(
                new RuleBasedDiseasePredictionService(),
                builder,
                new ObjectMapper(),
                true,
                "http://localhost:9001/predict",
                "",
                5000L
        );

        server.expect(requestTo("http://localhost:9001/predict"))
                .andRespond(withServerError());

        byte[] leafPng = createSyntheticPng(new Color(120, 90, 40));
        DiseasePredictionResult result = service.predictDisease("Soybean", "soy_spot.png", "purple spot", leafPng);

        assertFalse(result.isTrainedModelActive());
        assertTrue(result.isDemonstrationMode());
        assertNull(result.getConfidence());
        assertEquals("soybean-cercospora-leaf-spot", result.getAdvisoryEntryId());
        assertTrue(result.getModelIntegrationNote().contains("Demonstration"));
        server.verify();
    }
}
