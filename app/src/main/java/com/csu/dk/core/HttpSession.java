package com.csu.dk.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 纯 Java 带 Cookie / 重定向的 HTTP 会话。
 * 不使用全局 CookieHandler，Cookie 与跳转全部由本类自行管理。
 */
public final class HttpSession {
    private static final int MAX_REDIRECTS = 10;

    public int timeoutSeconds = 20;

    private final List<Cookie> cookies = new ArrayList<Cookie>();

    public HttpSession() {
    }

    /** 从 exportCookies() 的 JSON 恢复；条目格式 {"name","value","domain","path","secure","expires"}。 */
    public HttpSession(JSONArray saved) {
        if (saved == null) {
            return;
        }
        for (int i = 0; i < saved.length(); i++) {
            JSONObject item = saved.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String name = Json.str(item.opt("name"));
            if (name.isEmpty()) {
                continue;
            }
            Cookie cookie = new Cookie();
            cookie.name = name;
            cookie.value = Json.str(item.opt("value"));
            cookie.domain = Json.str(item.opt("domain"));
            String path = Json.str(item.opt("path"));
            cookie.path = path.isEmpty() ? "/" : path;
            cookie.secure = Json.truthy(item.opt("secure"));
            Double expires = Json.toDouble(item.opt("expires"));
            cookie.expires = expires == null ? null : Long.valueOf(expires.longValue());
            cookies.add(cookie);
        }
    }

    /** 同 Python dump_cookies 的字段：name/value/domain/path/secure/expires。 */
    public JSONArray exportCookies() {
        dropExpired();
        JSONArray out = new JSONArray();
        for (Cookie cookie : cookies) {
            JSONObject item = new JSONObject();
            Json.put(item, "name", cookie.name);
            Json.put(item, "value", cookie.value);
            Json.put(item, "domain", cookie.domain);
            Json.put(item, "path", cookie.path.isEmpty() ? "/" : cookie.path);
            Json.put(item, "secure", cookie.secure);
            if (cookie.expires == null) {
                Json.put(item, "expires", JSONObject.NULL);
            } else {
                Json.put(item, "expires", cookie.expires.longValue());
            }
            out.put(item);
        }
        return out;
    }

    public boolean hasCookie(String name) {
        if (name == null) {
            return false;
        }
        dropExpired();
        for (Cookie cookie : cookies) {
            if (cookie.name.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    public void clearCookies() {
        cookies.clear();
    }

    /**
     * 手动写入一个 Cookie（用于「粘贴 JSESSIONID」这类无法走登录流程的场景）。
     * domain 传空表示只按名字匹配、由调用方保证请求 host 正确。
     */
    public void addCookie(String name, String value, String domain) {
        if (name == null || name.trim().isEmpty()) {
            return;
        }
        dropExpired();
        for (Cookie cookie : cookies) {
            if (cookie.name.equalsIgnoreCase(name.trim())) {
                cookie.value = value == null ? "" : value;
                cookie.domain = domain == null ? "" : domain;
                return;
            }
        }
        Cookie cookie = new Cookie();
        cookie.name = name.trim();
        cookie.value = value == null ? "" : value;
        cookie.domain = domain == null ? "" : domain;
        cookie.path = "/";
        cookies.add(cookie);
    }

    public HttpResult get(String url, Map<String, String> headers) throws IOException {
        return execute("GET", url, null, copyHeaders(headers));
    }

    /** GET 并返回原始字节（图片验证码等二进制内容）。 */
    public byte[] getBytes(String url, Map<String, String> headers) throws IOException {
        HttpResult result = get(url, headers);
        return result == null || result.raw == null ? new byte[0] : result.raw;
    }

    public HttpResult postForm(String url, Map<String, String> form,
                               Map<String, String> headers) throws IOException {
        Map<String, String> h = copyHeaders(headers);
        if (!hasHeader(h, "content-type")) {
            h.put("content-type", "application/x-www-form-urlencoded");
        }
        StringBuilder body = new StringBuilder();
        if (form != null) {
            for (Map.Entry<String, String> entry : form.entrySet()) {
                if (body.length() > 0) {
                    body.append('&');
                }
                body.append(urlEncode(entry.getKey())).append('=').append(urlEncode(entry.getValue()));
            }
        }
        return execute("POST", url, body.toString().getBytes(StandardCharsets.UTF_8), h);
    }

    public HttpResult postJson(String url, String json,
                               Map<String, String> headers) throws IOException {
        Map<String, String> h = copyHeaders(headers);
        if (!hasHeader(h, "content-type")) {
            h.put("content-type", "application/json; charset=utf-8");
        }
        String body = json == null ? "" : json;
        return execute("POST", url, body.getBytes(StandardCharsets.UTF_8), h);
    }

    /** 原样发送 body（DES 密文场景）。 */
    public HttpResult postRaw(String url, String body,
                              Map<String, String> headers) throws IOException {
        Map<String, String> h = copyHeaders(headers);
        String text = body == null ? "" : body;
        return execute("POST", url, text.getBytes(StandardCharsets.UTF_8), h);
    }

    private HttpResult execute(String method, String url, byte[] body,
                               Map<String, String> headers) throws IOException {
        String currentMethod = method;
        String currentUrl = HttpPolicy.forceHttps(url);
        byte[] currentBody = body;
        Map<String, String> currentHeaders = copyHeaders(headers);

        for (int hop = 0; ; hop++) {
            HttpResult result = send(currentMethod, currentUrl, currentBody, currentHeaders);
            int status = result.status;
            boolean redirect = status == 301 || status == 302 || status == 303
                    || status == 307 || status == 308;
            if (!redirect) {
                return result;
            }
            String location = result.headers.get("location");
            if (location == null || location.isEmpty()) {
                return result;
            }
            if (hop >= MAX_REDIRECTS) {
                throw new IOException("重定向次数过多（超过 " + MAX_REDIRECTS + " 次）");
            }
            URL nextUrl;
            try {
                nextUrl = new URL(new URL(currentUrl), location.trim());
            } catch (MalformedURLException e) {
                return result;
            }
            String protocol = nextUrl.getProtocol();
            if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
                return result;
            }
            if (status == 307 || status == 308) {
                // 保留方法与 body
            } else {
                currentMethod = "GET";
                currentBody = null;
                currentHeaders.remove("content-type");
            }
            currentUrl = HttpPolicy.forceHttps(nextUrl.toString());
        }
    }

    private HttpResult send(String method, String url, byte[] body,
                            Map<String, String> headers) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(timeoutSeconds * 1000);
            connection.setReadTimeout(timeoutSeconds * 1000);
            connection.setRequestMethod(method);

            boolean hasUa = false;
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase("user-agent")) {
                    hasUa = true;
                }
                connection.setRequestProperty(entry.getKey(), entry.getValue());
            }
            if (!hasUa) {
                connection.setRequestProperty("user-agent", CasClient.UA);
            }
            if (!hasHeader(headers, "accept-encoding")) {
                connection.setRequestProperty("accept-encoding", "identity");
            }
            String cookieHeader = buildCookieHeader(url);
            if (!cookieHeader.isEmpty() && !hasHeader(headers, "cookie")) {
                connection.setRequestProperty("cookie", cookieHeader);
            }

            if (body != null) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                OutputStream out = connection.getOutputStream();
                try {
                    out.write(body);
                } finally {
                    out.close();
                }
            }

            int status = connection.getResponseCode();
            storeSetCookies(url, connection.getHeaderFields());

            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            byte[] raw = readAll(stream);
            String contentType = connection.getHeaderField("content-type");
            String text = decodeBody(raw, contentType);
            return new HttpResult(status, url, text, raw,
                    lowerCaseHeaders(connection.getHeaderFields()));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static byte[] readAll(InputStream stream) throws IOException {
        if (stream == null) {
            return new byte[0];
        }
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = stream.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        } finally {
            try {
                stream.close();
            } catch (IOException ignored) {
                // 关闭失败不影响结果
            }
        }
    }

    private static Charset charsetOf(String contentType) {
        if (contentType != null) {
            String lower = contentType.toLowerCase(Locale.ROOT);
            int index = lower.indexOf("charset=");
            if (index >= 0) {
                String charset = contentType.substring(index + "charset=".length()).trim();
                int end = charset.indexOf(';');
                if (end >= 0) {
                    charset = charset.substring(0, end).trim();
                }
                if (charset.length() >= 2 && charset.charAt(0) == '"'
                        && charset.charAt(charset.length() - 1) == '"') {
                    charset = charset.substring(1, charset.length() - 1);
                }
                try {
                    return Charset.forName(charset);
                } catch (RuntimeException ignored) {
                    // 非法 charset 回退 UTF-8
                }
            }
        }
        return StandardCharsets.UTF_8;
    }


    /**
     * 解码响应体：优先用响应头声明的 charset；未声明时在 UTF-8 与 GBK 之间做启发式选择，
     * 避免学校某些老接口返回 GBK 内容被当成 UTF-8 解码后出现乱码。
     */
    private static String decodeBody(byte[] raw, String contentType) {
        if (raw == null || raw.length == 0) {
            return "";
        }
        boolean declared = contentType != null
                && contentType.toLowerCase(Locale.ROOT).contains("charset=");
        Charset charset = charsetOf(contentType);
        String text = new String(raw, charset);
        if (declared) {
            return text;
        }
        int utf8Bad = countReplacement(text);
        if (utf8Bad == 0) {
            return text;
        }
        try {
            String gbk = new String(raw, Charset.forName("GBK"));
            int gbkBad = countReplacement(gbk);
            return gbkBad < utf8Bad ? gbk : text;
        } catch (RuntimeException ignored) {
            return text;
        }
    }

    private static int countReplacement(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\uFFFD') {
                count++;
            }
        }
        return count;
    }

    private static Map<String, String> lowerCaseHeaders(Map<String, List<String>> fields) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (fields == null) {
            return out;
        }
        for (Map.Entry<String, List<String>> entry : fields.entrySet()) {
            String name = entry.getKey();
            if (name == null) {
                continue;
            }
            List<String> values = entry.getValue();
            StringBuilder joined = new StringBuilder();
            if (values != null) {
                for (String value : values) {
                    if (value == null) {
                        continue;
                    }
                    if (joined.length() > 0) {
                        joined.append(", ");
                    }
                    joined.append(value);
                }
            }
            out.put(name.toLowerCase(Locale.ROOT), joined.toString());
        }
        return out;
    }

    private void storeSetCookies(String requestUrl, Map<String, List<String>> fields) {
        if (fields == null) {
            return;
        }
        List<String> values = new ArrayList<String>();
        for (Map.Entry<String, List<String>> entry : fields.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase("set-cookie")
                    && entry.getValue() != null) {
                values.addAll(entry.getValue());
            }
        }
        if (values.isEmpty()) {
            return;
        }
        String host;
        try {
            host = new URL(requestUrl).getHost();
        } catch (MalformedURLException e) {
            return;
        }
        for (String header : values) {
            storeSetCookie(host, header);
        }
    }

    private void storeSetCookie(String requestHost, String header) {
        if (header == null) {
            return;
        }
        String[] segments = header.split(";");
        if (segments.length == 0) {
            return;
        }
        String pair = segments[0].trim();
        int equals = pair.indexOf('=');
        if (equals <= 0) {
            return;
        }
        String name = pair.substring(0, equals).trim();
        String value = pair.substring(equals + 1).trim();
        if (name.isEmpty()) {
            return;
        }
        Cookie cookie = new Cookie();
        cookie.name = name;
        cookie.value = value;
        cookie.domain = requestHost;
        cookie.path = "/";
        cookie.secure = false;
        cookie.expires = null;
        for (int i = 1; i < segments.length; i++) {
            String segment = segments[i].trim();
            if (segment.isEmpty()) {
                continue;
            }
            int split = segment.indexOf('=');
            String attrName = (split < 0 ? segment : segment.substring(0, split)).trim().toLowerCase(Locale.ROOT);
            String attrValue = split < 0 ? "" : segment.substring(split + 1).trim();
            if ("domain".equals(attrName)) {
                if (!attrValue.isEmpty()) {
                    cookie.domain = attrValue.startsWith(".") ? attrValue.substring(1) : attrValue;
                    cookie.domain = "." + cookie.domain;
                }
            } else if ("path".equals(attrName)) {
                if (attrValue.startsWith("/")) {
                    cookie.path = attrValue;
                }
            } else if ("secure".equals(attrName)) {
                cookie.secure = true;
            } else if ("max-age".equals(attrName)) {
                try {
                    long seconds = Long.parseLong(attrValue);
                    cookie.expires = Long.valueOf(System.currentTimeMillis() / 1000L + seconds);
                } catch (NumberFormatException ignored) {
                    // 忽略非法 Max-Age
                }
            } else if ("expires".equals(attrName)) {
                Long parsed = parseCookieDate(attrValue);
                if (parsed != null) {
                    cookie.expires = parsed;
                }
            }
        }
        dropExpired();
        for (int i = cookies.size() - 1; i >= 0; i--) {
            Cookie existing = cookies.get(i);
            if (existing.name.equals(cookie.name)
                    && existing.domain.equalsIgnoreCase(cookie.domain)
                    && existing.path.equals(cookie.path)) {
                cookies.remove(i);
            }
        }
        cookies.add(cookie);
    }

    private static Long parseCookieDate(String text) {
        String[] patterns = {"EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd-MMM-yyyy HH:mm:ss zzz",
                "EEE, dd MMM yyyy HH:mm:ss Z"};
        for (String pattern : patterns) {
            SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
            format.setLenient(false);
            try {
                Date date = format.parse(text);
                if (date != null) {
                    return Long.valueOf(date.getTime() / 1000L);
                }
            } catch (ParseException ignored) {
                // 尝试下一个格式
            }
        }
        return null;
    }

    private void dropExpired() {
        long now = System.currentTimeMillis() / 1000L;
        for (int i = cookies.size() - 1; i >= 0; i--) {
            Long expires = cookies.get(i).expires;
            if (expires != null && expires.longValue() <= now) {
                cookies.remove(i);
            }
        }
    }

    private String buildCookieHeader(String requestUrl) {
        dropExpired();
        URL url;
        try {
            url = new URL(requestUrl);
        } catch (MalformedURLException e) {
            return "";
        }
        String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
        String path = url.getPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        boolean secure = "https".equalsIgnoreCase(url.getProtocol());
        StringBuilder header = new StringBuilder();
        for (Cookie cookie : cookies) {
            if (cookie.secure && !secure) {
                continue;
            }
            if (!domainMatches(cookie.domain, host) || !pathMatches(cookie.path, path)) {
                continue;
            }
            if (header.length() > 0) {
                header.append("; ");
            }
            header.append(cookie.name).append('=').append(cookie.value);
        }
        return header.toString();
    }

    private static boolean domainMatches(String cookieDomain, String host) {
        if (cookieDomain == null || cookieDomain.isEmpty()) {
            return true;
        }
        String domain = cookieDomain.toLowerCase(Locale.ROOT);
        if (domain.startsWith(".")) {
            domain = domain.substring(1);
        }
        return host.equals(domain) || host.endsWith("." + domain);
    }

    private static boolean pathMatches(String cookiePath, String requestPath) {
        String path = cookiePath == null || cookiePath.isEmpty() ? "/" : cookiePath;
        if (requestPath.equals(path)) {
            return true;
        }
        if (requestPath.startsWith(path)) {
            return path.endsWith("/") || requestPath.charAt(path.length()) == '/';
        }
        return false;
    }

    private static Map<String, String> copyHeaders(Map<String, String> headers) {
        Map<String, String> copy = new LinkedHashMap<String, String>();
        if (headers != null) {
            copy.putAll(headers);
        }
        return copy;
    }

    private static boolean hasHeader(Map<String, String> headers, String name) {
        for (String key : headers.keySet()) {
            if (key.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static String urlEncode(String value) {
        String text = value == null ? "" : value;
        try {
            return URLEncoder.encode(text, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return text;
        }
    }

    private static final class Cookie {
        String name = "";
        String value = "";
        String domain = "";
        String path = "/";
        boolean secure = false;
        Long expires = null;
    }
}
