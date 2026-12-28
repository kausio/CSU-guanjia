package com.csu.dk.weather;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/**
 * Open-Meteo 返回解析。
 *
 * <p>关键字段：
 * <ul>
 *   <li>{@code current.temperature_2m / weather_code / relative_humidity_2m / wind_speed_10m}</li>
 *   <li>{@code daily.temperature_2m_max[0] / temperature_2m_min[0] / weather_code[0] /
 *       precipitation_probability_max[0] / precipitation_sum[0]}</li>
 *   <li>{@code hourly.precipitation_probability[]}（未来 12 小时是否下雨用）</li>
 * </ul>
 */
public final class WeatherParser {

    /** 未来多少小时内出现降水即视为「要带伞」。 */
    private static final int RAIN_SOON_HOURS = 12;

    private WeatherParser() {
    }

    public static Weather parse(String json) {
        return parse(json, System.currentTimeMillis());
    }

    /** 便于测试：可指定当前时间。 */
    public static Weather parse(String json, long nowMillis) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(json.trim());
            JSONObject current = root.optJSONObject("current");
            JSONObject daily = root.optJSONObject("daily");
            JSONObject hourly = root.optJSONObject("hourly");
            if (current == null && daily == null) {
                return null;
            }

            double temperature = current == null ? 0D : current.optDouble("temperature_2m", 0D);
            int weatherCode = current == null ? 0 : current.optInt("weather_code", 0);
            int humidity = current == null ? 0 : current.optInt("relative_humidity_2m", 0);
            double windSpeed = current == null ? 0D : current.optDouble("wind_speed_10m", 0D);

            double tempMax = 0D;
            double tempMin = 0D;
            int rainProbability = 0;
            double rainSum = 0D;
            if (daily != null) {
                tempMax = firstDouble(daily, "temperature_2m_max");
                tempMin = firstDouble(daily, "temperature_2m_min");
                rainProbability = (int) Math.round(firstDouble(daily, "precipitation_probability_max"));
                rainSum = firstDouble(daily, "precipitation_sum");
                int dailyCode = (int) Math.round(firstDouble(daily, "weather_code"));
                if (WeatherCode.isRain(dailyCode) && rainProbability < 50) {
                    rainProbability = 50;
                }
                if (current == null) {
                    weatherCode = dailyCode;
                }
            }

            boolean rainSoon = rainSoon(hourly, nowMillis);
            return new Weather(nowMillis, temperature, tempMax, tempMin, weatherCode,
                    clampPercent(rainProbability), rainSum, rainSoon, humidity, windSpeed,
                    WeatherClient.CITY);
        } catch (Exception error) {
            return null;
        }
    }

    /** 未来 RAIN_SOON_HOURS 小时内降水概率是否超过阈值。 */
    static boolean rainSoon(JSONObject hourly, long nowMillis) {
        if (hourly == null) {
            return false;
        }
        JSONArray times = hourly.optJSONArray("time");
        JSONArray probabilities = hourly.optJSONArray("precipitation_probability");
        JSONArray amounts = hourly.optJSONArray("precipitation");
        if (times == null) {
            return false;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(nowMillis);
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        int day = calendar.get(Calendar.DAY_OF_MONTH);

        for (int i = 0; i < times.length(); i++) {
            String time = times.optString(i, "");
            if (time.length() < 13) {
                continue;
            }
            // 形如 2026-12-08T14:00：取日期与小时
            try {
                int timeDay = Integer.parseInt(time.substring(8, 10));
                int timeHour = Integer.parseInt(time.substring(11, 13));
                int diff = timeHour - hour;
                if (timeDay != day) {
                    diff += 24;
                }
                if (diff < 0 || diff > RAIN_SOON_HOURS) {
                    continue;
                }
                int probability = probabilities == null ? 0 : probabilities.optInt(i, 0);
                double amount = amounts == null ? 0D : amounts.optDouble(i, 0D);
                if (probability >= 50 || amount >= 0.3D) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private static double firstDouble(JSONObject object, String key) {
        JSONArray array = object.optJSONArray(key);
        return array == null || array.length() == 0 ? 0D : array.optDouble(0, 0D);
    }

    private static int clampPercent(int value) {
        if (value < 0) {
            return 0;
        }
        return Math.min(value, 100);
    }
}