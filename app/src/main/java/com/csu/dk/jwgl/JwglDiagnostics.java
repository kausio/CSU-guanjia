package com.csu.dk.jwgl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 教务登录诊断记录：只记录结构化事实（HTTP 状态码、重定向目标、Cookie 名称、
 * 响应长度与脱敏摘要），**绝不记录密码、验证码、Cookie 值或完整会话凭证**。
 */
public final class JwglDiagnostics {

    /** 单条诊断。 */
    public static final class Entry {
        public final long timeMillis;
        public final String step;
        public final String detail;

        Entry(String step, String detail) {
            this.timeMillis = System.currentTimeMillis();
            this.step = step == null ? "" : step;
            this.detail = detail == null ? "" : detail;
        }

        @Override
        public String toString() {
            return step + "：" + detail;
        }
    }

    private final List<Entry> entries = Collections.synchronizedList(new ArrayList<Entry>());

    public void add(String step, String detail) {
        entries.add(new Entry(step, detail));
    }

    public void clear() {
        entries.clear();
    }

    public List<Entry> entries() {
        synchronized (entries) {
            return new ArrayList<Entry>(entries);
        }
    }

    public String asText() {
        StringBuilder builder = new StringBuilder();
        for (Entry entry : entries()) {
            builder.append("· ").append(entry.step).append("：").append(entry.detail).append('\n');
        }
        return builder.toString();
    }

    // ------------------------------------------------------------------
    // 脱敏工具
    // ------------------------------------------------------------------

    /** Cookie 只显示名字与前 4 位，绝不输出完整值。 */
    public static String maskCookie(String name, String value) {
        if (value == null || value.isEmpty()) {
            return name + "=<空>";
        }
        String head = value.length() <= 4 ? value.substring(0, 1) : value.substring(0, 4);
        return name + "=" + head + "***(长度 " + value.length() + ")";
    }

    /** 响应体摘要：去掉标签/脚本/空白，截断并抹掉可能的敏感串。 */
    public static String summarize(String body, int maxChars) {
        if (body == null || body.isEmpty()) {
            return "<空响应>";
        }
        String text = body.replaceAll("(?is)<script[^>]*>.*?</script>", " ")
                .replaceAll("(?is)<style[^>]*>.*?</style>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
        text = maskSecrets(text);
        int limit = maxChars <= 0 ? 160 : maxChars;
        if (text.length() > limit) {
            text = text.substring(0, limit) + "…";
        }
        return "长度 " + body.length() + "，摘要：" + (text.isEmpty() ? "<仅标签>" : text);
    }

    /** 抹掉疑似密码/验证码/票据。 */
    public static String maskSecrets(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String masked = text;
        // 形如 password=xxx / RANDOMCODE:xxx / encoded=xxx / ticket=xxx
        masked = masked.replaceAll(
                "(?i)(password|pwd|randomcode|encoded|captcha|ticket|ticketid)\\s*[:=]\\s*([^\\s&\"'<>]+)",
                "$1=***");
        // 形如 JSESSIONID=xxx / session=xxx / sid=xxx
        masked = masked.replaceAll("(?i)(jsessionid|session|sid)\\s*[:=]\\s*([^;\\s]+)", "$1=***");
        return masked;
    }

    /** URL 只保留路径与参数名，ticket/token 值打码。 */
    public static String maskUrl(String url) {
        if (url == null || url.isEmpty()) {
            return "<无>";
        }
        String masked = url;
        masked = masked.replaceAll("(?i)(ticket|token|sid|session|jsessionid)=([^&;]+)", "$1=***");
        if (masked.length() > 160) {
            masked = masked.substring(0, 160) + "…";
        }
        return masked;
    }
}