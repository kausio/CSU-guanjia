package com.csu.dk.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 内部 JSON 工具。
 * Android 平台自带的 org.json.JSONException 是受检异常（桌面 json jar 中为非受检），
 * 故所有可能抛 JSONException 的调用统一经此类包装，保证两端都能编译且异常语义清晰。
 */
final class Json {
    private Json() {
    }

    /** 解析 JSON 对象；解析失败返回 null（调用方自行决定回退行为）。 */
    static JSONObject parseObject(String text) {
        if (text == null) {
            return null;
        }
        try {
            return new JSONObject(text);
        } catch (JSONException e) {
            return null;
        }
    }

    /** 向 JSONObject 写入字段（键非空时写失败视为内部错误）。 */
    static JSONObject put(JSONObject object, String key, Object value) {
        try {
            object.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException("JSON 写入失败：" + key, e);
        }
        return object;
    }

    static String str(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return "";
        }
        return String.valueOf(value);
    }

    static boolean truthy(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return false;
        }
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue() != 0.0;
        }
        if (value instanceof String) {
            // 学校接口常用字符串表示布尔（"0"/"1"、"true"/"false"、"否"/"是"）。
            // 之前只判空，会把 "0"、"false" 当成 true，导致「没打卡却显示已打卡」。
            String text = ((String) value).trim().toLowerCase(java.util.Locale.ROOT);
            return !(text.isEmpty()
                    || "0".equals(text) || "false".equals(text) || "no".equals(text)
                    || "n".equals(text) || "null".equals(text)
                    || "否".equals(text) || "不是".equals(text) || "无".equals(text));
        }
        if (value instanceof JSONArray) {
            return ((JSONArray) value).length() > 0;
        }
        if (value instanceof JSONObject) {
            return ((JSONObject) value).length() > 0;
        }
        return true;
    }

    static Double toDouble(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return null;
        }
        if (value instanceof Number) {
            return Double.valueOf(((Number) value).doubleValue());
        }
        if (value instanceof String) {
            try {
                return Double.valueOf(((String) value).trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
