package com.smartkrishisahayak.service.impl;

import com.smartkrishisahayak.dto.response.WeatherAdvisoryResponse;
import com.smartkrishisahayak.entity.Crop;
import com.smartkrishisahayak.entity.VerifiedAgricultureContent;
import com.smartkrishisahayak.entity.enums.PreferredLanguage;
import com.smartkrishisahayak.repository.CropRepository;
import com.smartkrishisahayak.repository.VerifiedAgricultureContentRepository;
import com.smartkrishisahayak.service.AgricultureKnowledgeService;
import com.smartkrishisahayak.service.WeatherService;
import com.smartkrishisahayak.util.IndianDistrictGeoLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementation of {@link AgricultureKnowledgeService}.
 * <p>
 * Uses deterministic PostgreSQL repository queries, multilingual keyword matching,
 * and topic categorization to retrieve published verified agricultural content.
 */
@Service
public class AgricultureKnowledgeServiceImpl implements AgricultureKnowledgeService {

    private static final Logger log = LoggerFactory.getLogger(AgricultureKnowledgeServiceImpl.class);

    private final CropRepository cropRepository;
    private final VerifiedAgricultureContentRepository contentRepository;

    @Autowired(required = false)
    private WeatherService weatherService;

    // Stem/Alias mapping for crops across English, Marathi, Hindi and common inflections
    private static final Map<String, List<String>> CROP_ALIASES = new HashMap<>();

    // Topic keywords mapping
    private static final Map<String, List<String>> TOPIC_KEYWORDS = new HashMap<>();

    static {
        // Crop aliases and stems
        CROP_ALIASES.put("Cotton", Arrays.asList("cotton", "कापूस", "कापसा", "कपास"));
        CROP_ALIASES.put("Soybean", Arrays.asList("soybean", "soya", "सोयाबीन"));
        CROP_ALIASES.put("Sugarcane", Arrays.asList("sugarcane", "cane", "ऊस", "उसा", "गन्ना", "गन्ने"));
        CROP_ALIASES.put("Onion", Arrays.asList("onion", "कांदा", "कांद्या", "प्याज"));
        CROP_ALIASES.put("Wheat", Arrays.asList("wheat", "गहू", "गव्हा", "गेहूं"));
        CROP_ALIASES.put("Turmeric", Arrays.asList("turmeric", "हळद", "हळदी", "हल्दी"));
        CROP_ALIASES.put("Pomegranate", Arrays.asList("pomegranate", "डाळिंब", "डाळिंबा", "अनार"));
        CROP_ALIASES.put("Jowar (Sorghum)", Arrays.asList("jowar", "sorghum", "ज्वारी", "ज्वार"));
        CROP_ALIASES.put("Gram (Chickpea)", Arrays.asList("gram", "chickpea", "हरभरा", "हरभऱ्या", "चना", "चने"));
        CROP_ALIASES.put("Tomato", Arrays.asList("tomato", "टोमॅटो", "टमाटर"));

        // Topic keywords
        TOPIC_KEYWORDS.put("Pest", Arrays.asList(
                "pest", "disease", "insect", "spray", "fungus", "bollworm", "blight", "rot", "caterpillar", "control",
                "कीड", "कीटक", "रोग", "अळी", "बोंडअळी", "करपा", "तैलिया", "कंदकुज", "फवारणी", "सापळे", "नियंत्रण",
                "कीट", "सुंडी", "कीटनाशक", "झुलसा", "छिड़काव", "रोकथाम"
        ));
        TOPIC_KEYWORDS.put("Fertilizer", Arrays.asList(
                "fertilizer", "npk", "nitrogen", "phosphorus", "potash", "urea", "nutrient", "dose", "manure",
                "खत", "खते", "नत्र", "स्फुरद", "पालाश", "युरिया", "पोषण", "मात्रा", "डोस",
                "खाद", "उर्वरक", "नाइट्रोजन", "पोटाश", "यूरिया"
        ));
        TOPIC_KEYWORDS.put("Sowing", Arrays.asList(
                "sowing", "seed", "treatment", "spacing", "planting", "germination",
                "पेरणी", "बियाणे", "बीजप्रक्रिया", "लागवड", "अंतर",
                "बुवाई", "बीज", "बीजोपचार", "रोपाई", "दूरी"
        ));
        TOPIC_KEYWORDS.put("Irrigation", Arrays.asList(
                "irrigation", "water", "drip", "watering", "moisture", "sprinkler",
                "पाणी", "सिंचन", "ठिबक", "ओलिताखाली", "पाण्याच्या पाळ्या", "नियोजन",
                "सिंचाई", "पानी", "ड्रिप", "नमी", "फव्वारा"
        ));
        TOPIC_KEYWORDS.put("Equipment", Arrays.asList(
                "equipment", "machinery", "tractor", "sprayer", "rotavator", "tiller", "pump", "seed drill", "brush cutter",
                "यंत्र", "अवजारे", "ट्रॅक्टर", "फवारणी पंप", "रोटाव्हेटर", "पेरणी यंत्र", "सौर पंप",
                "उपकरण", "मशीन", "ट्रैक्टर", "स्प्रेयर", "पंप"
        ));
        TOPIC_KEYWORDS.put("Weather", Arrays.asList(
                "weather", "rain", "rainfall", "wind", "humidity", "forecast", "temperature", "monsoon", "spray today",
                "हवामान", "पाऊस", "वारा", "आर्द्रता", "तापमान", "अंदाज", "फवारणी कधी",
                "मौसम", "बारिश", "हवा", "नमी", "तापमान", "पूर्वानुमान"
        ));
    }

    @Autowired
    public AgricultureKnowledgeServiceImpl(CropRepository cropRepository,
                                           VerifiedAgricultureContentRepository contentRepository) {
        this.cropRepository = cropRepository;
        this.contentRepository = contentRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public String buildGroundedContext(String userQuery, PreferredLanguage preferredLanguage) {
        return buildGroundedContextInternal(userQuery, preferredLanguage, null, false);
    }

    @Override
    @Transactional(readOnly = true)
    public String buildGroundedContext(String userQuery, PreferredLanguage preferredLanguage, String farmerDistrict) {
        return buildGroundedContextInternal(userQuery, preferredLanguage, farmerDistrict, true);
    }

    private String buildGroundedContextInternal(String userQuery,
                                                PreferredLanguage preferredLanguage,
                                                String farmerDistrict,
                                                boolean includePlatformModules) {
        if (userQuery == null || userQuery.trim().isEmpty()) {
            return null;
        }

        List<VerifiedAgricultureContent> relevantContent = findRelevantContent(userQuery, preferredLanguage);
        StringBuilder sb = new StringBuilder();

        if (!relevantContent.isEmpty()) {
            sb.append("=== VERIFIED AGRICULTURE KNOWLEDGE BASE ===\n");
            sb.append("The following information is retrieved directly from official, verified agricultural advisory records.\n\n");

            for (VerifiedAgricultureContent item : relevantContent) {
                Crop crop = item.getCrop();
                String cropName = crop != null
                        ? String.format("%s (मराठी: %s, हिंदी: %s)", crop.getNameEn(), crop.getNameMr(), crop.getNameHi())
                        : "General Agricultural Advisory";

                sb.append("Crop: ").append(cropName).append("\n");
                sb.append("Category: ").append(item.getCategory()).append("\n");
                sb.append("Language of Record: ").append(item.getLanguage()).append("\n");
                sb.append("Title: ").append(item.getTitle()).append("\n");
                sb.append("Verified Guidance:\n").append(item.getContentBody().trim()).append("\n");
                sb.append("----------------------------------------\n");
            }
        }

        if (includePlatformModules) {
            appendCropCatalogSoilContext(sb, userQuery);
            appendWeatherAdvisoryContext(sb, userQuery, preferredLanguage, farmerDistrict);
            appendEquipmentAndIrrigationContext(sb, userQuery);
            appendDiseaseAdvisoryContext(sb, userQuery);
        }

        String result = sb.toString().trim();
        if (result.isEmpty()) {
            log.debug("No verified agriculture content found for query: '{}'", userQuery);
            return null;
        }
        return result;
    }

    private void appendCropCatalogSoilContext(StringBuilder sb, String userQuery) {
        String normalized = userQuery.toLowerCase();
        boolean asksSoilOrCropChoice = normalized.contains("soil")
                || normalized.contains("black")
                || normalized.contains("regur")
                || normalized.contains("suitable")
                || normalized.contains("which crop")
                || normalized.contains("जमीन")
                || normalized.contains("माती")
                || normalized.contains("काळ्या")
                || normalized.contains("मिट्टी")
                || normalized.contains("काली")
                || normalized.contains("फसलें");
        if (!asksSoilOrCropChoice) {
            return;
        }

        List<Crop> allCrops = cropRepository.findAll();
        if (allCrops == null || allCrops.isEmpty()) {
            return;
        }

        boolean filterBlack = normalized.contains("black") || normalized.contains("regur")
                || normalized.contains("काळ्या") || normalized.contains("काली");

        List<Crop> matchedCrops = allCrops.stream()
                .filter(c -> {
                    if (!filterBlack) {
                        return true;
                    }
                    String soil = c.getSoilRequirements() != null ? c.getSoilRequirements().toLowerCase() : "";
                    String desc = c.getDescription() != null ? c.getDescription().toLowerCase() : "";
                    return soil.contains("black") || soil.contains("vertisol") || soil.contains("loam") || desc.contains("black");
                })
                .collect(Collectors.toList());

        if (matchedCrops.isEmpty()) {
            matchedCrops = allCrops;
        }

        sb.append("\n=== VERIFIED CROP CATALOG SOIL & SEASON SUITABILITY ===\n");
        for (Crop c : matchedCrops) {
            sb.append(String.format("- %s (%s / %s) | Season: %s | Soil: %s | Water: %s | Notes: %s\n",
                    c.getNameEn(),
                    c.getNameMr(),
                    c.getNameHi(),
                    c.getSuitableSeason(),
                    c.getSoilRequirements() != null ? c.getSoilRequirements() : "Well-drained agricultural soil",
                    c.getWaterRequirement() != null ? c.getWaterRequirement() : "Moderate",
                    c.getDescription() != null ? c.getDescription() : ""));
        }
    }

    private void appendWeatherAdvisoryContext(StringBuilder sb, String userQuery,
                                              PreferredLanguage preferredLanguage, String farmerDistrict) {
        if (weatherService == null) {
            return;
        }
        String normalized = userQuery.toLowerCase();
        boolean asksWeather = TOPIC_KEYWORDS.getOrDefault("Weather", Collections.emptyList())
                .stream().anyMatch(kw -> normalized.contains(kw.toLowerCase()));
        boolean asksSprayOrIrrigateTiming = normalized.contains("spray") || normalized.contains("irrigate")
                || normalized.contains("फवारणी") || normalized.contains("सिंचन")
                || normalized.contains("छिड़काव") || normalized.contains("सिंचाई");

        if (!asksWeather && !asksSprayOrIrrigateTiming) {
            return;
        }

        String district = detectDistrictInQuery(normalized);
        if (district == null && farmerDistrict != null && !farmerDistrict.isBlank()) {
            district = farmerDistrict.trim();
        }
        if (district == null) {
            district = "Pune";
        }

        try {
            String langCode = preferredLanguage != null ? preferredLanguage.name() : "EN";
            WeatherAdvisoryResponse advisory = weatherService.getWeatherAdvisory(district, "Maharashtra", langCode);
            if (advisory == null) {
                return;
            }
            sb.append("\n=== LIVE WEATHER & FARMING PRECAUTION CONTEXT ===\n");
            sb.append("Location: ").append(advisory.getLocation()).append(", Maharashtra\n");
            if (advisory.isWeatherAvailable()) {
                sb.append("Current Conditions: ")
                        .append(advisory.getWeatherCondition())
                        .append(" | Temp: ").append(advisory.getTempCelsius()).append("°C")
                        .append(" | Humidity: ").append(advisory.getHumidityPercent()).append("%")
                        .append(" | Wind: ").append(advisory.getWindSpeedKmh()).append(" km/h")
                        .append(" | Precipitation: ").append(advisory.getPrecipitationMm()).append(" mm\n");
                sb.append("General Precaution: ").append(advisory.getGeneralAdvisory()).append("\n");
                if (advisory.getOperationAdvisories() != null && !advisory.getOperationAdvisories().isEmpty()) {
                    for (WeatherAdvisoryResponse.OperationGuidance op : advisory.getOperationAdvisories()) {
                        sb.append("- ").append(op.getOperationLabel())
                                .append(" [").append(op.getStatus()).append("]: ")
                                .append(op.getSummary()).append("\n");
                    }
                }
            } else {
                sb.append("Live Weather Status: Currently unavailable (").append(advisory.getUnavailableReason()).append("). ")
                        .append("Do not invent temperature/rain values; advise farmer to inspect sky, wind, and local IMD alert.\n");
            }
        } catch (Exception ex) {
            log.debug("Could not fetch weather context for chat: {}", ex.getMessage());
        }
    }

    private String detectDistrictInQuery(String normalizedQuery) {
        List<String> knownDistricts = Arrays.asList(
                "pune", "nashik", "nagpur", "aurangabad", "chhatrapati sambhajinagar",
                "kolhapur", "solapur", "amravati", "akola", "yavatmal", "nanded",
                "latur", "jalgaon", "satara", "sangli", "ahmednagar", "ahilyanagar",
                "parbhani", "hingoli", "wardha", "buldana", "shegaon", "washim", "beed",
                "dhule", "jalna", "baramati", "pandharpur", "karad"
        );
        for (String d : knownDistricts) {
            if (normalizedQuery.contains(d)) {
                return Character.toUpperCase(d.charAt(0)) + d.substring(1);
            }
        }
        return null;
    }

    private void appendEquipmentAndIrrigationContext(StringBuilder sb, String userQuery) {
        String normalized = userQuery.toLowerCase();
        boolean asksEquipment = TOPIC_KEYWORDS.getOrDefault("Equipment", Collections.emptyList())
                .stream().anyMatch(kw -> normalized.contains(kw.toLowerCase()));
        boolean asksIrrigation = TOPIC_KEYWORDS.getOrDefault("Irrigation", Collections.emptyList())
                .stream().anyMatch(kw -> normalized.contains(kw.toLowerCase()));

        if (!asksEquipment && !asksIrrigation) {
            return;
        }
        sb.append("\n=== EQUIPMENT & IRRIGATION ADVISORY SUMMARY ===\n");
        if (asksEquipment) {
            sb.append("Machinery Guidance: For small & medium holdings (under 2 ha / 2-5 ha), compare custom hiring vs ownership before buying tractors/rotavators. ")
                    .append("Keep knapsack/battery sprayers calibrated with hollow-cone nozzles, wear PPE/mask/gloves, clean nozzles after spraying, ")
                    .append("check PTO shields and ROPS on tractor implements, and service air filters/oil per manual hours.\n");
        }
        if (asksIrrigation) {
            sb.append("Irrigation & Water Conservation: Drip irrigation delivers root-zone moisture (saving 40-50% water vs flood irrigation) and reduces foliar humidity/fungal spread. ")
                    .append("Schedule watering at critical crop growth stages (e.g. Cotton square/bolling, Soybean flowering/pod filling, Wheat CRI at 21 days, Gram pre-flowering & pod development). ")
                    .append("Avoid over-irrigation on heavy black soils, pause irrigation before forecasted rain, flush drip laterals weekly, and irrigate early morning or evening.\n");
        }
    }

    private void appendDiseaseAdvisoryContext(StringBuilder sb, String userQuery) {
        String normalized = userQuery.toLowerCase();
        boolean asksDiseaseOrPest = TOPIC_KEYWORDS.getOrDefault("Pest", Collections.emptyList())
                .stream().anyMatch(kw -> normalized.contains(kw.toLowerCase()));
        if (!asksDiseaseOrPest) {
            return;
        }
        sb.append("\n=== DISEASE & PEST ADVISORY SAFETY PRINCIPLES ===\n");
        if (normalized.contains("cotton") || normalized.contains("कापूस") || normalized.contains("कपास")) {
            sb.append("Cotton Key Threats: Bacterial Blight (angular leaf spot), Grey Mildew (Dahiya), Leaf Curl (whitefly vector), Pink Bollworm. ")
                    .append("Prioritize acid-delinted seed, sticky/pheromone traps, Trichoderma/Pseudomonas bio-control, and field sanitation.\n");
        }
        if (normalized.contains("soybean") || normalized.contains("सोयाबीन")) {
            sb.append("Soybean Key Threats: Soybean Rust, Cercospora Leaf Spot, Girdle Beetle. ")
                    .append("Prefer tolerant varieties (Phule Sangam KDS-726), 45 cm row spacing, destroy freshly wilted girdled twigs, and ensure plot drainage.\n");
        }
        sb.append("Chemical Safety Rule: Never guess or invent unverified chemical dosage/frequency. Refer to CIBRC label instructions and consult KVK / local Agriculture Extension Officer; also farmers can scan a leaf photo in Smart Disease Detection.\n");
    }

    @Override
    @Transactional(readOnly = true)
    public List<VerifiedAgricultureContent> findRelevantContent(String userQuery, PreferredLanguage preferredLanguage) {
        if (userQuery == null || userQuery.trim().isEmpty()) {
            return Collections.emptyList();
        }

        String normalizedQuery = userQuery.toLowerCase().trim();
        List<Crop> matchedCrops = identifyRelevantCrops(normalizedQuery);
        String matchedTopic = detectTopic(normalizedQuery);

        Set<Long> seenContentIds = new HashSet<>();
        List<VerifiedAgricultureContent> results = new ArrayList<>();

        // 1. If crops matched, retrieve verified content for those crops
        for (Crop crop : matchedCrops) {
            List<VerifiedAgricultureContent> cropContents =
                    contentRepository.findByCropIdAndIsPublishedTrue(crop.getId());

            // Filter by topic if a topic was identified
            List<VerifiedAgricultureContent> filteredByTopic = cropContents;
            if (matchedTopic != null) {
                List<VerifiedAgricultureContent> topicMatches = cropContents.stream()
                        .filter(c -> isCategoryMatch(c.getCategory(), matchedTopic))
                        .collect(Collectors.toList());
                if (!topicMatches.isEmpty()) {
                    filteredByTopic = topicMatches;
                }
            }

            // Prioritize content matching preferred language
            List<VerifiedAgricultureContent> sortedByLanguage = prioritizeLanguage(filteredByTopic, preferredLanguage);

            for (VerifiedAgricultureContent content : sortedByLanguage) {
                if (seenContentIds.add(content.getId())) {
                    results.add(content);
                }
            }
        }

        // 2. If no crops matched or results are empty, perform keyword search on published content
        if (results.isEmpty()) {
            List<String> keywords = extractKeywords(normalizedQuery);
            for (String kw : keywords) {
                if (kw.length() < 3) continue;
                List<VerifiedAgricultureContent> searchHits =
                        contentRepository.searchPublishedContentByKeyword(kw);
                for (VerifiedAgricultureContent hit : searchHits) {
                    if (seenContentIds.add(hit.getId())) {
                        results.add(hit);
                    }
                }
                if (results.size() >= 3) break;
            }
        }

        // Limit results to top 4 relevant records to keep prompt focused
        return results.stream().limit(4).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Crop> identifyRelevantCrops(String userQuery) {
        if (userQuery == null || userQuery.trim().isEmpty()) {
            return Collections.emptyList();
        }

        String normalized = userQuery.toLowerCase().trim();
        List<Crop> allCrops = cropRepository.findAll();
        List<Crop> matched = new ArrayList<>();

        for (Crop crop : allCrops) {
            boolean isMatch = false;

            // Direct field check
            if (containsWordOrSubstring(normalized, crop.getNameEn()) ||
                containsWordOrSubstring(normalized, crop.getNameMr()) ||
                containsWordOrSubstring(normalized, crop.getNameHi())) {
                isMatch = true;
            }

            // Alias/Stem check
            if (!isMatch) {
                for (Map.Entry<String, List<String>> entry : CROP_ALIASES.entrySet()) {
                    if (crop.getNameEn().toLowerCase().contains(entry.getKey().toLowerCase())) {
                        for (String alias : entry.getValue()) {
                            if (containsWordOrSubstring(normalized, alias)) {
                                isMatch = true;
                                break;
                            }
                        }
                    }
                    if (isMatch) break;
                }
            }

            if (isMatch && !matched.contains(crop)) {
                matched.add(crop);
            }
        }

        return matched;
    }

    private String detectTopic(String normalizedQuery) {
        for (Map.Entry<String, List<String>> entry : TOPIC_KEYWORDS.entrySet()) {
            for (String kw : entry.getValue()) {
                if (containsWordOrSubstring(normalizedQuery, kw.toLowerCase())) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    private boolean isCategoryMatch(String category, String topicKey) {
        if (category == null || topicKey == null) return false;
        String catLower = category.toLowerCase();
        return switch (topicKey) {
            case "Pest" -> catLower.contains("pest") || catLower.contains("disease") || catLower.contains("कीड") || catLower.contains("रोग");
            case "Fertilizer" -> catLower.contains("fertilizer") || catLower.contains("nutrient") || catLower.contains("खत");
            case "Sowing" -> catLower.contains("sowing") || catLower.contains("seed") || catLower.contains("पेरणी") || catLower.contains("बुवाई");
            case "Irrigation" -> catLower.contains("irrigation") || catLower.contains("water") || catLower.contains("सिंचन") || catLower.contains("पाणी");
            default -> false;
        };
    }

    private List<VerifiedAgricultureContent> prioritizeLanguage(List<VerifiedAgricultureContent> list,
                                                                 PreferredLanguage preferredLanguage) {
        if (preferredLanguage == null) {
            return list;
        }

        List<VerifiedAgricultureContent> preferred = new ArrayList<>();
        List<VerifiedAgricultureContent> fallback = new ArrayList<>();

        for (VerifiedAgricultureContent item : list) {
            if (item.getLanguage() == preferredLanguage) {
                preferred.add(item);
            } else {
                fallback.add(item);
            }
        }

        // If we have content in the preferred language, prioritize it; otherwise include available content
        if (!preferred.isEmpty()) {
            preferred.addAll(fallback);
            return preferred;
        }
        return fallback;
    }

    private boolean containsWordOrSubstring(String text, String target) {
        if (text == null || target == null || target.trim().isEmpty()) {
            return false;
        }
        String t = target.trim().toLowerCase();
        return text.contains(t);
    }

    private List<String> extractKeywords(String query) {
        String[] tokens = query.split("[\\s,;?.!/()\\[\\]\\-]+");
        List<String> keywords = new ArrayList<>();
        for (String token : tokens) {
            String trimmed = token.trim();
            if (trimmed.length() >= 3) {
                keywords.add(trimmed);
            }
        }
        return keywords;
    }
}
