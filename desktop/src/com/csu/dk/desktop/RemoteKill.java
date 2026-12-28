package com.csu.dk.desktop;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 远程停用开关（与手机端共用同一个 kill.json）。
 *
 * <p>管理员在发布仓库把 {@code disabled} 改为 true，所有装了电脑版的机器
 * 下次启动会直接提示「服务已停止」并退出，不能继续使用。
 *
 * <p>通道顺序：GitHub API 直读（无 CDN 缓存，改完立刻生效）→ raw 加时间戳 →
 * 国内反代 → jsDelivr；全部失败时<b>失败开放</b>（沿用上次结果，从未拿到则允许使用）。
 */
final class RemoteKill {

    private static final String REPO = "kausio/CSU-guanjia";
    private static final String API_URL =
            "https://api.github.com/repos/" + REPO + "/contents/kill.json?ref=main";
    private static final String RAW_URL =
            "https://raw.githubusercontent.com/" + REPO + "/main/kill.json";

    private static final String KEY_DISABLED = "kill.disabled";
    private static final String KEY_MESSAGE = "kill.message";
    private static final String KEY_CHECKED = "kill.checked_at";

    private static final long CACHE_TTL_MS = 3L * 60L * 1000L;

    static final class State {
        final boolean disabled;
        final String message;

        State(boolean disabled, String message) {
            this.disabled = disabled;
            this.message = message == null ? "" : message;
        }
    }

    private RemoteKill() {
    }

    /** 读缓存。 */
    static State cached(DesktopPrefs prefs) {
        boolean disabled = "1".equals(prefs.get(KEY_DISABLED, "0"));
        String message = prefs.get(KEY_MESSAGE, "");
        return new State(disabled, message);
    }

    static boolean fresh(DesktopPrefs prefs) {
        try {
            long checked = Long.parseLong(prefs.get(KEY_CHECKED, "0"));
            return checked > 0 && System.currentTimeMillis() - checked < CACHE_TTL_MS;
        } catch (Exception error) {
            return false;
        }
    }

    /** 联网检查并写缓存；失败时返回缓存值。 */
    static State check(DesktopPrefs prefs) {
        String[] urls = {
                API_URL,
                RAW_URL + "?_=" + System.currentTimeMillis(),
                "https://ghfast.top/" + RAW_URL + "?_=" + System.currentTimeMillis(),
                "https://gh-proxy.com/" + RAW_URL + "?_=" + System.currentTimeMillis(),
                "https://cdn.jsdelivr.net/gh/" + REPO + "@main/kill.json",
        };
        for (String url : urls) {
            try {
                String body = fetch(url);
                if (body == null || body.trim().isEmpty()) {
                    continue;
                }
                JSONObject root = new JSONObject(normalize(body));
                boolean disabled = root.optBoolean("disabled", false);
                String message = root.optString("message", "");
                prefs.set(KEY_DISABLED, disabled ? "1" : "0");
                prefs.set(KEY_MESSAGE, message);
                prefs.set(KEY_CHECKED, String.valueOf(System.currentTimeMillis()));
                return new State(disabled, message);
            } catch (Exception ignored) {
                // 换下一个通道
            }
        }
        return cached(prefs);
    }

    /** 兼容 GitHub API 的纯文本 / 字节数组两种返回。 */
    private static String normalize(String body) {
        String text = body == null ? "" : body.trim();
        if (!text.startsWith("[")) {
            return text;
        }
        try {
            org.json.JSONArray array = new org.json.JSONArray(text);
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < array.length(); i++) {
                builder.append((char) array.optInt(i, 0));
            }
            return builder.toString();
        } catch (Exception error) {
            return text;
        }
    }

    private static String fetch(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("user-agent", "Mozilla/5.0 ZhongnanGuanjia-Desktop");
            connection.setRequestProperty("accept", url.contains("api.github.com")
                    ? "application/vnd.github.raw" : "application/json");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                return "";
            }
            StringBuilder builder = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    builder.append(line);
                }
            }
            return builder.toString();
        } finally {
            connection.disconnect();
        }
    }
}