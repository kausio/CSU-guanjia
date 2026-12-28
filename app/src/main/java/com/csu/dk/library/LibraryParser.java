package com.csu.dk.library;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 图书馆 OPAC（汇文）借阅接口解析。
 *
 * <p>鉴权只需两个请求头：{@code jwtOpacAuth: <JWT>} 与 {@code groupCode: <组代码>}（可从 JWT 载荷解出）。
 * 接口：
 * <ul>
 *   <li>{@code GET  /find/userInfo/getUserInfo} → 用户信息</li>
 *   <li>{@code POST /find/loanInfo/loanList} body {@code {"page":1,"rows":20}} → 当前借阅 + 可借额度</li>
 * </ul>
 */
public final class LibraryParser {

    /** 借阅记录。 */
    public static final class Loan {
        public final String title;
        public final String author;
        public final String barcode;
        public final String loanDate;
        public final String dueDate;
        public final int renewCount;
        public final String location;

        public Loan(String title, String author, String barcode, String loanDate,
                    String dueDate, int renewCount, String location) {
            this.title = title == null ? "" : title;
            this.author = author == null ? "" : author;
            this.barcode = barcode == null ? "" : barcode;
            this.loanDate = loanDate == null ? "" : loanDate;
            this.dueDate = dueDate == null ? "" : dueDate;
            this.renewCount = renewCount;
            this.location = location == null ? "" : location;
        }

        /** 距到期还有几天（负数表示已逾期）；无法计算返回 null。 */
        public Integer daysLeft() {
            long due = parseDate(dueDate);
            if (due <= 0) {
                return null;
            }
            long today = todayStart();
            return (int) Math.round((due - today) / 86400000.0);
        }
    }

    /** 借阅列表结果。 */
    public static final class Result {
        public final boolean ok;
        public final String message;
        public final int quota;
        public final int total;
        public final List<Loan> loans;

        public Result(boolean ok, String message, int quota, int total, List<Loan> loans) {
            this.ok = ok;
            this.message = message == null ? "" : message;
            this.quota = quota;
            this.total = total;
            this.loans = loans == null ? new ArrayList<Loan>() : loans;
        }
    }

    /** 从粘贴内容解析出的鉴权信息。 */
    public static final class Auth {
        public final String jwt;
        public final String groupCode;

        public Auth(String jwt, String groupCode) {
            this.jwt = jwt == null ? "" : jwt;
            this.groupCode = groupCode == null ? "" : groupCode;
        }

        public boolean valid() {
            return !jwt.isEmpty() && !groupCode.isEmpty();
        }
    }

    private static final Pattern JWT_HEADER = Pattern.compile(
            "jwtOpacAuth\\s*[:=]\\s*['\"]?([A-Za-z0-9_\\-\\.]+)");
    private static final Pattern GROUP_HEADER = Pattern.compile(
            "(?i)groupCode\\s*[:=]\\s*['\"]?([A-Za-z0-9_\\-]+)");
    private static final Pattern GROUP_IN_JWT = Pattern.compile("\"groupCode\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern BARE_JWT = Pattern.compile("^[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+$");

    private LibraryParser() {
    }

    /** 解析用户粘贴的 cURL / 请求头 / 裸 JWT，取出 JWT 与 groupCode。 */
    public static Auth parseAuth(String input) {
        if (input == null) {
            return new Auth("", "");
        }
        String text = input.trim();
        if (text.isEmpty()) {
            return new Auth("", "");
        }
        String jwt = "";
        Matcher jwtMatcher = JWT_HEADER.matcher(text);
        if (jwtMatcher.find()) {
            jwt = jwtMatcher.group(1);
        } else if (BARE_JWT.matcher(text).matches()) {
            jwt = text;
        }
        String group = "";
        Matcher groupMatcher = GROUP_HEADER.matcher(text);
        if (groupMatcher.find()) {
            group = groupMatcher.group(1);
        }
        String fromJwt = groupFromJwt(jwt);
        if (fromJwt.isEmpty()) {
            fromJwt = groupFromJwt(text);
        }
        if (!fromJwt.isEmpty()) {
            group = fromJwt;
        }
        return new Auth(jwt, group);
    }

    /** 从 JWT 载荷（base64url JSON）里取 groupCode。 */
    public static String groupFromJwt(String jwt) {
        if (jwt == null) {
            return "";
        }
        String[] parts = jwt.split("\\.");
        if (parts.length < 2) {
            String text = jwt;
            Matcher matcher = GROUP_IN_JWT.matcher(text);
            return matcher.find() ? matcher.group(1) : "";
        }
        try {
            String payload = new String(Base64Url.decode(parts[1]), "UTF-8");
            Matcher matcher = GROUP_IN_JWT.matcher(payload);
            return matcher.find() ? matcher.group(1) : "";
        } catch (Exception error) {
            return "";
        }
    }

    public static Result parseLoans(String json) {
        JSONObject root = parseObject(json);
        if (root == null) {
            return new Result(false, "接口返回异常", 0, 0, null);
        }
        if (!root.optBoolean("success", false)) {
            return new Result(false, root.optString("message", "查询失败"), 0, 0, null);
        }
        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            return new Result(false, "接口未返回借阅数据", 0, 0, null);
        }
        int quota = data.optInt("loanNum", 0);
        int total = data.optInt("numFound", 0);
        List<Loan> loans = new ArrayList<Loan>();
        JSONArray rows = data.optJSONArray("searchResult");
        if (rows != null) {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject item = rows.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                loans.add(new Loan(
                        first(item, "title", "bookName", "name", "marcName"),
                        first(item, "author", "bookAuthor", "responsibility"),
                        first(item, "barcode", "barCode", "bookBarcode", "copyCode"),
                        first(item, "loanDate", "borrowDate", "loanTime"),
                        first(item, "returnDate", "dueDate", "shouldReturnDate", "endDate"),
                        item.optInt("renewCount", item.optInt("renewNum", 0)),
                        first(item, "location", "currLocation", "place")));
            }
        }
        return new Result(true, "", quota, total, loans);
    }

    /** 用户信息：姓名（服务端已掩码）与学号。 */
    public static String[] parseUser(String json) {
        String[] result = {"", ""};
        JSONObject root = parseObject(json);
        JSONObject data = root == null ? null : root.optJSONObject("data");
        JSONObject user = data == null ? null : data.optJSONObject("user");
        if (user == null) {
            return result;
        }
        result[0] = user.optString("name", "");
        result[1] = user.optString("primaryId", "");
        return result;
    }

    private static String first(JSONObject item, String... keys) {
        for (String key : keys) {
            String value = item.optString(key, "");
            if (value != null && !value.isEmpty() && !"null".equals(value)) {
                return value;
            }
        }
        return "";
    }

    private static JSONObject parseObject(String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(json.trim());
        } catch (Exception error) {
            return null;
        }
    }

    private static long todayStart() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    /** 解析 "2026-12-20" / "2026-12-20 10:00:00" / "2026/12/20"。 */
    public static long parseDate(String text) {
        if (text == null || text.trim().length() < 8) {
            return 0L;
        }
        String value = text.trim().replace('/', '-').replace('.', '-');
        String[] datePart = value.split(" ")[0].split("-");
        if (datePart.length < 3) {
            return 0L;
        }
        try {
            int year = Integer.parseInt(datePart[0]);
            int month = Integer.parseInt(datePart[1]);
            int day = Integer.parseInt(datePart[2]);
            Calendar calendar = Calendar.getInstance();
            calendar.set(year, month - 1, day, 0, 0, 0);
            calendar.set(Calendar.MILLISECOND, 0);
            return calendar.getTimeInMillis();
        } catch (NumberFormatException error) {
            return 0L;
        }
    }

    /** Base64URL 解码（避免依赖 API 26+ 的 java.util.Base64）。 */
    static final class Base64Url {
        private static final String ALPHABET =
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

        private Base64Url() {
        }

        static byte[] decode(String input) {
            String text = input.replace('+', '-').replace('/', '_');
            int padding = text.length() % 4;
            if (padding > 0) {
                StringBuilder builder = new StringBuilder(text);
                for (int i = 0; i < 4 - padding; i++) {
                    builder.append('=');
                }
                text = builder.toString();
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            int buffer = 0;
            int bits = 0;
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                if (ch == '=') {
                    break;
                }
                int value = ALPHABET.indexOf(ch);
                if (value < 0) {
                    throw new IllegalArgumentException("非法 base64url 字符");
                }
                buffer = (buffer << 6) | value;
                bits += 6;
                if (bits >= 8) {
                    bits -= 8;
                    out.write((buffer >> bits) & 0xFF);
                }
            }
            return out.toByteArray();
        }
    }
}