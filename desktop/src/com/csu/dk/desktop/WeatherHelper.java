package com.csu.dk.desktop;

import com.csu.dk.core.HttpSession;
import com.csu.dk.weather.Weather;
import com.csu.dk.weather.WeatherClient;
import com.csu.dk.weather.WeatherParser;
import org.json.JSONObject;

import java.util.function.Consumer;

/**
 * 长沙校区实时天气缓存与刷新（复用纯 Java {@link WeatherClient} / {@link WeatherParser}）。
 */
final class WeatherHelper {

    private static final String KEY_CACHE = "weather.cache";
    private static final long TTL_MS = 30L * 60L * 1000L;

    private WeatherHelper() {
    }

    static Weather cached(DesktopPrefs prefs) {
        if (prefs == null) {
            return null;
        }
        String raw = prefs.get(KEY_CACHE, "");
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return Weather.fromJson(new JSONObject(raw));
        } catch (Exception ignored) {
            return null;
        }
    }

    static boolean isFresh(Weather weather) {
        return weather != null && weather.updatedAt > 0
                && (System.currentTimeMillis() - weather.updatedAt) < TTL_MS;
    }

    /** 后台拉取最新天气，成功后写入缓存并在 EDT 回调。 */
    static void refreshAsync(final DesktopPrefs prefs, final Consumer<Weather> onUpdated) {
        Ui.async(() -> {
            String raw = new WeatherClient(new HttpSession()).fetch();
            Weather parsed = WeatherParser.parse(raw, System.currentTimeMillis());
            if (parsed != null && prefs != null) {
                prefs.set(KEY_CACHE, parsed.toJson().toString());
            }
            return parsed;
        }, weather -> {
            if (weather != null && onUpdated != null) {
                onUpdated.accept(weather);
            }
        }, ignored -> {
        });
    }

    static String shortSummary(Weather w) {
        if (w == null) {
            return "";
        }
        String city = w.city.isEmpty() ? "长沙" : w.city;
        return city + " " + w.currentText() + " · " + w.description() + " (" + w.rangeText() + ")";
    }
}
