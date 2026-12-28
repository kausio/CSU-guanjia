package com.csu.dk.weather;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 天气数据客户端：Open-Meteo 免费接口（无需 API Key，HTTPS）。
 *
 * <p>固定到中南大学长沙校区（不使用定位权限，避免隐私问题）：
 * 纬度 28.1514、经度 112.9314。
 */
public final class WeatherClient {

    public static final String ENDPOINT = "https://api.open-meteo.com/v1/forecast";

    /** 长沙·中南大学（校本部）。 */
    public static final double LATITUDE = 28.1514D;
    public static final double LONGITUDE = 112.9314D;
    public static final String CITY = "长沙";

    private final HttpSession session;

    public WeatherClient(HttpSession session) {
        this.session = session;
    }

    /** 拉原始 JSON。 */
    public String fetch() throws IOException {
        String url = ENDPOINT
                + "?latitude=" + LATITUDE
                + "&longitude=" + LONGITUDE
                + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
                + "&hourly=precipitation_probability,precipitation"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,"
                + "precipitation_probability_max,precipitation_sum"
                + "&timezone=Asia%2FShanghai&forecast_days=2";
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "application/json");
        HttpResult result = session.get(url, headers);
        if (result == null || result.body == null || result.body.trim().isEmpty()) {
            throw new IOException("天气接口没有返回内容");
        }
        if (result.status < 200 || result.status >= 300) {
            throw new IOException("天气接口返回 " + result.status);
        }
        return result.body;
    }
}