package com.csu.dk.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 一次 HTTP 请求的结果。 */
public final class HttpResult {
    public final int status;
    public final String url;
    public final String body;
    /** 原始响应字节（二进制接口如图片验证码使用）。 */
    public final byte[] raw;
    public final Map<String, String> headers;

    public HttpResult(int status, String url, String body, Map<String, String> headers) {
        this(status, url, body, null, headers);
    }

    public HttpResult(int status, String url, String body, byte[] raw,
                      Map<String, String> headers) {
        this.status = status;
        this.url = url;
        this.body = body == null ? "" : body;
        this.raw = raw == null ? new byte[0] : raw;
        Map<String, String> copy = new LinkedHashMap<String, String>();
        if (headers != null) {
            copy.putAll(headers);
        }
        this.headers = Collections.unmodifiableMap(copy);
    }
}
