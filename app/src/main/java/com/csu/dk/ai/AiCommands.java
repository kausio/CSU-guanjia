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
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 快捷指令：不耗 API 就能回答的常见问题 + 页面跳转。
 *
 * <p>命中规则时直接返回本地答案（或用 Intent 打开页面），没命中才交给 AI，
 * 这样「今天有什么课」这类高频问题既快又省钱。
 */
public final class AiCommands {

    /** 指令结果：是否命中、回复文案、要打开的页面（可为 null）。 */
    public static final class Result {
        public final boolean handled;
        public final String reply;
        /** 要打开的页面类名（为空表示不跳转）。 */
        public final String target;

        Result(boolean handled, String reply, String target) {
            this.handled = handled;
            this.reply = reply == null ? "" : reply;
            this.target = target;
        }

        static Result none() {
            return new Result(false, "", null);
        }

        static Result answer(String reply) {
            return new Result(true, reply, null);
        }

        static Result open(String reply, String target) {
            return new Result(true, reply, target);
        }
    }

    private AiCommands() {
    }

    public static Result run(Context context, String input) {
        if (input == null) {
            return Result.none();
        }
        String text = input.trim();
        if (text.isEmpty()) {
            return Result.none();
        }
        Context app = context.getApplicationContext();

        // 0) 门禁：像「怎么安排作业」「为什么…」这类真问题一律交给 AI，
        //    不再用本地规则抢答（这是之前"接了 API 还是很笨"的主因）
        if (looksLikeRealQuestion(text)) {
            return Result.none();
        }

        // 1) 「打开 XX」类跳转（放前面，避免被内容问答抢走）
        String target = pageOf(text);
        if (target != null && containsAny(text, "打开", "进入", "去", "跳转")) {
            return Result.open("好的，已为你打开" + pageName(text) + "。", target);
        }

        // 2) 今天有什么课
        if (containsAny(text, "今天有什么课", "今天几节课", "今天有课吗", "今天的课", "今天课程")) {
            return Result.answer(todayCourses(app));
        }

        // 3) 作业 / 待办
        if (containsAny(text, "作业", "待办", "任务", "ddl", "DDL", "截止")) {
            return Result.answer(pendingWork(app));
        }

        // 4) 考试
        if (containsAny(text, "考试", "考场", "座位")) {
            return Result.answer(nextExam(app));
        }

        // 5) 打卡
        if (containsAny(text, "打卡", "签到")) {
            AppPrefs prefs = new AppPrefs(app);
            String status = prefs.getRaw("checkin_last_status", "");
            String time = prefs.getRaw("checkin_last_time", "");
            if (status.isEmpty()) {
                return Result.answer("还没有查询过打卡状态。打开「打卡」页点一下查询，我下次就能告诉你。");
            }
            return Result.answer("今日打卡：" + status + (time.isEmpty() ? "" : "（" + time + "）")
                    + "。需要的话可以说「打开打卡」。");
        }

        // 6) 校园卡
        if (containsAny(text, "余额", "校园卡", "饭卡")) {
            AppPrefs prefs = new AppPrefs(app);
            String balance = prefs.getRaw("card_balance", "");
            if (balance.isEmpty()) {
                return Result.answer("校园卡余额还没查到。可以对我说「打开校园卡」去查一次。");
            }
            return Result.answer("校园卡余额：" + balance + " 元。");
        }

        // 7) 天气
        if (containsAny(text, "天气", "下雨", "带伞", "温度", "多少度")) {
            com.csu.dk.weather.Weather weather = new WeatherStore(app).cached();
            if (weather == null) {
                return Result.answer("天气还没加载好，稍等一下再问我，或者打开首页看天气卡片。");
            }
            return Result.answer(weather.city + "现在" + weather.description() + "，"
                    + weather.rangeText() + "。" + WeatherGreeting.cardTip(weather));
        }

        return Result.none();
    }

    /** 「打开 XX」→ 目标页面。 */
    /** 识别「打开 XX」要跳转的页面类名（public 供单元测试）。 */
    public static String pageOf(String text) {
        if (text.contains("课表")) {
            return "com.csu.dk.TimetableActivity";
        }
        if (text.contains("作业")) {
            return "com.csu.dk.HomeworkActivity";
        }
        if (text.contains("考试")) {
            return "com.csu.dk.ExamActivity";
        }
        if (text.contains("打卡")) {
            return "com.csu.dk.MainActivity";
        }
        if (text.contains("校园卡") || text.contains("余额")) {
            return "com.csu.dk.CardActivity";
        }
        if (text.contains("空教室") || text.contains("教室")) {
            return "com.csu.dk.ClassroomActivity";
        }
        if (text.contains("邮箱") || text.contains("邮件")) {
            return "com.csu.dk.MailActivity";
        }
        return null;
    }

    private static String pageName(String text) {
        if (text.contains("课表")) {
            return "课表";
        }
        if (text.contains("作业")) {
            return "作业";
        }
        if (text.contains("考试")) {
            return "考试安排";
        }
        if (text.contains("打卡")) {
            return "打卡";
        }
        if (text.contains("校园卡") || text.contains("余额")) {
            return "校园卡";
        }
        if (text.contains("空教室") || text.contains("教室")) {
            return "空教室";
        }
        if (text.contains("邮箱") || text.contains("邮件")) {
            return "邮箱";
        }
        return "";
    }

    /** 今天的课程列表。 */
    static String todayCourses(Context app) {
        CourseStore store = new CourseStore(app);
        List<Course> all = store.courses();
        if (all.isEmpty()) {
            return "还没有导入课表。可以去课表页点「导入」，从信息门户登录后自动同步。";
        }
        long firstMonday = store.firstMondayMillis();
        int week = firstMonday > 0 ? ScheduleMath.weekOf(firstMonday, System.currentTimeMillis()) : 0;
        int today = ScheduleMath.dayOfWeek(System.currentTimeMillis());
        SectionTimes times = store.sectionTimes();
        List<Course> todayList = new ArrayList<Course>();
        for (Course course : all) {
            if (course.dayOfWeek == today && (week <= 0 || course.inWeek(week))) {
                todayList.add(course);
            }
        }
        if (todayList.isEmpty()) {
            return "今天没有课，可以安心安排自己的事。";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("今天有 ").append(todayList.size()).append(" 节课：");
        for (Course course : todayList) {
            builder.append("\n· ").append(course.name)
                    .append("（第").append(course.startSection).append("-")
                    .append(course.endSection).append("节，")
                    .append(times.start(course.startSection)).append("-")
                    .append(times.end(course.endSection)).append("）");
            if (!course.location.isEmpty()) {
                builder.append(" @").append(course.location);
            }
        }
        return builder.toString();
    }

    /** 待完成作业 / 畅课待办。 */
    static String pendingWork(Context app) {
        List<HomeworkStore.Item> pending = new HomeworkStore(app).pending();
        List<com.csu.dk.lms.LmsParser.Todo> todos = LmsTodoCache.cached(app);
        long now = System.currentTimeMillis();
        List<String> lines = new ArrayList<String>();
        List<Long> dues = new ArrayList<Long>();
        for (com.csu.dk.lms.LmsParser.Todo todo : todos) {
            if (todo == null || (todo.endTimeMillis > 0 && todo.endTimeMillis < now)) {
                continue;
            }
            lines.add("· " + todo.title + (todo.courseName.isEmpty() ? "" : "（" + todo.courseName + "）"));
            dues.add(todo.endTimeMillis);
        }
        for (HomeworkStore.Item item : pending) {
            lines.add("· " + item.title + (item.course.isEmpty() ? "" : "（" + item.course + "）"));
            dues.add(item.dueMillis);
        }
        if (lines.isEmpty()) {
            return "目前没有待完成作业，做得好 👍";
        }
        // 按截止时间排序（无截止的放最后）
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < lines.size(); i++) {
            order.add(i);
        }
        order.sort((left, right) -> {
            long l = dues.get(left) <= 0 ? Long.MAX_VALUE : dues.get(left);
            long r = dues.get(right) <= 0 ? Long.MAX_VALUE : dues.get(right);
            return Long.compare(l, r);
        });
        StringBuilder builder = new StringBuilder();
        builder.append("共 ").append(lines.size()).append(" 项待完成，最急的在前：");
        int limit = Math.min(5, order.size());
        for (int i = 0; i < limit; i++) {
            int index = order.get(i);
            builder.append("\n").append(lines.get(index));
            long due = dues.get(index);
            if (due > 0) {
                builder.append(" 截止 ")
                        .append(new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(due)));
            }
        }
        if (order.size() > limit) {
            builder.append("\n…还有 ").append(order.size() - limit).append(" 项");
        }
        return builder.toString();
    }

    /** 最近一场考试。 */
    static String nextExam(Context app) {
        ExamStore store = new ExamStore(app);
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
            return "没有查到即将到来的考试。可以打开「考试安排」从教务获取一次。";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("最近一场：").append(next.courseName.isEmpty() ? next.session : next.courseName);
        builder.append("\n· 时间：")
                .append(new SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA)
                        .format(new Date(next.startMillis)));
        if (!next.displayRoom().isEmpty()) {
            builder.append("\n· 考场：").append(next.displayRoom());
        }
        if (!next.seat.isEmpty()) {
            builder.append("（座位 ").append(next.seat).append("）");
        }
        long days = (next.startMillis - now) / (24L * 60L * 60L * 1000L);
        builder.append("\n· 还有 ").append(Math.max(0, days)).append(" 天");
        return builder.toString();
    }

    /**
     * 判断是不是「需要 AI 回答」的真实问题。
     *
     * <p>本地规则只该服务「短、指向明确」的查询（如「今天有什么课」「下门考试」）。
     * 一旦句子带了求解/求建议/求解释的意图，就交给模型，避免答非所问。
     */
    /** public 供单元测试。 */
    public static boolean looksLikeRealQuestion(String text) {
        if (text == null) {
            return false;
        }
        String t = text.trim();
        if (t.isEmpty()) {
            return false;
        }
        String[] intentWords = {
                "怎么", "如何", "为什么", "为啥", "什么区别", "是什么", "含义", "原理",
                "帮我", "建议", "分析", "规划", "安排", "推荐", "解释", "讲讲", "介绍",
                "能不能", "可不可以", "要不要", "该不该", "值不值", "好不好", "怎么样",
                "比较", "对比", "优劣", "策略", "方法", "步骤", "多久", "多少", "哪门",
                "复习", "预习", "计划", "提高", "技巧", "刷题", "自学", "时间管理",
                "哪个", "哪种", "谁更", "难", "容易", "值得", "有用", "会不会", "选哪",
        };
        for (String word : intentWords) {
            if (t.contains(word)) {
                return true;
            }
        }
        if (t.endsWith("？") || t.endsWith("?") || t.endsWith("吗")) {
            return true;
        }
        // 长句基本是在说事儿，不是查状态
        return t.length() > 16;
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}