package com.smartkrishisahayak.service.impl;

import com.smartkrishisahayak.dto.response.DiseasePredictionResult;
import com.smartkrishisahayak.service.DiseasePredictionService;
import com.smartkrishisahayak.service.LeafImageAnalyzer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Demonstration & Symptom-Guided Fallback Provider for Plant Disease Detection.
 *
 * Used when no trained CNN / MobileNet computer-vision model or external inference service
 * is configured. Executes deterministic preprocessing & HSV color-space inspection via
 * {@link LeafImageAnalyzer}, returns null confidence (never fabricates model accuracy),
 * avoids inventing unverified pesticide dosages, and links directly to the Disease & Pest Advisory Hub.
 */
@Service
public class RuleBasedDiseasePredictionService implements DiseasePredictionService {

    private static final Logger log = LoggerFactory.getLogger(RuleBasedDiseasePredictionService.class);

    public static final String PROVIDER_NAME = "Demonstration & Symptom-Guided Advisory Mode (No Trained ML Model)";

    private static final String CHEMICAL_CAUTION_GENERAL =
            "No automated chemical dosage is prescribed without field confirmation. Use only CIBRC-registered " +
            "products matching the confirmed pathogen, strictly follow the manufacturer label instructions, " +
            "and consult your local Krishi Vigyan Kendra (KVK) or Agriculture Extension Officer before spraying.";

    private static final String MODEL_INTEGRATION_NOTE =
            "This result was generated in Demonstration Mode using deterministic image preprocessing, " +
            "color-space inspection, and crop/symptom matching because no trained CNN/MobileNet model is currently connected. " +
            "To enable live vision classification and confidence scores, set DISEASE_MODEL_ENABLED=true and DISEASE_MODEL_API_URL.";

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean isTrainedModelActive() {
        return false;
    }

    @Override
    public DiseasePredictionResult predictDisease(String cropName, String originalFilename, String notes, byte[] imageBytes) {
        String cropLower = cropName != null ? cropName.toLowerCase() : "";
        String fileHint = originalFilename != null ? originalFilename.toLowerCase() : "";
        String notesHint = notes != null ? notes.toLowerCase() : "";

        LeafImageAnalyzer.AnalysisResult analysis = LeafImageAnalyzer.analyze(imageBytes);

        log.debug("Processing disease demonstration [crop={}, fileHint={}, decoded={}, green={}%, yellow={}%, brown={}%]",
                cropName, fileHint, analysis.isDecoded(),
                String.format("%.1f", analysis.getHealthyGreenPercent()),
                String.format("%.1f", analysis.getChloroticYellowPercent()),
                String.format("%.1f", analysis.getNecroticBrownPercent()));

        // If a real image was decoded and shows overwhelmingly healthy green foliage with minimal lesions and no symptom notes
        if (analysis.isDecoded()
                && analysis.isLikelyFoliage()
                && analysis.getHealthyGreenPercent() >= 68.0
                && analysis.getNecroticBrownPercent() < 4.0
                && analysis.getChloroticYellowPercent() < 6.0
                && analysis.getWhitishSpotPercent() < 6.0
                && notesHint.isBlank()
                && !containsDiseaseHint(fileHint)) {
            return buildDemoResult(
                    "Healthy Foliage Observation (Demonstration Preview)",
                    "No obvious foliar lesion signature detected in color-space inspection",
                    "LOW",
                    "Image preprocessing shows predominantly green foliage with minimal brown or yellow discoloration. Continue routine scouting on leaf undersides.",
                    "Maintain preventive hygiene, balanced nutrition, and periodic monitoring with neem-based preventive sprays if sucking pests appear.",
                    "No chemical spray is indicated for healthy foliage. Inspect the lower canopy weekly before considering any intervention.",
                    "Continue balanced irrigation without waterlogging, keep field borders weed-free, and consult your local KVK if spots develop.",
                    defaultAdvisoryIdForCrop(cropLower),
                    analysis.getSummary()
            );
        }

        // 1. Cotton Diseases (Report priority: Bacterial Blight, Grey Mildew, Leaf Curl, Bollworm)
        if (cropLower.contains("cotton") || fileHint.contains("cotton")) {
            if (fileHint.contains("mildew") || fileHint.contains("dahiya") || fileHint.contains("grey")
                    || notesHint.contains("powdery") || notesHint.contains("dahiya")
                    || notesHint.contains("white patch") || notesHint.contains("white growth") || notesHint.contains("frosty")
                    || (analysis.isDecoded() && analysis.getWhitishSpotPercent() > 14.0 && analysis.getNecroticBrownPercent() < 12.0)) {
                return buildDemoResult(
                        "Cotton Grey Mildew (Dahiya) — Sample Advisory",
                        "Ramularia areola (Fungal)",
                        "MEDIUM",
                        "Irregular angular pale translucent spots on older leaves accompanied by frosty white powdery fungal growth on the lower surface.",
                        "Improve canopy airflow, avoid excessive vegetative density, and remove heavily affected lower leaves early.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Avoid excess nitrogen application, maintain recommended spacing, and prevent prolonged dampness inside the canopy.",
                        "cotton-grey-mildew",
                        analysis.getSummary()
                );
            } else if (fileHint.contains("curl") || notesHint.contains("curl") || notesHint.contains("whitefly")) {
                return buildDemoResult(
                        "Cotton Leaf Curl Disease (CLCuD) — Sample Advisory",
                        "Cotton Leaf Curl Virus (Begomovirus)",
                        "HIGH",
                        "Upward or downward leaf curling, vein thickening, leaf-like outgrowths on leaf undersides, and stunted boll development.",
                        "Eradicate alternate weed hosts around field bunds, install yellow sticky traps for whitefly monitoring, and use neem-based repellents.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Cultivate CLCuD-tolerant hybrids, sow within the recommended regional window, and avoid excess nitrogen fertilization.",
                        "cotton-leaf-curl",
                        analysis.getSummary()
                );
            } else if (notesHint.contains("bollworm") || notesHint.contains("rosette") || fileHint.contains("bollworm")) {
                return buildDemoResult(
                        "Cotton Pink Bollworm — Sample Advisory",
                        "Pectinophora gossypiella (Insect Pest)",
                        "HIGH",
                        "Rosetted flowers failing to open normally, tiny entry marks on green bolls, and damaged locules or stained lint.",
                        "Destroy rosetted flowers, install pheromone traps for mass monitoring, and apply neem-based botanical sprays or Trichogramma cards.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Avoid extending cotton past 140-150 days (no ratoon cotton), perform deep summer ploughing, and monitor ETL strictly.",
                        "cotton-pink-bollworm",
                        analysis.getSummary()
                );
            } else {
                return buildDemoResult(
                        "Cotton Bacterial Blight / Angular Leaf Spot — Sample Advisory",
                        "Xanthomonas citri pv. malvacearum (Bacterial)",
                        "HIGH",
                        "Angular water-soaked spots bounded by leaf veins turning reddish-brown to black, with black lesions on petioles and stems.",
                        "Use bio-agent Pseudomonas fluorescens preventive foliar application, remove fallen infected foliage, and enrich soil with vermicompost.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Use certified acid-delinted seeds, destroy previous crop stubbles, avoid excess nitrogen, and maintain balanced potash nutrition.",
                        "cotton-bacterial-blight",
                        analysis.getSummary()
                );
            }
        }

        // 2. Soybean Diseases (Report priority: Rust, Cercospora Leaf Spot, Girdle Beetle)
        if (cropLower.contains("soybean") || fileHint.contains("soybean")) {
            if (fileHint.contains("cercospora") || fileHint.contains("spot") || notesHint.contains("frog") || notesHint.contains("purple")) {
                return buildDemoResult(
                        "Soybean Cercospora Leaf Spot / Blight — Sample Advisory",
                        "Cercospora kikuchii / Cercospora sojina (Fungal)",
                        "MEDIUM",
                        "Circular to angular grey-centered lesions with reddish-brown margins on leaves, or purplish-red bronzing on upper sun-exposed foliage.",
                        "Remove severely infected leaves where feasible, maintain clean weed-free borders, and apply bio-control Trichoderma formulations preventively.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Use disease-free certified seed, rotate soybean with sorghum/maize or rabi pulses, and avoid dense waterlogged canopies.",
                        "soybean-cercospora-leaf-spot",
                        analysis.getSummary()
                );
            } else if (notesHint.contains("girdle") || notesHint.contains("beetle") || notesHint.contains("wilting") || fileHint.contains("girdle")) {
                return buildDemoResult(
                        "Soybean Girdle Beetle — Sample Advisory",
                        "Obereopsis brevis (Insect Pest)",
                        "HIGH",
                        "Two parallel ring-like girdles on petiole or stem causing the leaf/shoot above the ring to droop, wilt, and dry.",
                        "Collect and destroy freshly wilted girdled twigs before larvae tunnel down into the main stem; conserve natural parasitoids.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Adopt deep summer ploughing, remove wild leguminous weed hosts, and avoid over-dense sowing.",
                        "soybean-girdle-beetle",
                        analysis.getSummary()
                );
            } else {
                return buildDemoResult(
                        "Soybean Rust — Sample Advisory",
                        "Phakopsora pachyrhizi (Fungal)",
                        "HIGH",
                        "Tiny yellowish to reddish-brown polygonal pustules on the lower leaf surface releasing powdery spores and causing early defoliation.",
                        "Apply preventive bio-fungicide sprays at early vegetative stages and keep plots weed-free to improve airflow.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Sow rust-tolerant varieties (e.g., KDS-726 Phule Sangam), maintain 45 cm row spacing, and ensure good field drainage.",
                        "soybean-rust",
                        analysis.getSummary()
                );
            }
        }

        // 3. Tomato Diseases
        if (cropLower.contains("tomato") || fileHint.contains("tomato")) {
            if (fileHint.contains("late") || notesHint.contains("late") || notesHint.contains("water-soaked") || notesHint.contains("black spot")) {
                return buildDemoResult(
                        "Tomato Late Blight — Sample Advisory",
                        "Phytophthora infestans (Oomycete)",
                        "HIGH",
                        "Dark brown to purplish water-soaked lesions on leaves and stems with white growth on undersides during humid weather.",
                        "Remove and destroy blighted plant debris safely away from the field; explore bio-control Bacillus subtilis formulations.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Avoid overhead sprinkler watering, maintain wide row ventilation, stake plants properly, and avoid planting next to potato.",
                        "tomato-early-blight",
                        analysis.getSummary()
                );
            } else if (fileHint.contains("curl") || notesHint.contains("curl") || notesHint.contains("yellow")) {
                return buildDemoResult(
                        "Tomato Leaf Curl Virus (ToLCV) — Sample Advisory",
                        "Begomovirus (transmitted by Whitefly)",
                        "MEDIUM",
                        "Upward and downward curling of leaflets, stunted plant growth, vein thickening, and yellowing.",
                        "Install yellow sticky traps to monitor whiteflies and apply neem-based botanical repellents.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Use virus-tolerant hybrids, protect nurseries with insect-proof nets, and rogue out early infected seedlings.",
                        "tomato-early-blight",
                        analysis.getSummary()
                );
            } else {
                return buildDemoResult(
                        "Tomato Early Blight — Sample Advisory",
                        "Alternaria solani (Fungal)",
                        "MEDIUM",
                        "Target-like concentric brown rings on older lower leaves surrounded by yellow halos, gradually moving upward.",
                        "Prune heavily infected lower leaves, mulch soil to stop spore splash, and use Trichoderma-based biological protection.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Practice crop rotation with non-solanaceous crops, water at the root zone via drip, and maintain balanced nutrition.",
                        "tomato-early-blight",
                        analysis.getSummary()
                );
            }
        }

        // 4. Rice / Paddy Diseases
        if (cropLower.contains("rice") || cropLower.contains("paddy") || fileHint.contains("rice")) {
            if (fileHint.contains("blight") || notesHint.contains("bacterial") || notesHint.contains("yellow")) {
                return buildDemoResult(
                        "Rice Bacterial Leaf Blight (BLB) — Sample Advisory",
                        "Xanthomonas oryzae pv. oryzae (Bacterial)",
                        "HIGH",
                        "Water-soaked to yellowish wavy stripes along leaf margins and wilting in young tillers.",
                        "Drain stagnant water from affected plots for a few days and avoid splashing water between plots.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Avoid clipping seedling tips at transplanting, apply nitrogen in split doses, and prefer BLB-resistant varieties.",
                        null,
                        analysis.getSummary()
                );
            } else {
                return buildDemoResult(
                        "Rice Blast Disease — Sample Advisory",
                        "Magnaporthe oryzae (Fungal)",
                        "HIGH",
                        "Spindle-shaped lesions with greyish-white centers and dark brown margins on leaf blades.",
                        "Apply Pseudomonas fluorescens seed/foliar bio-protection and avoid moisture stress during tillering.",
                        CHEMICAL_CAUTION_GENERAL,
                        "Avoid excessive nitrogenous urea top-dressing, maintain shallow steady water depth, and use certified treated seeds.",
                        null,
                        analysis.getSummary()
                );
            }
        }

        // 5. Wheat Diseases
        if (cropLower.contains("wheat") || fileHint.contains("wheat")) {
            return buildDemoResult(
                    "Wheat Yellow / Stripe Rust — Sample Advisory",
                    "Puccinia striiformis f. sp. tritici (Fungal)",
                    "HIGH",
                    "Bright yellow powdery pustules arranged in narrow linear stripes parallel to leaf veins.",
                    "Scout cool humid pockets early and isolate heavily affected patches to prevent airborne spore spread.",
                    CHEMICAL_CAUTION_GENERAL,
                    "Sow rust-resistant wheat varieties recommended for your zone and complete sowing within the optimal window.",
                    "wheat-stripe-rust",
                    analysis.getSummary()
            );
        }

        // 6. Potato Diseases
        if (cropLower.contains("potato") || fileHint.contains("potato")) {
            return buildDemoResult(
                    "Potato Early Blight — Sample Advisory",
                    "Alternaria solani (Fungal)",
                    "MEDIUM",
                    "Brown angular or circular spots on lower leaves with concentric target-board rings.",
                    "Use Trichoderma-enriched organic amendments and avoid overhead wetting late in the evening.",
                    CHEMICAL_CAUTION_GENERAL,
                    "Use certified disease-free seed tubers, maintain ridge-and-furrow drainage, and follow crop rotation.",
                    null,
                    analysis.getSummary()
            );
        }

        // 7. Grapes Diseases
        if (cropLower.contains("grape") || fileHint.contains("grape")) {
            return buildDemoResult(
                    "Grape Downy Mildew — Sample Advisory",
                    "Plasmopara viticola (Oomycete)",
                    "HIGH",
                    "Translucent yellowish oily spots on upper leaf surface with white downy fungal growth on the underside.",
                    "Prune dense canopy shoots to improve sunlight penetration and ventilation; remove infected leaves early.",
                    CHEMICAL_CAUTION_GENERAL,
                    "Avoid water stagnation in vineyard rows and closely monitor leaf wetness after unseasonal rain or morning dew.",
                    null,
                    analysis.getSummary()
            );
        }

        // 8. Onion Diseases
        if (cropLower.contains("onion") || fileHint.contains("onion")) {
            return buildDemoResult(
                    "Onion Purple Blotch (Karpa) — Sample Advisory",
                    "Alternaria porri (Fungal)",
                    "MEDIUM",
                    "Small sunken whitish flecks enlarging into purplish-brown elliptical lesions with yellow margins on tubular leaves.",
                    "Remove severely dried tips, use sticky traps for thrips (which create entry wounds for Karpa), and apply neem-based preventive sprays.",
                    CHEMICAL_CAUTION_GENERAL,
                    "Ensure raised-bed drainage, avoid over-irrigation, and rotate onion with non-allium crops.",
                    "onion-purple-blotch",
                    analysis.getSummary()
            );
        }

        // 9. Pomegranate Diseases
        if (cropLower.contains("pomegranate") || fileHint.contains("pomegranate")) {
            return buildDemoResult(
                    "Pomegranate Bacterial Blight (Telya) — Sample Advisory",
                    "Xanthomonas axonopodis pv. punicae (Bacterial)",
                    "HIGH",
                    "Oily dark brown to black water-soaked spots with yellow halos on leaves and L/Y-shaped cracking on fruits.",
                    "Prune and burn infected twigs immediately, disinfect pruning tools, and maintain strict orchard sanitation.",
                    CHEMICAL_CAUTION_GENERAL,
                    "Select Mrig/Hasta bahar strategically to avoid peak monsoon rains on young fruits and avoid excessive nitrogen.",
                    "pomegranate-bacterial-blight-telya",
                    analysis.getSummary()
            );
        }

        // 10. Sugarcane Diseases
        if (cropLower.contains("sugarcane") || fileHint.contains("sugarcane")) {
            return buildDemoResult(
                    "Sugarcane Red Rot — Sample Advisory",
                    "Colletotrichum falcatum (Fungal)",
                    "HIGH",
                    "Yellowing and drying of upper leaves and internal reddening of split cane stalks with white cross-bands.",
                    "Rogue out and burn affected clumps immediately and enrich soil with Trichoderma-inoculated organic compost.",
                    CHEMICAL_CAUTION_GENERAL,
                    "Plant certified disease-free setts, avoid ratoon cropping in affected fields, and prevent waterlogging.",
                    "sugarcane-red-rot",
                    analysis.getSummary()
            );
        }

        // 11. General / Default Fallback
        return buildDemoResult(
                "Cercospora Leaf Spot / Foliar Blight — Sample Advisory",
                "Cercospora spp. (Fungal)",
                "MEDIUM",
                "Small circular to irregular spots with greyish-white centers and reddish-brown margins across foliage.",
                "Apply neem-based botanical sprays preventively and remove heavily infected lower leaves.",
                CHEMICAL_CAUTION_GENERAL,
                "Ensure proper plant spacing, avoid overhead sprinkler wetting in humid periods, and maintain balanced soil fertility.",
                "soybean-cercospora-leaf-spot",
                analysis.getSummary()
        );
    }

    private boolean containsDiseaseHint(String fileHint) {
        return fileHint.contains("blight") || fileHint.contains("rust") || fileHint.contains("curl")
                || fileHint.contains("spot") || fileHint.contains("mildew") || fileHint.contains("rot")
                || fileHint.contains("telya") || fileHint.contains("karpa");
    }

    private String defaultAdvisoryIdForCrop(String cropLower) {
        if (cropLower.contains("cotton")) return "cotton-bacterial-blight";
        if (cropLower.contains("soybean")) return "soybean-rust";
        if (cropLower.contains("tomato")) return "tomato-early-blight";
        if (cropLower.contains("wheat")) return "wheat-stripe-rust";
        if (cropLower.contains("onion")) return "onion-purple-blotch";
        if (cropLower.contains("pomegranate")) return "pomegranate-bacterial-blight-telya";
        if (cropLower.contains("sugarcane")) return "sugarcane-red-rot";
        return null;
    }

    private DiseasePredictionResult buildDemoResult(
            String diseaseName,
            String pathogen,
            String severity,
            String symptoms,
            String organicRemedies,
            String chemicalRemedies,
            String preventiveMeasures,
            String advisoryEntryId,
            String imageAnalysisSummary) {

        DiseasePredictionResult result = new DiseasePredictionResult(
                diseaseName,
                pathogen,
                null,
                severity,
                symptoms,
                organicRemedies,
                chemicalRemedies,
                preventiveMeasures,
                PROVIDER_NAME
        );
        result.setTrainedModelActive(false);
        result.setDemonstrationMode(true);
        result.setAdvisoryEntryId(advisoryEntryId);
        result.setImageAnalysisSummary(imageAnalysisSummary);
        result.setModelIntegrationNote(MODEL_INTEGRATION_NOTE);
        return result;
    }
}
