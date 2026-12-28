package com.csu.dk.schedule;

/**
 * 课程配色：按课程名稳定映射到固定色板（同一课程在任何周、任何教室颜色一致）。
 *
 * <p>色板取自设计稿，背景浅色 + 深色文字，保证对比度。
 */
public final class CoursePalette {

    /** 背景色（ARGB）。 */
    private static final int[] BACKGROUND = {
            0xFFE1F2F3, 0xFFF2E2F6, 0xFFCDEDFB, 0xFFFFF4C7,
            0xFFDDF5D6, 0xFFFFE8CA, 0xFFFFD4E3, 0xFFEAE7DF
    };

    /** 对应文字色。 */
    private static final int[] FOREGROUND = {
            0xFF426B6B, 0xFF78547F, 0xFF286477, 0xFF867022,
            0xFF49763D, 0xFF95652B, 0xFF913C59, 0xFF625D50
    };

    private CoursePalette() {
    }

    public static int size() {
        return BACKGROUND.length;
    }

    /** 稳定索引：仅由课程名决定。 */
    public static int indexOf(String courseName) {
        if (courseName == null || courseName.isEmpty()) {
            return 0;
        }
        int hash = 0;
        for (int i = 0; i < courseName.length(); i++) {
            hash = 31 * hash + courseName.charAt(i);
        }
        int index = Math.abs(hash) % BACKGROUND.length;
        return index;
    }

    public static int background(String courseName) {
        return BACKGROUND[indexOf(courseName)];
    }

    public static int foreground(String courseName) {
        return FOREGROUND[indexOf(courseName)];
    }

    /** 课程配色：优先用课程自带的 colorIndex（>=0），否则按名称自动。 */
    /** 按索引取背景色（供颜色选择器使用）。 */
    public static int backgroundAt(int index) {
        if (index < 0 || index >= BACKGROUND.length) {
            return BACKGROUND[0];
        }
        return BACKGROUND[index];
    }

    /** 按索引取文字色。 */
    public static int foregroundAt(int index) {
        if (index < 0 || index >= FOREGROUND.length) {
            return FOREGROUND[0];
        }
        return FOREGROUND[index];
    }

    public static int background(Course course) {
        return BACKGROUND[resolveIndex(course)];
    }

    public static int foreground(Course course) {
        return FOREGROUND[resolveIndex(course)];
    }

    /** 颜色名称（设置界面展示用）。 */
    public static String colorName(int index) {
        String[] names = {"薄荷", "紫藤", "天蓝", "柠檬", "青草", "杏橙", "樱粉", "沙灰"};
        if (index < 0 || index >= names.length) {
            return "自动";
        }
        return names[index];
    }

    static int resolveIndex(Course course) {
        if (course == null) {
            return 0;
        }
        int index = course.colorIndex;
        if (index >= 0 && index < BACKGROUND.length) {
            return index;
        }
        return indexOf(course.name);
    }
}