package com.csu.dk.ai;

import android.content.Context;

import com.csu.dk.AppPrefs;
import com.csu.dk.CourseStore;
import com.csu.dk.ExamStore;
import com.csu.dk.HomeworkStore;
import com.csu.dk.LmsTodoCache;
import com.csu.dk.WeatherGreeting;
import com.csu.dk.WeatherStore;
import com.csu.dk.schedule.Course;
import com.csu.dk.schedule.ScheduleMath;
import com.csu.dk.schedule.SectionTimes;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 把本机数据整理成 AI 的上下文。
 *
 * <p>相比第一版，这里补三件事，直接决定「回答是否显得聪明」：
 * <ol>
 *   <li><b>整周课表</b>而不是只有今天，才能回答「哪天最闲」「这周强度」；</li>
 *   <li><b>截止时间 + 剩余天数</b>，才能排优先级；</li>
 *   <li><b>App 功能速查</b>，用户问「怎么改打卡时间」时能给出本 App 的真实入口，
 *       而不是泛泛而谈。</li>
 * </ol>
 *
 * <p>只读本机缓存，不发网络请求；不含学号、密码、API Key 等敏感信息。
 */
public final class AiContext {

    private final Context context;
    private final AppPrefs prefs;
    private final CourseStore courseStore;
    private final HomeworkStore homeworkStore;

    public AiContext(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = new AppPrefs(this.context);
        this.courseStore = new CourseStore(this.context);
        this.homeworkStore = new HomeworkStore(this.context);
    }

    /** 系统提示词：角色 + 回答规范 + 真实数据 + App 使用说明。 */
    /** 按模型能力给提示词：小模型用精简版，大模型用完整版。 */
    public String systemPrompt(String model) {
        if (isSmallModel(model)) {
            return compactPrompt();
        }
        return systemPrompt();
    }

    /** 判断是不是能力较弱的小模型（flash / lite / mini / 7B / 8B 等）。 */
    static boolean isSmallModel(String model) {
        if (model == null) {
            return false;
        }
        String m = model.toLowerCase(Locale.ROOT);
        return m.contains("flash") || m.contains("lite") || m.contains("mini")
                || m.contains("7b") || m.contains("8b") || m.contains("tiny")
                || m.contains("nano") || m.contains("small");
    }

    /** 精简提示词（给小模型用，约 300 token）。 */
    private String compactPrompt() {
        StringBuilder builder = new StringBuilder();
        builder.append("你是中南大学学生的校园助手。\n");
        builder.append("规则：只回答用户问的这一句；下面的数据只是参考，没问就不要罗列；\n");
        builder.append("问怎么操作时只给操作路径；不确定就说不知道；中文，不超过 5 行。\n");
        builder.append("今天：").append(today()).append("\n");
        builder.append("今天课程：");
        List<Course> todayList = coursesToday();
        if (todayList.isEmpty()) {
            builder.append("无");
        } else {
            for (int i = 0; i < todayList.size(); i++) {
                Course course = todayList.get(i);
                if (i > 0) {
                    builder.append("；");
                }
                builder.append(course.name).append("（第").append(course.startSection)
                        .append("-").append(course.endSection).append("节");
                if (!course.location.isEmpty()) {
                    builder.append(" ").append(course.location);
                }
                builder.append("）");
            }
        }
        builder.append("\n最近待办：").append(topWork(3));
        builder.append("\n最近考试：").append(nextExamLine());
        builder.append("\n打卡：").append(prefs.getRaw("checkin_last_status", "未查询"))
                .append("；余额：").append(prefs.getRaw("card_balance", "未知"));
        com.csu.dk.weather.Weather weather = new WeatherStore(context).cached();
        if (weather != null) {
            builder.append("\n天气：").append(weather.description()).append("，")
                    .append(weather.rangeText());
        }
        builder.append("\n\n【再强调】直接回答用户的问题，不要复述整天的日程安排。");
        return builder.toString();
    }

    private List<Course> coursesToday() {
        List<Course> all = courseStore.courses();
        List<Course> result = new ArrayList<>();
        long firstMonday = courseStore.firstMondayMillis();
        int week = firstMonday > 0 ? ScheduleMath.weekOf(firstMonday, System.currentTimeMillis()) : 0;
        int today = ScheduleMath.dayOfWeek(System.currentTimeMillis());
        for (Course course : all) {
            if (course.dayOfWeek == today && (week <= 0 || course.inWeek(week))) {
                result.add(course);
            }
        }
        result.sort((a, b) -> Integer.compare(a.startSection, b.startSection));
        return result;
    }

    private String topWork(int limit) {
        List<String> lines = new ArrayList<>();
        List<com.csu.dk.lms.LmsParser.Todo> lms = LmsTodoCache.cached(context);
        long now = System.currentTimeMillis();
        for (com.csu.dk.lms.LmsParser.Todo todo : lms) {
            if (todo == null || (todo.endTimeMillis > 0 && todo.endTimeMillis < now)) {
                continue;
            }
            String line = todo.title;
            if (todo.endTimeMillis > 0) {
                line += "（" + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
                        .format(new Date(todo.endTimeMillis)) + "截止）";
            }
            lines.add(line);
            if (lines.size() >= limit) {
                break;
            }
        }
        for (HomeworkStore.Item item : homeworkStore.pending()) {
            if (lines.size() >= limit) {
                break;
            }
            String line = item.title;
            if (item.dueMillis > 0) {
                line += "（" + HomeworkStore.formatDate(item.dueMillis) + "截止）";
            }
            lines.add(line);
        }
        return lines.isEmpty() ? "无" : String.join("；", lines);
    }

    private String nextExamLine() {
        ExamStore store = new ExamStore(context);
        List<com.csu.dk.exam.Exam> exams = store.exams(store.term());
        long now = System.currentTimeMillis();
        com.csu.dk.exam.Exam next = null;
        for (com.csu.dk.exam.Exam exam : exams) {
            if (exam.startMillis <= 0 || exam.endMillis < now) {
                continue;
            }
            if (next == null || exam.startMillis < next.startMillis) {
                next = exam;
            }
        }
        if (next == null) {
            return "无";
        }
        return (next.courseName.isEmpty() ? next.session : next.courseName) + " "
                + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(next.startMillis))
                + (next.displayRoom().isEmpty() ? "" : " " + next.displayRoom());
    }

    public String systemPrompt() {
        StringBuilder builder = new StringBuilder();
        builder.append("你是「中南管家」App 内置的校园助手，服务中南大学（长沙·潇湘校区）的学生。\n");
        builder.append("【首要规则】只回答用户这一句问的东西。下面的数据是参考资料，"
                + "用户没问就不要主动汇报日程/作业/天气；问到操作（怎么改、在哪设置）时，"
                + "只给操作路径，不要附带日程总结。问题不清楚就先问一句澄清。\\n");
        builder.append("【回答规范】\n");
        builder.append("1. 中文，先给结论再补充理由；能引用下面真实数据就一定引用，不要编造。\n");
        builder.append("2. 数据里没有的信息，直接说「本机没有这项数据」，并告诉用户在哪里能查到。\n");
        builder.append("3. 涉及规划/建议时，给出具体安排（几点做什么、优先级排序），不要空话。\n");
        builder.append("4. 一般不超过 8 行；需要步骤时用 1. 2. 3. 分点。\n");
        builder.append("5. 不要输出学号、密码、API Key；也不要假装能查成绩、能代打卡。\n");
        builder.append("6. 用户问 App 怎么操作时，按下面【App 功能速查】给准确入口。\n\n");
        builder.append("今天是：").append(today()).append("。\n\n");

        builder.append("【本机数据（用户手机里的真实数据）】\n");
        builder.append(courseSection()).append("\n");
        builder.append(homeworkSection()).append("\n");
        builder.append(examSection()).append("\n");
        builder.append(statusSection()).append("\n");
        builder.append(weatherSection()).append("\n");

        builder.append("【App 功能速查】\n");
        builder.append("- 打卡：底部「首页」→ 打卡卡片；可设多个定时打卡时间，支持多账号\n");
        builder.append("- 课表：底部「课表」；右上「导入」从信息门户同步；点课程可改时间地点\n");
        builder.append("- 作业：底部「作业」；会自动同步畅课待办，也能手动新增\n");
        builder.append("- 空教室：底部「服务」→ 空教室；按教学楼/节次查（需校园网）\n");
        builder.append("- 成绩/考试：底部「服务」→ 考试安排；教务成绩在「服务」→ 教务系统\n");
        builder.append("- 天气与早安问候：「我的」→ 天气与问候（可设时间、可预览）\n");
        builder.append("- 邮箱/图书馆/畅课：「服务」里各自入口，首次需网页登录授权\n");
        builder.append("- 退出登录/卸载：「我的」→ 运行控制\n");
        builder.append("- AI 助手：底部「AI」；也支持快捷指令如「今天有什么课」「打开课表」\n");
        return builder.toString();
    }

    private String today() {
        Calendar calendar = Calendar.getInstance();
        String[] weekdays = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
        return new SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(new Date())
                + " " + weekdays[calendar.get(Calendar.DAY_OF_WEEK) - 1]
                + "，" + weekText()
                + "，现在 " + new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date());
    }

    private String weekText() {
        long firstMonday = courseStore.firstMondayMillis();
        if (firstMonday <= 0) {
            return "教学周未设置";
        }
        int week = ScheduleMath.weekOf(firstMonday, System.currentTimeMillis());
        return week >= 1 ? "第" + week + "教学周" : "学期未开始";
    }

    /** 课表：整周汇总 + 今天明细。 */
    private String courseSection() {
        List<Course> all = courseStore.courses();
        if (all.isEmpty()) {
            return "1. 课表：尚未导入（可在课表页点「导入」从信息门户同步）。";
        }
        SectionTimes times = courseStore.sectionTimes();
        long firstMonday = courseStore.firstMondayMillis();
        int week = firstMonday > 0 ? ScheduleMath.weekOf(firstMonday, System.currentTimeMillis()) : 0;
        StringBuilder builder = new StringBuilder("1. 课表（共 " + all.size() + " 门，本学期每周）：\n");

        // 整周汇总
        for (int day = 1; day <= 7; day++) {
            List<Course> dayCourses = new ArrayList<>();
            for (Course course : all) {
                if (course.dayOfWeek == day && (week <= 0 || course.inWeek(week))) {
                    dayCourses.add(course);
                }
            }
            if (dayCourses.isEmpty()) {
                continue;
            }
            dayCourses.sort((a, b) -> Integer.compare(a.startSection, b.startSection));
            builder.append("   ").append(dayName(day)).append("：");
            for (int i = 0; i < dayCourses.size(); i++) {
                Course course = dayCourses.get(i);
                if (i > 0) {
                    builder.append("；");
                }
                builder.append("第").append(course.startSection).append("-")
                        .append(course.endSection).append("节 ").append(course.name);
                if (!course.location.isEmpty()) {
                    builder.append("(").append(course.location).append(")");
                }
            }
            builder.append("\n");
        }

        // 今天明细（含时间，方便回答「几点上课」）
        int today = ScheduleMath.dayOfWeek(System.currentTimeMillis());
        List<Course> todayList = new ArrayList<>();
        for (Course course : all) {
            if (course.dayOfWeek == today && (week <= 0 || course.inWeek(week))) {
                todayList.add(course);
            }
        }
        builder.append("   今天（").append(dayName(today)).append("）：");
        if (todayList.isEmpty()) {
            builder.append("没有课。");
        } else {
            todayList.sort((a, b) -> Integer.compare(a.startSection, b.startSection));
            for (Course course : todayList) {
                builder.append("\n   - ").append(course.name)
                        .append(" 第").append(course.startSection).append("-")
                        .append(course.endSection).append("节（")
                        .append(times.start(course.startSection)).append("-")
                        .append(times.end(course.endSection)).append("）");
                if (!course.location.isEmpty()) {
                    builder.append("，").append(course.location);
                }
                if (!course.teacher.isEmpty()) {
                    builder.append("，").append(course.teacher);
                }
            }
        }
        return builder.toString();
    }

    /** 作业：带剩余时间，便于排优先级。 */
    private String homeworkSection() {
        List<HomeworkStore.Item> pending = homeworkStore.pending();
        List<com.csu.dk.lms.LmsParser.Todo> lms = LmsTodoCache.cached(context);
        long now = System.currentTimeMillis();
        StringBuilder builder = new StringBuilder("2. 待完成作业/任务：\n");
        int count = 0;
        for (com.csu.dk.lms.LmsParser.Todo todo : lms) {
            if (todo == null || (todo.endTimeMillis > 0 && todo.endTimeMillis < now)) {
                continue;
            }
            builder.append("   - ").append(todo.title);
            if (!todo.courseName.isEmpty()) {
                builder.append("（").append(todo.courseName).append("）");
            }
            if (todo.endTimeMillis > 0) {
                builder.append("，截止 ")
                        .append(new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
                                .format(new Date(todo.endTimeMillis)))
                        .append(hoursLeft(todo.endTimeMillis));
            }
            builder.append("\n");
            count++;
            if (count >= 8) {
                break;
            }
        }
        for (HomeworkStore.Item item : pending) {
            if (count >= 10) {
                break;
            }
            builder.append("   - ").append(item.title);
            if (!item.course.isEmpty()) {
                builder.append("（").append(item.course).append("）");
            }
            if (item.dueMillis > 0) {
                builder.append("，截止 ").append(HomeworkStore.formatDate(item.dueMillis))
                        .append(hoursLeft(item.dueMillis));
            }
            builder.append("\n");
            count++;
        }
        if (count == 0) {
            builder.append("   暂无。\n");
        }
        return builder.toString();
    }

    /** 考试：全部未过期的，含倒计时。 */
    private String examSection() {
        ExamStore store = new ExamStore(context);
        List<com.csu.dk.exam.Exam> exams = store.exams(store.term());
        long now = System.currentTimeMillis();
        StringBuilder builder = new StringBuilder("3. 考试安排：\n");
        int count = 0;
        for (com.csu.dk.exam.Exam exam : exams) {
            if (exam.startMillis <= 0 || exam.endMillis < now) {
                continue;
            }
            builder.append("   - ").append(exam.courseName.isEmpty() ? exam.session : exam.courseName)
                    .append("，")
                    .append(new SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA)
                            .format(new Date(exam.startMillis)));
            if (exam.endMillis > exam.startMillis) {
                builder.append("-").append(new SimpleDateFormat("HH:mm", Locale.CHINA)
                        .format(new Date(exam.endMillis)));
            }
            if (!exam.displayRoom().isEmpty()) {
                builder.append("，").append(exam.displayRoom());
            }
            if (!exam.seat.isEmpty()) {
                builder.append("，座位 ").append(exam.seat);
            }
            long days = (exam.startMillis - now) / (24L * 60L * 60L * 1000L);
            builder.append("（还有 ").append(Math.max(0, days)).append(" 天）\n");
            count++;
            if (count >= 8) {
                break;
            }
        }
        if (count == 0) {
            builder.append("   暂无即将到来的考试。\n");
        }
        return builder.toString();
    }

    /** 打卡 / 余额 / 服务开通状态。 */
    private String statusSection() {
        StringBuilder builder = new StringBuilder("4. 其他状态：\n");
        String status = prefs.getRaw("checkin_last_status", "");
        String time = prefs.getRaw("checkin_last_time", "");
        builder.append("   - 今日打卡：");
        if (status.isEmpty()) {
            builder.append("还没有查询记录。");
        } else {
            builder.append(status).append(time.isEmpty() ? "" : "（" + time + "）").append("。");
        }
        boolean auto = prefs.autoEnabled();
        int accounts = prefs.accounts() == null ? 0 : prefs.accounts().size();
        builder.append("\n   - 自动打卡：").append(auto ? "已开启" : "未开启")
                .append("；账号数：").append(accounts).append("。");
        String balance = prefs.getRaw("card_balance", "");
        builder.append("\n   - 校园卡余额：").append(balance.isEmpty() ? "未查询" : balance + " 元").append("。");
        return builder.toString();
    }

    /** 天气（首页卡片同源）。 */
    private String weatherSection() {
        com.csu.dk.weather.Weather weather = new WeatherStore(context).cached();
        if (weather == null) {
            return "5. 天气：暂无缓存。";
        }
        return "5. 天气（长沙校区）：" + weather.description() + "，" + weather.rangeText()
                + "，降水概率 " + weather.rainProbability + "%。"
                + WeatherGreeting.cardTip(weather);
    }

    private static String hoursLeft(long targetMillis) {
        long left = targetMillis - System.currentTimeMillis();
        if (left <= 0) {
            return "（已截止）";
        }
        long hours = left / (60L * 60L * 1000L);
        if (hours < 24) {
            return "（剩 " + hours + " 小时）";
        }
        return "（剩 " + (hours / 24) + " 天）";
    }

    private static String dayName(int day) {
        String[] names = {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        return day >= 1 && day <= 7 ? names[day] : "";
    }
}
