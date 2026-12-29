package com.csu.dk.core;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

/** 智慧学工（zhxg.csu.edu.cn）客户端（对应 Python zhxg.ZhxgClient）。 */
public class ZhxgClient implements ZhxgApi {
    public static final String ORIGIN = "https://zhxg.csu.edu.cn";
    public static final String CAS_CALLBACK = ORIGIN + "/fdcwonsun/caslogin_h5.jsp";
    public static final String APP_CODE = "znzhxgpt";

    private static final String API_SYS = ORIGIN + "/znzhxgpt/basesys";
    private static final String API_QXJ = ORIGIN + "/znzhxgpt/qxj";

    private final HttpSession session;
    private String casual;
    private String token;

    public ZhxgClient(HttpSession session) {
        this.session = session == null ? new HttpSession() : session;
        this.casual = Crypto.generateCasual(16);
        this.token = null;
    }

    public ZhxgClient(HttpSession session, String casual, String token) {
        this.session = session == null ? new HttpSession() : session;
        this.casual = (casual == null || casual.isEmpty()) ? Crypto.generateCasual(16) : casual;
        this.token = (token == null || token.isEmpty()) ? null : token;
    }

    public String getToken() {
        return token;
    }

    public String getCasual() {
        return casual;
    }

    public void setToken(String token) {
        this.token = (token == null || token.isEmpty()) ? null : token;
    }

    public JSONArray exportCookies() {
        return session.exportCookies();
    }

    @Override
    public boolean hasLoginCookie() {
        return session.hasCookie("CASTGC");
    }

    @Override
    public String login(String username, String password) throws IOException {
        String html = new CasClient(session).login(username, password, CAS_CALLBACK);
        return exchangeCallback(html);
    }

    private String exchangeCallback(String html) throws IOException {
        String uid = firstMatch(html, "var\\s+uid\\s*=\\s*'([^']*)'", "var\\s+uid\\s*=\\s*\"([^\"]*)\"");
        if (uid == null) {
            throw new ZhxgException("CAS 回调页未返回 uid");
        }
        String lzc = firstMatch(html, "var\\s+lzc\\s*=\\s*'([^']*)'", "var\\s+lzc\\s*=\\s*\"([^\"]*)\"");

        JSONObject payload = new JSONObject();
        Json.put(payload, "tyrzpt", "1");
        Json.put(payload, "channeld", "1");
        Json.put(payload, "yhzh", doubleUrlEncode(uid));
        Json.put(payload, "lzc", doubleUrlEncode(lzc == null ? "" : lzc));
        Json.put(payload, "caasual", casual);

        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("content-type", "application/json; charset=utf-8");
        headers.put("deviceType", "4");

        HttpResult response = session.postJson(API_SYS + "/rbac-yh/login-other",
                payload.toString(), headers);

        JSONObject data = Json.parseObject(response.body);
        if (data == null) {
            data = new JSONObject();
        }
        JSONObject body = data.optJSONObject("data");
        String token = body == null ? null : body.optString("token", null);
        if (token == null || token.isEmpty()) {
            throw new ZhxgException("换取业务 token 失败：" + Json.truncate(data.toString(), 200));
        }
        this.token = token;
        return token;
    }

    @Override
    public JSONObject dkStatus(String dklb) throws IOException {
        JSONObject params = new JSONObject();
        Json.put(params, "dklb", dklb);
        JSONObject payload = new JSONObject();
        Json.put(payload, "paramsData", params);
        return post("/qxj-padkglxx/queryKqDkbc", payload);
    }

    @Override
    public JSONObject checkLocation(double jd, double wd, String dklb) throws IOException {
        JSONObject params = new JSONObject();
        Json.put(params, "jd", jd);
        Json.put(params, "wd", wd);
        Json.put(params, "dklb", dklb);
        JSONObject payload = new JSONObject();
        Json.put(payload, "paramsData", params);
        return post("/qxj-padkglxx/jcqqwzsjsfndk", payload);
    }

    /** 旧调用入口：不带新协议票据字段。 */
    public JSONObject submitDk(double jd, double wd, String dkbc, String dkdz) throws IOException {
        return submitDk(jd, wd, dkbc, dkdz, null);
    }

    @Override
    public JSONObject submitDk(double jd, double wd, String dkbc, String dkdz, JSONObject ticket)
            throws IOException {
        JSONObject payload = new JSONObject();
        Json.put(payload, "jd", jd);
        Json.put(payload, "wd", wd);
        Json.put(payload, "dkbc", dkbc == null ? "" : dkbc);
        Json.put(payload, "dkdz", dkdz == null ? "" : dkdz);
        if (ticket != null) {
            // 2026-12 起学校新增字段：一次性 dkNonce + 服务器时间校准的定位时间戳 dwsj 等。
            String nonce = Json.str(ticket.opt("dkNonce"));
            if (!nonce.isEmpty()) {
                Json.put(payload, "dkNonce", nonce);
            }
            long dwsj = ticket.optLong("dwsj", 0L);
            if (dwsj > 0L) {
                Json.put(payload, "dwsj", dwsj);
            }
            Double accuracy = Json.toDouble(ticket.opt("accuracy"));
            if (accuracy != null) {
                Json.put(payload, "accuracy", accuracy);
            }
            String dwly = Json.str(ticket.opt("dwly"));
            if (!dwly.isEmpty()) {
                Json.put(payload, "dwly", dwly);
            }
            String wxCode = Json.str(ticket.opt("wxCode"));
            if (!wxCode.isEmpty()) {
                Json.put(payload, "wxCode", wxCode);
            }
        }
        Json.put(payload, "smsy", "");
        Json.put(payload, "smfj", "");
        Json.put(payload, "sfwcdk", 0);
        return post("/qxj-padkglxx/xspadk", payload);
    }

    @Override
    public JSONObject monthStats(String rq, String dklb) throws IOException {
        JSONObject params = new JSONObject();
        Json.put(params, "rq", rq);
        Json.put(params, "dklb", dklb);
        JSONObject payload = new JSONObject();
        Json.put(payload, "paramsData", params);
        return post("/qxj-padkglxx/queryPadkKqAyListByXh", payload);
    }

    /** 最近一次业务接口的请求诊断（脱敏，用于排查 400/401）。 */
    public String lastDiagnostics = "";

    /** 报文格式：0=小写hex 1=大写hex 2=base64 3=明文 JSON。探测成功后进程内复用。 */
    private static volatile int preferredFormat = 0;
    private static final String[] FORMAT_NAMES = {"hex", "HEX", "base64", "plain"};

    private JSONObject post(String path, JSONObject payload) throws IOException {
        String plain = payload.toString();
        StringBuilder diag = new StringBuilder();
        diag.append("path=").append(path)
                .append(" casualLen=").append(casual == null ? 0 : casual.length())
                .append(" tokenLen=").append(token == null ? 0 : token.length());

        int first = preferredFormat;
        JSONObject lastBusiness = null;
        for (int step = 0; step < FORMAT_NAMES.length; step++) {
            int format = (first + step) % FORMAT_NAMES.length;
            String body = encode(plain, format);
            if (body.isEmpty()) {
                continue;
            }
            HttpResult response = session.postRaw(API_QXJ + path, body, headers());
            JSONObject parsed = Json.parseObject(response.body);
            diag.append(" | ").append(FORMAT_NAMES[format])
                    .append(" status=").append(response.status);
            boolean business = parsed != null && parsed.has("code")
                    && !isHttpErrorBody(parsed);
            if (business) {
                if (preferredFormat != format) {
                    preferredFormat = format;
                    diag.append("（采用该格式）");
                }
                lastDiagnostics = step == 0 ? "" : diag.toString();
                return parsed;
            }
            if (parsed != null && isHttpErrorBody(parsed)) {
                diag.append(" ").append(Json.truncate(response.body, 60));
            }
            if (parsed != null && parsed.has("code")) {
                lastBusiness = parsed;
            }
        }

        lastDiagnostics = diag.toString();
        if (lastBusiness != null) {
            return lastBusiness;
        }
        JSONObject fallback = new JSONObject();
        Json.put(fallback, "code", "HTTP 400");
        Json.put(fallback, "message", "接口未接受请求\n诊断：" + diag);
        Json.put(fallback, "data", JSONObject.NULL);
        return fallback;
    }

    /** 按格式编码报文体。 */
    private String encode(String plain, int format) {
        switch (format) {
            case 1: {
                String hex = Crypto.desEncryptHex(plain, casual);
                return hex == null ? "" : hex.toUpperCase(java.util.Locale.ROOT);
            }
            case 2:
                return Crypto.desEncryptBase64(plain, casual);
            case 3:
                return plain;
            case 0:
            default:
                return Crypto.desEncryptHex(plain, casual);
        }
    }

    /** Spring 默认错误页（timestamp/status/error/path）不是业务响应。 */
    private static boolean isHttpErrorBody(JSONObject json) {
        return json.has("timestamp") && json.has("status") && json.has("path");
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("content-type", "application/json; charset=utf-8");
        headers.put("deviceType", "4");
        headers.put("Authorization", token == null ? "" : token);
        headers.put("token", token == null ? "" : token);
        headers.put("AppCode", APP_CODE);
        return headers;
    }

    private static String firstMatch(String text, String singlePattern, String doublePattern) {
        Matcher matcher = Pattern.compile(singlePattern).matcher(text);
        if (matcher.find()) {
            return matcher.group(1);
        }
        matcher = Pattern.compile(doublePattern).matcher(text);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    private static String doubleUrlEncode(String value) {
        return CasClient.percentEncode(CasClient.percentEncode(value));
    }
}
