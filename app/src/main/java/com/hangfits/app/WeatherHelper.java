package com.hangfits.app;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Executors;

/**
 * Fetches current local temperature from Open-Meteo (Sundargarh default)
 * so OutfitEngine can give smart layering boosts for cool or warm weather.
 */
public class WeatherHelper {

    public interface Callback {
        void onTemperature(double tempCelsius);
    }

    private static final String WEATHER_URL =
            "https://api.open-meteo.com/v1/forecast?latitude=22.1167&longitude=84.0303&current_weather=true";

    public static void fetchCurrentTemp(Callback callback) {
        Executors.newSingleThreadExecutor().execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(WEATHER_URL).openConnection();
                conn.setConnectTimeout(4500);
                conn.setReadTimeout(4500);
                if (conn.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    JSONObject root = new JSONObject(sb.toString());
                    JSONObject cw = root.optJSONObject("current_weather");
                    if (cw != null && cw.has("temperature")) {
                        callback.onTemperature(cw.getDouble("temperature"));
                    }
                }
            } catch (Exception ignored) {
                // Offline fallback: leave temperature unset
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }
}
