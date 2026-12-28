package com.csu.dk.schedule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 课表文本解析（CSV 与教务系统粘贴的制表符/多空格文本）。 */
public final class ScheduleParser {
    /** 解析结果：成功的课程与逐行错误（错误文本含行号与原文）。 */
    public static final class Result {
        public final java.util.List<Course> courses;
        public final java.util.List<String> errors;

        public Result(java.util.List<Course> courses, java.util.List<String> errors) {
            this.courses = courses == null ? new ArrayList<Course>() : courses;
            this.errors = errors == null ? new ArrayList<String>() : errors;
        }
    }

    private static final Pattern MULTI_SPACE = Pattern.compile("[ \\u3000]{2,}");
    private static final Pattern ONE_SPACE = Pattern.compile("[ \\u3000]+");
    private static final Pattern TIME_RANGE = Pattern.compile(
            "^(\\d{1,2})\\s*[:：]\\s*(\\d{1,2})\\s*[-~—–－]\\s*(\\d{1,2})\\s*[:：]\\s*(\\d{1,2})$");
    private static final Pattern ANY_CLOCK = Pattern.compile("\\d{1,2}\\s*[:：]\\s*\\d{1,2}");

    private ScheduleParser() {
    }

    /** 解析用户粘贴的课表文本（支持 CSV 与教务系统复制的制表符/多空格文本），失败条目进 errors。 */
    public static Result parse(String raw) {
        List<Course> courses = new ArrayList<Course>();
        List<String> errors = new ArrayList<String>();
        if (raw == null || raw.trim().isEmpty()) {
            return new Result(courses, errors);
        }
        String[] lines = raw.split("\\r\\n|\\r|\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            int lineNumber = i + 1;
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                continue;
            }
            Course course = parseLine(line, lineNumber, errors);
            if (course != null) {
                courses.add(course);
            }
        }
        return new Result(courses, errors);
    }

    /** 解析结果示例文本（导入对话框里展示格式示例）。 */
    public static String sampleText() {
        return "高等数学,周一,1,2,A101,张三,1-16\n"
                + "大学英语,周三,3,4,外语楼201,李四,1-8\n"
                + "数据结构,周五,5,6,B203,王五,1-16";
    }

    private static Course parseLine(String line, int lineNumber, List<String> errors) {
        boolean tabbed = line.indexOf('\t') >= 0;
        List<String> fields;
        boolean spaced;
        if (tabbed) {
            fields = splitByTab(line);
            spaced = false;
        } else if (MULTI_SPACE.matcher(line).find()) {
            fields = splitTrim(MULTI_SPACE.split(line, -1));
            spaced = true;
        } else if (line.indexOf(',') >= 0) {
            fields = splitCsv(line);
            spaced = false;
        } else {
            fields = splitTrim(ONE_SPACE.split(line, -1));
            spaced = true;
        }

        if (fields.size() < 3) {
            return fail(errors, lineNumber, "列数不足（至少需要 课程名、星期、节次）", line);
        }

        // 可选时间列：08:00-09:35（可出现在任意列，解析后从列中移除）
        String startTime = "";
        String endTime = "";
        int timeIndex = -1;
        for (int i = 0; i < fields.size(); i++) {
            String token = fields.get(i) == null ? "" : fields.get(i).trim();
            if (token.isEmpty()) {
                continue;
            }
            Matcher matcher = TIME_RANGE.matcher(token);
            if (matcher.matches()) {
                String start = ScheduleMath.normalizeTime(matcher.group(1) + ":" + matcher.group(2));
                String end = ScheduleMath.normalizeTime(matcher.group(3) + ":" + matcher.group(4));
                if (start.isEmpty() || end.isEmpty()) {
                    return fail(errors, lineNumber, "时间格式无效（示例 08:00-09:35）", line);
                }
                startTime = start;
                endTime = end;
                timeIndex = i;
                break;
            }
        }
        if (timeIndex >= 0) {
            fields.remove(timeIndex);
        } else if (ANY_CLOCK.matcher(line).find()) {
            return fail(errors, lineNumber, "时间格式无效（示例 08:00-09:35）", line);
        }
        if (fields.size() < 3) {
            return fail(errors, lineNumber, "列数不足（至少需要 课程名、星期、节次）", line);
        }

        String name = fields.get(0) == null ? "" : fields.get(0).trim();
        if (name.isEmpty()) {
            return fail(errors, lineNumber, "课程名为空", line);
        }
        int dayOfWeek = parseDay(fields.get(1));
        if (dayOfWeek <= 0) {
            return fail(errors, lineNumber,
                    "星期无效（支持 1~7 / 一~日 / 周一~周日 / Mon~Sun）", line);
        }

        int startSection;
        int endSection;
        String location = "";
        String teacher = "";
        String weeksRaw = "";
        if (!tabbed && !spaced) {
            // CSV：课程名,星期,开始节次,结束节次,地点,教师,周次
            if (fields.size() < 4) {
                return fail(errors, lineNumber,
                        "列数不足（至少需要 课程名,星期,开始节次,结束节次）", line);
            }
            Integer start = parseSectionNumber(fields.get(2));
            Integer end = parseSectionNumber(fields.get(3));
            if (start == null || end == null) {
                return fail(errors, lineNumber, "节次格式无效（示例 1-2 / 1~2 / 1,2）", line);
            }
            startSection = start.intValue();
            endSection = end.intValue();
            location = field(fields, 4);
            teacher = field(fields, 5);
            StringBuilder weekBuilder = new StringBuilder();
            for (int i = 6; i < fields.size(); i++) {
                String part = fields.get(i) == null ? "" : fields.get(i).trim();
                if (part.isEmpty()) {
                    continue;
                }
                if (weekBuilder.length() > 0) {
                    weekBuilder.append(',');
                }
                weekBuilder.append(part);
            }
            weeksRaw = weekBuilder.toString();
        } else {
            int[] sections = parseSections(fields.get(2));
            if (sections == null) {
                return fail(errors, lineNumber, "节次格式无效（示例 1-2 / 1~2 / 1,2）", line);
            }
            startSection = sections[0];
            endSection = sections[1];
            if (tabbed) {
                location = field(fields, 3);
                teacher = field(fields, 4);
                weeksRaw = field(fields, 5);
            } else {
                List<String> rest = new ArrayList<String>();
                for (int i = 3; i < fields.size(); i++) {
                    rest.add(fields.get(i) == null ? "" : fields.get(i).trim());
                }
                int weeksIndex = -1;
                for (int i = rest.size() - 1; i >= 0; i--) {
                    String candidate = rest.get(i);
                    if (candidate.isEmpty()) {
                        continue;
                    }
                    if (isWeeksToken(candidate)) {
                        weeksIndex = i;
                        weeksRaw = candidate;
                        break;
                    }
                }
                if (weeksIndex >= 0) {
                    rest.remove(weeksIndex);
                }
                location = rest.size() > 0 ? rest.get(0) : "";
                teacher = rest.size() > 1 ? rest.get(1) : "";
            }
        }

        if (startSection < 1 || startSection > 12 || endSection < 1 || endSection > 12) {
            return fail(errors, lineNumber, "节次无效（应为 1~12）", line);
        }
        if (startSection > endSection) {
            return fail(errors, lineNumber, "节次范围非法（开始节次不能大于结束节次）", line);
        }

        List<Integer> weeks = new ArrayList<Integer>();
        if (!weeksRaw.trim().isEmpty()) {
            List<Integer> parsedWeeks = parseWeeks(weeksRaw);
            if (parsedWeeks == null) {
                return fail(errors, lineNumber, "周次格式无效（示例 1-16 或 1,3,5,7-9）", line);
            }
            weeks.addAll(parsedWeeks);
        }

        return new Course(name, teacher, location, dayOfWeek, startSection, endSection,
                startTime, endTime, weeks);
    }

    private static Course fail(List<String> errors, int lineNumber, String reason, String line) {
        errors.add("第 " + lineNumber + " 行：" + reason + "（原文：" + line + "）");
        return null;
    }

    private static String field(List<String> fields, int index) {
        if (index < 0 || index >= fields.size()) {
            return "";
        }
        String value = fields.get(index);
        return value == null ? "" : value.trim();
    }

    private static List<String> splitByTab(String line) {
        String[] parts = line.split("\t", -1);
        List<String> fields = new ArrayList<String>();
        for (String part : parts) {
            fields.add(part == null ? "" : part.trim());
        }
        while (!fields.isEmpty() && fields.get(fields.size() - 1).isEmpty()) {
            fields.remove(fields.size() - 1);
        }
        return fields;
    }

    private static List<String> splitTrim(String[] parts) {
        List<String> fields = new ArrayList<String>();
        for (String part : parts) {
            fields.add(part == null ? "" : part.trim());
        }
        while (!fields.isEmpty() && fields.get(fields.size() - 1).isEmpty()) {
            fields.remove(fields.size() - 1);
        }
        return fields;
    }

    /** 简化 CSV 拆分：支持双引号包裹与 "" 转义（周次 1,3,5 可用引号包住）。 */
    private static List<String> splitCsv(String line) {
        List<String> fields = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                fields.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString().trim());
        return fields;
    }

    private static int parseDay(String raw) {
        if (raw == null) {
            return 0;
        }
        String text = raw.trim().toLowerCase(Locale.ROOT).replace(".", "");
        if (text.isEmpty()) {
            return 0;
        }
        text = text.replace("星期", "").replace("礼拜", "").replace("周", "").trim();
        if ("一".equals(text) || "1".equals(text) || "mon".equals(text) || "monday".equals(text)) {
            return 1;
        }
        if ("二".equals(text) || "2".equals(text) || "tue".equals(text) || "tues".equals(text)
                || "tuesday".equals(text)) {
            return 2;
        }
        if ("三".equals(text) || "3".equals(text) || "wed".equals(text) || "wednesday".equals(text)) {
            return 3;
        }
        if ("四".equals(text) || "4".equals(text) || "thu".equals(text) || "thur".equals(text)
                || "thurs".equals(text) || "thursday".equals(text)) {
            return 4;
        }
        if ("五".equals(text) || "5".equals(text) || "fri".equals(text) || "friday".equals(text)) {
            return 5;
        }
        if ("六".equals(text) || "6".equals(text) || "sat".equals(text) || "saturday".equals(text)) {
            return 6;
        }
        if ("日".equals(text) || "天".equals(text) || "七".equals(text) || "7".equals(text)
                || "sun".equals(text) || "sunday".equals(text)) {
            return 7;
        }
        return 0;
    }

    /** CSV 单列节次：允许 "1" / "第1节"。 */
    private static Integer parseSectionNumber(String token) {
        if (token == null) {
            return null;
        }
        String text = token.trim().replaceAll("\\s+", "");
        if (text.startsWith("第")) {
            text = text.substring(1);
        }
        if (text.endsWith("节")) {
            text = text.substring(0, text.length() - 1);
        }
        return parseIntStrict(text);
    }

    /** 节次范围："1-2" / "1~2" / "1,2" / "第1-2节" / 单节 "5"。 */
    private static int[] parseSections(String token) {
        if (token == null) {
            return null;
        }
        String text = token.trim().replaceAll("\\s+", "");
        if (text.startsWith("第")) {
            text = text.substring(1);
        }
        if (text.endsWith("节")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.isEmpty()) {
            return null;
        }
        text = text.replace('~', '-').replace('—', '-').replace('–', '-').replace('－', '-')
                .replace('、', ',').replace('，', ',');
        String first;
        String second;
        int dash = text.indexOf('-');
        if (dash >= 0) {
            first = text.substring(0, dash);
            second = text.substring(dash + 1);
        } else if (text.indexOf(',') >= 0) {
            String[] parts = text.split(",", -1);
            if (parts.length != 2) {
                return null;
            }
            first = parts[0];
            second = parts[1];
        } else {
            first = text;
            second = text;
        }
        Integer start = parseIntStrict(first);
        Integer end = parseIntStrict(second);
        if (start == null || end == null) {
            return null;
        }
        return new int[]{start.intValue(), end.intValue()};
    }

    private static boolean isWeeksToken(String token) {
        String text = token == null ? "" : token.trim();
        if (text.isEmpty()) {
            return false;
        }
        if ("全".equals(text) || "每周".equals(text) || "每週".equals(text)) {
            return true;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if ("all".equals(lower) || "every".equals(lower) || "every week".equals(lower)) {
            return true;
        }
        boolean hasRange = text.indexOf('-') >= 0 || text.indexOf('~') >= 0
                || text.indexOf('—') >= 0 || text.indexOf('–') >= 0 || text.indexOf('－') >= 0;
        boolean hasList = text.indexOf(',') >= 0 || text.indexOf('、') >= 0 || text.indexOf('，') >= 0;
        boolean hasDigit = false;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) {
                hasDigit = true;
                break;
            }
        }
        if (!hasDigit) {
            return false;
        }
        if (text.endsWith("周") || text.endsWith("週")) {
            return true;
        }
        return hasRange || hasList;
    }

    /** 解析周次；空/全/每周 返回空列表（= 每周），格式非法返回 null。 */
    private static List<Integer> parseWeeks(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return new ArrayList<Integer>();
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if ("全".equals(text) || "每周".equals(text) || "每週".equals(text)
                || "all".equals(lower) || "every".equals(lower) || "every week".equals(lower)) {
            return new ArrayList<Integer>();
        }
        text = text.replace("第", "").replace("周", "").replace("週", "").trim();
        text = text.replace('，', ',').replace('、', ',').replace('~', '-').replace('—', '-')
                .replace('–', '-').replace('－', '-');
        text = text.replaceAll("[\\s\\u3000]+", "");
        if (text.isEmpty()) {
            return new ArrayList<Integer>();
        }
        List<Integer> weeks = new ArrayList<Integer>();
        for (String part : text.split(",", -1)) {
            if (part.isEmpty()) {
                return null;
            }
            int dash = part.indexOf('-');
            if (dash < 0) {
                Integer week = parseIntStrict(part);
                if (week == null || week.intValue() < 1) {
                    return null;
                }
                if (!weeks.contains(week)) {
                    weeks.add(week);
                }
            } else {
                Integer from = parseIntStrict(part.substring(0, dash));
                Integer to = parseIntStrict(part.substring(dash + 1));
                if (from == null || to == null || from.intValue() < 1 || to.intValue() < 1
                        || from.intValue() > to.intValue()) {
                    return null;
                }
                for (int week = from.intValue(); week <= to.intValue(); week++) {
                    Integer value = Integer.valueOf(week);
                    if (!weeks.contains(value)) {
                        weeks.add(value);
                    }
                }
            }
        }
        Collections.sort(weeks);
        return weeks;
    }

    private static Integer parseIntStrict(String text) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
