package com.csu.dk.weather;

/** WMO 天气代码 → 中文描述 + 简单分类（晴 / 云 / 雨 / 雪 / 雷）。 */
public final class WeatherCode {

    private WeatherCode() {
    }

    /** 中文描述，例如「小雨」「多云」「雷阵雨」。 */
    public static String describe(int code) {
        switch (code) {
            case 0:
                return "晴";
            case 1:
                return "晴间多云";
            case 2:
                return "多云";
            case 3:
                return "阴";
            case 45:
            case 48:
                return "雾";
            case 51:
            case 53:
            case 55:
                return "毛毛雨";
            case 56:
            case 57:
                return "冻雨";
            case 61:
                return "小雨";
            case 63:
                return "中雨";
            case 65:
                return "大雨";
            case 66:
            case 67:
                return "冻雨";
            case 71:
                return "小雪";
            case 73:
                return "中雪";
            case 75:
                return "大雪";
            case 77:
                return "雪粒";
            case 80:
                return "阵雨";
            case 81:
                return "强阵雨";
            case 82:
                return "暴雨";
            case 85:
            case 86:
                return "阵雪";
            case 95:
                return "雷阵雨";
            case 96:
            case 99:
                return "雷阵雨伴冰雹";
            default:
                return "未知";
        }
    }

    /** 是否是降水类天气。 */
    public static boolean isRain(int code) {
        return (code >= 51 && code <= 67) || (code >= 80 && code <= 82)
                || (code >= 95 && code <= 99);
    }

    public static boolean isSnow(int code) {
        return (code >= 71 && code <= 77) || code == 85 || code == 86;
    }

    public static boolean isThunder(int code) {
        return code >= 95 && code <= 99;
    }

    /** 是否晴好。 */
    public static boolean isClear(int code) {
        return code == 0 || code == 1;
    }

    /** 分类图标资源名（返回 drawable 名，由界面决定是否使用）。 */
    public static String iconName(int code) {
        if (isThunder(code)) {
            return "ic_weather_thunder";
        }
        if (isSnow(code)) {
            return "ic_weather_snow";
        }
        if (isRain(code)) {
            return "ic_weather_rain";
        }
        if (isClear(code)) {
            return "ic_weather_sun";
        }
        return "ic_weather_cloud";
    }
}