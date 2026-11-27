package com.smartkrishisahayak.service;

import java.util.List;
import java.util.Map;

/**
 * Centralized structured agronomic rule repository for the Rule-Based Crop Recommendation Engine.
 * Keeping regional suitability parameters in one place allows easy maintenance and future replacement.
 */
public final class CropAgronomyRegistry {

    public record AgronomyRule(
            String key,
            double minTempC,
            double maxTempC,
            int minHumidity,
            int maxHumidity,
            double minRainfallMm,
            double maxRainfallMm,
            double minPh,
            double maxPh,
            double idealNitrogenKgHa,
            double idealPhosphorusKgHa,
            double idealPotassiumKgHa,
            List<String> suitableDistrictKeywords,
            Map<String, String> plantingWindow,
            Map<String, String> cultivationConsiderations,
            Map<String, String> cropCareGuidance
    ) {}

    private static final Map<String, AgronomyRule> RULES = Map.ofEntries(
            Map.entry("cotton", new AgronomyRule(
                    "cotton", 21, 35, 45, 80, 500, 900, 6.0, 8.0, 100, 50, 50,
                    List.of("buldhana", "buldana", "shegaon", "khamgaon", "akola", "amravati", "yavatmal", "wardha", "nagpur", "jalgaon", "dhule", "jalna", "parbhani", "nanded", "aurangabad", "sambhajinagar", "beed"),
                    Map.of(
                            "EN", "Kharif: Mid-June to early July after onset of monsoon (75-100 mm cumulative rain).",
                            "MR", "खरीप: जूनचा दुसरा पंधरवडा ते जुलै पहिला आठवडा (७५-१०० मिमी पाऊस झाल्यावर).",
                            "HI", "खरीफ: मानसून आगमन के बाद जून मध्य से जुलाई प्रथम सप्ताह।"
                    ),
                    Map.of(
                            "EN", "Requires deep, well-drained black cotton soil (Vertisols). Avoid waterlogging; maintain 90x60 cm (rainfed) or 120x45 cm (irrigated) spacing and non-Bt refuge border rows.",
                            "MR", "पाण्याचा उत्तम निचरा होणारी खोल काळी जमीन आवश्यक. जिरायत ९०x६० सेंमी व बागायत १२०x४५ सेंमी अंतर ठेवा आणि रिफ्युज बियाणे लावा.",
                            "HI", "अच्छे जल निकास वाली गहरी काली मिट्टी आवश्यक। जलभराव से बचें और अनुशंसित दूरी बनाए रखें।"
                    ),
                    Map.of(
                            "EN", "Apply split nitrogen at sowing, squaring, and flowering; monitor Whitefly & Pink Bollworm with pheromone/sticky traps; irrigate critically at flowering and boll development.",
                            "MR", "नत्र खते विभागून द्या; पात्या व बोंडे अवस्थांमध्ये पाण्याचा ताण पडू देऊ नका; गुलाबी बोंडअळीसाठी कामगंध सापळे लावा.",
                            "HI", "नाइट्रोजन विभाजित मात्रा में दें; फूल और टिंडे बनते समय सिंचाई सुनिश्चित करें; फेरोमोन ट्रैप लगाएं।"
                    )
            )),
            Map.entry("soybean", new AgronomyRule(
                    "soybean", 20, 32, 55, 85, 450, 850, 6.2, 7.5, 30, 60, 30,
                    List.of("buldhana", "buldana", "shegaon", "washim", "akola", "amravati", "yavatmal", "latur", "osmanabad", "dharashiv", "parbhani", "hingoli", "nanded", "beed", "jalna", "sangli", "satara", "kolhapur", "indore", "bhopal"),
                    Map.of(
                            "EN", "Kharif: Mid-June to first week of July (sow within 15 days of monsoon onset at 3-4 cm depth).",
                            "MR", "खरीप: १५ जून ते जुलै पहिला आठवडा (योग्य ओलावा असताना ३-४ सेंमी खोलीवर पेरणी).",
                            "HI", "खरीफ: १५ जून से जुलाई के पहले सप्ताह तक (३-४ सेमी गहराई पर बुवाई)।"
                    ),
                    Map.of(
                            "EN", "Treat seeds with Trichoderma and Rhizobium + PSB culture before sowing. Use Broad Bed Furrow (BBF) or ridge-furrow to protect against both dry spells and excess rain.",
                            "MR", "पेरणीपूर्वी ट्रायकोडर्मा व रायझोबियम बीजप्रक्रिया करा. बीबीएफ (BBF) गादीवाफा किंवा सरी पद्धतीमुळे अतिवृष्टी व ताण दोन्हीपासून संरक्षण मिळते.",
                            "HI", "बुवाई से पूर्व ट्राइकोडर्मा व राइजोबियम बीजोपचार करें। बीबीएफ (BBF) मेड़-नाली पद्धति से जल निकासी बेहतर रहती है।"
                    ),
                    Map.of(
                            "EN", "Keep field weed-free for first 45 days; irrigate if dry spell occurs during flowering or pod-filling; watch lower leaves for Soybean Rust pustules and Girdle Beetle.",
                            "MR", "पहिले ४५ दिवस शेत तणमुक्त ठेवा; फुलोरा व शेंगा भरताना पाण्याचा ताण पडल्यास तुषार सिंचन द्या; तांबेरा व चक्रीभुंग्याची पाहणी करा.",
                            "HI", "प्रथम ४५ दिन खेत खरपतवार मुक्त रखें; फूल व फली भरने पर नमी बनाए रखें; गेरुआ व गर्डल बीटल पर नजर रखें।"
                    )
            )),
            Map.entry("sugarcane", new AgronomyRule(
                    "sugarcane", 22, 36, 50, 85, 1200, 2500, 6.5, 8.2, 250, 115, 115,
                    List.of("kolhapur", "sangli", "satara", "pune", "solapur", "ahmednagar", "ahilyanagar", "nashik", "latur", "osmanabad", "dharashiv"),
                    Map.of(
                            "EN", "Adsali: July-August | Pre-seasonal: Oct-Nov | Suru: Dec-Feb.",
                            "MR", "आडसाली: जुलै-ऑगस्ट | पूर्वहंगामी: ऑक्टोबर-नोव्हेंबर | सुरू: डिसेंबर-फेब्रुवारी.",
                            "HI", "अडसाली: जुलाई-अगस्त | पूर्व-मौसमी: अक्तूबर-नवंबर | सुरू: दिसंबर-फरवरी।"
                    ),
                    Map.of(
                            "EN", "High water and nutrient demand. Prefer wide-row planting (4-5 ft) with subsurface/inline drip irrigation and trash mulching to save 40-50% water.",
                            "MR", "जास्त पाणी व खत गरज. पट्टा पद्धत (४-५ फूट) आणि ठिबक सिंचन + पाचट आच्छादन वापरल्यास ४०-५०% पाणी बचत होते.",
                            "HI", "अधिक जल और पोषण की आवश्यकता। चौड़ी कतार (४-५ फीट) और ड्रिप सिंचाई से ४०-५०% पानी बचता है।"
                    ),
                    Map.of(
                            "EN", "Use certified disease-free setts; carry out earthing-up at 4-4.5 months; apply balanced NPK via split doses or drip fertigation and monitor Early Shoot Borer.",
                            "MR", "निरोगी बेणे वापरा; ४-४.५ महिन्यांनी बांधणी करा; खते विभागून किंवा ठिबकद्वारे द्या आणि खोडाळीवर लक्ष ठेवा.",
                            "HI", "रोगमुक्त गन्ने के टुकड़े लगाएं; ४-४.५ माह पर मिट्टी चढ़ाएं; संतुलित फर्टिगेशन करें।"
                    )
            )),
            Map.entry("onion", new AgronomyRule(
                    "onion", 13, 30, 45, 75, 350, 750, 6.0, 7.5, 100, 50, 50,
                    List.of("nashik", "pune", "ahmednagar", "ahilyanagar", "solapur", "satara", "dhule", "jalgaon", "beed"),
                    Map.of(
                            "EN", "Kharif: June-July | Late Kharif (Rangda): Aug-Sept | Rabi: Nov-Dec (best for storage).",
                            "MR", "खरीप: जून-जुलै | रांगडा: ऑगस्ट-सप्टेंबर | रब्बी: नोव्हेंबर-डिसेंबर (साठवणुकीसाठी उत्तम).",
                            "HI", "खरीफ: जून-जुलाई | पछेती खरीफ: अगस्त-सितंबर | रबी: नवंबर-दिसंबर (भंडारण हेतु सर्वोत्तम)।"
                    ),
                    Map.of(
                            "EN", "Requires friable, well-drained loam rich in organic matter; raised beds prevent bulb rot. Sulphur nutrition is vital for bulb quality and pungency.",
                            "MR", "भुसभुशीत, निचऱ्याची गाळाची जमीन व गादीवाफे आवश्यक. गंधक (सल्फर) वापरल्याने कांद्याचा दर्जा व साठवण क्षमता सुधारते.",
                            "HI", "भुरभुरी दोमट मिट्टी और उठी हुई क्यारियां आवश्यक। कंद की गुणवत्ता के लिए सल्फर का उपयोग करें।"
                    ),
                    Map.of(
                            "EN", "Use light frequent drip/micro-sprinkler irrigation; stop watering 12-15 days before harvest (neck-fall stage); monitor Thrips and Purple Blotch (Karpa).",
                            "MR", "ठिबक किंवा मायक्रो-स्प्रिंकलरने हलके पाणी द्या; काढणीपूर्वी १२-१५ दिवस पाणी बंद करा; थ्रिप्स व करपा रोगावर लक्ष ठेवा.",
                            "HI", "ड्रिप/माइक्रो-स्प्रिंकलर से हल्की सिंचाई करें; कटाई से १२-१५ दिन पहले पानी बंद करें; थ्रिप्स व झुलसा से बचाएं।"
                    )
            )),
            Map.entry("wheat", new AgronomyRule(
                    "wheat", 12, 26, 40, 70, 300, 600, 6.5, 7.8, 120, 60, 40,
                    List.of("nagpur", "amravati", "akola", "buldhana", "buldana", "nashik", "pune", "ahmednagar", "ahilyanagar", "jalgaon", "ludhiana", "karnal", "indore", "bhopal", "varanasi"),
                    Map.of(
                            "EN", "Rabi: First fortnight of November (ideal cool window before Nov 25).",
                            "MR", "रब्बी: नोव्हेंबरचा पहिला पंधरवडा (वेळेवर पेरणी २५ नोव्हेंबरपूर्वी).",
                            "HI", "रबी: नवंबर का प्रथम पखवाड़ा (२५ नवंबर से पहले समय पर बुवाई)।"
                    ),
                    Map.of(
                            "EN", "Needs cool winter temperatures during tillering and dry sunny weather at grain filling. Sow at 20-22.5 cm row spacing.",
                            "MR", "फुटवे फुटताना थंडी आणि दाणे भरताना कोरडे हवामान आवश्यक. ओळीत २०-२२.५ सेंमी अंतर ठेवा.",
                            "HI", "कल्ले निकलते समय ठंडा मौसम और दाने भरते समय साफ धूप आवश्यक। २०-२२.५ सेमी कतार दूरी रखें।"
                    ),
                    Map.of(
                            "EN", "Irrigate at critical stages: CRI (21 days), tillering (40-45d), jointing (60-65d), flowering (80-85d), and grain filling (100-105d); watch for Rust and Aphids.",
                            "MR", "मुकुट मुळे (२१ दिवस), फुटवे, कांडी, फुलोरा व दाणे भरताना पाणी द्या; तांबेरा व माव्याची पाहणी करा.",
                            "HI", "CRI अवस्था (२१ दिन), कल्ले, गांठ, फूल और दूधिया अवस्था पर सिंचाई करें; रतुआ व माहू से बचाएं।"
                    )
            )),
            Map.entry("turmeric", new AgronomyRule(
                    "turmeric", 20, 35, 60, 88, 1000, 1800, 5.5, 7.5, 200, 100, 100,
                    List.of("sangli", "satara", "hingoli", "nanded", "parbhani", "kolhapur", "buldhana", "washim"),
                    Map.of(
                            "EN", "Kharif: Mid-May to June on raised beds (90-120 cm wide).",
                            "MR", "खरीप: मेचा दुसरा पंधरवडा ते जून (गादीवाफ्यावर लागवड).",
                            "HI", "खरीफ: मध्य मई से जून तक उठी हुई क्यारियों पर बुवाई।"
                    ),
                    Map.of(
                            "EN", "Strict drainage is mandatory to avoid Rhizome Rot. Incorporate abundant well-decomposed FYM/compost and plant on raised beds with drip.",
                            "MR", "कंदकुज टाळण्यासाठी उत्तम निचरा व गादीवाफे अनिवार्य. भरपूर कुजलेले शेणखत आणि ठिबक सिंचन वापरा.",
                            "HI", "प्रकंद सड़न रोकने के लिए उचित जल निकास और उठी हुई क्यारियां अनिवार्य हैं। गोबर की खाद व ड्रिप का उपयोग करें।"
                    ),
                    Map.of(
                            "EN", "Use healthy treated mother/finger rhizomes; apply mulch after planting; maintain uniform moisture without stagnation and inspect foliage for leaf spot.",
                            "MR", "निरोगी बेणे व बीजप्रक्रिया करा; लागवडीनंतर आच्छादन (मल्चिंग) करा; शेतात पाणी साचू देऊ नका.",
                            "HI", "रोगमुक्त प्रकंद का बीजोपचार करें; रोपाई के बाद पलवार (मल्चिंग) लगाएं; जलभराव न होने दें।"
                    )
            )),
            Map.entry("pomegranate", new AgronomyRule(
                    "pomegranate", 22, 38, 35, 70, 350, 750, 6.5, 8.0, 120, 50, 50,
                    List.of("solapur", "nashik", "sangli", "ahmednagar", "ahilyanagar", "pune", "satara", "buldhana", "jalna", "osmanabad", "dharashiv"),
                    Map.of(
                            "EN", "Perennial Orchard: Establish pits in June-July; regulate Mrig (June) or Hasta (Sept-Oct) bahar based on rainfall & blight history.",
                            "MR", "बारमाही फळबाग: जून-जुलैमध्ये लागवड; पावसाचा अंदाज पाहून मृग (जून) किंवा हस्त (सप्टेंबर-ऑक्टोबर) बहार धरावा.",
                            "HI", "बहुवर्षीय बागवानी: जून-जुलाई में रोपाई; वर्षा और रोग के जोखिम अनुसार मृग या हस्त बहार लें।"
                    ),
                    Map.of(
                            "EN", "Best suited for semi-arid well-drained light to medium soils with drip irrigation. Avoid heavy clay waterlogging and rainy bahar in Telya-prone areas.",
                            "MR", "कोरड्या हवामानातील निचऱ्याची हलकी ते मध्यम जमीन व ठिबक सिंचन आवश्यक. तैलिया रोगप्रवण भागात पावसाळी बहार टाळा.",
                            "HI", "अर्ध-शुष्क जलवायु और अच्छी जल निकास वाली मिट्टी व ड्रिप सिंचाई के लिए उत्तम।"
                    ),
                    Map.of(
                            "EN", "Maintain strict orchard hygiene, disinfect pruning tools, apply balanced fertigation + micronutrients, and scout closely for Bacterial Blight (Telya) and Wilt.",
                            "MR", "बागेची स्वच्छता राखा, छाटणीची साधने निर्जंतुक करा आणि तेलकट डाग (तैलिया) व मर रोगावर नियमित लक्ष ठेवा.",
                            "HI", "बगीचे की स्वच्छता रखें, कटाई के औजारों को विसंक्रमित करें और तैलिया व उकठा रोग से बचाव करें।"
                    )
            )),
            Map.entry("jowar", new AgronomyRule(
                    "jowar", 24, 36, 35, 75, 350, 700, 6.0, 8.5, 80, 40, 40,
                    List.of("solapur", "ahmednagar", "ahilyanagar", "beed", "osmanabad", "dharashiv", "latur", "pune", "satara", "sangli", "buldhana", "akola", "jalgaon", "parbhani"),
                    Map.of(
                            "EN", "Kharif: June-July | Rabi (Maldandi): Mid-September to mid-October.",
                            "MR", "खरीप: जून-जुलै | रब्बी (मालदांडी): सप्टेंबर मध्य ते ऑक्टोबर मध्य.",
                            "HI", "खरीफ: जून-जुलाई | रबी (मालदंडी): मध्य सितंबर से मध्य अक्तूबर।"
                    ),
                    Map.of(
                            "EN", "Highly drought-hardy and suitable for rainfed/low-water black soils. Conserves soil moisture through compartmental bunding and provides grain plus nutritious fodder.",
                            "MR", "कमी पावसाच्या व कोरडवाहू भागासाठी अत्यंत उपयुक्त. सरी/बांधबंदिस्तीने ओलावा टिकतो आणि धान्यासोबत उत्तम चारा मिळतो.",
                            "HI", "कम पानी व वर्षा आधारित क्षेत्रों के लिए अत्यंत उपयुक्त सूखा-रोधी फसल; दाने और पौष्टिक चारा दोनों मिलते हैं।"
                    ),
                    Map.of(
                            "EN", "Sow early to avoid Shoot Fly infestation; apply protective irrigation at flowering and grain filling if available; keep watch for fall armyworm and grain mold.",
                            "MR", "खोडमाशी टाळण्यासाठी वेळेवर पेरणी करा; फुलोरा व दाणे भरताना शक्य असल्यास संरक्षित पाणी द्या.",
                            "HI", "तना मक्खी से बचाव के लिए समय पर बुवाई करें; फूल व दाना भरते समय संभव हो तो हल्की सिंचाई दें।"
                    )
            )),
            Map.entry("gram", new AgronomyRule(
                    "gram", 15, 28, 35, 65, 250, 500, 6.2, 7.8, 25, 50, 0,
                    List.of("latur", "beed", "osmanabad", "dharashiv", "parbhani", "hingoli", "nanded", "buldhana", "buldana", "shegaon", "akola", "amravati", "ahmednagar", "nashik", "pune"),
                    Map.of(
                            "EN", "Rabi: Mid-October to mid-November utilizing residual monsoon moisture.",
                            "MR", "रब्बी: ऑक्टोबर मध्य ते नोव्हेंबर मध्य (मागील ओलाव्यावर पेरणी).",
                            "HI", "रबी: मध्य अक्तूबर से मध्य नवंबर तक।"
                    ),
                    Map.of(
                            "EN", "Fixes atmospheric nitrogen via Rhizobium, improving soil health for the next crop. Sensitive to standing water; avoid heavy irrigation.",
                            "MR", "हवेतील नत्र स्थिर करून जमिनीचा कस वाढवते. शेतात पाणी साचणे हानिकारक असते.",
                            "HI", "वायुमंडलीय नाइट्रोजन स्थिर कर मिट्टी को उपजाऊ बनाती है। खेत में पानी रुकना हानिकारक है।"
                    ),
                    Map.of(
                            "EN", "Treat seeds with Trichoderma + Rhizobium; give 1-2 light sprinkler irrigations at branching and pod formation if needed; install pheromone traps for Gram Pod Borer.",
                            "MR", "ट्रायकोडर्मा व रायझोबियम बीजप्रक्रिया करा; गरजेनुसार फांद्या व घाटे भरताना तुषार सिंचनाने हलके पाणी द्या; घाटे अळीसाठी कामगंध सापळे लावा.",
                            "HI", "बीजोपचार अवश्य करें; शाखा व फली बनने पर हल्की स्प्रिंकलर सिंचाई दें; फली छेदक के लिए फेरोमोन ट्रैप लगाएं।"
                    )
            )),
            Map.entry("tomato", new AgronomyRule(
                    "tomato", 18, 29, 45, 75, 450, 850, 6.0, 7.5, 150, 100, 100,
                    List.of("nashik", "pune", "satara", "sangli", "ahmednagar", "ahilyanagar", "kolhapur", "nagpur"),
                    Map.of(
                            "EN", "Kharif: June-July | Rabi: Oct-Nov | Summer: Jan-Feb (nursery 25-28 days prior).",
                            "MR", "खरीप: जून-जुलै | रब्बी: ऑक्टोबर-नोव्हेंबर | उन्हाळी: जानेवारी-फेब्रुवारी.",
                            "HI", "खरीफ: जून-जुलाई | रबी: अक्तूबर-नवंबर | गर्मी: जनवरी-फरवरी।"
                    ),
                    Map.of(
                            "EN", "High-value vegetable suited to drip irrigation, plastic mulching, and bamboo/wire staking. Extreme heat (>35°C) reduces fruit set.",
                            "MR", "ठिबक सिंचन, मल्चिंग पेपर आणि तार-बांबूच्या आधारासह उत्तम उत्पादन मिळते. अतिउष्णतेत फलधारणा कमी होते.",
                            "HI", "ड्रिप सिंचाई, मल्चिंग और सहारे (स्टेकिंग) के साथ उच्च उपज। अत्यधिक गर्मी में फल कम बनते हैं।"
                    ),
                    Map.of(
                            "EN", "Use insect-proof nursery nets to prevent Leaf Curl Virus (whitefly vector); maintain uniform soil moisture to avoid Blossom End Rot; scout for Early/Late Blight.",
                            "MR", "पर्णगुच्छ रोग टाळण्यासाठी रोपवाटिका मच्छरदाणीत करा; फळ सड टाळण्यासाठी नियमित ओलावा व कॅल्शियम व्यवस्थापन ठेवा.",
                            "HI", "लीफ कर्ल वायरस से बचाव के लिए नर्सरी को जाली से ढकें; नियमित नमी बनाए रखें और झुलसा की निगरानी करें।"
                    )
            ))
    );

    private CropAgronomyRegistry() {
    }

    public static AgronomyRule findForCropName(String cropNameEn) {
        if (cropNameEn == null) return null;
        String lower = cropNameEn.toLowerCase();
        for (Map.Entry<String, AgronomyRule> entry : RULES.entrySet()) {
            if (lower.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }
}
