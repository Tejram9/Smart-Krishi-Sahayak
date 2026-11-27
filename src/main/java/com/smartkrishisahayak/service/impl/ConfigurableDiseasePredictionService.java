package com.smartkrishisahayak.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartkrishisahayak.dto.response.DiseasePredictionResult;
import com.smartkrishisahayak.service.DiseasePredictionService;
import com.smartkrishisahayak.service.LeafImageAnalyzer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/**
 * Primary pluggable {@link DiseasePredictionService} coordinator.
 *
 * When a genuine trained vision inference endpoint is configured via
 * {@code app.disease.model.enabled=true} and {@code app.disease.model.api-url},
 * sends the leaf image to the external ML service and returns its real prediction
 * and confidence score.
 *
 * When no trained model endpoint is configured or reachable, transparently delegates
 * to {@link RuleBasedDiseasePredictionService} in clearly labelled Demonstration Mode
 * with {@code trainedModelActive=false} and {@code confidence=null}.
 */
@Service
@Primary
public class ConfigurableDiseasePredictionService implements DiseasePredictionService {

    private static final Logger log = LoggerFactory.getLogger(ConfigurableDiseasePredictionService.class);

    private final RuleBasedDiseasePredictionService fallbackService;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final boolean modelEnabled;
    private final String modelApiUrl;
    private final String modelApiKey;

    @Autowired
    public ConfigurableDiseasePredictionService(
            RuleBasedDiseasePredictionService fallbackService,
            RestTemplateBuilder restTemplateBuilder,
            ObjectMapper objectMapper,
            @Value("${app.disease.model.enabled:false}") boolean modelEnabled,
            @Value("${app.disease.model.api-url:}") String modelApiUrl,
            @Value("${app.disease.model.api-key:}") String modelApiKey,
            @Value("${app.disease.model.timeout-ms:10000}") long timeoutMs) {
        this.fallbackService = fallbackService;
        long effectiveTimeout = timeoutMs > 0 ? timeoutMs : 10000L;
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofMillis(effectiveTimeout))
                .setReadTimeout(Duration.ofMillis(effectiveTimeout))
                .build();
        this.objectMapper = objectMapper;
        this.modelEnabled = modelEnabled;
        this.modelApiUrl = modelApiUrl != null ? modelApiUrl.trim() : "";
        this.modelApiKey = modelApiKey != null ? modelApiKey.trim() : "";
    }

    @Override
    public String getProviderName() {
        if (isTrainedModelActive()) {
            return "External Plant Pathology Vision Inference Service";
        }
        return fallbackService.getProviderName();
    }

    @Override
    public boolean isTrainedModelActive() {
        return modelEnabled && !modelApiUrl.isEmpty();
    }

    @Override
    public DiseasePredictionResult predictDisease(String cropName, String originalFilename, String notes, byte[] imageBytes) {
        if (isTrainedModelActive()) {
            try {
                DiseasePredictionResult externalResult = callExternalModelService(cropName, originalFilename, notes, imageBytes);
                if (externalResult != null) {
                    return externalResult;
                }
            } catch (Exception ex) {
                log.warn("Configured external disease model endpoint failed ({}). Falling back to Demonstration Mode.", ex.getMessage());
                DiseasePredictionResult demo = fallbackService.predictDisease(cropName, originalFilename, notes, imageBytes);
                demo.setModelIntegrationNote(
                        "Configured vision inference service did not respond (" + ex.getMessage() + "). " +
                        "Showing Demonstration & Symptom-Guided Advisory Mode with no model confidence score."
                );
                return demo;
            }
        }
        return fallbackService.predictDisease(cropName, originalFilename, notes, imageBytes);
    }

    private DiseasePredictionResult callExternalModelService(String cropName, String originalFilename, String notes, byte[] imageBytes) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (!modelApiKey.isEmpty()) {
            headers.set("Authorization", "Bearer " + modelApiKey);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        ByteArrayResource imageResource = new ByteArrayResource(imageBytes != null ? imageBytes : new byte[0]) {
            @Override
            public String getFilename() {
                return originalFilename != null && !originalFilename.isBlank() ? originalFilename : "leaf.jpg";
            }
        };
        body.add("image", imageResource);
        if (cropName != null) body.add("cropName", cropName);
        if (notes != null) body.add("notes", notes);

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);
        ResponseEntity<String> response = restTemplate.postForEntity(modelApiUrl, requestEntity, String.class);

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new IllegalStateException("Inference service returned status " + response.getStatusCode());
        }

        JsonNode root = objectMapper.readTree(response.getBody());
        String diseaseName = root.path("diseaseName").asText("").trim();
        if (diseaseName.isEmpty()) {
            throw new IllegalStateException("Inference service response missing diseaseName");
        }

        Double confidence = null;
        if (root.has("confidence") && root.get("confidence").isNumber()) {
            double raw = root.get("confidence").asDouble();
            if (raw > 0.0 && raw <= 1.0) {
                confidence = Math.round(raw * 1000.0) / 10.0;
            } else if (raw > 1.0 && raw <= 100.0) {
                confidence = Math.round(raw * 10.0) / 10.0;
            }
        }

        LeafImageAnalyzer.AnalysisResult analysis = LeafImageAnalyzer.analyze(imageBytes);
        DiseasePredictionResult result = new DiseasePredictionResult(
                diseaseName,
                root.path("pathogen").asText("Identified by configured vision model"),
                confidence,
                root.path("severity").asText("MEDIUM"),
                root.path("symptoms").asText("Inspect leaf lesions and compare with the linked Disease & Pest Advisory guide."),
                root.path("organicRemedies").asText("Adopt preventive cultural sanitation and bio-control options from the Advisory Hub."),
                root.path("chemicalRemedies").asText("Consult your local KVK or Agriculture Officer and follow CIBRC label instructions before spraying."),
                root.path("preventiveMeasures").asText("Monitor field spread, maintain spacing, and avoid overhead irrigation."),
                root.path("modelName").asText(getProviderName())
        );
        result.setTrainedModelActive(confidence != null);
        result.setDemonstrationMode(confidence == null);
        result.setAdvisoryEntryId(root.path("advisoryEntryId").asText(null));
        result.setImageAnalysisSummary(analysis.getSummary());
        return result;
    }
}
