package com.csu.dk.exam;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 教务系统「考试安排」抓取。
 *
 * <p>已实测确认的接口（正方 jsxsd）：
 * <pre>
 * POST http://csujwc.its.csu.edu.cn/jsxsd/xsks/xsksap_list
 *      xnxqid=&lt;学期&gt;  xqlb=  xqlbmc=  ticket=
 * </pre>
 * 返回一张 HTML 表格，列依次为：
 * 序号 / 考试阶段 / 考试场次 / 课程编号 / 课程名称 / 考试时间 / 考场 / 座位号 / 准考证号 / 备注说明 / 操作。
 *
 * <p>{@code xqlb} 留空表示查该学期全部阶段（期末/期中/期初）；传具体阶段时
 * 还需要同时给 {@code xqlbmc}（阶段中文名），否则查不到。
 */
public final class ExamClient {

    public static final String HOST = "csujwc.its.csu.edu.cn";
    private static final String BASE = "http://" + HOST;
    private static final String QUERY_PAGE =
            BASE + "/jsxsd/xsks/xsksap_query?Ves632DSdyV=NEW_XSD_KSBM";
    private static final String LIST_URL = BASE + "/jsxsd/xsks/xsksap_list";

    private ExamClient() {
    }

    /**
     * 用已登录的教务 Cookie 抓取指定学期的全部考试。
     *
     * @throws IOException 网络失败
     */
    public static ExamParser.Result fetch(String cookieHeader, String term) throws IOException {
        HttpSession session = new HttpSession();
        if (cookieHeader != null && !cookieHeader.trim().isEmpty()) {
            for (String part : cookieHeader.trim().split(";")) {
                String piece = part.trim();
                int split = piece.indexOf('=');
                if (split <= 0) {
                    continue;
                }
                session.addCookie(piece.substring(0, split).trim(),
                        piece.substring(split + 1).trim(), HOST);
            }
        }
        String effectiveTerm = term == null || term.trim().isEmpty()
                ? defaultTerm() : term.trim();

        // 先访问查询页，让会话带上必要的上下文（与浏览器行为一致）
        try {
            session.get(QUERY_PAGE, headers(BASE + "/jsxsd/framework/xsMain.jsp"));
        } catch (IOException ignored) {
            // 查询页拿不到也继续试列表接口
        }

        Map<String, String> form = new LinkedHashMap<>();
        form.put("xnxqid", effectiveTerm);
        form.put("xqlb", "");
        form.put("xqlbmc", "");
        form.put("ticket", "");
        Map<String, String> postHeaders = headers(QUERY_PAGE);
        postHeaders.put("content-type", "application/x-www-form-urlencoded");
        HttpResult result = session.postForm(LIST_URL, form, postHeaders);
        String body = result == null || result.body == null ? "" : result.body;
        ExamParser.Result parsed = ExamParser.parse(body, effectiveTerm);
        if (parsed.loginPage) {
            throw new IOException("教务系统登录已失效，请先在课表页「导入课表」重新登录一次");
        }
        return parsed;
    }

    /** 默认学年学期：8 月~次年 1 月为第 1 学期，2~7 月为第 2 学期。 */
    public static String defaultTerm() {
        java.util.Calendar now = java.util.Calendar.getInstance();
        int year = now.get(java.util.Calendar.YEAR);
        int month = now.get(java.util.Calendar.MONTH) + 1;
        if (month >= 8) {
            return year + "-" + (year + 1) + "-1";
        }
        if (month == 1) {
            return (year - 1) + "-" + year + "-1";
        }
        return (year - 1) + "-" + year + "-2";
    }

    /** 上一学期 / 下一学期（用于切换查看）。 */
    public static String shiftTerm(String term, int delta) {
        if (term == null || term.isEmpty()) {
            return defaultTerm();
        }
        String[] parts = term.split("-");
        if (parts.length < 3) {
            return defaultTerm();
        }
        try {
            int startYear = Integer.parseInt(parts[0]);
            int index = Integer.parseInt(parts[2]);
            index += delta;
            if (index > 2) {
                index = 1;
                startYear++;
            } else if (index < 1) {
                index = 2;
                startYear--;
            }
            return startYear + "-" + (startYear + 1) + "-" + index;
        } catch (Exception error) {
            return defaultTerm();
        }
    }

    private static Map<String, String> headers(String referer) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "text/html,application/xhtml+xml,*/*");
        if (referer != null) {
            headers.put("referer", referer);
        }
        return headers;
    }
}