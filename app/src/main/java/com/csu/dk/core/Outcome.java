package com.csu.dk.core;

/** 一次打卡/查询的结果（对应 Python CheckinOutcome）。 */
public final class Outcome {
    public final String status;
    public final String message;
    public final String dksj;
    public final String window;
    public final String dkdz;

    public Outcome(String status, String message, String dksj, String window, String dkdz) {
        this.status = status == null ? "" : status;
        this.message = message == null ? "" : message;
        this.dksj = dksj;
        this.window = window == null ? "" : window;
        this.dkdz = dkdz == null ? "" : dkdz;
    }

    public int exitCode() {
        if ("success".equals(status) || "skipped".equals(status) || "no_task".equals(status)) {
            return 0;
        }
        if ("waiting".equals(status)) {
            return 2;
        }
        return 1;
    }
}
