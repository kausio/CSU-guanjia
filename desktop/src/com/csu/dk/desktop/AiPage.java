package com.csu.dk.desktop;

import com.csu.dk.ai.AiProviders;
import com.csu.dk.exam.Exam;
import com.csu.dk.lms.LmsParser;
import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.ScheduleMath;
import com.csu.dk.schedule.SectionTimes;
import com.csu.dk.weather.Weather;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * AI 校园助手页（移植自手机版 4.18.1 AiActivity）。
 *
 * <p>支持 DeepSeek / 通义千问 / 智谱 GLM / Kimi / 硅基流动 / 自定义 OpenAI 兼容接口；
 * 自动注入当前教学周、今日课表、下一场考试、待办作业、校园卡余额与校区天气作为上下文。
 */
final class AiPage extends JPanel {

    private static final String KEY_PROVIDER = "ai.provider";
    private static final String KEY_ENDPOINT = "ai.endpoint";
    private static final String KEY_MODEL = "ai.model";
    private static final String KEY_APIKEY = "ai.apiKey";

    private final DesktopPrefs prefs;
    private final JPanel chatList = new JPanel();
    private JScrollPane chatScroll;
    private Ui.TextInput inputField;
    private Ui.FlatButton sendBtn;
    private JLabel modelBadge;
    private final JSONArray history = new JSONArray();
    private boolean busy;

    AiPage(DesktopPrefs prefs) {
        this.prefs = prefs;
        setLayout(new BorderLayout());
        setOpaque(false);
        build();
    }

    private void build() {
        removeAll();
        JPanel page = Ui.page();

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        modelBadge = Ui.badge(currentModelLabel(), hasApiKey() ? "brand" : "warning");
        Ui.FlatButton clearBtn = Ui.secondary("清空对话");
        clearBtn.addActionListener(e -> clearHistory());
        Ui.FlatButton configBtn = Ui.iconTextButton(Ui.Icon.SETTINGS, "模型设置", true);
        configBtn.addActionListener(e -> openConfigDialog());
        actions.add(modelBadge);
        actions.add(clearBtn);
        actions.add(configBtn);

        page.add(Ui.header("AI 校园助手", "结合你的课表、考试、作业与天气上下文，随时解答校园问题", actions),
                BorderLayout.NORTH);

        Ui.RoundPanel mainCard = new Ui.RoundPanel(Ui.RADIUS_LARGE);
        mainCard.setLayout(new BorderLayout(0, 12));
        mainCard.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        // 快捷提问胶囊
        JPanel quickRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        quickRow.setOpaque(false);
        String[] prompts = {
                "我今天还有哪些课？",
                "最近哪场考试最紧急？",
                "帮我梳理一下待办作业",
                "今天天气怎么样，需要带伞吗？"
        };
        for (String p : prompts) {
            Ui.FlatButton chip = Ui.secondary(p);
            chip.addActionListener(e -> sendMessage(p));
            quickRow.add(chip);
        }
        mainCard.add(quickRow, BorderLayout.NORTH);

        chatList.setOpaque(false);
        chatList.setLayout(new BoxLayout(chatList, BoxLayout.Y_AXIS));
        chatScroll = Ui.listScroll(chatList);
        mainCard.add(chatScroll, BorderLayout.CENTER);

        // 底部输入栏
        JPanel inputBar = new JPanel(new BorderLayout(10, 0));
        inputBar.setOpaque(false);
        inputBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(12, 0, 0, 0)));
        inputField = Ui.input("输入你的问题，按回车发送…");
        inputField.setPreferredSize(new Dimension(0, 40));
        inputField.addActionListener(e -> sendMessage(inputField.getText()));
        sendBtn = Ui.primary("发送");
        sendBtn.setPreferredSize(new Dimension(88, 40));
        sendBtn.addActionListener(e -> sendMessage(inputField.getText()));
        inputBar.add(inputField, BorderLayout.CENTER);
        inputBar.add(sendBtn, BorderLayout.EAST);
        mainCard.add(inputBar, BorderLayout.SOUTH);

        page.add(mainCard, BorderLayout.CENTER);
        add(page, BorderLayout.CENTER);
        renderWelcome();
        revalidate();
        repaint();
    }

    private void renderWelcome() {
        chatList.removeAll();
        if (history.length() == 0) {
            String tip = hasApiKey()
                    ? "已连接 " + currentModelLabel() + "，可直接点击上方快捷问题或自由提问"
                    : "首次使用请先点击右上角「模型设置」，选择 DeepSeek / 通义 / 智谱等并填入 API Key";
            chatList.add(Ui.emptyState("✦", "你好，我是中南 AI 校园助手", tip, null));
        }
        chatList.revalidate();
        chatList.repaint();
    }

    private void clearHistory() {
        while (history.length() > 0) {
            history.remove(history.length() - 1);
        }
        renderWelcome();
        Ui.toast(this, "已清空当前对话", "info");
    }

    private void sendMessage(String raw) {
        if (busy) {
            return;
        }
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return;
        }
        if (!hasApiKey()) {
            Ui.toast(this, "请先在右上角「模型设置」中配置 API Key", "warning");
            openConfigDialog();
            return;
        }
        if (history.length() == 0) {
            chatList.removeAll();
        }
        inputField.setText("");
        appendBubble("我", text, true);

        JSONObject userMsg = new JSONObject();
        userMsg.put("role", "user");
        userMsg.put("content", text);
        history.put(userMsg);

        busy = true;
        sendBtn.setEnabled(false);
        sendBtn.setText("思考中…");

        final JComponent thinking = appendBubble("AI 助手", "正在结合你的校园数据思考…", false);
        final String systemPrompt = buildCampusContext();
        final String apiKey = prefs.getSecret(KEY_APIKEY);
        final String endpoint = resolvedEndpoint();
        final String model = resolvedModel();
        final JSONArray snapshot = new JSONArray(history.toString());

        Ui.async(() -> callChatApi(endpoint, apiKey, model, systemPrompt, snapshot),
                reply -> {
                    busy = false;
                    sendBtn.setEnabled(true);
                    sendBtn.setText("发送");
                    chatList.remove(thinking);
                    appendBubble("AI 助手", reply, false);
                    JSONObject botMsg = new JSONObject();
                    botMsg.put("role", "assistant");
                    botMsg.put("content", reply);
                    history.put(botMsg);
                    scrollToBottom();
                },
                error -> {
                    busy = false;
                    sendBtn.setEnabled(true);
                    sendBtn.setText("发送");
                    chatList.remove(thinking);
                    appendBubble("AI 助手", "请求失败：" + Ui.describe(error), false);
                    scrollToBottom();
                });
    }

    private JComponent appendBubble(String sender, String text, boolean isUser) {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setBorder(BorderFactory.createEmptyBorder(4, isUser ? 90 : 0, 6, isUser ? 0 : 90));

        Ui.RoundPanel bubble = new Ui.RoundPanel(12);
        bubble.setFill(isUser ? Theme.BRAND : (Theme.isDark() ? Theme.HOVER : new Color(0xF8, 0xFA, 0xFD)));
        bubble.setStroke(isUser ? null : Theme.BORDER);
        bubble.setShadow(false);
        bubble.setLayout(new BorderLayout(0, 4));
        bubble.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));

        JLabel who = new JLabel(sender);
        who.setFont(Ui.font(11, true));
        who.setForeground(isUser ? Theme.alpha(Color.WHITE, 210) : Theme.TEXT3);
        bubble.add(who, BorderLayout.NORTH);

        JTextArea body = new JTextArea(text);
        body.setFont(Ui.font(13, false));
        body.setForeground(isUser ? Color.WHITE : Theme.TEXT);
        body.setOpaque(false);
        body.setEditable(false);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setBorder(BorderFactory.createEmptyBorder());
        bubble.add(body, BorderLayout.CENTER);

        wrap.add(bubble, isUser ? BorderLayout.EAST : BorderLayout.WEST);
        chatList.add(wrap);
        chatList.revalidate();
        chatList.repaint();
        scrollToBottom();
        return wrap;
    }

    private void scrollToBottom() {
        SwingUtilities.invokeLater(() -> {
            if (chatScroll != null) {
                JScrollBar bar = chatScroll.getVerticalScrollBar();
                bar.setValue(bar.getMaximum());
            }
        });
    }

    private void openConfigDialog() {
        List<AiProviders.Provider> providers = AiProviders.all();
        JComboBox<String> providerBox = Ui.combo(AiProviders.names());
        String savedId = prefs.get(KEY_PROVIDER, "deepseek");
        providerBox.setSelectedIndex(AiProviders.indexOf(savedId));

        Ui.TextInput endpointField = Ui.input("API 地址（/chat/completions）", 320);
        endpointField.setText(resolvedEndpoint());
        Ui.TextInput modelField = Ui.input("模型名称（如 deepseek-chat）", 320);
        modelField.setText(resolvedModel());
        Ui.PasswordInput keyField = Ui.password();
        keyField.setText(prefs.getSecret(KEY_APIKEY));
        JLabel keySiteHint = Ui.hint("申请地址：" + AiProviders.byId(savedId).keySite);

        providerBox.addActionListener(e -> {
            int idx = providerBox.getSelectedIndex();
            if (idx >= 0 && idx < providers.size()) {
                AiProviders.Provider p = providers.get(idx);
                if (!p.baseUrl.isEmpty()) {
                    endpointField.setText(p.baseUrl);
                }
                if (!p.defaultModel.isEmpty()) {
                    modelField.setText(p.defaultModel);
                }
                keySiteHint.setText("申请地址：" + p.keySite);
            }
        });

        JPanel form = new JPanel(new GridLayout(5, 2, 10, 10));
        form.setOpaque(false);
        form.add(Ui.subtitle("模型服务商"));
        form.add(providerBox);
        form.add(Ui.subtitle("接口地址"));
        form.add(endpointField);
        form.add(Ui.subtitle("模型名称"));
        form.add(modelField);
        form.add(Ui.subtitle("API Key"));
        form.add(keyField);
        form.add(Ui.subtitle("获取提示"));
        form.add(keySiteHint);

        int result = JOptionPane.showConfirmDialog(this, form, "AI 模型设置（本地加密存储）",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        int idx = Math.max(0, providerBox.getSelectedIndex());
        prefs.set(KEY_PROVIDER, providers.get(idx).id);
        prefs.set(KEY_ENDPOINT, endpointField.getText().trim());
        prefs.set(KEY_MODEL, modelField.getText().trim());
        prefs.setSecret(KEY_APIKEY, new String(keyField.getPassword()).trim());
        Ui.toast(this, "AI 模型配置已保存", "success");
        build();
    }

    private boolean hasApiKey() {
        String key = prefs.getSecret(KEY_APIKEY);
        return key != null && !key.trim().isEmpty();
    }

    private String resolvedEndpoint() {
        String saved = prefs.get(KEY_ENDPOINT, "");
        if (saved != null && !saved.trim().isEmpty()) {
            return saved.trim();
        }
        return AiProviders.byId(prefs.get(KEY_PROVIDER, "deepseek")).baseUrl;
    }

    private String resolvedModel() {
        String saved = prefs.get(KEY_MODEL, "");
        if (saved != null && !saved.trim().isEmpty()) {
            return saved.trim();
        }
        return AiProviders.byId(prefs.get(KEY_PROVIDER, "deepseek")).defaultModel;
    }

    private String currentModelLabel() {
        if (!hasApiKey()) {
            return "未配置 API Key";
        }
        return resolvedModel();
    }

    /** 供手机随身版 Web 服务调用：单轮问答（自动注入当前校园上下文）。 */
    static String askFromCompanion(DesktopPrefs prefs, String question) throws Exception {
        if (prefs == null) {
            throw new IllegalStateException("未初始化配置");
        }
        String key = prefs.getSecret(KEY_APIKEY);
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalStateException("请先在电脑端「AI 助手 → 模型设置」中填写 API Key");
        }
        String savedEndpoint = prefs.get(KEY_ENDPOINT, "");
        String providerId = prefs.get(KEY_PROVIDER, "deepseek");
        String endpoint = (savedEndpoint != null && !savedEndpoint.trim().isEmpty())
                ? savedEndpoint.trim() : AiProviders.byId(providerId).baseUrl;
        String savedModel = prefs.get(KEY_MODEL, "");
        String model = (savedModel != null && !savedModel.trim().isEmpty())
                ? savedModel.trim() : AiProviders.byId(providerId).defaultModel;
        JSONArray hist = new JSONArray();
        JSONObject userMsg = new JSONObject();
        userMsg.put("role", "user");
        userMsg.put("content", question == null ? "" : question.trim());
        hist.put(userMsg);
        String sys = buildCampusContextStatic(prefs);
        return callChatApi(endpoint, key.trim(), model, sys, hist);
    }

    /** 拼装当前校园实时上下文供大模型精准回答。 */
    private String buildCampusContext() {
        return buildCampusContextStatic(prefs);
    }

    private static String buildCampusContextStatic(DesktopPrefs prefs) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是中南大学校园桌面助手「中南管家 AI」，请用简洁、清晰、友好的中文回答学生问题。\n");
        sb.append("当前时间：").append(new SimpleDateFormat("yyyy-MM-dd HH:mm EEEE", Locale.CHINA)
                .format(new Date())).append("\n");

        long fm = prefs.firstMondayMillis();
        if (fm <= 0) {
            fm = TimetablePanel.estimateFirstMondayMillis();
        }
        int week = ScheduleMath.weekOf(fm, System.currentTimeMillis());
        int dow = ScheduleMath.dayOfWeek(System.currentTimeMillis());
        sb.append("当前教学周：第 ").append(week).append(" 周\n");

        // 今日课表
        SectionTimes times = prefs.sectionTimes();
        List<Course> today = new ArrayList<>();
        try {
            String raw = prefs.timetable();
            if (raw != null && !raw.trim().isEmpty()) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    Course c = Course.fromJson(arr.optJSONObject(i));
                    if (c != null && c.dayOfWeek == dow && (week <= 0 || c.inWeek(week))) {
                        today.add(c);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        today.sort((a, b) -> Integer.compare(a.startSection, b.startSection));
        sb.append("今日课程（").append(today.size()).append(" 节）：");
        if (today.isEmpty()) {
            sb.append("无课\n");
        } else {
            sb.append("\n");
            for (Course c : today) {
                sb.append("- ").append(c.name).append(" 第").append(c.startSection).append("-")
                        .append(c.endSection).append("节(").append(times.start(c.startSection))
                        .append("~").append(times.end(c.endSection)).append(") @")
                        .append(c.location).append(" ").append(c.teacher).append("\n");
            }
        }

        // 考试
        List<Exam> exams = new ExamStore(prefs).upcoming();
        sb.append("即将到来的考试（").append(exams.size()).append(" 场）：");
        if (exams.isEmpty()) {
            sb.append("暂无\n");
        } else {
            sb.append("\n");
            for (int i = 0; i < Math.min(5, exams.size()); i++) {
                Exam ex = exams.get(i);
                sb.append("- ").append(ex.courseName).append(" ").append(ex.timeText)
                        .append(" @").append(ex.displayRoom()).append("（")
                        .append(ExamStore.countdownText(ex, System.currentTimeMillis())).append("）\n");
            }
        }

        // 待办作业
        List<LmsParser.Todo> lms = new LmsTodoStore(prefs).todos();
        List<HomeworkStore.Item> hws = new HomeworkStore(prefs).pending();
        sb.append("待办作业：畅课 ").append(lms.size()).append(" 项，本地作业 ").append(hws.size()).append(" 项\n");
        for (int i = 0; i < Math.min(5, lms.size()); i++) {
            LmsParser.Todo t = lms.get(i);
            sb.append("- [畅课] ").append(t.title).append(" (").append(t.courseName).append(") 截止 ")
                    .append(LmsParser.formatDeadline(t.endTimeMillis)).append("\n");
        }
        for (int i = 0; i < Math.min(5, hws.size()); i++) {
            HomeworkStore.Item h = hws.get(i);
            sb.append("- [作业] ").append(h.title).append(" 截止 ")
                    .append(HomeworkStore.formatDate(h.dueMillis)).append("\n");
        }

        // 余额与天气
        String bal = prefs.get("card.balance", "");
        if (!bal.isEmpty()) {
            sb.append("校园卡余额：¥").append(bal).append("\n");
        }
        Weather w = WeatherHelper.cached(prefs);
        if (w != null) {
            sb.append("长沙校区天气：").append(WeatherHelper.shortSummary(w))
                    .append(w.needUmbrella() ? "（建议带伞）" : "").append("\n");
        }
        return sb.toString();
    }

    private static String callChatApi(String endpoint, String apiKey, String model,
                                      String systemPrompt, JSONArray history) throws Exception {
        String url = endpoint;
        if (!url.contains("/chat/completions")) {
            url = url.replaceAll("/+$", "") + "/chat/completions";
        }
        JSONObject payload = new JSONObject();
        payload.put("model", model);
        payload.put("temperature", 0.4);
        payload.put("stream", false);
        JSONArray messages = new JSONArray();
        JSONObject sys = new JSONObject();
        sys.put("role", "system");
        sys.put("content", systemPrompt);
        messages.put(sys);
        int start = Math.max(0, history.length() - 12);
        for (int i = start; i < history.length(); i++) {
            messages.put(history.getJSONObject(i));
        }
        payload.put("messages", messages);

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode() + "：" + trimError(resp.body()));
        }
        JSONObject root = new JSONObject(resp.body());
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new IllegalStateException("模型未返回有效内容");
        }
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        String content = msg == null ? "" : msg.optString("content", "").trim();
        return content.isEmpty() ? "（模型返回空回复）" : content;
    }

    private static String trimError(String body) {
        if (body == null) {
            return "";
        }
        String s = body.replaceAll("\\s+", " ").trim();
        return s.length() > 140 ? s.substring(0, 140) + "…" : s;
    }
}
