package com.csu.dk.core;

/** 智慧学工业务接口错误（对应 Python zhxg.ZhxgError）。 */
public class ZhxgException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ZhxgException(String message) {
        super(message);
    }

    public ZhxgException(String message, Throwable cause) {
        super(message, cause);
    }
}
