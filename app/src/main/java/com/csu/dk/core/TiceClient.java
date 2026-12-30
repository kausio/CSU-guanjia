package com.csu.dk.core;

import org.json.JSONArray;
import org.json.JSONObject;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 体测成绩查询（「CSU课外体育」/ 校园智慧体育平台 run.csu.edu.cn）。
 *
 * <p>平台自带一套「学号直连」的单点登录，不需要密码，也不需要微信会话：
 * <pre>
 * 1. DES-CBC(学号, key=iv="abcdefgh") 加密后申请一次性 token
 *      POST /f/SsoLogin/getToken?username=&lt;hex&gt;
 * 2. 用学号 + token 换取平台会话（之后的请求带 x-token 请求头）
 *      POST /f/SsoLogin/sso/{学号}/{token}
 * 3. 查询接口（x-token 鉴权）：
 *      POST /f/uniapp/studentQueryInfo       学生信息
 *      POST /f/sportTc/schoolYearList        体测学年列表
 *      POST /f/sportTc/getHeathScore         体测总评（身高体重、肺活量、各项成绩/等级/得分）
 *      POST /f/sportTc/getHealthdetailList   体测明细（分页，每页 50 条）
 *      POST /f/sportTc/planScoreList         课外锻炼计划成绩（摸底测试等）
 *      POST /f/sportRun/getRunCertificateList 跑步证书
 * </pre>
 *
 * <p>接口字段与流程均按 2026-12 实测结果实现；纯 Java（仅依赖 org.json 与 HttpSession），
 * 电脑版与手机版共用。
 */
public final class TiceClient {

    public static final String BASE = "https://run.csu.edu.cn";

    private static final String DES_KEY = "abcdefgh";
    private static final String UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36"
            + " (KHTML, like Gecko) Version/4.0 Chrome/116.0.0.0 Mobile Safari/537.36"
            + " MicroMessenger/8.0.49.2600(0x2800313D) WeChat/arm64 Weixin NetType/WIFI";

    private TiceClient() {
    }

    // ------------------------------------------------------------------
    // 数据模型
    // ------------------------------------------------------------------

    /** 一个体测项目的展示行：项目名、原始值、等级、得分（平台返回的「_df」是分数文本）。 */
    public static final class ScoreItem {
        public final String label;
        public final String value;
        public final String level;
        public final String score;

        ScoreItem(String label, String value, String level, String score) {
            this.label = label == null ? "" : label;
            this.value = value == null ? "" : value;
            this.level = level == null ? "" : level;
            this.score = score == null ? "" : score;
        }

        /** 例：肺活量 3860ml · 及格 · 72 分 */
        public String describe() {
            StringBuilder builder = new StringBuilder(label);
            if (!value.isEmpty()) {
                builder.append(' ').append(value);
            }
            if (!level.isEmpty()) {
                builder.append(" · ").append(level);
            }
            if (!score.isEmpty()) {
                builder.append(" · ").append(score).append(" 分");
            }
            return builder.toString();
        }
    }

    /** 体测明细：一次测试项目（肺活量、50 米跑……）的原始成绩与测试日期。 */
    public static final class DetailRow {
        public final String itemNo;
        public final String itemName;
        public final String score;
        public final String testDate;

        DetailRow(String itemNo, String itemName, String score, String testDate) {
            this.itemNo = itemNo == null ? "" : itemNo;
            this.itemName = itemName == null ? "" : itemName;
            this.score = score == null ? "" : score;
            this.testDate = testDate == null ? "" : testDate;
        }
    }

    /** 一个学年学期的体测总评。 */
    public static final class TermScore {
        public String schoolYear = "";
        public String schoolTerm = "";
        public String heathType = "";
        public String totalScore = "";
        public String conclusion = "";
        public String testState = "";
        public String exempt = "";
        public String name = "";
        public String studentNo = "";
        public String className = "";
        public String updatedAt = "";
        public final List<ScoreItem> items = new ArrayList<ScoreItem>();
        public final List<DetailRow> details = new ArrayList<DetailRow>();

        /** 例：2026-2027 学年第 1 学期 */
        public String termLabel() {
            String year = schoolYear.isEmpty() ? "—" : schoolYear;
            String term = schoolTerm.isEmpty() ? "—" : schoolTerm;
            return year + " 学年第 " + term + " 学期";
        }

        /** 例：67.9 分 · 及格 */
        public String summary() {
            StringBuilder builder = new StringBuilder();
            if (!totalScore.isEmpty()) {
                builder.append(totalScore).append(" 分");
            }
            if (!conclusion.isEmpty()) {
                if (builder.length() > 0) {
                    builder.append(" · ");
                }
                builder.append(conclusion);
            }
            if (!testState.isEmpty()) {
                if (builder.length() > 0) {
                    builder.append(" · ");
                }
                builder.append(testState);
            }
            return builder.length() == 0 ? "暂无总评" : builder.toString();
        }
    }

    /** 课外锻炼计划成绩（如「2026-2027学年1学期摸底测试」）。 */
    public static final class PlanRow {
        public String planName = "";
        public String score = "";
        public String conclusion = "";
        public String testState = "";

        public String describe() {
            StringBuilder builder = new StringBuilder();
            builder.append(planName.isEmpty() ? "课外锻炼计划" : planName);
            if (!score.isEmpty()) {
                builder.append(" · ").append(score).append(" 分");
            }
            if (!conclusion.isEmpty()) {
                builder.append(" · ").append(conclusion);
            }
            if (!testState.isEmpty() && !testState.equals(conclusion) && !"已测试".equals(testState)) {
                builder.append(" · ").append(testState);
            }
            return builder.toString();
        }
    }

    /** 跑步证书（字段随平台版本可能变化，按 key=value 展示）。 */
    public static final class CertRow {
        public final Map<String, String> fields = new LinkedHashMap<String, String>();

        public String describe() {
            StringBuilder builder = new StringBuilder();
            for (String value : fields.values()) {
                if (value == null || value.trim().isEmpty()) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append(" · ");
                }
                builder.append(value.trim());
            }
            return builder.length() == 0 ? "跑步证书" : builder.toString();
        }
    }

    /** 一次完整查询的结果。 */
    public static final class Report {
        public String studentNo = "";
        public String name = "";
        public String college = "";
        public String className = "";
        public String schoolName = "";
        public String runTip = "";
        public final List<TermScore> terms = new ArrayList<TermScore>();
        public final List<PlanRow> plans = new ArrayList<PlanRow>();
        public final List<CertRow> certificates = new ArrayList<CertRow>();

        /** 所有学年明细条数合计。 */
        public int detailCount() {
            int total = 0;
            for (TermScore term : terms) {
                total += term.details.size();
            }
            return total;
        }
    }

    // ------------------------------------------------------------------
    // 对外接口
    // ------------------------------------------------------------------

    /** 与小程序/H5 相同的学号加密：DES/CBC/PKCS5Padding，key=iv="abcdefgh"，输出小写十六进制。 */
    public static String desCbcHex(String text) {
        try {
            byte[] key = DES_KEY.getBytes(StandardCharsets.UTF_8);
            Cipher cipher = Cipher.getInstance("DES/CBC/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "DES"), new IvParameterSpec(key));
            byte[] encrypted = cipher.doFinal((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(encrypted.length * 2);
            for (byte b : encrypted) {
                hex.append(Character.forDigit((b >> 4) & 0x0f, 16));
                hex.append(Character.forDigit(b & 0x0f, 16));
            }
            return hex.toString();
        } catch (Exception error) {
            throw new IllegalStateException("学号加密失败：" + error.getMessage(), error);
        }
    }

    /**
     * 查询某个学号的体测成绩与相关记录。
     *
     * @param studentNo 学号（只应填本人学号）
     * @throws IOException 网络错误、学号无效或平台返回异常
     */
    public static Report fetch(String studentNo) throws IOException {
        String no = studentNo == null ? "" : studentNo.trim();
        if (no.isEmpty()) {
            throw new IOException("请先填写学号");
        }
        HttpSession session = new HttpSession();
        String token = requestToken(session, no);
        String sid = ssoLogin(session, no, token);

        Report report = new Report();
        report.studentNo = no;

        // 学生信息（拿姓名、班级、学院；失败不影响后续查询）
        JSONObject info = call(session, "/f/uniapp/studentQueryInfo", null, sid);
        JSONObject user = info == null ? null : info.optJSONObject("user");
        if (user != null) {
            report.name = Json.str(user.opt("name"));
            report.studentNo = firstNonEmpty(Json.str(user.opt("studentNo")), no);
            report.college = Json.str(user.opt("collegeName"));
            report.className = Json.str(user.opt("className"));
            report.schoolName = Json.str(user.opt("schoolName"));
        }

        // 体测学年列表
        JSONObject years = call(session, "/f/sportTc/schoolYearList", null, sid);
        requireOk(years, "体测学年列表");
        JSONArray yearArray = years == null ? null : years.optJSONArray("schoolYearList");
        if (yearArray != null) {
            for (int i = 0; i < yearArray.length(); i++) {
                JSONObject item = yearArray.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                TermScore term = new TermScore();
                term.schoolYear = firstNonEmpty(Json.str(item.opt("school_year")),
                        Json.str(item.opt("schoolYear")));
                term.schoolTerm = firstNonEmpty(Json.str(item.opt("school_term")),
                        Json.str(item.opt("schoolTerm")));
                term.heathType = firstNonEmpty(Json.str(item.opt("heathType")),
                        Json.str(item.opt("heath_type")));

                Map<String, String> form = new LinkedHashMap<String, String>();
                form.put("schoolYear", term.schoolYear);
                form.put("schoolTerm", term.schoolTerm);
                form.put("heathType", term.heathType);

                JSONObject score = call(session, "/f/sportTc/getHeathScore", form, sid);
                requireOk(score, "体测成绩");
                JSONObject heath = score == null ? null : score.optJSONObject("heathScore");
                if (heath != null) {
                    fillTerm(term, heath);
                }
                loadDetails(session, term, sid);
                report.terms.add(term);
            }
        }

        loadPlans(session, report, sid);
        loadCertificates(session, report, sid);
        return report;
    }

    // ------------------------------------------------------------------
    // 登录流程
    // ------------------------------------------------------------------

    private static String requestToken(HttpSession session, String studentNo) throws IOException {
        String encrypted = desCbcHex(studentNo);
        HttpResult result = session.postForm(BASE + "/f/SsoLogin/getToken?username=" + encrypted,
                new LinkedHashMap<String, String>(), baseHeaders(null));
        JSONObject json = Json.parseObject(result.body);
        String token = json == null ? "" : Json.str(json.opt("token"));
        if (token.isEmpty()) {
            throw new IOException("平台没有返回登录令牌：" + describeFailure(json, result));
        }
        return token;
    }

    private static String ssoLogin(HttpSession session, String studentNo, String token) throws IOException {
        Map<String, String> form = new LinkedHashMap<String, String>();
        form.put("username", studentNo);
        form.put("token", token);
        form.put("url", "");
        form.put("relogin", "false");
        HttpResult result = session.postForm(
                BASE + "/f/SsoLogin/sso/" + urlEncode(studentNo) + "/" + urlEncode(token),
                form, baseHeaders(null));
        JSONObject json = Json.parseObject(result.body);
        if (json == null || !"true".equalsIgnoreCase(Json.str(json.opt("result")))) {
            String message = json == null ? null : Json.str(json.opt("message"));
            if (message == null || message.isEmpty()) {
                message = describeFailure(json, result);
            }
            throw new IOException("登录失败：" + message + "（请确认学号填写正确）");
        }
        String sid = Json.str(json.opt("sessionid"));
        if (sid.isEmpty()) {
            throw new IOException("登录成功但平台没有返回会话");
        }
        return sid;
    }

    private static JSONObject call(HttpSession session, String path, Map<String, String> form,
                                   String sid) throws IOException {
        HttpResult result = session.postForm(BASE + path,
                form == null ? new LinkedHashMap<String, String>() : form, baseHeaders(sid));
        return Json.parseObject(result.body);
    }

    private static Map<String, String> baseHeaders(String sid) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("accept", "application/json, text/plain, */*");
        headers.put("x-ajax", "json");
        headers.put("x-requested-with", "XMLHttpRequest");
        headers.put("origin", "https://tyllks.csu.edu.cn");
        headers.put("referer", "https://tyllks.csu.edu.cn/");
        headers.put("user-agent", UA);
        if (sid != null && !sid.isEmpty()) {
            headers.put("x-token", sid);
        }
        return headers;
    }

    /** 平台统一返回 retcode=999999 表示会话/用户无效。 */
    private static void requireOk(JSONObject json, String what) throws IOException {
        if (json == null) {
            return;
        }
        String code = Json.str(json.opt("retcode"));
        if ("999999".equals(code)) {
            String msg = firstNonEmpty(Json.str(json.opt("retmsg")), Json.str(json.opt("message")));
            throw new IOException(what + "查询失败：" + (msg.isEmpty() ? "会话已失效" : msg));
        }
    }

    private static String describeFailure(JSONObject json, HttpResult result) {
        if (json != null) {
            String msg = firstNonEmpty(Json.str(json.opt("retmsg")), Json.str(json.opt("message")));
            if (!msg.isEmpty()) {
                return msg;
            }
        }
        if (result != null && result.status >= 400) {
            return "HTTP " + result.status;
        }
        return "返回内容无法解析";
    }

    // ------------------------------------------------------------------
    // 解析
    // ------------------------------------------------------------------

    private static void fillTerm(TermScore term, JSONObject heath) {
        term.name = firstNonEmpty(Json.str(heath.opt("name")), term.name);
        term.studentNo = firstNonEmpty(Json.str(heath.opt("student_no")), term.studentNo);
        term.className = firstNonEmpty(Json.str(heath.opt("class_name")), term.className);
        term.totalScore = num(heath, "score");
        term.conclusion = Json.str(heath.opt("conclusion"));
        term.testState = testState(heath.opt("test_state"));
        term.exempt = "0".equals(Json.str(heath.opt("exempt"))) || Json.str(heath.opt("exempt")).isEmpty()
                ? "测试" : "免试";
        term.updatedAt = Json.str(heath.opt("update_date")).replace('T', ' ').trim();

        String sex = Json.str(heath.opt("sex"));
        addItem(term, heath, "身高(cm)", "height", null, null, true);
        addItem(term, heath, "体重(kg)", "weight", null, null, true);
        addItem(term, heath, "BMI", "bmi", "bmi_leve", "bmi_df", true);
        addItem(term, heath, "肺活量(ml)", "lungs", "lungs_leve", "lungs_df", true);
        addItem(term, heath, "50米跑(秒)", "meter50", "meter50_leve", "meter50_df", true);
        addItem(term, heath, "立定跳远(cm)", "standing_long_jump", "standing_long_jump_leve",
                "standing_long_jump_df", true);
        addItem(term, heath, "坐位体前屈(cm)", "sit_and_reach", "sit_and_reach_leve",
                "sit_and_reach_df", true);
        addItem(term, heath, "引体向上(个)", "pull_up", "pull_up_leve", "pull_up_df", true);
        addItem(term, heath, "仰卧起坐(个)", "sit_up", "sit_up_leve", "sit_up_df", true);
        // 800 米 / 1000 米按性别只会有其中一项有值；用「有值才显示」避免出现另一项的空行
        addItem(term, heath, "1000米跑", "meter1000", "meter1000_leve", "meter1000_df", false);
        addItem(term, heath, "800米跑", "meter800", "meter800_leve", "meter800_df", false);
        addItem(term, heath, "一分钟跳绳", "skip", "skip_leve", "skip_df", false);
        addItem(term, heath, "往返跑", "shuttle_run", "shuttle_run_leve", "shuttle_run_df", false);
        if (sex.isEmpty()) {
            // 没有性别字段时也保证至少展示存在的项目（上面的 addItem 已经处理）
        }
        String addScore = num(heath, "add_score");
        if (!addScore.isEmpty() && !"0".equals(addScore)) {
            term.items.add(new ScoreItem("附加分", addScore, "", ""));
        }
    }

    private static void addItem(TermScore term, JSONObject heath, String label, String valueKey,
                                String levelKey, String scoreKey, boolean alwaysShow) {
        String value = num(heath, valueKey);
        if (!alwaysShow && (value.isEmpty() || "0".equals(value))) {
            return;
        }
        if (value.isEmpty()) {
            return;
        }
        String level = levelKey == null ? "" : Json.str(heath.opt(levelKey)).trim();
        String score = scoreKey == null ? "" : Json.str(heath.opt(scoreKey)).trim();
        // 对不适用项目（如男生没有的仰卧起坐、跳绳）平台会返回 0/空等级：有等级或得分才展示
        if (!alwaysShow && level.isEmpty() && (score.isEmpty() || "0".equals(score))) {
            return;
        }
        term.items.add(new ScoreItem(label, value, level, score));
    }

    private static void loadDetails(HttpSession session, TermScore term, String sid) throws IOException {
        for (int page = 1; page <= 50; page++) {
            Map<String, String> form = new LinkedHashMap<String, String>();
            form.put("schoolYear", term.schoolYear);
            form.put("schoolTerm", term.schoolTerm);
            form.put("pageNo", String.valueOf(page));
            form.put("pageSize", "50");
            JSONObject result = call(session, "/f/sportTc/getHealthdetailList", form, sid);
            if (result == null) {
                break;
            }
            if ("999999".equals(Json.str(result.opt("retcode")))) {
                requireOk(result, "体测明细");
            }
            JSONArray list = result.optJSONArray("healthdetailList");
            if (list == null || list.length() == 0) {
                break;
            }
            for (int i = 0; i < list.length(); i++) {
                JSONObject row = list.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                term.details.add(new DetailRow(
                        Json.str(row.opt("item_no")),
                        Json.str(row.opt("item_name")),
                        Json.str(row.opt("score")),
                        Json.str(row.opt("test_date"))));
            }
            if ("000001".equals(Json.str(result.opt("retcode"))) || list.length() < 50) {
                break;
            }
        }
    }

    private static void loadPlans(HttpSession session, Report report, String sid) {
        try {
            JSONObject result = call(session, "/f/sportTc/planScoreList", null, sid);
            JSONArray list = result == null ? null : result.optJSONArray("planScoreList");
            if (list == null) {
                return;
            }
            for (int i = 0; i < list.length(); i++) {
                JSONObject row = list.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                PlanRow plan = new PlanRow();
                plan.planName = Json.str(row.opt("plan_name"));
                plan.score = num(row, "score");
                plan.conclusion = Json.str(row.opt("conclusion"));
                plan.testState = testState(row.opt("test_state"));
                report.plans.add(plan);
            }
        } catch (IOException ignored) {
            // 计划成绩是附加信息，查询失败不影响体测总评
        }
    }

    private static void loadCertificates(HttpSession session, Report report, String sid) {
        try {
            JSONObject result = call(session, "/f/sportRun/getRunCertificateList", null, sid);
            if (result == null) {
                return;
            }
            report.runTip = firstNonEmpty(Json.str(result.opt("retmsg")), Json.str(result.opt("message")));
            JSONArray list = result.optJSONArray("certificateList");
            if (list == null) {
                return;
            }
            for (int i = 0; i < list.length(); i++) {
                JSONObject row = list.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                CertRow cert = new CertRow();
                java.util.Iterator<String> keys = row.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    String value = Json.str(row.opt(key)).trim();
                    if (!value.isEmpty()) {
                        cert.fields.put(key, value);
                    }
                }
                report.certificates.add(cert);
            }
        } catch (IOException ignored) {
            // 跑步证书为附加信息
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private static String testState(Object value) {
        String text = Json.str(value).trim();
        if ("0".equals(text)) {
            return "未测试";
        }
        if ("1".equals(text)) {
            return "已测试";
        }
        if ("2".equals(text)) {
            return "缺项";
        }
        return text;
    }

    /** 数字字段转成不带多余 .0 的字符串；缺失返回空串。 */
    private static String num(JSONObject object, String key) {
        Object value = object.opt(key);
        if (value == null || value == JSONObject.NULL) {
            return "";
        }
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (Math.abs(d - Math.rint(d)) < 0.0000001) {
                return String.valueOf((long) Math.rint(d));
            }
            return String.valueOf(d);
        }
        return Json.str(value).trim();
    }

    private static String firstNonEmpty(String first, String second) {
        if (first != null && !first.trim().isEmpty()) {
            return first.trim();
        }
        return second == null ? "" : second.trim();
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (UnsupportedEncodingException error) {
            return "";
        }
    }
}
