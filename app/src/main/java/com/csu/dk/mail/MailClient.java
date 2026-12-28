package com.csu.dk.mail;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 校园邮箱（Coremail XT5）客户端。
 *
 * <p>鉴权：把浏览器里的 {@code Coremail=...; Coremail.sid=...} 整串 Cookie 注入会话，
 * 接口为 {@code POST /coremail/s?sid=<sid>&func=<func>}，body 为表单参数，Accept: text/x-json。
 */
public final class MailClient {

    public static final String BASE = "https://mail.csu.edu.cn";
    private static final String API = BASE + "/coremail/s";
    private static final String HOST = "mail.csu.edu.cn";

    private final HttpSession session;
    private final String sid;

    public MailClient(HttpSession session, String cookie) {
        this.session = session;
        this.sid = MailParser.extractSid(cookie);
        if (cookie != null) {
            for (String part : cookie.split(";")) {
                String piece = part.trim();
                int split = piece.indexOf('=');
                if (split <= 0) {
                    continue;
                }
                session.addCookie(piece.substring(0, split).trim(),
                        piece.substring(split + 1).trim(), HOST);
            }
        }
    }

    public boolean hasSid() {
        return !sid.isEmpty();
    }

    public String fetchFolders() throws IOException {
        return call("mbox:getAllFolders", "stats=true&threads=false");
    }

    public String fetchMessages(int folderId, int start, int limit) throws IOException {
        return call("mbox:listMessages", "fid=" + folderId + "&start=" + start
                + "&limit=" + limit + "&order=date&desc=true");
    }

    public String fetchMessage(String mid) throws IOException {
        return call("mbox:readMessage", "mid=" + encode(mid) + "&mode=html");
    }

    private String call(String func, String body) throws IOException {
        if (sid.isEmpty()) {
            throw new IllegalStateException("没有有效的邮箱 Cookie（缺少 Coremail.sid）");
        }
        String url = API + "?sid=" + encode(sid) + "&func=" + encode(func);
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "text/x-json");
        headers.put("content-type", "application/x-www-form-urlencoded; charset=UTF-8");
        headers.put("origin", BASE);
        headers.put("referer", BASE + "/coremail/XT5/index.jsp?sid=" + sid);
        headers.put("x-requested-with", "XMLHttpRequest");
        HttpResult result = session.postForm(url, parseForm(body), headers);
        if (result == null || result.body == null) {
            throw new IOException("邮箱接口没有返回内容");
        }
        return result.body;
    }

    private static Map<String, String> parseForm(String body) {
        Map<String, String> form = new LinkedHashMap<String, String>();
        if (body == null || body.isEmpty()) {
            return form;
        }
        for (String pair : body.split("&")) {
            int split = pair.indexOf('=');
            if (split < 0) {
                form.put(pair, "");
            } else {
                form.put(pair.substring(0, split), pair.substring(split + 1));
            }
        }
        return form;
    }

    private static String encode(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception error) {
            return "";
        }
    }
}