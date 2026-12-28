package com.csu.dk.library;

import org.json.JSONObject;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** 图书馆 OPAC（汇文）客户端：只需两个请求头即可鉴权。 */
public final class LibraryClient {

    public static final String BASE = "https://opac.lib.csu.edu.cn";
    private static final String USER_API = BASE + "/find/userInfo/getUserInfo";
    private static final String LOAN_API = BASE + "/find/loanInfo/loanList";
    private static final String HISTORY_API = BASE + "/find/loanInfo/loanHistoryList";

    private final HttpSession session;
    private final LibraryParser.Auth auth;

    public LibraryClient(HttpSession session, String jwt, String groupCode) {
        this.session = session;
        this.auth = new LibraryParser.Auth(jwt, groupCode);
    }

    public boolean hasAuth() {
        return auth.valid();
    }

    public String fetchUserInfo() throws IOException {
        return get(USER_API);
    }

    public String fetchLoans(int page, int rows) throws IOException {
        return post(LOAN_API, page, rows);
    }

    /** 借阅历史（返回结构同借阅列表，没有 loanNum）。 */
    public String fetchHistory(int page, int rows) throws IOException {
        return post(HISTORY_API, page, rows);
    }

    private String post(String url, int page, int rows) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("page", page);
            body.put("rows", rows);
            body.put("searchType", 1);
            body.put("searchContent", "");
            body.put("sortType", 0);
            body.put("startDate", JSONObject.NULL);
            body.put("endDate", JSONObject.NULL);
        } catch (Exception error) {
            throw new IOException("构造请求失败");
        }
        Map<String, String> headers = headers();
        headers.put("content-type", "application/json;charset=UTF-8");
        HttpResult result = session.postRaw(url, body.toString(), headers);
        if (result == null || result.body == null) {
            throw new IOException("借阅接口没有返回内容");
        }
        return result.body;
    }

    private String get(String url) throws IOException {
        HttpResult result = session.get(url, headers());
        if (result == null || result.body == null) {
            throw new IOException("图书馆接口没有返回内容");
        }
        return result.body;
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "application/json, text/plain, */*");
        headers.put("referer", BASE + "/");
        headers.put("content-language", "zh_CN");
        headers.put("x-lang", "CHI");
        headers.put("jwtOpacAuth", auth.jwt);
        headers.put("groupCode", auth.groupCode);
        return headers;
    }
}