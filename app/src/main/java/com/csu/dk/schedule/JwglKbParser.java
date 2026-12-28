package com.csu.dk.schedule;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 正方教务系统（jsxsd）课表接口 {@code /jsxsd/kbxx/getKbxx.do} 的返回解析。
 *
 * <p>返回是 JSON 数组，每个元素形如：
 * <pre>
 * {"jc":1,"xq":2,"kcmc":"形势与政策",
 *  "title":"课程名称：形势与政策\n上课教师：胡栋材[副教授]\n周次：8,12(周)\n星期：星期一\n节次：0102节\n上课地点：A座322\n"}
 * </pre>
 * 解析以 {@code title} 中的行内容为准（星期/节次都从 title 取），{@code kcmc} 作为课程名兜底。
 * 没有「星期」信息的条目（例如实验课汇总行）会记入 warnings 并跳过。
 */
public final class JwglKbParser {

    /** 解析结果：课程列表 + 跳过/异常说明。 */
    public static final class Result {
        public final List<Course> courses;
        public final List<String> warnings;

        public Result(List<Course> courses, List<String> warnings) {
            this.courses = courses == null ? new ArrayList<Course>() : courses;
            this.warnings = warnings == null ? new ArrayList<String>() : warnings;
        }
    }

    private static final String[] DAY_KEYS = {"一", "二", "三", "四", "五", "六", "日"};
    private static final String[] FIELD_NAMES = {
            "课程名称", "上课教师", "周次", "星期", "节次", "上课地点"
    };

    private JwglKbParser() {
    }

    /** 解析 getKbxx.do 返回的 JSON 文本。 */
    public static Result parse(String json) {
        List<Course> courses = new ArrayList<Course>();
        List<String> warnings = new ArrayList<String>();
        if (json == null || json.trim().isEmpty()) {
            warnings.add("课表接口返回为空");
            return new Result(courses, warnings);
        }
        JSONArray array;
        try {
            array = new JSONArray(json.trim());
        } catch (Exception error) {
            warnings.add("课表接口返回的不是 JSON 数组（可能登录已失效或需要验证码）");
            return new Result(courses, warnings);
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) {
                continue;
            }
            Course course = parseItem(item, warnings);
            if (course != null) {
                courses.add(course);
            }
        }
        Collections.sort(courses, (left, right) -> {
            if (left.dayOfWeek != right.dayOfWeek) {
                return left.dayOfWeek - right.dayOfWeek;
            }
            return left.startSection - right.startSection;
        });
        return new Result(courses, warnings);
    }

    private static Course parseItem(JSONObject item, List<String> warnings) {
        String title = item.optString("title", "");
        // 真实接口的 kcmc 会被截断（如「算法分析与...」），因此优先用 title 里的完整课程名。
        String nameFromTitle = "";
        String name = item.optString("kcmc", "").trim();
        String teacher = "";
        String location = "";
        String weeksText = "";
        String dayText = "";
        String sectionText = "";

        String[] lines = title.replace('\u21b5', '\n').replace("\\n", "\n").split("\n");
        for (String rawLine : lines) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            for (String field : FIELD_NAMES) {
                String prefix = field + "：";
                String prefixAscii = field + ":";
                if (line.startsWith(prefix)) {
                    String value = line.substring(prefix.length()).trim();
                    if ("课程名称".equals(field)) {
                        nameFromTitle = value;
                    } else if ("上课教师".equals(field)) {
                        teacher = value;
                    } else if ("周次".equals(field)) {
                        weeksText = value;
                    } else if ("星期".equals(field)) {
                        dayText = value;
                    } else if ("节次".equals(field)) {
                        sectionText = value;
                    } else if ("上课地点".equals(field)) {
                        location = value;
                    }
                    break;
                } else if (line.startsWith(prefixAscii)) {
                    String value = line.substring(prefixAscii.length()).trim();
                    if ("节次".equals(field)) {
                        sectionText = value;
                    }
                    break;
                }
            }
        }

        if (!nameFromTitle.isEmpty()) {
            name = nameFromTitle;
        }
        if (name.isEmpty()) {
            name = title.length() > 40 ? title.substring(0, 40) : title;
        }
        int dayOfWeek = parseDay(dayText);
        if (dayOfWeek <= 0) {
            dayOfWeek = fallbackDay(item);
        }
        int[] sections = parseSections(sectionText, item);
        if (dayOfWeek <= 0 || sections == null) {
            warnings.add("已跳过无法识别星期/节次的课程：" + abbreviate(name));
            return null;
        }
        List<Integer> weeks = parseWeeks(weeksText);
        return new Course(name, cleanTeacher(teacher), location,
                dayOfWeek, sections[0], sections[1], "", "", weeks);
    }

    private static int parseDay(String text) {
        if (text == null) {
            return 0;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return 0;
        }
        // 支持「星期一」「周一」「一」
        String trimmed = value.replace("星期", "").replace("周", "").trim();
        for (int i = 0; i < DAY_KEYS.length; i++) {
            if (trimmed.startsWith(DAY_KEYS[i])) {
                return i + 1;
            }
        }
        return 0;
    }

    /**
     * 接口里的 xq 是课表网格列号（星期一为 2），不能直接当周几用；
     * 仅在 title 里没有「星期」时作为兜底：xq-1，范围 1..7。
     */
    private static int fallbackDay(JSONObject item) {
        int xq = item.optInt("xq", 0);
        int day = xq - 1;
        return day >= 1 && day <= 7 ? day : 0;
    }

    private static int[] parseSections(String text, JSONObject item) {
        int[] fromText = parseSectionText(text);
        if (fromText != null) {
            return fromText;
        }
        // 兜底：jc 字段（正方课表网格行号，1 起）
        int jc = item.optInt("jc", 0);
        if (jc >= 1 && jc <= 12) {
            return new int[]{jc, jc};
        }
        return null;
    }

    public static int[] parseSectionText(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        String value = text.trim().replace("节", "");
        // 形式一：1-2、1~2
        int dash = Math.max(value.indexOf('-'), value.indexOf('~'));
        if (dash > 0) {
            int start = toInt(value.substring(0, dash));
            int end = toInt(value.substring(dash + 1));
            if (start >= 1 && end >= start && end <= 20) {
                return new int[]{start, end};
            }
            return null;
        }
        // 形式二：0102（四位，两节）
        if (value.length() == 4 && isDigits(value)) {
            int start = Integer.parseInt(value.substring(0, 2));
            int end = Integer.parseInt(value.substring(2, 4));
            if (start >= 1 && end >= start) {
                return new int[]{start, end};
            }
            return null;
        }
        // 形式三：单个数字
        int single = toInt(value);
        if (single >= 1 && single <= 20) {
            return new int[]{single, single};
        }
        return null;
    }

    /** 解析「8,12」「1-16」「3-9,11-18」「1-16(单周)」「17」等周次写法。 */
    public static List<Integer> parseWeeks(String text) {
        List<Integer> weeks = new ArrayList<Integer>();
        if (text == null) {
            return weeks;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return weeks;
        }
        boolean oddOnly = value.contains("单周");
        boolean evenOnly = value.contains("双周");
        value = value.replace("(单周)", "").replace("(双周)", "")
                .replace("（单周）", "").replace("（双周）", "")
                .replace("(周)", "").replace("（周）", "").replace("周", "");
        for (String part : value.split("[,，;；、]")) {
            String piece = part.trim();
            if (piece.isEmpty()) {
                continue;
            }
            int dash = Math.max(piece.indexOf('-'), piece.indexOf('~'));
            if (dash > 0) {
                int start = toInt(piece.substring(0, dash));
                int end = toInt(piece.substring(dash + 1));
                if (start >= 1 && end >= start && end <= 60) {
                    for (int week = start; week <= end; week++) {
                        addWeek(weeks, week, oddOnly, evenOnly);
                    }
                }
            } else {
                int single = toInt(piece);
                if (single >= 1 && single <= 60) {
                    addWeek(weeks, single, oddOnly, evenOnly);
                }
            }
        }
        Collections.sort(weeks);
        return weeks;
    }

    private static void addWeek(List<Integer> weeks, int week, boolean oddOnly, boolean evenOnly) {
        if (oddOnly && week % 2 == 0) {
            return;
        }
        if (evenOnly && week % 2 == 1) {
            return;
        }
        if (!weeks.contains(Integer.valueOf(week))) {
            weeks.add(Integer.valueOf(week));
        }
    }

    private static String cleanTeacher(String text) {
        if (text == null || text.trim().isEmpty()) {
            return "";
        }
        String value = text.replaceAll("\\[[^\\]]*\\]", "");
        String[] parts = value.split("[,，、;；/]");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            String name = part.trim();
            if (name.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('、');
            }
            builder.append(name);
        }
        return builder.toString();
    }

    private static boolean isDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static int toInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception error) {
            return -1;
        }
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        String text = value.replace('\n', ' ').trim();
        return text.length() > 30 ? text.substring(0, 30) + "…" : text;
    }

// ------------------------------------------------------------------
    // 校历解析：从教务「校历查看」页推导开学第一周周一
    // ------------------------------------------------------------------

    /**
     * 从校历页 HTML 解析「第 1 教学周的周一」时间戳（本地时区 00:00）；解析不到返回 0。
     *
     * <p>校历表格每行一周，行首单元格是教学周序号，后面 7 个单元格带
     * {@code title="2026年09月07"} 形式的日期。第 1 周那一行通常从周日开始，
     * 所以取该行里第一个「周一」作为开学第一周周一。
     */
    public static long parseFirstMonday(String html) {
        if (html == null || html.isEmpty()) {
            return 0L;
        }
        java.util.regex.Pattern rowPattern = java.util.regex.Pattern.compile(
                "<tr[^>]*>\\s*<td[^>]*>\\s*1\\s*</td>([\\s\\S]{0,1500}?)</tr>");
        java.util.regex.Matcher rowMatcher = rowPattern.matcher(html);
        String scope = rowMatcher.find() ? rowMatcher.group(1) : html;
        java.util.regex.Matcher dateMatcher = java.util.regex.Pattern
                .compile("title='(\\d{4})年(\\d{1,2})月(\\d{1,2})'")
                .matcher(scope);
        long fallback = 0L;
        while (dateMatcher.find()) {
            int year = Integer.parseInt(dateMatcher.group(1));
            int month = Integer.parseInt(dateMatcher.group(2));
            int day = Integer.parseInt(dateMatcher.group(3));
            java.util.Calendar calendar = java.util.Calendar.getInstance();
            calendar.set(year, month - 1, day, 0, 0, 0);
            calendar.set(java.util.Calendar.MILLISECOND, 0);
            int weekday = calendar.get(java.util.Calendar.DAY_OF_WEEK);
            if (weekday == java.util.Calendar.MONDAY) {
                return calendar.getTimeInMillis();
            }
            if (fallback == 0L) {
                // 该行第一个日期：按「周一为一周之首」推算本周周一
                int offset = (java.util.Calendar.MONDAY - weekday + 7) % 7;
                fallback = calendar.getTimeInMillis()
                        + offset * 24L * 60L * 60L * 1000L;
            }
        }
        return fallback;
    }
}
