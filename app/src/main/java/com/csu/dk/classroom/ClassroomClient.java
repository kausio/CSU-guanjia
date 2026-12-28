package com.csu.dk.classroom;

import com.csu.dk.core.CasClient;
import com.csu.dk.core.HttpResult;
import com.csu.dk.core.HttpSession;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 空教室（outbook）接口客户端：两个公开 GET 接口，无需登录。
 *
 * <p><b>重要</b>：这两个接口只提供「今天」的实时状态，<b>没有日期参数</b>
 * （学校官方 pad 页面的调用签名就是
 * {@code building-schedules-pad-with-self-study?building_id=&floor_sort=asc&room_index=1&_t=}，
 * 传 {@code date} 服务端会直接忽略，实测 4 个不同日期返回的内容字节级完全相同）。
 * 所以 App 里不要再去"选日期"，否则显示的就是错误的数据。
 */
public final class ClassroomClient {

    public static final String BASE = "http://122.207.98.160";
    private static final String BUILDINGS_API = BASE + "/api/touch/campusBuildingRoom";
    private static final String SCHEDULE_API =
            BASE + "/api/schedules/building-schedules-pad-with-self-study";

    private final HttpSession session;

    public ClassroomClient(HttpSession session) {
        this.session = session;
    }

    public String fetchBuildings() throws IOException {
        return get(BUILDINGS_API);
    }

    /**
     * 抓取某栋楼「今天」的教室占用（实时接口，不支持指定日期）。
     *
     * <p>参数与学校官方 pad 页面完全一致：{@code floor_sort=asc&room_index=1&_t=时间戳}。
     */
    public String fetchBuildingDay(String buildingId) throws IOException {
        String url = SCHEDULE_API
                + "?building_id=" + urlEncode(buildingId)
                + "&floor_sort=asc"
                + "&room_index=1"
                + "&_t=" + System.currentTimeMillis();
        return get(url);
    }

    private String get(String url) throws IOException {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("user-agent", CasClient.UA);
        headers.put("accept", "application/json, text/plain, */*");
        headers.put("referer", BASE + "/nfc/");
        HttpResult result = session.get(url, headers);
        if (result == null || result.body == null) {
            throw new IOException("空教室接口没有返回内容");
        }
        return result.body;
    }

    private static String urlEncode(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception error) {
            return "";
        }
    }
}