package com.csu.dk.classroom;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 空教室查询接口（outbook，`http://122.207.98.160`）的返回解析。
 *
 * <p>两个公开接口：
 * <ul>
 *   <li>{@code /api/touch/campusBuildingRoom} —— 校区 / 楼栋 / 教室列表</li>
 *   <li>{@code /api/schedules/building-schedules-pad-with-self-study?building_id=}
 *       —— 指定楼栋<b>今天</b>的教室占用（按节次 1..N），<b>没有日期参数</b></li>
 * </ul>
 *
 * <p>返回里的两处数据含义不同，别混用：
 * <ul>
 *   <li>{@code right_info[].room_info[]}（index + has_room_occupation）＝ 各节次的占用情况；</li>
 *   <li>{@code count_info.free_count}＝ 此刻实时空闲的房间数（21:00 无课时为全部房间数，
 *       而"全天无课"的房间往往只有个位数）。</li>
 * </ul>
 */
public final class ClassroomParser {

    /** 楼栋。 */
    public static final class Building {
        public final String id;
        public final String name;

        public Building(String id, String name) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
        }
    }

    /** 一间教室在某天的占用情况。 */
    public static final class RoomSlot {
        public final String id;
        public final String name;
        public final int floor;
        public final int seats;
        /** occupied[i] 表示第 i 节（1..maxIndex）是否被占用；下标 0 不用。 */
        public final boolean[] occupied;

        public RoomSlot(String id, String name, int floor, int seats, boolean[] occupied) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.floor = floor;
            this.seats = seats;
            this.occupied = occupied == null ? new boolean[1] : occupied;
        }

        public boolean isFreeAt(int period) {
            return period >= 1 && period < occupied.length && !occupied[period];
        }

        /** 该教室今天是否全天没有课。 */
        public boolean allDayFree() {
            for (int i = 1; i < occupied.length; i++) {
                if (occupied[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    /** 某栋楼今天的课表。 */
    public static final class DaySchedule {
        public final String buildingName;
        public final int maxPeriod;
        /** 全天没有课的房间数（本地统计）。 */
        public final int freeCount;
        public final int totalCount;
        /** 此刻实时空闲的房间数（接口 count_info.free_count；读不到时退化为 freeCount）。 */
        public final int currentFreeCount;
        public final List<RoomSlot> rooms;

        public DaySchedule(String buildingName, int maxPeriod, int freeCount, int totalCount,
                           int currentFreeCount, List<RoomSlot> rooms) {
            this.buildingName = buildingName == null ? "" : buildingName;
            this.maxPeriod = maxPeriod;
            this.freeCount = freeCount;
            this.totalCount = totalCount;
            this.currentFreeCount = currentFreeCount;
            this.rooms = rooms == null ? new ArrayList<RoomSlot>() : rooms;
        }

        /** 该节次空闲的教室。 */
        public List<RoomSlot> freeAt(int period) {
            List<RoomSlot> result = new ArrayList<RoomSlot>();
            for (RoomSlot room : rooms) {
                if (room.isFreeAt(period)) {
                    result.add(room);
                }
            }
            return result;
        }
    }

    private ClassroomParser() {
    }

    /** 解析校区/楼栋列表。 */
    public static List<Building> parseBuildings(String json) {
        List<Building> result = new ArrayList<Building>();
        JSONObject root = parseObject(json);
        if (root == null) {
            return result;
        }
        JSONObject data = root.optJSONObject("data");
        JSONArray campuses = data == null ? null : data.optJSONArray("list");
        if (campuses == null) {
            return result;
        }
        for (int i = 0; i < campuses.length(); i++) {
            JSONObject campus = campuses.optJSONObject(i);
            if (campus == null) {
                continue;
            }
            JSONArray buildings = campus.optJSONArray("buildings");
            if (buildings == null) {
                continue;
            }
            for (int j = 0; j < buildings.length(); j++) {
                JSONObject building = buildings.optJSONObject(j);
                if (building == null) {
                    continue;
                }
                result.add(new Building(building.optString("building_id", ""),
                        building.optString("building_name", "")));
            }
        }
        return result;
    }

    /** 解析某栋楼今天的教室占用。 */
    public static DaySchedule parseDay(String json) {
        JSONObject root = parseObject(json);
        if (root == null) {
            return new DaySchedule("", 0, 0, 0, 0, null);
        }
        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            return new DaySchedule("", 0, 0, 0, 0, null);
        }
        JSONObject building = data.optJSONObject("building");
        String buildingName = building == null ? "" : building.optString("name", "");
        int maxPeriod = data.optInt("max_index", 10);
        if (maxPeriod <= 0) {
            maxPeriod = 10;
        }

        // 教室容量在 floor_info 里
        java.util.Map<String, Integer> seats = new java.util.HashMap<String, Integer>();
        JSONArray floors = data.optJSONArray("floor_info");
        if (floors != null) {
            for (int i = 0; i < floors.length(); i++) {
                JSONObject floor = floors.optJSONObject(i);
                JSONArray rooms = floor == null ? null : floor.optJSONArray("rooms");
                if (rooms == null) {
                    continue;
                }
                for (int j = 0; j < rooms.length(); j++) {
                    JSONObject room = rooms.optJSONObject(j);
                    if (room == null) {
                        continue;
                    }
                    seats.put(room.optString("id", ""),
                            parseSeats(room.optString("seat_count", "0")));
                }
            }
        }

        List<RoomSlot> slots = new ArrayList<RoomSlot>();
        JSONArray right = data.optJSONArray("right_info");
        if (right != null) {
            for (int i = 0; i < right.length(); i++) {
                JSONObject room = right.optJSONObject(i);
                if (room == null) {
                    continue;
                }
                String id = room.optString("id", "");
                boolean[] occupied = new boolean[maxPeriod + 1];
                JSONArray info = room.optJSONArray("room_info");
                if (info != null) {
                    for (int j = 0; j < info.length(); j++) {
                        JSONObject item = info.optJSONObject(j);
                        if (item == null) {
                            continue;
                        }
                        int index = item.optInt("index", 0);
                        if (index >= 1 && index <= maxPeriod) {
                            occupied[index] = item.optInt("has_room_occupation", 0) == 1;
                        }
                    }
                }
                Integer seat = seats.get(id);
                slots.add(new RoomSlot(id, room.optString("name", ""),
                        room.optInt("floor", 0), seat == null ? 0 : seat.intValue(), occupied));
            }
        }

        // 本地统计「全天无课」
        int allDayFree = 0;
        for (RoomSlot slot : slots) {
            if (slot.allDayFree()) {
                allDayFree++;
            }
        }

        // 接口的实时空闲数
        JSONObject countInfo = data.optJSONObject("count_info");
        int currentFree = countInfo == null ? -1 : countInfo.optInt("free_count", -1);
        if (currentFree < 0) {
            currentFree = allDayFree;
        }

        return new DaySchedule(buildingName, maxPeriod, allDayFree, slots.size(), currentFree, slots);
    }

    private static int parseSeats(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception error) {
            return 0;
        }
    }

    private static JSONObject parseObject(String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            return new JSONObject(json.trim());
        } catch (Exception error) {
            return null;
        }
    }
}