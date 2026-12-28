package com.csu.dk.mail;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 校园邮箱（Coremail XT5）接口解析。
 *
 * <p>接口：{@code POST https://mail.csu.edu.cn/coremail/s?sid=<sid>&func=<func>}
 * <ul>
 *   <li>{@code mbox:getAllFolders} body {@code stats=true&threads=false} → 文件夹与未读数</li>
 *   <li>{@code mbox:listMessages} body {@code fid=1&start=0&limit=20&order=date&desc=true} → 邮件列表</li>
 *   <li>{@code mbox:readMessage} body {@code mid=<id>&mode=html} → 邮件详情（含正文）</li>
 * </ul>
 */
public final class MailParser {

    /** 邮箱文件夹。 */
    public static final class Folder {
        public final int id;
        public final String name;
        public final int messageCount;
        public final int unreadCount;

        public Folder(int id, String name, int messageCount, int unreadCount) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.messageCount = messageCount;
            this.unreadCount = unreadCount;
        }
    }

    /** 邮件列表项。 */
    public static final class Message {
        public final String id;
        public final String from;
        public final String subject;
        public final String date;
        public final boolean read;

        public Message(String id, String from, String subject, String date, boolean read) {
            this.id = id == null ? "" : id;
            this.from = from == null ? "" : from;
            this.subject = subject == null ? "" : subject;
            this.date = date == null ? "" : date;
            this.read = read;
        }

        /** 只保留发件人显示名/地址中的可读部分。 */
        public String shortFrom() {
            int lt = from.indexOf('<');
            if (lt > 0) {
                return from.substring(0, lt).trim().replace("\"", "");
            }
            return from;
        }
    }

    /** 邮件详情。 */
    public static final class Body {
        public final String subject;
        public final String from;
        public final String to;
        public final String date;
        public final String content;
        public final boolean html;

        public Body(String subject, String from, String to, String date, String content, boolean html) {
            this.subject = subject == null ? "" : subject;
            this.from = from == null ? "" : from;
            this.to = to == null ? "" : to;
            this.date = date == null ? "" : date;
            this.content = content == null ? "" : content;
            this.html = html;
        }
    }

    private MailParser() {
    }

    public static boolean isOk(String json) {
        JSONObject root = parseObject(json);
        return root != null && "S_OK".equals(root.optString("code", ""));
    }

    public static String errorCode(String json) {
        JSONObject root = parseObject(json);
        if (root == null) {
            return "接口返回异常";
        }
        String code = root.optString("code", "");
        if (code.isEmpty()) {
            return "接口返回异常";
        }
        if ("FA_SECURITY".equals(code) || "FA_INVALID_SESSION".equals(code)) {
            return "登录已失效，请重新登录";
        }
        if ("FA_INVALID_PARAM".equals(code)) {
            return "邮箱接口参数异常";
        }
        return code;
    }

    public static List<Folder> parseFolders(String json) {
        List<Folder> result = new ArrayList<Folder>();
        JSONObject root = parseObject(json);
        JSONArray folders = root == null ? null : root.optJSONArray("var");
        if (folders == null) {
            return result;
        }
        for (int i = 0; i < folders.length(); i++) {
            JSONObject folder = folders.optJSONObject(i);
            if (folder == null) {
                continue;
            }
            JSONObject stats = folder.optJSONObject("stats");
            result.add(new Folder(folder.optInt("id", 0),
                    folder.optString("name", ""),
                    stats == null ? 0 : stats.optInt("messageCount", 0),
                    stats == null ? 0 : stats.optInt("unreadMessageCount", 0)));
        }
        return result;
    }

    public static List<Message> parseMessages(String json) {
        List<Message> result = new ArrayList<Message>();
        JSONObject root = parseObject(json);
        JSONArray messages = root == null ? null : root.optJSONArray("var");
        if (messages == null) {
            return result;
        }
        for (int i = 0; i < messages.length(); i++) {
            JSONObject item = messages.optJSONObject(i);
            if (item == null) {
                continue;
            }
            JSONObject flags = item.optJSONObject("flags");
            boolean read = flags != null && flags.optBoolean("read", false);
            String date = item.optString("receivedDate", "");
            if (date.isEmpty()) {
                date = item.optString("sentDate", "");
            }
            result.add(new Message(item.optString("id", ""),
                    item.optString("from", ""),
                    item.optString("subject", ""),
                    date, read));
        }
        return result;
    }

    /** 邮件列表响应里的总封数（Coremail 返回 {@code "total":N}）；读不到返回 0。 */
    public static int totalOf(String json) {
        JSONObject root = parseObject(json);
        if (root == null) {
            return 0;
        }
        int total = root.optInt("total", 0);
        if (total <= 0) {
            total = root.optInt("totalMessageCount", 0);
        }
        return total;
    }
    public static Body parseBody(String json) {
        JSONObject root = parseObject(json);
        JSONObject data = root == null ? null : root.optJSONObject("var");
        if (data == null) {
            return null;
        }
        String content = data.optString("content", "");
        boolean html = true;
        if (content.isEmpty()) {
            content = data.optString("text", "");
            html = false;
        }
        if (content.isEmpty()) {
            content = data.optString("body", "");
        }
        return new Body(data.optString("subject", ""),
                joinArray(data.optJSONArray("from")),
                joinArray(data.optJSONArray("to")),
                data.optString("sentDate", data.optString("receivedDate", "")),
                content, html);
    }

    private static String joinArray(JSONArray array) {
        if (array == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, "");
            if (value.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(value);
        }
        return builder.toString();
    }

    /** 从 Cookie 串里取 sid。 */
    public static String extractSid(String cookie) {
        if (cookie == null) {
            return "";
        }
        String[] parts = cookie.split(";");
        for (String part : parts) {
            String piece = part.trim();
            if (piece.startsWith("Coremail.sid=")) {
                return piece.substring("Coremail.sid=".length()).trim();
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
}