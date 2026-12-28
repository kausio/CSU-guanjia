package com.csu.dk.lab;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大物实验「每次实验成绩」解析（纯函数，便于单测）。
 *
 * <p>数据来自两个接口（均需登录会话）：
 * <pre>
 * POST /XPK/StudentScoreSearch/GetStudentLabScore?SemID=&amp;CourseID=&amp;UserID=
 *      → rows[]：每次实验一条，含 LabName / LabScore / WeekName / Weeks / TeacherName
 * GET  /XPK/StudentScoreSearch/ShowScore?CourseID=&amp;StudentID=
 *      → Data.YXlist  预习分（ExamName, GainShowPoint）
 *        Data.BGlist  实验报告分（LabName, TotalScore）
 *        Data.Lablist 其余分项（LabName, LabScoreStructureID, LabScoreStructureScore）
 * </pre>
 */
public final class LabScoreParser {

    private LabScoreParser() {
    }

    /** 一次实验的成绩。 */
    public static final class LabScore {
        public String labName = "";
        public String teacher = "";
        public String weekName = "";
        public String weeks = "";
        public String labScore = "";
        /** 分项：名称 → 分数（按显示顺序）。 */
        public final Map<String, String> parts = new LinkedHashMap<String, String>();

        /** 「总成绩 90 · 预习 95 / 操作 95 / 报告 85」。 */
        public String summary() {
            StringBuilder builder = new StringBuilder();
            builder.append("总成绩 ").append(labScore.isEmpty() ? "—" : labScore);
            if (!parts.isEmpty()) {
                builder.append("（");
                boolean first = true;
                for (Map.Entry<String, String> entry : parts.entrySet()) {
                    if (!first) {
                        builder.append(" / ");
                    }
                    builder.append(shortName(entry.getKey())).append(" ")
                            .append(entry.getValue().isEmpty() ? "—" : entry.getValue());
                    first = false;
                }
                builder.append("）");
            }
            return builder.toString();
        }

        /** 分项短名：预习教师打分 → 预习，报告评分 → 报告。 */
        private static String shortName(String name) {
            if (name.contains("预习")) {
                return "预习";
            }
            if (name.contains("操作")) {
                return "操作";
            }
            if (name.contains("报告评分")) {
                return "报告";
            }
            if (name.contains("报告")) {
                return "报告";
            }
            return name;
        }
    }

    /** 解析实验成绩列表。 */
    public static List<LabScore> parse(String labScoreJson, String showScoreJson,
                                       List<LabClient.ScoreItem> structures) {
        List<LabScore> result = new ArrayList<LabScore>();
        if (labScoreJson == null || labScoreJson.trim().isEmpty()) {
            return result;
        }
        Map<String, String> structureNames = new LinkedHashMap<String, String>();
        if (structures != null) {
            for (LabClient.ScoreItem item : structures) {
                if (item != null && item.id != null && item.name != null
                        && !item.id.isEmpty() && !item.name.isEmpty()) {
                    structureNames.put(item.id.trim(), item.name.trim());
                }
            }
        }
        try {
            JSONObject root = new JSONObject(labScoreJson.trim());
            JSONArray rows = root.optJSONArray("rows");
            if (rows == null) {
                return result;
            }
            Map<String, Map<String, String>> preview = new LinkedHashMap<String, Map<String, String>>();
            Map<String, Map<String, String>> report = new LinkedHashMap<String, Map<String, String>>();
            Map<String, Map<String, String>> others = new LinkedHashMap<String, Map<String, String>>();
            parseShowScore(showScoreJson, structureNames, preview, report, others);

            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                LabScore score = new LabScore();
                score.labName = row.optString("LabName", "").trim();
                if (score.labName.isEmpty()) {
                    continue;
                }
                score.labScore = row.optString("LabScore", "").trim();
                score.teacher = row.optString("TeacherName", "").trim();
                score.weekName = row.optString("WeekName", "").trim();
                score.weeks = row.optString("Weeks", "").trim();

                String labKey = normalize(score.labName);
                Map<String, String> previewMap = preview.get(labKey);
                if (previewMap != null && !previewMap.isEmpty()) {
                    score.parts.put("预习教师打分", firstValue(previewMap));
                }
                Map<String, String> othersMap = others.get(labKey);
                if (othersMap != null) {
                    renameStructureParts(othersMap);
                    // 按「预习 → 操作 → 报告」的自然顺序写入
                    for (Map.Entry<String, String> entry : othersMap.entrySet()) {
                        if (!entry.getValue().isEmpty()) {
                            score.parts.put(entry.getKey(), entry.getValue());
                        }
                    }
                }
                Map<String, String> reportScore = report.get(labKey);
                if (reportScore != null && !reportScore.isEmpty()) {
                    String reportValue = firstValue(reportScore);
                    // 报告分未录入时是 0，不显示以免和「报告评分」混淆
                    if (!reportValue.isEmpty() && !"0".equals(reportValue)) {
                        score.parts.put("实验报告分", reportValue);
                    }
                }
                result.add(score);
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static void putIfPresent(Map<String, String> target, Map<String, String> source,
                                     String key) {
        String value = source.get(key);
        if (value != null && !value.isEmpty()) {
            target.put(key, value);
        }
    }

    private static String firstValue(Map<String, String> map) {
        for (String value : map.values()) {
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static void parseShowScore(String showScoreJson,
                                       Map<String, String> structureNames,
                                       Map<String, Map<String, String>> preview,
                                       Map<String, Map<String, String>> report,
                                       Map<String, Map<String, String>> others) {
        if (showScoreJson == null || showScoreJson.trim().isEmpty()) {
            return;
        }
        try {
            JSONObject root = new JSONObject(showScoreJson.trim());
            JSONObject data = root.optJSONObject("Data");
            if (data == null) {
                return;
            }
            JSONArray yx = data.optJSONArray("YXlist");
            if (yx != null) {
                for (int i = 0; i < yx.length(); i++) {
                    JSONObject item = yx.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String lab = normalize(item.optString("ExamName", ""));
                    put(preview, lab, "预习教师打分",
                            item.optString("GainShowPoint", "").trim());
                }
            }
            JSONArray bg = data.optJSONArray("BGlist");
            if (bg != null) {
                for (int i = 0; i < bg.length(); i++) {
                    JSONObject item = bg.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String lab = normalize(item.optString("LabName", ""));
                    put(report, lab, "实验报告分",
                            item.optString("TotalScore", "").trim());
                }
            }
            JSONArray lablist = data.optJSONArray("Lablist");
            if (lablist != null) {
                for (int i = 0; i < lablist.length(); i++) {
                    JSONObject item = lablist.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String lab = normalize(item.optString("LabName", ""));
                    String structureId = item.optString("LabScoreStructureID", "").trim();
                    String value = item.optString("LabStructureScore", "").trim();
                    if (value.isEmpty()) {
                        value = item.optString("LabScoreStructureScore", "").trim();
                    }
                    if (value.isEmpty()) {
                        continue;
                    }
                    String name = structureNames.get(structureId);
                    if (name == null || name.isEmpty()) {
                        name = "";
                    }
                    // 无结构名称时按结构 ID 顺序推断（真机数据：80=预习 81=操作 82=报告）
                    String probeName = name;
                    if (probeName.isEmpty()) {
                        probeName = "分项" + structureId;
                    }
                    put(others, lab, probeName, value);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void put(Map<String, Map<String, String>> target, String lab,
                            String name, String value) {
        if (lab.isEmpty() || name.isEmpty()) {
            return;
        }
        Map<String, String> bucket = target.get(lab);
        if (bucket == null) {
            bucket = new LinkedHashMap<String, String>();
            target.put(lab, bucket);
        }
        if (value != null && !value.isEmpty()) {
            bucket.put(name, value);
        }
    }

    /** 名称归一：去空格、去括号备注，便于两个接口对齐。 */
    private static String normalize(String name) {
        if (name == null) {
            return "";
        }
        String value = name.trim();
        int bracket = value.indexOf('（');
        if (bracket < 0) {
            bracket = value.indexOf('(');
        }
        if (bracket > 0) {
            value = value.substring(0, bracket);
        }
        return value.replaceAll("\\s+", "");
    }

    /** 结构名缺失时，按「预习 → 操作 → 报告」顺序给分项命名。 */
    private static void renameStructureParts(Map<String, String> parts) {
        boolean hasNamed = false;
        for (String key : parts.keySet()) {
            if (!key.startsWith("分项")) {
                hasNamed = true;
                break;
            }
        }
        if (hasNamed || parts.size() == 0) {
            return;
        }
        java.util.List<String> keys = new ArrayList<String>(parts.keySet());
        java.util.Collections.sort(keys, (a, b) -> {
            try {
                return Integer.parseInt(a.replace("分项", ""))
                        - Integer.parseInt(b.replace("分项", ""));
            } catch (Throwable ignored) {
                return a.compareTo(b);
            }
        });
        Map<String, String> renamed = new LinkedHashMap<String, String>();
        for (int i = 0; i < keys.size(); i++) {
            String name;
            if (keys.size() >= 3) {
                name = i == 0 ? "预习教师打分" : (i == keys.size() - 1 ? "报告评分" : "操作分");
            } else if (keys.size() == 2) {
                name = i == 0 ? "操作分" : "报告评分";
            } else {
                name = "操作分";
            }
            renamed.put(name, parts.get(keys.get(i)));
        }
        parts.clear();
        parts.putAll(renamed);
    }
}