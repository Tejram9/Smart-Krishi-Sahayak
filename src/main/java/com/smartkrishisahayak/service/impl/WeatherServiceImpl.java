package com.smartkrishisahayak.service.impl;

import com.smartkrishisahayak.dto.response.WeatherAdvisoryResponse;
import com.smartkrishisahayak.dto.weather.WeatherData;
import com.smartkrishisahayak.service.WeatherAdvisoryEngine;
import com.smartkrishisahayak.service.WeatherClient;
import com.smartkrishisahayak.service.WeatherService;
import com.smartkrishisahayak.util.IndianDistrictGeoLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class WeatherServiceImpl implements WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherServiceImpl.class);

    private final WeatherClient weatherClient;
    private final WeatherAdvisoryEngine advisoryEngine;
    private final long cacheTtlMinutes;
    private final String weatherProvider;

    private static class CacheEntry {
        final WeatherData data;
        final LocalDateTime cachedAt;

        CacheEntry(WeatherData data) {
            this.data = data;
            this.cachedAt = LocalDateTime.now();
        }

        boolean isExpired(long ttlMinutes) {
            return cachedAt.plusMinutes(ttlMinutes).isBefore(LocalDateTime.now());
        }
    }

    private final Map<String, CacheEntry> weatherCache = new ConcurrentHashMap<>();

    @Autowired
    public WeatherServiceImpl(WeatherClient weatherClient,
                              WeatherAdvisoryEngine advisoryEngine,
                              @Value("${app.weather.cache-ttl-minutes:15}") String cacheTtlMinutesStr,
                              @Value("${app.weather.provider:open-meteo}") String weatherProvider) {
        this(weatherClient, advisoryEngine, parseCacheTtl(cacheTtlMinutesStr, 15L), weatherProvider);
    }

    public WeatherServiceImpl(WeatherClient weatherClient, WeatherAdvisoryEngine advisoryEngine) {
        this(weatherClient, advisoryEngine, 15L, "open-meteo");
    }

    public WeatherServiceImpl(WeatherClient weatherClient, WeatherAdvisoryEngine advisoryEngine, long cacheTtlMinutes) {
        this(weatherClient, advisoryEngine, cacheTtlMinutes, "open-meteo");
    }

    public WeatherServiceImpl(WeatherClient weatherClient, WeatherAdvisoryEngine advisoryEngine,
                              long cacheTtlMinutes, String weatherProvider) {
        this.weatherClient = weatherClient;
        this.advisoryEngine = advisoryEngine;
        this.cacheTtlMinutes = cacheTtlMinutes > 0 ? cacheTtlMinutes : 15L;
        this.weatherProvider = weatherProvider != null ? weatherProvider.trim() : "open-meteo";
    }

    private static long parseCacheTtl(String value, long defaultVal) {
        if (value == null || value.trim().isEmpty()) {
            return defaultVal;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            return parsed > 0 ? parsed : defaultVal;
        } catch (NumberFormatException e) {
            log.warn("Invalid weather cache TTL '{}', falling back to default {} minutes", value, defaultVal);
            return defaultVal;
        }
    }

    @Override
    public WeatherData getWeatherData(String district, String state) {
        String dist = (district != null && !district.trim().isEmpty()) ? district.trim() : "Maharashtra";
        String st = (state != null && !state.trim().isEmpty()) ? state.trim() : "Maharashtra";
        String cacheKey = (dist + "_" + st).toLowerCase();

        // 1. Check in-memory cache (only live or explicit mock test fixtures are cached)
        CacheEntry entry = weatherCache.get(cacheKey);
        if (entry != null && !entry.isExpired(cacheTtlMinutes)) {
            log.debug("Returning cached weather data for key: {}", cacheKey);
            return entry.data;
        }

        // 2. If test profile explicitly configures mock provider, return deterministic test fixture
        if ("mock".equalsIgnoreCase(weatherProvider)) {
            WeatherData mockFixture = generateMockTestFixture(dist, st);
            weatherCache.put(cacheKey, new CacheEntry(mockFixture));
            return mockFixture;
        }

        // 3. Fetch live data from WeatherClient
        WeatherData liveData = weatherClient.fetchLiveWeather(dist, st);
        if (liveData != null && liveData.isAvailable()) {
            weatherCache.put(cacheKey, new CacheEntry(liveData));
            return liveData;
        }

        // 4. Live API failed, timed out, or location could not be resolved:
        // Do NOT fabricate real-time weather values and do NOT cache the failure.
        boolean knownLocation = IndianDistrictGeoLocator.resolveKnownCoordinates(dist, st) != null;
        String reason = !knownLocation
                ? "Location '" + dist + "' could not be resolved to coordinates. Please select a valid district or check spelling."
                : "Live meteorological service (" + weatherProvider + ") is currently unreachable or timed out. Please retry shortly.";
        log.warn("Live weather unavailable for [district={}, state={}]: {}", dist, st, reason);
        return WeatherData.unavailable(dist, st, reason);
    }

    @Override
    public WeatherAdvisoryResponse getWeatherAdvisory(String district, String state, String language) {
        WeatherData weather = getWeatherData(district, state);
        return advisoryEngine.generateAdvisory(weather, language);
    }

    private WeatherData generateMockTestFixture(String district, String state) {
        IndianDistrictGeoLocator.Coordinates coords = IndianDistrictGeoLocator.resolveCoordinates(district, state);
        Month currentMonth = LocalDate.now().getMonth();
        int monthVal = currentMonth.getValue();

        double temp;
        double minTemp;
        double maxTemp;
        int humidity;
        double precipitation;
        int cloudCover;
        int weatherCode;
        String conditionText;
        String weatherIcon;

        if (monthVal >= 6 && monthVal <= 9) {
            temp = 27.5; minTemp = 23.0; maxTemp = 31.0; humidity = 82; precipitation = 4.2;
            cloudCover = 75; weatherCode = 61; conditionText = "Cloudy with Rain Showers";
            weatherIcon = "bi-cloud-rain-fill text-primary";
        } else if (monthVal >= 10 || monthVal <= 2) {
            temp = 24.0; minTemp = 14.5; maxTemp = 29.5; humidity = 52; precipitation = 0.0;
            cloudCover = 15; weatherCode = 0; conditionText = "Clear Sky & Sunny";
            weatherIcon = "bi-sun-fill text-warning";
        } else {
            temp = 36.5; minTemp = 25.0; maxTemp = 41.0; humidity = 32; precipitation = 0.0;
            cloudCover = 10; weatherCode = 1; conditionText = "Hot & Sunny";
            weatherIcon = "bi-sun-fill text-warning";
        }

        return new WeatherData(
                coords.getDistrictName(),
                coords.getStateName(),
                coords.getLatitude(),
                coords.getLongitude(),
                temp, temp, minTemp, maxTemp,
                humidity, precipitation, 11.5, 210,
                1012.0, cloudCover, weatherCode, conditionText, weatherIcon,
                "Mock Test Weather Fixture (Test Profile)",
                false
        );
    }
}
