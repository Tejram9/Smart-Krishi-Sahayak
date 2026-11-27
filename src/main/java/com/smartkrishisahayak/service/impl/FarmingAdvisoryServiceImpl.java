package com.smartkrishisahayak.service.impl;

import com.smartkrishisahayak.dto.request.CropRecommendationRequest;
import com.smartkrishisahayak.dto.response.CropRecommendationResponse;
import com.smartkrishisahayak.dto.response.WeatherAdvisoryResponse;
import com.smartkrishisahayak.entity.Crop;
import com.smartkrishisahayak.repository.CropRepository;
import com.smartkrishisahayak.service.CropAgronomyRegistry;
import com.smartkrishisahayak.service.CropAgronomyRegistry.AgronomyRule;
import com.smartkrishisahayak.service.FarmingAdvisoryService;
import com.smartkrishisahayak.service.WeatherService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class FarmingAdvisoryServiceImpl implements FarmingAdvisoryService {

    private static final Logger log = LoggerFactory.getLogger(FarmingAdvisoryServiceImpl.class);

    private final CropRepository cropRepository;
    private final WeatherService weatherService;

    @Autowired
    public FarmingAdvisoryServiceImpl(CropRepository cropRepository, WeatherService weatherService) {
        this.cropRepository = cropRepository;
        this.weatherService = weatherService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CropRecommendationResponse> recommendCrops(CropRecommendationRequest request) {
        log.info("Calculating rule-based crop recommendations for season={}, soilType={}, water={}, district={}, lang={}",
                request.getSeason(), request.getSoilType(), request.getWaterAvailability(), request.getDistrict(), request.getLanguage());

        List<Crop> allCrops = cropRepository.findAll();
        String reqSeason = request.getSeason() != null ? request.getSeason().trim().toLowerCase(Locale.ROOT) : "";
        String reqSoil = request.getSoilType() != null ? request.getSoilType().trim().toLowerCase(Locale.ROOT) : "";
        String reqWater = request.getWaterAvailability() != null ? request.getWaterAvailability().trim().toLowerCase(Locale.ROOT) : "";
        String reqDistrict = request.getDistrict() != null ? request.getDistrict().trim().toLowerCase(Locale.ROOT) : "";
        String lang = request.getLanguage() != null ? request.getLanguage().trim().toUpperCase(Locale.ROOT) : "EN";

        List<CropRecommendationResponse> recommendations = new ArrayList<>();

        for (Crop crop : allCrops) {
            AgronomyRule rule = CropAgronomyRegistry.findForCropName(crop.getNameEn());
            ScoreBreakdown breakdown = calculateSuitability(crop, rule, reqSeason, reqSoil, reqWater, reqDistrict, request);

            if (breakdown.totalScore >= 50) {
                CropRecommendationResponse resp = new CropRecommendationResponse(
                        crop.getId(),
                        crop.getNameEn(),
                        crop.getNameMr(),
                        crop.getNameHi(),
                        crop.getCategory(),
                        crop.getSuitableSeason(),
                        crop.getSoilRequirements(),
                        crop.getWaterRequirement(),
                        breakdown.totalScore,
                        buildRecommendationReason(crop, breakdown, reqSeason, reqSoil, reqDistrict, lang)
                );

                resp.setSoilClimateCompatibility(buildSoilClimateCompatibility(crop, rule, breakdown, request, lang));
                resp.setSuitablePlantingWindow(rule != null ? localize(rule.plantingWindow(), lang) : crop.getSuitableSeason());
                resp.setCultivationConsiderations(rule != null ? localize(rule.cultivationConsiderations(), lang) : fallbackConsiderations(crop, lang));
                resp.setBasicCropCareGuidance(rule != null ? localize(rule.cropCareGuidance(), lang) : fallbackCareGuidance(lang));
                resp.setRecommendationMethod(getMethodLabel(lang));
                resp.setLimitationsNote(getLimitationsNote(lang));

                recommendations.add(resp);
            }
        }

        recommendations.sort(Comparator.comparingInt(CropRecommendationResponse::getMatchPercentage).reversed());
        return recommendations;
    }

    @Override
    public WeatherAdvisoryResponse getWeatherAdvisory(String district, String state, String language) {
        return weatherService.getWeatherAdvisory(district, state, language);
    }

    private static class ScoreBreakdown {
        int totalScore;
        boolean seasonMatched;
        boolean soilMatched;
        boolean waterMatched;
        boolean regionMatched;
        boolean climateChecked;
        boolean climateMatched;
        boolean soilChemistryChecked;
        boolean soilChemistryMatched;
    }

    private ScoreBreakdown calculateSuitability(Crop crop, AgronomyRule rule,
                                                String season, String soil, String water, String district,
                                                CropRecommendationRequest req) {
        ScoreBreakdown sb = new ScoreBreakdown();
        int score = 20;

        String cropSeason = crop.getSuitableSeason() != null ? crop.getSuitableSeason().toLowerCase(Locale.ROOT) : "";
        String cropSoil = crop.getSoilRequirements() != null ? crop.getSoilRequirements().toLowerCase(Locale.ROOT) : "";
        String cropWater = crop.getWaterRequirement() != null ? crop.getWaterRequirement().toLowerCase(Locale.ROOT) : "";

        // 1. Season match (up to 30 pts)
        if (seasonMatch(crop, cropSeason, season)) {
            score += 30;
            sb.seasonMatched = true;
        }

        // 2. Soil match (up to 22 pts)
        if (soil.isEmpty() || cropSoil.contains(soil) || isCompatibleSoil(soil, cropSoil)) {
            score += 22;
            sb.soilMatched = true;
        }

        // 3. Water availability match (up to 16 pts)
        if (water.isEmpty() || cropWater.contains(water) || isCompatibleWater(water, cropWater)) {
            score += 16;
            sb.waterMatched = true;
        }

        // 4. Regional / District fit (up to 6 pts)
        if (rule != null && !district.isEmpty() && !district.equals("maharashtra")) {
            boolean distHit = rule.suitableDistrictKeywords().stream().anyMatch(district::contains);
            if (distHit) {
                score += 6;
                sb.regionMatched = true;
            } else {
                score += 2;
            }
        } else {
            score += 4;
        }

        // 5. Optional Climate check (Temperature, Humidity, Rainfall) (up to 6 pts or penalty)
        if (rule != null && (req.getTemperatureCelsius() != null || req.getHumidityPercent() != null || req.getRainfallMm() != null)) {
            sb.climateChecked = true;
            int checks = 0;
            int hits = 0;
            if (req.getTemperatureCelsius() != null) {
                checks++;
                double t = req.getTemperatureCelsius();
                if (t >= rule.minTempC() && t <= rule.maxTempC()) hits++;
            }
            if (req.getHumidityPercent() != null) {
                checks++;
                int h = req.getHumidityPercent();
                if (h >= rule.minHumidity() && h <= rule.maxHumidity()) hits++;
            }
            if (req.getRainfallMm() != null) {
                checks++;
                double r = req.getRainfallMm();
                if (r >= rule.minRainfallMm() * 0.7 && r <= rule.maxRainfallMm() * 1.25) hits++;
            }
            if (hits == checks) {
                score += 6;
                sb.climateMatched = true;
            } else if (hits > 0) {
                score += 2;
                sb.climateMatched = true;
            } else {
                score -= 10;
            }
        } else {
            score += 4;
        }

        // 6. Optional Soil pH / NPK check (bonus or gentle penalty)
        if (rule != null && (req.getSoilPh() != null || req.getNitrogenKgHa() != null
                || req.getPhosphorusKgHa() != null || req.getPotassiumKgHa() != null)) {
            sb.soilChemistryChecked = true;
            boolean phOk = true;
            if (req.getSoilPh() != null) {
                double ph = req.getSoilPh();
                phOk = (ph >= rule.minPh() && ph <= rule.maxPh());
                score += phOk ? 4 : -8;
            }
            boolean npkOk = true;
            if (req.getNitrogenKgHa() != null && req.getNitrogenKgHa() < rule.idealNitrogenKgHa() * 0.4) {
                npkOk = false;
            }
            sb.soilChemistryMatched = phOk && npkOk;
        }

        sb.totalScore = Math.max(0, Math.min(score, 100));
        return sb;
    }

    private boolean seasonMatch(Crop crop, String cropSeason, String season) {
        if (season.isEmpty()) return true;
        if (cropSeason.contains(season) || season.contains(cropSeason)
                || cropSeason.contains("perennial") || cropSeason.contains("all season")) {
            return true;
        }
        if (cropSeason.contains("kharif") && (season.contains("monsoon") || season.contains("kharif"))) return true;
        if (cropSeason.contains("rabi") && (season.contains("winter") || season.contains("rabi"))) return true;
        if ((season.contains("zaid") || season.contains("summer"))
                && (cropSeason.contains("zaid") || cropSeason.contains("summer") || "Vegetables".equalsIgnoreCase(crop.getCategory()))) {
            return true;
        }
        return false;
    }

    private boolean isCompatibleSoil(String requestedSoil, String cropSoil) {
        if (requestedSoil.contains("black") && (cropSoil.contains("black") || cropSoil.contains("vertisol") || cropSoil.contains("clay") || cropSoil.contains("heavy"))) {
            return true;
        }
        if (requestedSoil.contains("loam") && (cropSoil.contains("loam") || cropSoil.contains("alluvial") || cropSoil.contains("well-drained") || cropSoil.contains("clay") || cropSoil.contains("sandy"))) {
            return true;
        }
        if (requestedSoil.contains("clay") && (cropSoil.contains("clay") || cropSoil.contains("heavy") || cropSoil.contains("loam") || cropSoil.contains("black"))) {
            return true;
        }
        if (requestedSoil.contains("sandy") && (cropSoil.contains("sandy") || cropSoil.contains("light") || cropSoil.contains("loam") || cropSoil.contains("well-drained"))) {
            return true;
        }
        if (requestedSoil.contains("red") && (cropSoil.contains("red") || cropSoil.contains("laterite") || cropSoil.contains("loam") || cropSoil.contains("light"))) {
            return true;
        }
        return false;
    }

    private boolean isCompatibleWater(String requestedWater, String cropWater) {
        if (requestedWater.contains("high")) return true;
        if (requestedWater.contains("medium") && (cropWater.contains("medium") || cropWater.contains("moderate") || cropWater.contains("low") || cropWater.contains("drought") || cropWater.contains("rainfed"))) return true;
        if (requestedWater.contains("low") && (cropWater.contains("low") || cropWater.contains("drought") || cropWater.contains("rainfed") || cropWater.contains("medium"))) return true;
        if (requestedWater.contains("rainfed") && (cropWater.contains("rainfed") || cropWater.contains("low") || cropWater.contains("drought") || cropWater.contains("medium"))) return true;
        return false;
    }

    private String buildRecommendationReason(Crop crop, ScoreBreakdown sb, String season, String soil, String district, String language) {
        String locText = (!district.isEmpty() && !"maharashtra".equals(district)) ? district : ("MR".equals(language) ? "महाराष्ट्र" : ("HI".equals(language) ? "स्थानीय क्षेत्र" : "local"));
        if ("MR".equals(language)) {
            return String.format("%s हे पीक %s हंगामासाठी, %s जमिनीसाठी आणि %s परिसरातील परिस्थितीसाठी नियम-आधारित मूल्यांकनात अनुकूल आढळले आहे (अनुकूलता गुण: %d%%).",
                    crop.getNameMr() != null ? crop.getNameMr() : crop.getNameEn(),
                    crop.getSuitableSeason(),
                    soil.isEmpty() ? "स्थानिक" : soil,
                    locText,
                    sb.totalScore);
        } else if ("HI".equals(language)) {
            return String.format("%s फसल %s मौसम, %s मिट्टी और %s क्षेत्र के लिए नियम-आधारित मूल्यांकन में उपयुक्त पाई गई है (उपयुक्तता स्कोर: %d%%)।",
                    crop.getNameHi() != null ? crop.getNameHi() : crop.getNameEn(),
                    crop.getSuitableSeason(),
                    soil.isEmpty() ? "स्थानीय" : soil,
                    locText,
                    sb.totalScore);
        } else {
            return String.format("%s matches %s season, %s soil, and %s growing conditions in our structured agronomic suitability rules (Suitability Score: %d%%).",
                    crop.getNameEn(),
                    crop.getSuitableSeason(),
                    soil.isEmpty() ? "local" : soil,
                    locText,
                    sb.totalScore);
        }
    }

    private String buildSoilClimateCompatibility(Crop crop, AgronomyRule rule, ScoreBreakdown sb, CropRecommendationRequest req, String lang) {
        if (rule == null) {
            return crop.getSoilRequirements() + " | Water: " + crop.getWaterRequirement();
        }
        if ("MR".equals(lang)) {
            String base = String.format(Locale.US, "आदर्श तापमान: %.0f-%.0f°C | सामू (pH): %.1f-%.1f | पर्जन्यमान: %.0f-%.0f मिमी | जमीन: %s",
                    rule.minTempC(), rule.maxTempC(), rule.minPh(), rule.maxPh(), rule.minRainfallMm(), rule.maxRainfallMm(), crop.getSoilRequirements());
            if (sb.soilChemistryChecked && !sb.soilChemistryMatched) {
                base += " (तुमचा सामू/NPK इनपुट आदर्श मर्यादेबाहेर आहे; माती परीक्षणानुसार दुरुस्ती करा.)";
            }
            return base;
        } else if ("HI".equals(lang)) {
            String base = String.format(Locale.US, "उपयुक्त तापमान: %.0f-%.0f°C | मिट्टी pH: %.1f-%.1f | वर्षा: %.0f-%.0f मिमी | मिट्टी: %s",
                    rule.minTempC(), rule.maxTempC(), rule.minPh(), rule.maxPh(), rule.minRainfallMm(), rule.maxRainfallMm(), crop.getSoilRequirements());
            if (sb.soilChemistryChecked && !sb.soilChemistryMatched) {
                base += " (दिया गया pH/NPK मान आदर्श सीमा से भिन्न है; मिट्टी जांच अनुसार सुधार करें।)";
            }
            return base;
        }
        String base = String.format(Locale.US, "Optimal Temp: %.0f-%.0f°C | Soil pH: %.1f-%.1f | Seasonal Rain: %.0f-%.0f mm | Soil: %s",
                rule.minTempC(), rule.maxTempC(), rule.minPh(), rule.maxPh(), rule.minRainfallMm(), rule.maxRainfallMm(), crop.getSoilRequirements());
        if (sb.soilChemistryChecked && !sb.soilChemistryMatched) {
            base += " (Note: Provided soil pH or nutrient levels fall outside the typical optimum—adjust via soil-test based amendments.)";
        }
        return base;
    }

    private String localize(java.util.Map<String, String> map, String lang) {
        return map.getOrDefault(lang, map.get("EN"));
    }

    private String fallbackConsiderations(Crop crop, String lang) {
        if ("MR".equals(lang)) return "प्रमाणित बियाणे, योग्य निचरा व वेळेवर तण व्यवस्थापन राखा.";
        if ("HI".equals(lang)) return "प्रमाणित बीज, उचित जल निकास और समय पर खरपतवार नियंत्रण रखें।";
        return "Use certified seed, ensure field drainage, and maintain timely weed control.";
    }

    private String fallbackCareGuidance(String lang) {
        if ("MR".equals(lang)) return "माती परीक्षणानुसार खत व वाढीच्या संवेदनशील अवस्थांमध्ये पाणी द्या.";
        if ("HI".equals(lang)) return "मृदा परीक्षण के अनुसार उर्वरक और संवेदनशील अवस्थाओं पर सिंचाई दें।";
        return "Follow soil-test based fertilizer scheduling and irrigate at critical crop growth stages.";
    }

    private String getMethodLabel(String lang) {
        if ("MR".equals(lang)) return "नियम-आधारित कृषी अनुकूलता प्रणाली (Rule-Based Non-AI)";
        if ("HI".equals(lang)) return "नियम-आधारित कृषि उपयुक्तता इंजन (Rule-Based Non-AI)";
        return "Rule-Based Agronomic Suitability Engine (Non-ML)";
    }

    private String getLimitationsNote(String lang) {
        if ("MR".equals(lang)) {
            return "मर्यादा सूचना: ही शिफारस पिकांच्या हंगाम, जमीन, पाणी आणि हवामानाच्या नियम-आधारित तुलना तक्त्यावर आधारित आहे (ML भाकीत नाही). अंतिम लागवडीपूर्वी प्रयोगशाळेतील माती परीक्षण व स्थानिक KVK सल्ला घ्या.";
        } else if ("HI".equals(lang)) {
            return "सीमाएं: यह सिफारिश मौसम, मिट्टी, जल और जलवायु के नियम-आधारित कृषि मापदंडों पर आधारित है (ML मॉडल भविष्यवाणी नहीं)। अंतिम बुवाई से पहले मिट्टी जांच व स्थानीय केवीके की सलाह लें।";
        }
        return "Limitation: Results are computed by a transparent rule-based agronomic matrix (not a machine-learning yield prediction model). Final crop selection should be confirmed with a local soil-test report and Krishi Vigyan Kendra (KVK) guidance.";
    }
}
