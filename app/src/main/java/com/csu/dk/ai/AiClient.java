package com.csu.dk.ai;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenAI 兼容对话接口客户端（支持 DeepSeek / 通义 / 智谱 / Kimi / 硅基流动等）。
 *
 * <p>只发一次非流式请求，返回完整回复，避免引入流式解析与额外依赖。
 * 服务商差异只在「地址 + 模型名」，因此统一按 /chat/completions 协议调用。
 */
public final class AiClient {

    /** 单次对话的失败原因会带在异常 message 里，界面直接展示。 */
    public static final class AiException extends IOException {
        public AiException(String message) {
            super(message);
        }
    }

    private final HttpSession session;
    private final String apiKey;
    private final String model;
    private final String endpoint;

    public AiClient(HttpSession session, String apiKey, String model, String endpoint) {
        this.session = session;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.trim().isEmpty() ? "gpt-3.5-turbo" : model.trim();
        this.endpoint = endpoint == null ? "" : endpoint.trim();
    }

    /**
     * 发起一次对话。
     *
     * @param systemPrompt 系统提示词（含本机上下文）
     * @param history      历史消息（role/content 交替），最后一条是用户本轮输入
     */
    public String chat(String systemPrompt, JSONArray history) throws IOException {
        if (apiKey.isEmpty()) {
            throw new AiException("还没有设置 API Key");
        }
        JSONObject body = new JSONObject();
        try {
            body.put("model", model);
            body.put("temperature", 0.4);
            body.put("max_tokens", 1500);
            JSONArray messages = new JSONArray();
            if (systemPrompt != null && !systemPrompt.isEmpty()) {
                JSONObject system = new JSONObject();
                system.put("role", "system");
                system.put("content", systemPrompt);
                messages.put(system);
            }
            if (history != null) {
                for (int i = 0; i < history.length(); i++) {
                    JSONObject item = history.optJSONObject(i);
                    if (item != null) {
                        messages.put(item);
                    }
                }
            }
            body.put("messages", messages);
            body.put("stream", false);
        } catch (Exception error) {
            throw new AiException("请求构造失败：" + error.getMessage());
        }

        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("authorization", "Bearer " + apiKey);
        headers.put("accept", "application/json");
        headers.put("user-agent", CasClient.UA);

        HttpResult result;
        try {
            // 服务商差异只在地址：预设已带上完整 /chat/completions 路径
            String url = endpoint.isEmpty() ? AiConfig.defaultEndpoint() : endpoint;
            if (!url.contains("/chat/completions")) {
                url = url.replaceAll("/+$", "") + "/chat/completions";
            }
            result = session.postJson(url, body.toString(), headers);
        } catch (Exception error) {
            throw new AiException("网络请求失败：" + (error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage()));
        }
        if (result == null || result.body == null || result.body.isEmpty()) {
            throw new AiException("接口没有返回内容");
        }
        if (result.status == 401) {
            throw new AiException("API Key 无效或已失效（401）");
        }
        if (result.status == 402) {
            throw new AiException("账户余额不足（402）");
        }
        if (result.status == 429) {
            throw new AiException("请求太频繁，稍后再试（429）");
        }
        if (result.status < 200 || result.status >= 300) {
            throw new AiException("接口返回错误（" + result.status + "）："
                    + trim(result.body, 160));
        }
        try {
            JSONObject root = new JSONObject(result.body);
            JSONArray choices = root.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                throw new AiException("没有返回回复内容");
            }
            JSONObject first = choices.optJSONObject(0);
            JSONObject message = first == null ? null : first.optJSONObject("message");
            String content = message == null ? "" : message.optString("content", "");
            if (content == null || content.trim().isEmpty()) {
                throw new AiException("回复为空，请重试");
            }
            return content.trim();
        } catch (AiException error) {
            throw error;
        } catch (Exception error) {
            throw new AiException("回复解析失败：" + trim(result.body, 120));
        }
    }

    private static String trim(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.replaceAll("\\s+", " ").trim();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    /** 流式回调：模型每吐一小段就回调一次，界面可边生成边显示。 */
    public interface StreamListener {
        void onDelta(String text);

        void onDone();
    }

    /**
     * 流式对话（OpenAI 兼容 SSE）。
     *
     * <p>非流式接口要等整段生成完才返回，体感很慢、像"卡住了"。
     * 这里直接读 SSE 的 {@code data:} 行，逐段回调，首字延迟通常 <1 秒。
     */
    public void chatStream(String systemPrompt, JSONArray history, StreamListener listener)
            throws IOException {
        if (apiKey.isEmpty()) {
            throw new AiException("还没有设置 API Key");
        }
        String body = buildBody(systemPrompt, history, true);
        String url = resolveUrl();
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(60000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("content-type", "application/json");
            connection.setRequestProperty("authorization", "Bearer " + apiKey);
            connection.setRequestProperty("accept", "text/event-stream");
            connection.setRequestProperty("user-agent", CasClient.UA);
            byte[] payload = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (java.io.OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                String errorBody = readAll(connection.getErrorStream());
                throw mapStatus(status, errorBody);
            }
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(connection.getInputStream(),
                            java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!trimmed.startsWith("data:")) {
                        continue;
                    }
                    String data = trimmed.substring(5).trim();
                    if (data.isEmpty()) {
                        continue;
                    }
                    if ("[DONE]".equals(data)) {
                        break;
                    }
                    try {
                        JSONObject root = new JSONObject(data);
                        JSONArray choices = root.optJSONArray("choices");
                        if (choices == null || choices.length() == 0) {
                            continue;
                        }
                        JSONObject first = choices.optJSONObject(0);
                        if (first == null) {
                            continue;
                        }
                        JSONObject delta = first.optJSONObject("delta");
                        String content = delta == null ? "" : delta.optString("content", "");
                        if (content != null && !content.isEmpty() && listener != null) {
                            listener.onDelta(content);
                        }
                    } catch (Exception ignored) {
                        // 忽略单行解析失败，继续读下一段
                    }
                }
            }
            if (listener != null) {
                listener.onDone();
            }
        } catch (AiException error) {
            throw error;
        } catch (Exception error) {
            throw new AiException("网络请求失败：" + (error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage()));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** 统一的请求体（流式/非流式共用）。 */
    private String buildBody(String systemPrompt, JSONArray history, boolean stream) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("model", model);
            body.put("temperature", 0.4);
            body.put("max_tokens", 1500);
            JSONArray messages = new JSONArray();
            if (systemPrompt != null && !systemPrompt.isEmpty()) {
                JSONObject system = new JSONObject();
                system.put("role", "system");
                system.put("content", systemPrompt);
                messages.put(system);
            }
            if (history != null) {
                for (int i = 0; i < history.length(); i++) {
                    JSONObject item = history.optJSONObject(i);
                    if (item != null) {
                        messages.put(item);
                    }
                }
            }
            body.put("messages", messages);
            body.put("stream", stream);
        } catch (Exception error) {
            throw new AiException("请求构造失败：" + error.getMessage());
        }
        return body.toString();
    }

    /** 补全 /chat/completions 路径。 */
    private String resolveUrl() {
        String url = endpoint.isEmpty() ? AiConfig.defaultEndpoint() : endpoint;
        if (!url.contains("/chat/completions")) {
            url = url.replaceAll("/+$", "") + "/chat/completions";
        }
        return url;
    }

    private static String readAll(java.io.InputStream stream) {
        if (stream == null) {
            return "";
        }
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
            return builder.toString();
        } catch (Exception error) {
            return "";
        }
    }

    private static AiException mapStatus(int status, String body) {
        if (status == 401) {
            return new AiException("API Key 无效或已失效（401）");
        }
        if (status == 402) {
            return new AiException("账户余额不足（402）");
        }
        if (status == 429) {
            return new AiException("请求太频繁，稍后再试（429）");
        }
        return new AiException("接口返回错误（" + status + "）：" + trim(body, 160));
    }

    /**
     * 从 choices[0] 里尽力取出文本，兼容各家差异：
     * <ul>
     *   <li>OpenAI / DeepSeek / 通义：{@code message.content}</li>
     *   <li>流式增量：{@code delta.content}</li>
     *   <li>老式补全：{@code text}</li>
     *   <li>多模态数组：{@code content:[{type:text,text:...}]}</li>
     * </ul>
     */
    static String extractContent(JSONObject choice) {
        if (choice == null) {
            return "";
        }
        JSONObject message = choice.optJSONObject("message");
        String text = pickText(message);
        if (!text.isEmpty()) {
            return text;
        }
        JSONObject delta = choice.optJSONObject("delta");
        text = pickText(delta);
        if (!text.isEmpty()) {
            return text;
        }
        String direct = choice.optString("text", "");
        return direct == null ? "" : direct;
    }

    private static String pickText(JSONObject node) {
        if (node == null) {
            return "";
        }
        Object content = node.opt("content");
        if (content instanceof String) {
            return (String) content;
        }
        if (content instanceof JSONArray) {
            JSONArray array = (JSONArray) content;
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < array.length(); i++) {
                JSONObject part = array.optJSONObject(i);
                if (part == null) {
                    continue;
                }
                String piece = part.optString("text", "");
                if (piece == null || piece.isEmpty()) {
                    piece = part.optString("content", "");
                }
                if (piece != null && !piece.isEmpty()) {
                    builder.append(piece);
                }
            }
            return builder.toString();
        }
        return "";
    }

    /** 测试连接结果（用于设置里的「测试」按钮）。 */
    public static final class TestResult {
        public final boolean ok;
        public final int status;
        public final String reply;
        public final String rawSnippet;
        public final long costMillis;

        TestResult(boolean ok, int status, String reply, String rawSnippet, long costMillis) {
            this.ok = ok;
            this.status = status;
            this.reply = reply == null ? "" : reply;
            this.rawSnippet = rawSnippet == null ? "" : rawSnippet;
            this.costMillis = costMillis;
        }
    }

    /** 最小代价验证当前服务商/模型/Key 是否可用（非流式，max_tokens=32）。 */
    public TestResult test() {
        long start = System.currentTimeMillis();
        if (apiKey.isEmpty()) {
            return new TestResult(false, 0, "", "还没有设置 API Key", 0);
        }
        JSONObject body = new JSONObject();
        try {
            body.put("model", model);
            body.put("temperature", 0);
            body.put("max_tokens", 32);
            JSONArray messages = new JSONArray();
            JSONObject system = new JSONObject();
            system.put("role", "system");
            system.put("content", "你是一个连接测试助手，只回复两个字：正常");
            messages.put(system);
            JSONObject user = new JSONObject();
            user.put("role", "user");
            user.put("content", "测试");
            messages.put(user);
            body.put("messages", messages);
            body.put("stream", false);
        } catch (Exception error) {
            return new TestResult(false, 0, "", "请求构造失败：" + error.getMessage(), 0);
        }
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL(resolveUrl()).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("content-type", "application/json");
            connection.setRequestProperty("authorization", "Bearer " + apiKey);
            connection.setRequestProperty("accept", "application/json");
            connection.setRequestProperty("user-agent", CasClient.UA);
            byte[] payload = body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (java.io.OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
            int status = connection.getResponseCode();
            String raw = readAll(status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream());
            long cost = System.currentTimeMillis() - start;
            if (status < 200 || status >= 300) {
                return new TestResult(false, status, "", trim(raw, 400), cost);
            }
            try {
                JSONObject root = new JSONObject(raw.trim());
                JSONArray choices = root.optJSONArray("choices");
                JSONObject first = choices == null || choices.length() == 0
                        ? null : choices.optJSONObject(0);
                String reply = extractContent(first).trim();
                if (reply.isEmpty()) {
                    JSONObject error = root.optJSONObject("error");
                    String message = error == null ? "" : error.optString("message", "");
                    return new TestResult(false, status, "", trim(
                            message.isEmpty() ? raw : message, 400), cost);
                }
                return new TestResult(true, status, reply, "", cost);
            } catch (Exception parseError) {
                return new TestResult(false, status, "", trim(raw, 400), cost);
            }
        } catch (Exception error) {
            long cost = System.currentTimeMillis() - start;
            return new TestResult(false, 0, "", describeNetworkError(error), cost);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String describeNetworkError(Exception error) {
        String message = error == null ? "" : String.valueOf(error.getMessage());
        if (message.contains("SSLHandshake") || message.contains("Certificate")) {
            return "TLS 证书校验失败（可能被代理/网关拦截）";
        }
        if (message.contains("Unable to resolve host") || message.contains("UnknownHost")) {
            return "域名解析失败（检查网络或域名拼写）";
        }
        if (message.contains("timed out") || message.contains("timeout")) {
            return "连接超时（该地址可能被墙或网络不稳）";
        }
        return "网络异常：" + message;
    }
}
