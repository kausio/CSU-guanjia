package com.csu.dk.desktop;

import com.csu.dk.core.HttpSession;
import com.csu.dk.lms.LmsAutoLogin;
import com.csu.dk.lms.LmsClient;
import com.csu.dk.lms.LmsParser;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 畅课作业（待办）同步：一键登录时用统一身份认证自动登录畅课并拉取待办。
 *
 * <p>手机版走的是内置浏览器登录；电脑版复用同一套纯 Java 登录逻辑
 * （{@link LmsAutoLogin}：CAS → Keycloak 联邦 → 拿 session），
 * 因此用户不需要额外操作，一次一键登录即可拿到作业列表。
 */
final class LmsTodoStore {

    private static final String KEY_COOKIE = "lms.cookie";
    private static final String KEY_TODOS = "lms.todos";
    private static final String KEY_UPDATED = "lms.updated";

    private final DesktopPrefs prefs;

    LmsTodoStore(DesktopPrefs prefs) {
        this.prefs = prefs;
    }

    /** 同步结果。 */
    static final class SyncResult {
        final boolean ok;
        final int count;
        final String message;

        SyncResult(boolean ok, int count, String message) {
            this.ok = ok;
            this.count = count;
            this.message = message == null ? "" : message;
        }
    }

    /** 用账号密码同步（没有 Cookie 或 Cookie 失效时用）。 */
    SyncResult sync(String username, String password) {
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            return new SyncResult(false, 0, "没有可用的账号密码");
        }
        String cookie = prefs.getSecret(KEY_COOKIE);
        SyncResult result = fetchWithCookie(cookie);
        if (result.ok) {
            return result;
        }
        try {
            String fresh = LmsAutoLogin.login(username, password);
            if (fresh == null || fresh.isEmpty()) {
                String last = LmsAutoLogin.lastError();
                return new SyncResult(false, 0, last == null || last.isEmpty()
                        ? "畅课登录失败" : last);
            }
            prefs.setSecret(KEY_COOKIE, fresh);
            return fetchWithCookie(fresh);
        } catch (Throwable error) {
            return new SyncResult(false, 0, CheckinService.describe(error));
        }
    }

    /** 用已有 Cookie 拉取待办。 */
    SyncResult fetchWithCookie(String cookie) {
        if (cookie == null || cookie.isEmpty()) {
            return new SyncResult(false, 0, "没有畅课会话");
        }
        try {
            LmsClient client = new LmsClient(new HttpSession(), cookie);
            if (!client.ready()) {
                return new SyncResult(false, 0, "畅课会话无效");
            }
            LmsParser.Result parsed = LmsParser.parseTodos(client.fetchTodos());
            if (!parsed.ok) {
                return new SyncResult(false, 0, parsed.message);
            }
            save(parsed.todos);
            return new SyncResult(true, parsed.todos.size(), "已同步 " + parsed.todos.size() + " 项畅课待办");
        } catch (Throwable error) {
            return new SyncResult(false, 0, CheckinService.describe(error));
        }
    }

    /** 保存待办到本地。 */
    void save(List<LmsParser.Todo> todos) {
        JSONArray array = new JSONArray();
        if (todos != null) {
            for (LmsParser.Todo todo : todos) {
                if (todo == null) {
                    continue;
                }
                try {
                    JSONObject item = new JSONObject();
                    item.put("id", todo.id);
                    item.put("title", todo.title);
                    item.put("course", todo.courseName);
                    item.put("type", todo.type);
                    item.put("end", todo.endTimeMillis);
                    array.put(item);
                } catch (Exception ignored) {
                }
            }
        }
        prefs.set(KEY_TODOS, array.toString());
        prefs.set(KEY_UPDATED, String.valueOf(System.currentTimeMillis()));
    }

    /** 已保存的待办（来自畅课）。 */
    List<LmsParser.Todo> todos() {
        List<LmsParser.Todo> result = new ArrayList<>();
        String raw = prefs.get(KEY_TODOS, "");
        if (raw == null || raw.trim().isEmpty()) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                result.add(new LmsParser.Todo(
                        item.optLong("id", 0L),
                        item.optString("title", ""),
                        item.optString("course", ""),
                        item.optString("type", ""),
                        item.optLong("end", 0L)));
            }
        } catch (Exception ignored) {
        }
        result.sort((a, b) -> {
            long left = a.endTimeMillis <= 0 ? Long.MAX_VALUE : a.endTimeMillis;
            long right = b.endTimeMillis <= 0 ? Long.MAX_VALUE : b.endTimeMillis;
            return Long.compare(left, right);
        });
        return result;
    }

    /** 未过期的待办数量。 */
    int pendingCount() {
        long now = System.currentTimeMillis();
        int count = 0;
        for (LmsParser.Todo todo : todos()) {
            if (todo.endTimeMillis <= 0 || todo.endTimeMillis >= now) {
                count++;
            }
        }
        return count;
    }

    long updatedAt() {
        try {
            return Long.parseLong(prefs.get(KEY_UPDATED, "0"));
        } catch (Exception error) {
            return 0L;
        }
    }
}