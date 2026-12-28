package com.csu.dk.weather;

import org.json.JSONObject;

/**
 * 天气数据模型（可 JSON 持久化）。
 *
 * <p>数据来源：Open-Meteo（免费、无需 API Key、HTTPS）。
 * 一次请求同时拿到当前天气、今日最高/最低温、今日降水概率与未来几小时降水。
 */
public final class Weather {

    /** 更新时间戳（毫秒）。 */
    public final long updatedAt;
    /** 当前温度（℃）。 */
    public final double temperature;
    /** 今日最高 / 最低温度（℃）。 */
    public final double tempMax;
    public final double tempMin;
    /** WMO 天气代码。 */
    public final int weatherCode;
    /** 今日最大降水概率（0-100）。 */
    public final int rainProbability;
    /** 今日累计降水量（mm）。 */
    public final double rainSum;
    /** 未来 12 小时内是否会下雨。 */
    public final boolean rainSoon;
    /** 当前相对湿度（%）。 */
    public final int humidity;
    /** 当前风速（km/h）。 */
    public final double windSpeed;
    /** 城市显示名。 */
    public final String city;

    public Weather(long updatedAt, double temperature, double tempMax, double tempMin,
                   int weatherCode, int rainProbability, double rainSum, boolean rainSoon,
                   int humidity, double windSpeed, String city) {
        this.updatedAt = updatedAt;
        this.temperature = temperature;
        this.tempMax = tempMax;
        this.tempMin = tempMin;
        this.weatherCode = weatherCode;
        this.rainProbability = rainProbability;
        this.rainSum = rainSum;
        this.rainSoon = rainSoon;
        this.humidity = humidity;
        this.windSpeed = windSpeed;
        this.city = city == null ? "" : city;
    }

    /** 今天是否需要带伞（有降水概率或已有降水）。 */
    public boolean needUmbrella() {
        return rainProbability >= 50 || rainSum >= 0.5 || rainSoon;
    }

    /** 天气现象中文描述。 */
    public String description() {
        return WeatherCode.describe(weatherCode);
    }

    /** 「18~26℃」形式。 */
    public String rangeText() {
        return Math.round(tempMin) + "~" + Math.round(tempMax) + "℃";
    }

    /** 当前温度显示，如「21℃」。 */
    public String currentText() {
        return Math.round(temperature) + "℃";
    }

    public JSONObject toJson() {
        JSONObject object = new JSONObject();
        try {
            object.put("updated_at", updatedAt);
            object.put("temperature", temperature);
            object.put("temp_max", tempMax);
            object.put("temp_min", tempMin);
            object.put("weather_code", weatherCode);
            object.put("rain_probability", rainProbability);
            object.put("rain_sum", rainSum);
            object.put("rain_soon", rainSoon);
            object.put("humidity", humidity);
            object.put("wind_speed", windSpeed);
            object.put("city", city);
        } catch (Exception ignored) {
        }
        return object;
    }

    public static Weather fromJson(JSONObject object) {
        if (object == null) {
            return null;
        }
        return new Weather(
                object.optLong("updated_at", 0L),
                object.optDouble("temperature", 0D),
                object.optDouble("temp_max", 0D),
                object.optDouble("temp_min", 0D),
                object.optInt("weather_code", 0),
                object.optInt("rain_probability", 0),
                object.optDouble("rain_sum", 0D),
                object.optBoolean("rain_soon", false),
                object.optInt("humidity", 0),
                object.optDouble("wind_speed", 0D),
                object.optString("city", ""));
    }
}