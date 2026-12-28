package com.csu.dk.desktop;

import com.csu.dk.core.Buildings;
import com.csu.dk.core.CasClient;
import com.csu.dk.core.Checkin;
import com.csu.dk.core.CheckinException;
import com.csu.dk.core.HttpSession;
import com.csu.dk.core.LoginGuard;
import com.csu.dk.core.Outcome;
import com.csu.dk.core.ZhxgClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** 桌面版打卡：复用 core 的完整流程（CAS 登录 → 定位 → 打卡 → 校验）。 */
final class CheckinService {

    static final double JITTER_METERS = 30.0;
    private static final String GUARD_SCOPE = "checkin";

    interface Callback {
        void onAccountStart(String username, int index, int total);

        void onResult(String username, Outcome outcome);

        void onError(String username, String message);

        void onFinished(String summary);
    }

    private final DesktopPrefs prefs;
    private final Buildings buildings;

    CheckinService(DesktopPrefs prefs) {
        this.prefs = prefs;
        this.buildings = new Buildings(readBuildings());
    }

    /** 供一键登录复用：读取楼栋坐标数据。 */
    static String buildingsJson() {
        return readBuildings();
    }

    private static String readBuildings() {
        try {
            File file = new File("resources/buildings.json");
            if (!file.exists()) {
                file = new File("../desktop/resources/buildings.json");
            }
            if (!file.exists()) {
                return "";
            }
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (Exception error) {
            return "";
        }
    }

    /** 批量打卡（串行，账号间 800ms 间隔）。 */
    void runAll(List<String> usernames, boolean statusOnly, Callback callback) {
        int total = usernames.size();
        int success = 0;
        int failed = 0;
        for (int i = 0; i < total; i++) {
            String username = usernames.get(i);
            callback.onAccountStart(username, i + 1, total);
            try {
                Outcome outcome = runOne(username, statusOnly);
                callback.onResult(username, outcome);
                if (outcome.exitCode() == 1) {
                    failed++;
                } else {
                    success++;
                }
            } catch (Exception error) {
                callback.onError(username, describe(error));
                failed++;
            }
            if (i < total - 1) {
                try {
                    Thread.sleep(statusOnly ? 300L : 800L);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        callback.onFinished("共 " + total + " 个账号：完成 " + success + "，失败 " + failed);
    }

    Outcome runOne(String username, boolean statusOnly) throws IOException {
        LoginGuard.check(GUARD_SCOPE);
        String stateJson = prefs.state(username);
        JSONObject state = stateJson == null || stateJson.isEmpty() ? new JSONObject() : new JSONObject(stateJson);
        String password = prefs.password(username);
        if (password.isEmpty()) {
            throw new CheckinException("没有保存密码，请先在「账号」里填一次密码");
        }
        HttpSession session = createSession(state);
        ZhxgClient client = new ZhxgClient(session, nonEmpty(state, "casual"), nonEmpty(state, "token"));
        Checkin.Result result = Checkin.run(username, password, state, statusOnly,
                JITTER_METERS, client, null, buildings);
        Outcome outcome = result == null ? null : result.outcome;
        if (result != null && result.state != null) {
            prefs.setState(username, result.state.toString());
        }
        if (outcome != null && outcome.exitCode() == 0) {
            LoginGuard.onSuccess(GUARD_SCOPE);
        } else {
            LoginGuard.onFailure(GUARD_SCOPE);
        }
        return outcome == null ? new Outcome("failed", "打卡流程未返回结果", null, "", "") : outcome;
    }

    private static HttpSession createSession(JSONObject state) {
        JSONArray cookies = state == null ? null : state.optJSONArray("cookies");
        if (cookies == null || cookies.length() == 0) {
            return new HttpSession();
        }
        try {
            return new HttpSession(cookies);
        } catch (Exception error) {
            return new HttpSession();
        }
    }

    private static String nonEmpty(JSONObject object, String key) {
        if (object == null || !object.has(key) || object.isNull(key)) {
            return null;
        }
        String value = object.optString(key, null);
        return value == null || value.isEmpty() ? null : value;
    }

    static String describe(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        String message = error.getMessage();
        if (message == null || message.isEmpty()) {
            message = error.getClass().getSimpleName();
        }
        if (error instanceof CasClient.PasswordRequiredException) {
            return "密码错误或登录态失效：" + message;
        }
        return message;
    }
}
