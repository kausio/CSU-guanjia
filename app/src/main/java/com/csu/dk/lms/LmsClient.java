package com.csu.dk.lms;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 畅课（TronClass）客户端：Cookie 鉴权。
 *
 * <p>已对接的接口：
 * <ul>
 *   <li>作业待办：GET /api/todos</li>
 *   <li>我的课程：GET /api/my-courses?page=1&amp;page_size=50</li>
 *   <li>课程章节：GET /api/courses/{id}/modules</li>
 *   <li>课程活动：GET /api/courses/{id}/activities?sub_course_id=0（课件在 type=material 里）</li>
 *   <li>课件下载地址：GET /api/uploads/{uploadId}/url（返回带签名的 lrp.csu.edu.cn 直链）</li>
 * </ul>
 */
public final class LmsClient {

    public static final String BASE = "https://lms.csu.edu.cn";
    private static final String TODOS_API = BASE + "/api/todos";
    private static final String HOST = "lms.csu.edu.cn";

    private final HttpSession session;
    private final boolean ready;

    public LmsClient(HttpSession session, String cookie) {
        this.session = session;
        boolean ok = false;
        if (cookie != null) {
            for (String part : cookie.split(";")) {
                String piece = part.trim();
                int split = piece.indexOf('=');
                if (split <= 0) {
                    continue;
                }
                String name = piece.substring(0, split).trim();
                String value = piece.substring(split + 1).trim();
                if (name.equalsIgnoreCase("role_token") || name.equalsIgnoreCase("session")) {
                    session.addCookie(name, value, HOST);
                    if (name.equalsIgnoreCase("session")) {
                        ok = true;
                    }
                }
            }
        }
        this.ready = ok;
    }

    public boolean ready() {
        return ready;
    }

    public String fetchTodos() throws IOException {
        return get(TODOS_API);
    }

    /** 我的课程。 */
    public List<LmsCourse> myCourses() throws IOException {
        String body = get(BASE + "/api/my-courses?page=1&page_size=50");
        List<LmsCourse> result = new ArrayList<LmsCourse>();
        try {
            JSONObject root = new JSONObject(body.trim());
            JSONArray array = root.optJSONArray("courses");
            if (array == null) {
                return result;
            }
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String id = item.optString("id", "");
                String name = item.optString("name", "");
                if (id.isEmpty() || name.isEmpty()) {
                    continue;
                }
                result.add(new LmsCourse(id, name));
            }
        } catch (Exception error) {
            throw new IOException("解析课程列表失败：" + error.getMessage());
        }
        return result;
    }

    /** 课程章节（用于给课件分组）。 */
    public List<LmsModule> modules(String courseId) throws IOException {
        String body = get(BASE + "/api/courses/" + courseId + "/modules");
        List<LmsModule> result = new ArrayList<LmsModule>();
        try {
            JSONObject root = new JSONObject(body.trim());
            JSONArray array = root.optJSONArray("modules");
            if (array == null) {
                return result;
            }
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                result.add(new LmsModule(item.optString("id", ""),
                        item.optString("name", ""), item.optInt("sort", 0)));
            }
        } catch (Exception error) {
            throw new IOException("解析章节失败：" + error.getMessage());
        }
        return result;
    }

    /** 课程课件（type=material 活动里的附件）。 */
    public List<LmsCourseware> courseware(String courseId) throws IOException {
        String body = get(BASE + "/api/courses/" + courseId + "/activities?sub_course_id=0");
        List<LmsCourseware> result = new ArrayList<LmsCourseware>();
        try {
            JSONObject root = new JSONObject(body.trim());
            JSONArray array = root.optJSONArray("activities");
            if (array == null) {
                return result;
            }
            for (int i = 0; i < array.length(); i++) {
                JSONObject activity = array.optJSONObject(i);
                if (activity == null || !"material".equals(activity.optString("type", ""))) {
                    continue;
                }
                String title = activity.optString("title", "").trim();
                String moduleId = activity.optString("module_id", "");
                if ("0".equals(moduleId)) {
                    moduleId = "";
                }
                JSONArray uploads = activity.optJSONArray("uploads");
                if (uploads == null) {
                    continue;
                }
                for (int k = 0; k < uploads.length(); k++) {
                    JSONObject upload = uploads.optJSONObject(k);
                    if (upload == null || upload.optBoolean("deleted", false)) {
                        continue;
                    }
                    String id = upload.optString("id", "");
                    String name = upload.optString("name", "");
                    if (id.isEmpty() || name.isEmpty()) {
                        continue;
                    }
                    boolean allowDownload = upload.optBoolean("allow_download", true);
                    result.add(new LmsCourseware(id, name, upload.optLong("size", 0L),
                            title, moduleId, allowDownload));
                }
            }
        } catch (Exception error) {
            throw new IOException("解析课件失败：" + error.getMessage());
        }
        return result;
    }

    /** 取课件签名下载地址（lrp.csu.edu.cn 直链，可独立下载）。 */
    public String uploadUrl(String uploadId) throws IOException {
        String body = get(BASE + "/api/uploads/" + uploadId + "/url");
        try {
            JSONObject root = new JSONObject(body.trim());
            String url = root.optString("url", "");
            if (url.isEmpty()) {
                throw new IOException("没有拿到下载地址");
            }
            return url;
        } catch (Exception error) {
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException("解析下载地址失败：" + error.getMessage());
        }
    }

    // ------------------------------------------------------------------

    private String get(String url) throws IOException {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "application/json, text/plain, */*");
        headers.put("referer", BASE + "/user/index");
        headers.put("x-requested-with", "XMLHttpRequest");
        HttpResult result = session.get(url, headers);
        if (result == null || result.body == null) {
            throw new IOException("畅课接口没有返回内容");
        }
        if (result.status == 401 || result.status == 403) {
            throw new IOException("畅课会话已失效，请重新登录");
        }
        if (result.status < 200 || result.status >= 300) {
            throw new IOException("HTTP " + result.status);
        }
        return result.body;
    }

    /** 课程。 */
    public static final class LmsCourse {
        public final String id;
        public final String name;

        public LmsCourse(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** 章节。 */
    public static final class LmsModule {
        public final String id;
        public final String name;
        public final int sort;

        public LmsModule(String id, String name, int sort) {
            this.id = id;
            this.name = name;
            this.sort = sort;
        }
    }

    /** 课件文件。 */
    public static final class LmsCourseware {
        public final String uploadId;
        public final String name;
        public final long size;
        /** 所属活动标题（例如「第1章 课件PPT」）。 */
        public final String activityTitle;
        /** 所属章节 id（可能为空）。 */
        public final String moduleId;
        public final boolean allowDownload;

        public LmsCourseware(String uploadId, String name, long size,
                             String activityTitle, String moduleId, boolean allowDownload) {
            this.uploadId = uploadId;
            this.name = name;
            this.size = size;
            this.activityTitle = activityTitle;
            this.moduleId = moduleId;
            this.allowDownload = allowDownload;
        }

        /** 人类可读大小。 */
        public String sizeText() {
            if (size <= 0) {
                return "";
            }
            if (size >= 1024L * 1024L) {
                return String.format(java.util.Locale.CHINA, "%.1f MB", size / 1048576.0);
            }
            return (size / 1024L) + " KB";
        }
    }
}