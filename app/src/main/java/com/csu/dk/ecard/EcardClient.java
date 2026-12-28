package com.csu.dk.ecard;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 慧新E校校园卡接口客户端。
 *
 * <p>鉴权方式：把浏览器地址栏里的 {@code synjones-auth=<JWT>} 作为同名请求头发送。
 * 令牌有效期约 1 天，过期后需要重新从浏览器复制。
 */
public final class EcardClient {

    public static final String BASE = "https://ecard.csu.edu.cn";
    private static final String CARD_API = BASE + "/berserker-app/ykt/tsm/queryCurrentCard?visitor=0";

    private final HttpSession session;

    public EcardClient(HttpSession session) {
        this.session = session;
    }

    /** 拉取当前校园卡信息（原始 JSON）。 */
    public String fetchCurrentCard(String token) throws IOException {
        String effective = EcardParser.extractToken(token);
        if (effective.isEmpty()) {
            throw new IllegalArgumentException("没有有效的校园卡令牌（synjones-auth）");
        }
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "application/json, text/plain, */*");
        headers.put("referer", BASE + "/plat-pc/");
        headers.put("synjones-auth", effective);
        HttpResult result = session.get(CARD_API, headers);
        if (result == null || result.body == null) {
            throw new IOException("校园卡接口没有返回内容");
        }
        return result.body;
    }
}