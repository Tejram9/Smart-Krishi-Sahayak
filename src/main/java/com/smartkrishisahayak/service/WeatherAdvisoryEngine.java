package com.smartkrishisahayak.service;

import com.smartkrishisahayak.dto.response.WeatherAdvisoryResponse;
import com.smartkrishisahayak.dto.response.WeatherAdvisoryResponse.OperationGuidance;
import com.smartkrishisahayak.dto.weather.WeatherData;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Intelligent Agricultural Advisory Engine converting meteorological parameters
 * into localized multilingual farming advisories and operation-specific warnings.
 */
@Component
public class WeatherAdvisoryEngine {

    public WeatherAdvisoryResponse generateAdvisory(WeatherData weather, String language) {
        String lang = (language != null && !language.trim().isEmpty()) ? language.trim().toUpperCase() : "EN";

        Month currentMonth = LocalDate.now().getMonth();
        String seasonEn = getSeasonEn(currentMonth);
        String seasonLocalized = getSeasonLocalized(seasonEn, lang);

        if (weather == null || !weather.isAvailable()) {
            return buildUnavailableResponse(weather, seasonLocalized, lang);
        }

        String location = weather.getLocation();
        String state = weather.getState();
        double temp = weather.getTemperature() != null ? weather.getTemperature() : 28.0;
        int humidity = weather.getHumidity() != null ? weather.getHumidity() : 65;
        double rain = weather.getPrecipitation() != null ? weather.getPrecipitation() : 0.0;
        double wind = weather.getWindSpeed() != null ? weather.getWindSpeed() : 10.0;

        double upcomingMaxRain = rain;
        if (weather.getDailyForecast() != null) {
            for (WeatherData.DailyForecast day : weather.getDailyForecast()) {
                if (day.getPrecipitationSum() != null && day.getPrecipitationSum() > upcomingMaxRain) {
                    upcomingMaxRain = day.getPrecipitationSum();
                }
            }
        }

        String tempStr = String.format(Locale.US, "%.1f°C", temp);
        String humidityStr = humidity + "%";
        String windStr = String.format(Locale.US, "%.1f km/h", wind);
        String rainfallStr = rain > 0 ? String.format(Locale.US, "%.1f mm (Rain)", rain) : "Dry / Nil (0.0 mm)";

        String localizedCondition = translateCondition(weather.getConditionText(), lang);

        String generalAdvisory = buildGeneralAdvisory(temp, humidity, rain, wind, upcomingMaxRain, lang);
        List<String> pestAlerts = buildPestAlerts(temp, humidity, rain, lang);
        List<String> fieldWork = buildFieldWork(temp, humidity, rain, wind, lang);
        List<OperationGuidance> operationAdvisories = buildOperationGuidance(temp, humidity, rain, wind, upcomingMaxRain, lang);

        WeatherAdvisoryResponse response = new WeatherAdvisoryResponse(
                location,
                state,
                seasonLocalized,
                tempStr,
                humidityStr,
                rainfallStr,
                localizedCondition,
                generalAdvisory,
                pestAlerts,
                fieldWork
        );

        response.setTempCelsius(temp);
        response.setFeelsLikeCelsius(weather.getFeelsLike());
        response.setMinTempCelsius(weather.getMinTemp());
        response.setMaxTempCelsius(weather.getMaxTemp());
        response.setHumidityPercent(humidity);
        response.setPrecipitationMm(rain);
        response.setWindSpeed(windStr);
        response.setWindSpeedKmh(wind);
        response.setWindDirection(formatWindDirection(weather.getWindDirection()));
        response.setPressureHpa(weather.getPressure());
        response.setCloudCoverPercent(weather.getCloudCover());
        response.setWeatherIcon(weather.getWeatherIcon() != null ? weather.getWeatherIcon() : "bi-cloud-sun");
        response.setProvider(weather.getProvider() != null ? weather.getProvider() : "Open-Meteo Live API");
        response.setLiveData(weather.isLive());
        response.setWeatherAvailable(true);
        response.setDailyForecast(weather.getDailyForecast() != null ? weather.getDailyForecast() : Collections.emptyList());
        response.setOperationAdvisories(operationAdvisories);
        response.setLastUpdated(weather.getTimestamp() != null ? weather.getTimestamp().toString() : "");

        return response;
    }

    private WeatherAdvisoryResponse buildUnavailableResponse(WeatherData weather, String seasonLocalized, String lang) {
        String loc = (weather != null && weather.getLocation() != null) ? weather.getLocation() : "Selected Location";
        String st = (weather != null && weather.getState() != null) ? weather.getState() : "Maharashtra";
        String reason = (weather != null && weather.getUnavailableReason() != null)
                ? weather.getUnavailableReason()
                : "Live weather data is currently unavailable.";

        String generalMsg;
        List<String> alerts = new ArrayList<>();
        List<String> fieldWork = new ArrayList<>();
        if ("MR".equals(lang)) {
            generalMsg = "सध्या थेट हवामान माहिती उपलब्ध होऊ शकली नाही (" + reason + "). कोणतीही अंदाजे किंवा चुकीची हवामान आकडेवारी दाखवली जात नाही. कृपया स्थानिक IMD अंदाज तपासूनच फवारणी किंवा सिंचनाचा निर्णय घ्या.";
            alerts.add("थेट हवामान सेवेअभावी कीड-रोगांचा अंदाज मर्यादित आहे; शेतात प्रत्यक्ष पाहणी करा.");
            fieldWork.add("वाऱ्याचा वेग व पावसाची स्थिती प्रत्यक्ष तपासूनच फवारणी आणि खते द्या.");
        } else if ("HI".equals(lang)) {
            generalMsg = "इस समय लाइव मौसम डेटा उपलब्ध नहीं हो सका (" + reason + ")। कोई भी अनुमानित या नकली मौसम संख्या नहीं दिखाई जा रही है। कृपया छिड़काव या सिंचाई से पहले स्थानीय IMD मौसम की जांच करें।";
            alerts.add("लाइव मौसम डेटा अनुपलब्ध होने के कारण खेत की प्रत्यक्ष निगरानी रखें।");
            fieldWork.add("हवा की गति और बारिश की स्थिति देखकर ही उर्वरक व छिड़काव करें।");
        } else {
            generalMsg = "Live meteorological data could not be retrieved right now (" + reason + "). No fabricated weather readings are shown. Please verify local sky/wind conditions or IMD forecasts before irrigation, spraying, or harvesting.";
            alerts.add("Scout crops manually for moisture stress or foliar lesions while live weather feed is offline.");
            fieldWork.add("Avoid spraying pesticides during gusty winds or approaching rain clouds.");
        }

        WeatherAdvisoryResponse response = new WeatherAdvisoryResponse(
                loc, st, seasonLocalized,
                "Unavailable", "Unavailable", "Unavailable",
                "Weather Data Unavailable",
                generalMsg,
                alerts,
                fieldWork
        );
        response.setWeatherAvailable(false);
        response.setLiveData(false);
        response.setUnavailableReason(reason);
        response.setWeatherIcon("bi-cloud-slash");
        response.setProvider("External Weather Service Unavailable");
        response.setDailyForecast(Collections.emptyList());
        response.setOperationAdvisories(Collections.emptyList());
        response.setLastUpdated(weather != null && weather.getTimestamp() != null ? weather.getTimestamp().toString() : "");
        return response;
    }

    private List<OperationGuidance> buildOperationGuidance(double temp, int humidity, double rain,
                                                           double wind, double upcomingRain, String lang) {
        List<OperationGuidance> list = new ArrayList<>();

        // 1. Irrigation
        String irrStatus = (rain > 2.0 || upcomingRain >= 10.0) ? "AVOID" : (temp > 34.0 ? "CAUTION" : "FAVORABLE");
        String irrSummary;
        if ("MR".equals(lang)) {
            irrSummary = switch (irrStatus) {
                case "AVOID" -> "पाऊस किंवा जोरदार पावसाची शक्यता आहे. सध्या सिंचन बंद ठेवा आणि शेतातील निचरा करा.";
                case "CAUTION" -> "उष्ण तापमान असल्याने पहाटे किंवा संध्याकाळी हलके ठिबक/तुषार सिंचन करा; दुपारी पाणी देऊ नका.";
                default -> "मातीचा ओलावा तपासून गरजेनुसार संवेदनशील वाढीच्या अवस्थेत सिंचन द्या.";
            };
            list.add(new OperationGuidance("IRRIGATION", "सिंचन (Irrigation)", irrStatus, irrSummary));
        } else if ("HI".equals(lang)) {
            irrSummary = switch (irrStatus) {
                case "AVOID" -> "बारिश या भारी वर्षा की संभावना के कारण अभी सिंचाई रोक दें और जल निकासी साफ रखें।";
                case "CAUTION" -> "अधिक तापमान में सुबह या शाम को हल्की ड्रिप/स्प्रिंकलर सिंचाई करें, दोपहर से बचें।";
                default -> "मिट्टी की नमी जांचकर फसल की महत्वपूर्ण अवस्था पर संतुलित सिंचाई करें।";
            };
            list.add(new OperationGuidance("IRRIGATION", "सिंचाई (Irrigation)", irrStatus, irrSummary));
        } else {
            irrSummary = switch (irrStatus) {
                case "AVOID" -> "Active rain or significant rainfall forecast ahead. Pause irrigation and keep field drainage channels clear.";
                case "CAUTION" -> "High temperatures accelerate evaporation. Irrigate only during early morning or evening hours using drip/sprinkler where available.";
                default -> "Conditions are suitable for scheduled irrigation based on root-zone soil moisture.";
            };
            list.add(new OperationGuidance("IRRIGATION", "Irrigation", irrStatus, irrSummary));
        }

        // 2. Sowing
        String sowStatus = (rain > 10.0 || temp > 40.0) ? "AVOID" : (rain > 2.0 ? "CAUTION" : "FAVORABLE");
        String sowSummary;
        if ("MR".equals(lang)) {
            sowSummary = switch (sowStatus) {
                case "AVOID" -> "अतिवृष्टी किंवा कडक उष्णतेमुळे पेरणी पुढे ढकला; बियाणे कुजणे किंवा उगवण कमी होण्याचा धोका आहे.";
                case "CAUTION" -> "हलका ओलावा असल्यास वाफसा येईपर्यंत थांबा, नंतरच पेरणी व बीजप्रक्रिया करा.";
                default -> "मातीचा वाफसा तपासून शिफारस केलेल्या खोलीवर आणि अंतरावर पेरणीसाठी पोषक हवामान आहे.";
            };
            list.add(new OperationGuidance("SOWING", "पेरणी (Sowing)", sowStatus, sowSummary));
        } else if ("HI".equals(lang)) {
            sowSummary = switch (sowStatus) {
                case "AVOID" -> "अत्यधिक वर्षा या तेज गर्मी के कारण बुवाई टालें; अंकुरण प्रभावित हो सकता है।";
                case "CAUTION" -> "खेत में उचित ओलाव (वाफसा) आने तक प्रतीक्षा करें और फिर बीजोपचार कर बुवाई करें।";
                default -> "मिट्टी की नमी जांचकर उचित गहराई व दूरी पर बुवाई के लिए मौसम अनुकूल है।";
            };
            list.add(new OperationGuidance("SOWING", "बुवाई (Sowing)", sowStatus, sowSummary));
        } else {
            sowSummary = switch (sowStatus) {
                case "AVOID" -> "Heavy rain or extreme heat risks poor germination and seed rot. Postpone sowing until conditions stabilize.";
                case "CAUTION" -> "Wait for workable field moisture (waaphsa) before operating seed drills to avoid soil compaction.";
                default -> "Weather is favorable for sowing once topsoil moisture is adequate and seeds are treated.";
            };
            list.add(new OperationGuidance("SOWING", "Sowing", sowStatus, sowSummary));
        }

        // 3. Fertilizer Application
        String fertStatus = (rain > 5.0 || upcomingRain >= 12.0) ? "AVOID" : (temp > 36.0 ? "CAUTION" : "FAVORABLE");
        String fertSummary;
        if ("MR".equals(lang)) {
            fertSummary = switch (fertStatus) {
                case "AVOID" -> "पावसामुळे खते वाहून जाण्याचा धोका आहे. पाऊस थांबेपर्यंत नत्र/खतांचा पहिला किंवा वरखताचा हप्ता टाळा.";
                case "CAUTION" -> "खत दिल्यानंतर हलके पाणी किंवा मातीत मिसळणे आवश्यक आहे; कडक उन्हात युरिया उडून जाऊ शकतो.";
                default -> "संतुलित खत विभागून देण्यासाठी व मातीत मिसळण्यासाठी योग्य हवामान आहे.";
            };
            list.add(new OperationGuidance("FERTILIZER", "खत व्यवस्थापन (Fertilizer)", fertStatus, fertSummary));
        } else if ("HI".equals(lang)) {
            fertSummary = switch (fertStatus) {
                case "AVOID" -> "तेज बारिश में उर्वरक बहने का खतरा है। मौसम साफ होने तक टॉप ड्रेसिंग टालें।";
                case "CAUTION" -> "तेज धूप में यूरिया न डालें; शाम को उर्वरक देकर हल्की मिट्टी या नमी में मिलाएं।";
                default -> "संतुलित उर्वरक की विभाजित मात्रा देने के लिए मौसम अनुकूल है।";
            };
            list.add(new OperationGuidance("FERTILIZER", "उर्वरक (Fertilizer)", fertStatus, fertSummary));
        } else {
            fertSummary = switch (fertStatus) {
                case "AVOID" -> "Heavy rain risk can leach nitrogen and wash away nutrients. Postpone top-dressing until rain subsides.";
                case "CAUTION" -> "Avoid surface urea broadcasting in hot dry afternoons; incorporate into moist soil or apply via fertigation.";
                default -> "Good window for split fertilizer application matched to crop growth stage.";
            };
            list.add(new OperationGuidance("FERTILIZER", "Fertilizer Application", fertStatus, fertSummary));
        }

        // 4. Pesticide Spraying
        String sprayStatus = (rain > 1.0 || wind > 15.0) ? "AVOID" : (wind > 10.0 || temp > 34.0 || upcomingRain >= 5.0 ? "CAUTION" : "FAVORABLE");
        String spraySummary;
        if ("MR".equals(lang)) {
            spraySummary = switch (sprayStatus) {
                case "AVOID" -> String.format(Locale.US, "पाऊस किंवा जास्त वारा (%.1f km/h) असल्यामुळे फवारणी टाळा; औषध वाया जाईल.", wind);
                case "CAUTION" -> "फवारणी केवळ शांत सकाळी (७ ते १०) किंवा संध्याकाळी करा; पावसाची शक्यता तपासा.";
                default -> "वारा शांत असल्याने आवश्यकतेनुसार (ETL पाहून) सुरक्षित फवारणी करू शकता.";
            };
            list.add(new OperationGuidance("SPRAYING", "फवारणी (Spraying)", sprayStatus, spraySummary));
        } else if ("HI".equals(lang)) {
            spraySummary = switch (sprayStatus) {
                case "AVOID" -> String.format(Locale.US, "बारिश या तेज हवा (%.1f km/h) में छिड़काव न करें; दवा बह जाएगी या उड़ जाएगी।", wind);
                case "CAUTION" -> "केवल शांत सुबह या शाम के समय छिड़काव करें और बारिश का पूर्वानुमान देखें।";
                default -> "शांत हवा के कारण आवश्यकता अनुसार सुरक्षित छिड़काव के लिए उपयुक्त समय है।";
            };
            list.add(new OperationGuidance("SPRAYING", "छिड़काव (Spraying)", sprayStatus, spraySummary));
        } else {
            spraySummary = switch (sprayStatus) {
                case "AVOID" -> String.format(Locale.US, "Avoid spraying due to rain or high wind (%.1f km/h) which causes spray drift and wash-off.", wind);
                case "CAUTION" -> "Spray only during calm morning hours (07:00-10:00 AM) and verify at least 4-6 rain-free hours ahead.";
                default -> "Calm wind and dry foliage provide a safe window for targeted spraying if ETL is reached.";
            };
            list.add(new OperationGuidance("SPRAYING", "Pesticide Spraying", sprayStatus, spraySummary));
        }

        // 5. Harvesting
        String harvStatus = (rain > 1.0 || upcomingRain >= 5.0 || humidity > 85) ? "AVOID" : (humidity > 72 ? "CAUTION" : "FAVORABLE");
        String harvSummary;
        if ("MR".equals(lang)) {
            harvSummary = switch (harvStatus) {
                case "AVOID" -> "पाऊस किंवा अति आर्द्रतेमुळे काढणी व मळणी थांबवा; कापलेला माल सुरक्षित व कोरड्या जागी झाकून ठेवा.";
                case "CAUTION" -> "दव सुकल्यानंतर दुपारी काढणी करा आणि धान्य/कापूस वाळवून साठवा.";
                default -> "कोरड्या व निरभ्र हवामानामुळे काढणी, वेचणी आणि मळणीसाठी उत्तम स्थिती आहे.";
            };
            list.add(new OperationGuidance("HARVESTING", "काढणी व साठवणूक (Harvesting)", harvStatus, harvSummary));
        } else if ("HI".equals(lang)) {
            harvSummary = switch (harvStatus) {
                case "AVOID" -> "बारिश या अधिक नमी में कटाई व मड़ाई रोक दें; कटी हुई उपज को तिरपाल से सुरक्षित ढकें।";
                case "CAUTION" -> "सुबह की ओस सूखने के बाद कटाई करें और दाने अच्छी तरह सुखाकर भंडारण करें।";
                default -> "साफ व शुष्क मौसम कटाई, गहाई और उपज सुखाने के लिए अनुकूल है।";
            };
            list.add(new OperationGuidance("HARVESTING", "कटाई (Harvesting)", harvStatus, harvSummary));
        } else {
            harvSummary = switch (harvStatus) {
                case "AVOID" -> "Rain or very high humidity risks grain spoilage and lint staining. Delay harvesting and cover harvested produce with waterproof tarpaulins.";
                case "CAUTION" -> "Wait for morning dew to evaporate before harvesting, and sun-dry produce thoroughly before storage.";
                default -> "Dry conditions are favorable for clean harvesting, threshing, and safe post-harvest drying.";
            };
            list.add(new OperationGuidance("HARVESTING", "Harvesting", harvStatus, harvSummary));
        }

        return list;
    }

    private String getSeasonEn(Month month) {
        int m = month.getValue();
        if (m >= 6 && m <= 9) return "Kharif (Monsoon)";
        if (m >= 10 || m <= 2) return "Rabi (Winter)";
        return "Zaid (Summer)";
    }

    private String getSeasonLocalized(String seasonEn, String lang) {
        if ("MR".equals(lang)) {
            if (seasonEn.contains("Kharif")) return "खरीप हंगाम (पावसाळा)";
            if (seasonEn.contains("Rabi")) return "रब्बी हंगाम (हिवाळा)";
            return "उन्हाळी हंगाम (झायेद)";
        } else if ("HI".equals(lang)) {
            if (seasonEn.contains("Kharif")) return "खरीफ मौसम (मानसून)";
            if (seasonEn.contains("Rabi")) return "रबी मौसम (सर्दियां)";
            return "जायद मौसम (गर्मी)";
        }
        return seasonEn;
    }

    private String translateCondition(String condition, String lang) {
        if (condition == null) return "Normal";
        String cLower = condition.toLowerCase();

        if ("MR".equals(lang)) {
            if (cLower.contains("clear")) return "निरभ्र आकाश (स्वच्छ हवामान)";
            if (cLower.contains("cloud") || cLower.contains("overcast")) return "ढगाळ वातावरण";
            if (cLower.contains("rain") || cLower.contains("drizzle")) return "पावसाची शक्यता / सरी";
            if (cLower.contains("thunder")) return "वादळी वारा व पाऊस";
            if (cLower.contains("fog")) return "धुके व थंड हवा";
            return "सामान्य हवामान";
        } else if ("HI".equals(lang)) {
            if (cLower.contains("clear")) return "साफ आसमान (खुशनुमा मौसम)";
            if (cLower.contains("cloud") || cLower.contains("overcast")) return "आंशिक बादल छाए रहेंगे";
            if (cLower.contains("rain") || cLower.contains("drizzle")) return "हल्की से मध्यम बारिश की संभावना";
            if (cLower.contains("thunder")) return "आंधी-तूफान और गरज के साथ बारिश";
            if (cLower.contains("fog")) return "कोहरा और ठंडी हवा";
            return "सामान्य मौसम";
        }
        return condition;
    }

    private String buildGeneralAdvisory(double temp, int humidity, double rain, double wind, double upcomingRain, String lang) {
        if ("MR".equals(lang)) {
            if (rain > 2.0 || upcomingRain >= 10.0) {
                return "पाऊस किंवा पावसाची शक्यता असल्याने सिंचन तात्काळ थांबवा. साचलेले पाणी वाहून जाण्यासाठी चर मोकळे करा आणि फवारणी पुढे ढकला.";
            } else if (temp > 35.0) {
                return "उष्ण तापमान आणि तीव्र उन्हामुळे पिकांची पाण्याची गरज वाढली आहे. ओलावा टिकवण्यासाठी संध्याकाळी किंवा पहाटे ठिबक सिंचन द्या.";
            } else if (humidity > 75) {
                return "हवेत दमटपणा जास्त असल्याने बुरशीजन्य रोगांचा धोका संभवतो. पिकांची नियमित पाहणी करा व निचरा उत्तम ठेवा.";
            } else {
                return "सध्याचे हवामान पिकांच्या निरोगी वाढीसाठी पोषक आहे. संतुलित खत व्यवस्थापन आणि वेळेवर पाणी व्यवस्थापन ठेवा.";
            }
        } else if ("HI".equals(lang)) {
            if (rain > 2.0 || upcomingRain >= 10.0) {
                return "बारिश या वर्षा की संभावना के कारण सिंचाई तुरंत रोक दें। जल निकासी नालियों को साफ रखें और किसी भी प्रकार के छिड़काव को टालें।";
            } else if (temp > 35.0) {
                return "उच्च तापमान के कारण फसलों में नमी की कमी हो सकती है। शाम या सुबह के समय हल्की ड्रिप सिंचाई करें।";
            } else if (humidity > 75) {
                return "हवा में उच्च आर्द्रता के कारण फफूंद जनित रोगों का खतरा अधिक है। फसलों की नियमित निगरानी करें।";
            } else {
                return "वर्तमान मौसम फसलों की वृद्धि के लिए अनुकूल है। आवश्यकतानुसार संतुलित उर्वरक और सिंचाई दें।";
            }
        } else {
            if (rain > 2.0 || upcomingRain >= 10.0) {
                return "Precipitation recorded or significant rain forecast ahead. Suspend active irrigation, clear field drainage channels, and postpone foliar spraying.";
            } else if (temp > 35.0) {
                return "Elevated temperatures detected. Irrigate during cooler evening/morning hours and apply mulch to conserve root-zone moisture.";
            } else if (humidity > 75) {
                return "High relative humidity promotes fungal spore germination. Inspect lower crop canopy and ensure good field aeration.";
            } else {
                return "Weather conditions are favorable for vegetative growth. Maintain standard agronomic scheduling and soil moisture levels.";
            }
        }
    }

    private List<String> buildPestAlerts(double temp, int humidity, double rain, String lang) {
        List<String> alerts = new ArrayList<>();

        if ("MR".equals(lang)) {
            if (humidity > 75) {
                alerts.add("उच्च आर्द्रतेमुळे कापूस व सोयाबीनवर करपा, तांबेरा व मूळकूज रोगाचा प्रादुर्भाव वाढू शकतो.");
                alerts.add("द्राक्ष व भाजीपाला पिकांवर डाऊनी मिल्ड्यू (केवडा) रोगावर बारीक लक्ष ठेवा.");
            }
            if (temp > 32.0 && humidity < 60) {
                alerts.add("उष्ण व कोरड्या वातावरणामुळे भाजीपाला, कांदा व कापसावर फुलकिडे (थ्रिप्स) आणि पांढरी माशीची शक्यता.");
            }
            if (alerts.isEmpty()) {
                alerts.add("हरभरा, तूर व कापसावर अळीचा प्रादुर्भाव रोखण्यासाठी कामगंध सापळे लावा.");
                alerts.add("पिकांवर मित्र कीटकांची (उदा. लेडीबर्ड बीटल) उपस्थिती तपासा.");
            }
        } else if ("HI".equals(lang)) {
            if (humidity > 75) {
                alerts.add("अधिक नमी के कारण दलहनी, सोयाबीन और कपास में झुलसा व गेरुआ रोग की संभावना।");
                alerts.add("सब्जियों और टमाटर में अगेती/पछेती झुलसा के लक्षणों पर नजर रखें।");
            }
            if (temp > 32.0 && humidity < 60) {
                alerts.add("गर्म और शुष्क मौसम में थ्रिप्स, सफेद मक्खी और माइट्स का प्रकोप बढ़ सकता है।");
            }
            if (alerts.isEmpty()) {
                alerts.add("चने, अरहर और कपास में सुंडी की निगरानी के लिए फेरोमोन ट्रैप लगाएं।");
                alerts.add("आवश्यकता होने पर 5% नीम अर्क (एनएसकेई) का छिड़काव करें।");
            }
        } else {
            if (humidity > 75) {
                alerts.add("High humidity increases risk of fungal leaf spots, soybean rust, and root rot in pulse and cash crops.");
                alerts.add("Monitor tomato and potato crops closely for early and late blight lesions.");
            }
            if (temp > 32.0 && humidity < 60) {
                alerts.add("Warm, dry weather accelerates sucking pest proliferation (Thrips, Whiteflies, Red Spider Mites).");
            }
            if (alerts.isEmpty()) {
                alerts.add("Install pheromone traps to monitor bollworm and pod borer moth activity.");
                alerts.add("Adopt preventive biological sprays like Neem Seed Kernel Extract (NSKE 5%) where appropriate.");
            }
        }

        return alerts;
    }

    private List<String> buildFieldWork(double temp, int humidity, double rain, double wind, String lang) {
        List<String> works = new ArrayList<>();

        if ("MR".equals(lang)) {
            if (wind > 15.0) {
                works.add(String.format(Locale.US, "वाऱ्याचा वेग जास्त (%.1f km/h) असल्याने कीटकनाशकांची फवारणी टाळा, अन्यथा औषध हवेत उडून जाईल.", wind));
            } else if (rain > 1.0) {
                works.add("जमीन ओली असल्याने आंतरमशागत व ट्रॅक्टरची कामे पाऊस उघडेपर्यंत थांबवा.");
            } else {
                works.add("हवामान शांत असल्याने सकाळी ७ ते १० या वेळेत आवश्यक फवारणी करू शकता.");
            }
            works.add("पिकांच्या संवेदनशील वाढीच्या टप्प्यावर गरजेनुसार हलके सिंचन द्या.");
        } else if ("HI".equals(lang)) {
            if (wind > 15.0) {
                works.add(String.format(Locale.US, "हवा की गति अधिक (%.1f km/h) होने के कारण कीटनाशक छिड़काव से बचें ताकि दवा व्यर्थ न जाए।", wind));
            } else if (rain > 1.0) {
                works.add("खेत में अत्यधिक नमी के समय निराई-गुड़ाई का कार्य मौसम साफ होने तक टालें।");
            } else {
                works.add("शांत मौसम के दौरान सुबह के समय पोषक तत्वों का छिड़काव उपयुक्त रहेगा।");
            }
            works.add("फसलों में क्रांतिक विकास अवस्थाओं पर समय पर संतुलित सिंचाई सुनिश्चित करें।");
        } else {
            if (wind > 15.0) {
                works.add(String.format(Locale.US, "Wind speed exceeds safe threshold (%.1f km/h). Postpone spraying to prevent pesticide spray drift.", wind));
            } else if (rain > 1.0) {
                works.add("Soil is saturated; postpone intercultural tillage operations until topsoil dries appropriately.");
            } else {
                works.add("Calm morning weather window (07:00 - 10:30 AM) is optimal for foliar nutrient and bio-fungicide sprays.");
            }
            works.add("Ensure timely split doses of nitrogenous fertilizers coupled with scheduled irrigations.");
        }

        return works;
    }

    private String formatWindDirection(Integer deg) {
        if (deg == null) return "Variable";
        if (deg >= 337.5 || deg < 22.5) return "N (" + deg + "°)";
        if (deg < 67.5) return "NE (" + deg + "°)";
        if (deg < 112.5) return "E (" + deg + "°)";
        if (deg < 157.5) return "SE (" + deg + "°)";
        if (deg < 202.5) return "S (" + deg + "°)";
        if (deg < 247.5) return "SW (" + deg + "°)";
        if (deg < 292.5) return "W (" + deg + "°)";
        return "NW (" + deg + "°)";
    }
}
