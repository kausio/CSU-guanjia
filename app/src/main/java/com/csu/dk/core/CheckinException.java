package com.csu.dk.core;

/** 打卡流程中的可预期失败（对应 Python 的 RuntimeError 文案）。 */
public class CheckinException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public CheckinException(String message) {
        super(message);
    }

    public CheckinException(String message, Throwable cause) {
        super(message, cause);
    }
}
