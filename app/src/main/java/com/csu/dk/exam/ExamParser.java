package com.csu.dk.exam;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析教务系统「考试安排查询」返回的 HTML 表格。
 *
 * <p>页面结构（正方 jsxsd {@code /jsxsd/xsks/xsksap_list}）：
 * <pre>
 * 序号 | 考试阶段 | 考试场次 | 课程编号 | 课程名称 | 考试时间 | 考场 | 座位号 | 准考证号 | 备注说明 | 操作
 *   1  |  期末    | 25级大物A、B（二） | 140109T20 | 大学物理B（二）(信息类) | 2027-01-14 14:00~15:40 | 潇湘校区C座C座402 | 10 | | | 备注
 * </pre>
 *
 * <p>没有数据时只有表头；登录失效时会返回登录页（此时抛异常由上层处理）。
 */
public final class ExamParser {

    private static final Pattern ROW = Pattern.compile("(?is)<tr[^>]*>(.*?)</tr>");
    private static final Pattern CELL = Pattern.compile("(?is)<t[dh][^>]*>(.*?)</t[dh]>");
    private static final Pattern TAG = Pattern.compile("(?is)<[^>]+>");

    /** 形如 2027-01-14 14:00~15:40 / 2027-1-4 14:00-15:40 / 2027/01/14 14:00~15:40。 */
    private static final Pattern TIME_RANGE = Pattern.compile(
            "(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s*(\\d{1,2}):(\\d{2})\\s*[~\\-—至]\\s*(\\d{1,2}):(\\d{2})");
    /** 只有日期没有具体时间。 */
    private static final Pattern DATE_ONLY = Pattern.compile(
            "(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})");

    public static final class Result {
        public final List<Exam> exams;
        /** 解析中的非致命问题（如时间格式不认识）。 */
        public final List<String> warnings;
        /** 是否是登录页（会话失效）。 */
        public final boolean loginPage;

        Result(List<Exam> exams, List<String> warnings, boolean loginPage) {
            this.exams = exams;
            this.warnings = warnings;
            this.loginPage = loginPage;
        }
    }

    private ExamParser() {
    }

    /**
     * @param html 考试安排页 HTML
     * @param term 学期（写进每条记录的 term 字段）
     */
    public static Result parse(String html, String term) {
        List<Exam> exams = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (html == null || html.trim().isEmpty()) {
            return new Result(exams, warnings, false);
        }
        boolean loginPage = html.contains("id=\"userAccount\"")
                || html.contains("name=\"RANDOMCODE\"")
                || html.contains("LoginToXk");
        if (loginPage) {
            return new Result(exams, warnings, true);
        }

        Matcher row = ROW.matcher(html);
        while (row.find()) {
            String inner = row.group(1);
            List<String> cells = new ArrayList<>();
            Matcher cell = CELL.matcher(inner);
            while (cell.find()) {
                cells.add(text(cell.group(1)));
            }
            if (cells.size() < 9) {
                continue;
            }
            // 跳过表头
            if (cells.get(0).contains("序号") || cells.get(1).contains("考试阶段")) {
                continue;
            }
            String stage = cells.get(1);
            String session = cells.get(2);
            String courseCode = cells.get(3);
            String courseName = cells.get(4);
            String timeText = cells.get(5);
            String room = cells.get(6);
            String seat = cells.get(7);
            String ticket = cells.size() > 8 ? cells.get(8) : "";
            String note = cells.size() > 9 ? cells.get(9) : "";
            if (courseName.isEmpty() && timeText.isEmpty()) {
                continue;
            }
            long[] range = parseRange(timeText);
            if (range[0] == 0) {
                warnings.add("时间无法解析：" + timeText);
            }
            exams.add(new Exam(stage, session, courseCode, courseName, timeText,
                    range[0], range[1], room, seat, ticket, note, term));
        }

        // 按开始时间升序；没有时间的排最后
        Collections.sort(exams, new Comparator<Exam>() {
            @Override
            public int compare(Exam left, Exam right) {
                long a = left.startMillis == 0 ? Long.MAX_VALUE : left.startMillis;
                long b = right.startMillis == 0 ? Long.MAX_VALUE : right.startMillis;
                return Long.compare(a, b);
            }
        });
        return new Result(exams, warnings, false);
    }

    /** 把 {@code 2027-01-14 14:00~15:40} 解析成 [开始, 结束] 毫秒；失败返回 [0,0]。 */
    public static long[] parseRange(String text) {
        long[] result = {0L, 0L};
        if (text == null || text.trim().isEmpty()) {
            return result;
        }
        Matcher range = TIME_RANGE.matcher(text);
        if (range.find()) {
            int year = Integer.parseInt(range.group(1));
            int month = Integer.parseInt(range.group(2));
            int day = Integer.parseInt(range.group(3));
            int startHour = Integer.parseInt(range.group(4));
            int startMinute = Integer.parseInt(range.group(5));
            int endHour = Integer.parseInt(range.group(6));
            int endMinute = Integer.parseInt(range.group(7));
            result[0] = millis(year, month, day, startHour, startMinute);
            result[1] = millis(year, month, day, endHour, endMinute);
            if (result[1] < result[0]) {
                // 跨零点（极少见）
                result[1] += 24L * 60L * 60L * 1000L;
            }
            return result;
        }
        Matcher date = DATE_ONLY.matcher(text);
        if (date.find()) {
            result[0] = millis(Integer.parseInt(date.group(1)),
                    Integer.parseInt(date.group(2)), Integer.parseInt(date.group(3)), 0, 0);
        }
        return result;
    }

    private static long millis(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    /** 去掉标签、&nbsp; 与多余空白。 */
    private static String text(String html) {
        if (html == null) {
            return "";
        }
        String value = TAG.matcher(html).replaceAll(" ");
        value = value.replace("&nbsp;", " ").replace("&amp;", "&")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"");
        return value.replaceAll("[\\s\\u00a0\\u3000]+", " ").trim();
    }
}