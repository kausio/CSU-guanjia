package com.csu.dk.core;

import java.io.IOException;

import org.json.JSONObject;

/** 智慧学工接口（便于测试注入 fake 实现）。 */
public interface ZhxgApi {
    String login(String username, String password) throws IOException;

    boolean hasLoginCookie();

    JSONObject dkStatus(String dklb) throws IOException;

    JSONObject checkLocation(double jd, double wd, String dklb) throws IOException;

    JSONObject submitDk(double jd, double wd, String dkbc, String dkdz) throws IOException;

    JSONObject monthStats(String rq, String dklb) throws IOException;
}
