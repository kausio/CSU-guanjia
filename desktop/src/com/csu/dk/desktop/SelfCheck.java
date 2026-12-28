package com.csu.dk.desktop;

import com.csu.dk.classroom.ClassroomParser;
import com.csu.dk.ecard.EcardParser;
import com.csu.dk.library.LibraryParser;
import com.csu.dk.lms.LmsParser;
import com.csu.dk.mail.MailParser;
import com.csu.dk.schedule.ScheduleParser;

/**
 * 无界面自检：--selftest 运行，验证核心解析与本地存储（不需要真实账号）。
 */
final class SelfCheck {

    private static int passed = 0;
    private static int failed = 0;

    private SelfCheck() {
    }

    static void run() {
        System.out.println("中南管家 Windows " + DesktopApp.VERSION + " 自检");
        System.out.println();

        check("课表文本解析", () -> {
            ScheduleParser.Result result = ScheduleParser.parse(ScheduleParser.sampleText());
            if (result.courses.isEmpty()) {
                throw new AssertionError("没有解析出课程");
            }
            return result.courses.size() + " 门课";
        });

        check("畅课待办解析", () -> {
            String json = "{\"todo_list\":[{\"id\":1,\"title\":\"实验报告\",\"type\":\"homework\","
                    + "\"end_time\":\"2027-01-09T15:59:00Z\",\"course_name\":\"计算机组成原理\"}]}";
            LmsParser.Result result = LmsParser.parseTodos(json);
            if (!result.ok || result.todos.size() != 1) {
                throw new AssertionError("解析失败");
            }
            return result.todos.get(0).title + " / " + result.todos.get(0).courseName;
        });

        check("图书馆 cURL 解析", () -> {
            String jwt = "eyJhbGciOiJIUzUxMiJ9"
                    + ".eyJzdWIiOiI3NTg3NTAiLCJncm91cENvZGUiOiI4MDAzODgifQ"
                    + ".klp2qw1NKU4lKWnzKiECLdER_xs3j_YL4HwJXUfvb9IFklXBQSfShGEU8Ml72rFz";
            LibraryParser.Auth auth = LibraryParser.parseAuth(
                    "curl -H 'jwtOpacAuth: " + jwt + "' -H 'groupCode: 800388'");
            if (!auth.valid()) {
                throw new AssertionError("鉴权解析失败");
            }
            return "groupCode=" + auth.groupCode;
        });

        check("空教室楼栋解析", () -> {
            String json = "{\"code\":0,\"data\":{\"list\":[{\"campus_id\":\"c1\","
                    + "\"campus_name\":\"潇湘校区\",\"buildings\":["
                    + "{\"building_id\":\"b1\",\"building_name\":\"A座\",\"rooms\":[]}]}]}}";
            int count = ClassroomParser.parseBuildings(json).size();
            if (count == 0) {
                throw new AssertionError("没有楼栋");
            }
            return count + " 栋教学楼";
        });

        check("邮箱 sid 提取", () -> {
            String sid = MailParser.extractSid("Coremail=abc; Coremail.sid=SID123");
            if (!"SID123".equals(sid)) {
                throw new AssertionError("sid 提取错误");
            }
            return sid;
        });

        check("校园卡金额换算", () -> {
            String json = "{\"code\":200,\"success\":true,\"data\":{\"card\":[{"
                    + "\"db_balance\":96,\"db_elec_balance\":1200,\"unsettled\":0,"
                    + "\"account\":\"0922\",\"card_name\":\"校园卡\"}]}}";
            EcardParser.CardInfo info = EcardParser.parse(json);
            return "余额 " + info.balanceYuan() + " 元";
        });

        check("本地配置与加密存储", () -> {
            DesktopPrefs prefs = new DesktopPrefs();
            prefs.addAccount("selftest_user");
            prefs.setPassword("selftest_user", "p@ss w0rd 中文");
            String read = prefs.password("selftest_user");
            prefs.removeAccount("selftest_user");
            if (!"p@ss w0rd 中文".equals(read)) {
                throw new AssertionError("加解密往返失败");
            }
            return "配置目录 " + prefs.directory().getAbsolutePath();
        });

        System.out.println();
        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private interface Body {
        String run() throws Exception;
    }

    private static void check(String name, Body body) {
        try {
            String detail = body.run();
            passed++;
            System.out.println("PASS " + name + (detail == null || detail.isEmpty() ? "" : "  (" + detail + ")"));
        } catch (Throwable error) {
            failed++;
            System.out.println("FAIL " + name + " -> " + error);
        }
    }
}
