package com.csu.dk.core;

import java.io.IOException;

import org.json.JSONObject;

/** 智慧学工接口（便于测试注入 fake 实现）。 */
public interface ZhxgApi {
    String login(String username, String password) throws IOException;

    boolean hasLoginCookie();

    JSONObject dkStatus(String dklb) throws IOException;

    JSONObject checkLocation(double jd, double wd, String dklb) throws IOException;

    /**
     * 提交打卡。
     *
     * <p>ticket 携带 2026-12 学校新协议字段（可为 null，兼容旧调用）：
     * {@code dkNonce}（状态接口下发的一次性防重放票据）、{@code dwsj}（服务器时间校准后的
     * 定位时间戳，毫秒）、{@code accuracy}（定位精度，米）、{@code dwly}（定位来源）、
     * {@code wxCode}（微信小程序登录凭证，第三方客户端无法生成，通常为空）。
     */
    JSONObject submitDk(double jd, double wd, String dkbc, String dkdz, JSONObject ticket)
            throws IOException;

    JSONObject monthStats(String rq, String dklb) throws IOException;
}
