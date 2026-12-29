package com.csu.dk.core;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;

import org.json.JSONArray;
import org.json.JSONObject;

/** 打卡流程（对应 Python checkin.py）。 */
public final class Checkin {
    public interface PasswordProvider {
        String getPassword();
    }

    public static final class Result {
        public final Outcome outcome;
        public final JSONObject state;

        public Result(Outcome outcome, JSONObject state) {
            this.outcome = outcome;
            this.state = state;
        }
    }

    public static final String OK_CODE = "200";
    public static final String NO_TASK_CODE = "331";
    public static final Set<String> BUSINESS_CODES =
            new HashSet<String>(Arrays.asList(OK_CODE, NO_TASK_CODE));
    public static final Set<String> AUTH_CODES =
            new HashSet<String>(Arrays.asList("401", "403"));

    /**
     * 是否需要重新登录后重试。
     *
     * <p>除了业务层的 401/403，网关层直接拒绝（HTTP 400/401/403/415）时也重试一次：
     * 典型原因是本地缓存的 token/casual 与服务端会话映射失效，重新走一次
     * {@code login-other} 会重新登记 casual，加密报文才能被解出来。
     */
    /** 业务提示里含「未登陆 / 未登录 / 登录失效 / 未授权」时同样需要重新登录。 */
    static boolean isAuthMessage(String message) {
        if (message == null || message.isEmpty()) {
            return false;
        }
        String text = message.toLowerCase(java.util.Locale.ROOT);
        return text.contains("未登陆") || text.contains("未登录")
                || text.contains("登录失效") || text.contains("未授权")
                || text.contains("not login") || text.contains("unauthorized");
    }

    static boolean isAuthLikeCode(String code) {
        if (code == null || code.isEmpty()) {
            return false;
        }
        if (AUTH_CODES.contains(code)) {
            return true;
        }
        String upper = code.toUpperCase(java.util.Locale.ROOT);
        return upper.startsWith("HTTP 400") || upper.startsWith("HTTP 401")
                || upper.startsWith("HTTP 403") || upper.startsWith("HTTP 415");
    }

    public static final double JITTER_METERS = 30.0;
    public static final int JITTER_ATTEMPTS = 2;
    /** 新协议兜底参数：定位精度（米）。 */
    public static final double TICKET_ACCURACY = 20.0;
    /** 新协议兜底参数：定位来源（对应 H5 的 locationSource）。 */
    public static final String TICKET_DWLY = "h5";
    private static final long NO_SERVER_OFFSET = Long.MIN_VALUE;
    /** 复核延时（秒）；测试可替换为 {0} 以加速。 */
    public static int[] VERIFY_DELAYS = {0, 2, 5};
    public static final String OTHER_DEFAULT_DKDZ = "长沙市";

    private static final TimeZone SHANGHAI_TZ = TimeZone.getTimeZone("GMT+8");
    private static final Random RANDOM = new Random();

    private Checkin() {
    }

    /** 对应 checkin.run()。state 为可变 JSONObject（键 token/casual/cookies/jd/wd/dkdz/lx/dksjfw）。 */
    public static Result run(String username, String password, JSONObject state,
                             boolean statusOnly, double jitterMeters,
                             ZhxgApi client, PasswordProvider passwordProvider,
                             Buildings buildings) throws java.io.IOException {
        JSONObject current = copyState(state);
        ZhxgApi api = client;

        String dklb = dklbForType(current.opt("lx"));
        if (!hasToken(api, current)) {
            waitForLoginSlot(username);
            loginWithFallback(api, username, password, passwordProvider);
            persistClient(current, api);
        }

        JSONObject response = new JSONObject();
        String code = "";
        long statusObservedAt = 0L;
        for (int attempt = 0; attempt < 2; attempt++) {
            QueryResult queried = queryStatus(api, dklb, current);
            response = queried.response;
            dklb = queried.dklb;
            statusObservedAt = queried.observedAt;
            code = Json.str(response.opt("code"));
            if (BUSINESS_CODES.contains(code)) {
                break;
            }
            boolean authLike = isAuthLikeCode(code)
                    || isAuthMessage(Json.str(response.opt("message")));
            if (!authLike || attempt == 1) {
                break;
            }
            waitForLoginSlot(username);
            loginWithFallback(api, username, password, passwordProvider);
            persistClient(current, api);
        }

        if (NO_TASK_CODE.equals(code)) {
            return new Result(new Outcome("no_task", "今日无需打卡", null, "",
                    Json.str(current.opt("dkdz"))), current);
        }
        if (!OK_CODE.equals(code)) {
            String detail = Json.str(response.opt("message"));
            if (detail.isEmpty()) {
                detail = response.toString();
            }
            if (detail.contains("操作太快") || detail.contains("频繁")) {
                // 限流不是打卡失败：提示稍后重试即可（新版本已自动等待，这里只做兜底文案）
                detail = "请求过于频繁，已暂停本次登录以保护账号；稍后重试即可";
            }
            return new Result(new Outcome("failed",
                    "业务接口返回异常：" + Json.truncate(detail, 320), null, "",
                    Json.str(current.opt("dkdz"))), current);
        }

        // 保存一份状态接口原始返回：出问题时能看清服务端到底返回了什么
        Json.put(current, "last_resp", Json.truncate(response.toString(), 900));
        JSONObject data = response.optJSONObject("data");
        if (data == null) {
            data = new JSONObject();
        }
        // 服务器时间偏移：状态接口返回的 fwqsj 是服务器当前毫秒时间戳。
        long serverOffset = NO_SERVER_OFFSET;
        Double fwqsj = Json.toDouble(data.opt("fwqsj"));
        if (fwqsj != null && fwqsj.doubleValue() > 0 && statusObservedAt > 0) {
            serverOffset = fwqsj.longValue() - statusObservedAt;
        }
        String window = Json.str(data.opt("dksjfw"));
        if (window.isEmpty()) {
            window = Json.str(current.opt("dksjfw"));
        }
        if (!window.isEmpty()) {
            Json.put(current, "dksjfw", window);
        }
        if (data.has("lx") && !data.isNull("lx") && !Json.str(data.opt("lx")).isEmpty()) {
            Json.put(current, "lx", Json.str(data.opt("lx")));
        }
        persistClient(current, api);

        if (Json.truthy(data.opt("sfydk"))) {
            String dksj = data.isNull("dksj") ? null : Json.str(data.opt("dksj"));
            return new Result(new Outcome("skipped",
                    "今日已打卡（" + (dksj == null || dksj.isEmpty() ? "—" : dksj) + "）", dksj,
                    window, Json.str(current.opt("dkdz"))), current);
        }

        if (!Json.truthy(data.opt("kdk"))) {
            String reason = Json.str(data.opt("bkyy"));
            if (reason.isEmpty()) {
                reason = "未知原因";
            }
            String normalized = reason.trim();
            int cut = normalized.length();
            while (cut > 0) {
                char last = normalized.charAt(cut - 1);
                if (last == '。' || last == '！' || last == '!') {
                    cut--;
                } else {
                    break;
                }
            }
            normalized = normalized.substring(0, cut);
            if ("您无需打卡".equals(normalized) || "无需打卡".equals(normalized)) {
                return new Result(new Outcome("no_task", "今日无需打卡", null, window,
                        Json.str(current.opt("dkdz"))), current);
            }
            String status = outsideWindow(data) ? "waiting" : "failed";
            return new Result(new Outcome(status, "当前不可打卡：" + reason, null, window,
                    Json.str(current.opt("dkdz"))), current);
        }

        if (statusOnly) {
            return new Result(new Outcome("waiting", "今日尚未打卡，当前处于可打卡时段", null, window,
                    Json.str(current.opt("dkdz"))), current);
        }

        String lx = Json.str(data.opt("lx"));
        if (lx.isEmpty()) {
            lx = Json.str(current.opt("lx"));
        }
        if ("3".equals(lx)) {
            double[] coord = coordsFrom(current);
            if (coord == null) {
                coord = buildings.base();
            }
            Json.put(current, "jd", coord[0]);
            Json.put(current, "wd", coord[1]);
            double[] target = jitterMeters > 0
                    ? Buildings.scatter(coord, jitterMeters, RANDOM) : coord;
            String name = recentDz(api);
            if (name.isEmpty()) {
                name = Json.str(current.opt("dkdz"));
            }
            if (name.isEmpty()) {
                name = OTHER_DEFAULT_DKDZ;
            }
            return new Result(submitAt(api, data, dklb, target, name, window, serverOffset), current);
        }

        double[] cached = coordsFrom(current);
        JSONObject location = new JSONObject();
        if (cached != null) {
            JSONObject responseLocation = api.checkLocation(cached[0], cached[1], dklb);
            JSONObject locatedData = responseLocation == null
                    ? null : responseLocation.optJSONObject("data");
            if (locatedData != null) {
                location = locatedData;
            }
        }
        double[] coord = cached != null && Json.truthy(location.opt("canDk")) ? cached : null;
        double[] saveCoord = coord;
        if (coord == null) {
            Buildings.Located found = buildings.forStudent(api,
                    Json.str(current.opt("dkdz")), dklb);
            coord = found.coord;
            String schoolName = found.name;
            location = found.verdict == null ? new JSONObject() : found.verdict;
            saveCoord = "base_accepted".equals(found.source) ? null : coord;
            if (!schoolName.isEmpty()) {
                Json.put(current, "dkdz", schoolName);
            }
        }
        String yxMc = Json.str(location.opt("yxMc"));
        if (!yxMc.isEmpty()) {
            Json.put(current, "dkdz", yxMc);
        }
        if (saveCoord != null) {
            Json.put(current, "jd", saveCoord[0]);
            Json.put(current, "wd", saveCoord[1]);
        }

        if (coord == null || !Json.truthy(location.opt("canDk"))) {
            Object distanceValue = location.opt("pcMi");
            String distanceText = distanceValue == null || distanceValue == JSONObject.NULL
                    ? "?" : String.valueOf(distanceValue);
            String reason = Json.str(location.opt("msg"));
            if (reason.isEmpty()) {
                reason = Json.str(location.opt("reason"));
            }
            if (reason.isEmpty()) {
                reason = "—";
            }
            String yxName = yxMc.isEmpty() ? "?" : yxMc;
            String message = "位置校验未通过：" + reason
                    + "（距 " + yxName + " " + distanceText + " 米）";
            if ("2".equals(lx)) {
                message += "；留校学生外出时请在学校 App 申请外出打卡";
            }
            return new Result(new Outcome("failed", message, null, window,
                    Json.str(current.opt("dkdz"))), current);
        }

        double[] target = jitterCoord(api, coord, dklb, jitterMeters);
        String name = yxMc;
        if (name.isEmpty()) {
            name = Json.str(current.opt("dkdz"));
        }
        return new Result(submitAt(api, data, dklb, target, name, window, serverOffset), current);
    }

    private static final class QueryResult {
        final JSONObject response;
        final String dklb;
        /** 收到该响应的本机时刻（毫秒），用于对齐服务器时间 fwqsj。 */
        final long observedAt;

        QueryResult(JSONObject response, String dklb, long observedAt) {
            this.response = response == null ? new JSONObject() : response;
            this.dklb = dklb;
            this.observedAt = observedAt;
        }
    }

    private static final class Confirm {
        final boolean ok;
        final String dksj;

        Confirm(boolean ok, String dksj) {
            this.ok = ok;
            this.dksj = dksj;
        }
    }

    private static JSONObject copyState(JSONObject state) {
        JSONObject copy = new JSONObject();
        if (state != null) {
            Iterator<String> keys = state.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Json.put(copy, key, state.opt(key));
            }
        }
        return copy;
    }

    private static boolean hasToken(ZhxgApi client, JSONObject state) {
        if (client instanceof ZhxgClient) {
            String token = ((ZhxgClient) client).getToken();
            return token != null && !token.isEmpty();
        }
        return !Json.str(state.opt("token")).isEmpty();
    }

    private static void persistClient(JSONObject state, ZhxgApi client) {
        if (!(client instanceof ZhxgClient)) {
            return;
        }
        ZhxgClient zhxg = (ZhxgClient) client;
        String token = zhxg.getToken();
        Json.put(state, "token", token == null ? JSONObject.NULL : token);
        Json.put(state, "casual", zhxg.getCasual());
        Json.put(state, "cookies", zhxg.exportCookies());
    }

    /**
     * 等待限流窗口后再登录；若处于失败冷却或等待过久，则抛出说明性异常，
     * 由上层转成「请稍后再试」而不是把重试失败当成打卡失败。
     */
    private static void waitForLoginSlot(String username) throws java.io.IOException {
        long cooldown = com.csu.dk.core.CasGuard.remainingCooldown(username);
        if (cooldown > 0L) {
            throw new java.io.IOException("账号保护中：" + com.csu.dk.core.LoginGuard.describe(cooldown) + "后可再试（此前登录失败次数过多）");
        }
        if (!com.csu.dk.core.CasGuard.waitForSlot(username, 20_000L)) {
            throw new java.io.IOException("请求过于频繁：为保护账号已暂停本次登录，请稍后重试");
        }
    }

    private static void loginWithFallback(ZhxgApi client, String username, String password,
                                         PasswordProvider passwordProvider) throws IOException {
        if (client.hasLoginCookie()) {
            try {
                client.login(username, null);
                return;
            } catch (CasClient.PasswordRequiredException ignored) {
                // 继续用密码登录
            }
        }
        String actualPassword = password;
        if (actualPassword == null || actualPassword.isEmpty()) {
            if (passwordProvider != null) {
                actualPassword = passwordProvider.getPassword();
            }
        }
        client.login(username, actualPassword);
    }

    private static QueryResult queryStatus(ZhxgApi client, String dklb, JSONObject state)
            throws IOException {
        JSONObject response = client.dkStatus(dklb);
        long observedAt = System.currentTimeMillis();
        if (response == null) {
            response = new JSONObject();
        }
        String code = Json.str(response.opt("code"));
        if (AUTH_CODES.contains(code)) {
            return new QueryResult(response, dklb, observedAt);
        }
        JSONObject data = response.optJSONObject("data");
        if (data == null) {
            data = new JSONObject();
        }
        String lx = Json.str(data.opt("lx"));
        if (!lx.isEmpty()) {
            Json.put(state, "lx", lx);
        }
        String expected = lx.isEmpty() ? dklb : dklbForType(lx);
        if (!expected.equals(dklb)) {
            JSONObject switched = client.dkStatus(expected);
            long switchedAt = System.currentTimeMillis();
            return new QueryResult(switched, expected, switchedAt);
        }
        if (!BUSINESS_CODES.contains(code)) {
            String alternate = "PA".equals(dklb) ? "LX" : "PA";
            JSONObject fallback = client.dkStatus(alternate);
            long fallbackAt = System.currentTimeMillis();
            if (fallback == null) {
                fallback = new JSONObject();
            }
            String fallbackCode = Json.str(fallback.opt("code"));
            if (BUSINESS_CODES.contains(fallbackCode) || AUTH_CODES.contains(fallbackCode)) {
                return new QueryResult(fallback, alternate, fallbackAt);
            }
        }
        return new QueryResult(response, dklb, observedAt);
    }

    private static boolean outsideWindow(JSONObject data) {
        String reason = Json.str(data.opt("bkyy"));
        if (Json.truthy(data.opt("kdk"))) {
            return false;
        }
        return reason.contains("未到") || reason.contains("不在打卡时间")
                || reason.contains("不在时间段");
    }

    private static double[] coordsFrom(JSONObject state) {
        Object jd = state.opt("jd");
        Object wd = state.opt("wd");
        if (jd == null || jd == JSONObject.NULL || wd == null || wd == JSONObject.NULL) {
            return null;
        }
        Double longitude = Json.toDouble(jd);
        Double latitude = Json.toDouble(wd);
        if (longitude == null || latitude == null) {
            return null;
        }
        return new double[]{longitude.doubleValue(), latitude.doubleValue()};
    }

    private static String dklbForType(Object lx) {
        return "2".equals(Json.str(lx)) ? "LX" : "PA";
    }

    private static double[] jitterCoord(ZhxgApi client, double[] coord, String dklb,
                                        double radius) {
        if (radius <= 0) {
            return coord;
        }
        for (int attempt = 0; attempt < JITTER_ATTEMPTS; attempt++) {
            double[] point = Buildings.scatter(coord, radius, RANDOM);
            try {
                JSONObject judged = Buildings.verdict(client, point, dklb);
                if (Json.truthy(judged.opt("canDk"))) {
                    return point;
                }
            } catch (Exception ignored) {
                // 本次抖动判定失败，继续重试
            }
        }
        return coord;
    }

    private static String recentDz(ZhxgApi client) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setTimeZone(SHANGHAI_TZ);
            String today = format.format(new Date());
            JSONObject response = client.monthStats(today, "PA");
            if (response == null || !OK_CODE.equals(Json.str(response.opt("code")))) {
                return "";
            }
            JSONObject data = response.optJSONObject("data");
            JSONArray rows = data == null ? null : data.optJSONArray("bykq");
            if (rows == null) {
                return "";
            }
            String monthStart = today.substring(0, 7) + "-01";
            String bestRq = null;
            String bestDz = null;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                String dz = Json.str(row.opt("dz"));
                if (dz.isEmpty()) {
                    continue;
                }
                String rq = Json.str(row.opt("rq"));
                if (monthStart.compareTo(rq) > 0 || rq.compareTo(today) > 0) {
                    continue;
                }
                if (bestRq == null || rq.compareTo(bestRq) > 0) {
                    bestRq = rq;
                    bestDz = dz;
                }
            }
            return bestDz == null ? "" : bestDz;
        } catch (Exception e) {
            return "";
        }
    }

    private static Confirm confirmSubmit(ZhxgApi client, String dklb) {
        for (int delay : VERIFY_DELAYS) {
            if (delay > 0) {
                try {
                    Thread.sleep(delay * 1000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            JSONObject response;
            try {
                response = client.dkStatus(dklb);
            } catch (Exception e) {
                continue;
            }
            if (response == null) {
                continue;
            }
            if (OK_CODE.equals(Json.str(response.opt("code")))) {
                JSONObject data = response.optJSONObject("data");
                if (data == null) {
                    data = new JSONObject();
                }
                if (Json.truthy(data.opt("sfydk"))) {
                    String dksj = data.isNull("dksj") ? null : Json.str(data.opt("dksj"));
                    return new Confirm(true, dksj);
                }
            }
        }
        return new Confirm(false, null);
    }

    private static Outcome submitAt(ZhxgApi client, JSONObject data, String dklb,
                                    double[] coord, String name, String window, long serverOffset)
            throws IOException {
        // 2026-12 学校新协议：提交时必须回带状态接口下发的一次性 dkNonce，
        // 并用 fwqsj 对齐服务器时间后给出定位时间戳 dwsj；缺 dkNonce 会返回
        // 「请刷新页面后重新打卡」。
        JSONObject ticket = new JSONObject();
        String nonce = Json.str(data.opt("dkNonce"));
        if (!nonce.isEmpty()) {
            Json.put(ticket, "dkNonce", nonce);
        }
        if (serverOffset != NO_SERVER_OFFSET) {
            Json.put(ticket, "dwsj", System.currentTimeMillis() + serverOffset);
        }
        Json.put(ticket, "accuracy", TICKET_ACCURACY);
        Json.put(ticket, "dwly", TICKET_DWLY);
        JSONObject result = client.submitDk(coord[0], coord[1],
                Json.str(data.opt("dkbc")), name == null ? "" : name, ticket);
        if (result == null) {
            result = new JSONObject();
        }
        if (!OK_CODE.equals(Json.str(result.opt("code")))) {
            String message = Json.str(result.opt("message"));
            if (message.isEmpty()) {
                message = Json.truncate(result.toString(), 160);
            }
            return new Outcome("failed", "提交失败：" + message, null, window, name);
        }
        Confirm confirmed = confirmSubmit(client, dklb);
        if (confirmed.ok) {
            String dksjText = confirmed.dksj == null || confirmed.dksj.isEmpty()
                    ? "已确认" : confirmed.dksj;
            return new Outcome("success", "打卡成功（" + dksjText + "）",
                    confirmed.dksj, window, name);
        }
        return new Outcome("failed",
                "提交已返回成功，但复核尚未查到已打卡记录，请稍后点击「查询状态」确认",
                null, window, name);
    }
}
