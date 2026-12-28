package com.csu.dk.schedule;

import java.util.ArrayList;
import java.util.List;

/**
 * 周课表网格布局计算（纯 Java，便于单测）：把课程编排成「星期 × 节次」的矩形块，
 * 并对同一时间段的多门课程分配车道（lane），保证不互相覆盖、不丢课程。
 */
public final class TimetableLayout {

    /** 网格中的一个课程块。 */
    public static final class Block {
        public final Course course;
        public final int day;
        public final int startSection;
        public final int endSection;
        /** 车道序号（同一冲突组内从 0 开始）。 */
        public final int lane;
        /** 该冲突组的车道总数；1 表示无冲突。 */
        public final int lanes;

        Block(Course course, int lane, int lanes) {
            this.course = course;
            this.day = course.dayOfWeek;
            this.startSection = course.startSection;
            this.endSection = course.endSection;
            this.lane = lane;
            this.lanes = lanes;
        }

        public boolean conflict() {
            return lanes > 1;
        }
    }

    private TimetableLayout() {
    }

    /** 某一周需要展示的课程块（已按星期、节次排序并分配车道）。 */
    public static List<Block> build(List<Course> courses, int week) {
        List<Block> blocks = new ArrayList<>();
        if (courses == null || courses.isEmpty()) {
            return blocks;
        }
        for (int day = 1; day <= 7; day++) {
            List<Course> dayCourses = new ArrayList<>();
            for (Course course : courses) {
                if (course.dayOfWeek == day && course.inWeek(week)) {
                    dayCourses.add(course);
                }
            }
            if (dayCourses.isEmpty()) {
                continue;
            }
            // 按开始节次、结束节次排序，保证车道分配稳定
            java.util.Collections.sort(dayCourses, new java.util.Comparator<Course>() {
                @Override
                public int compare(Course left, Course right) {
                    if (left.startSection != right.startSection) {
                        return left.startSection - right.startSection;
                    }
                    return left.endSection - right.endSection;
                }
            });
            blocks.addAll(assignLanes(dayCourses));
        }
        return blocks;
    }

    /** 把存在时间重叠的课程分到不同车道。 */
    static List<Block> assignLanes(List<Course> dayCourses) {
        List<Block> result = new ArrayList<>();
        List<Course> group = new ArrayList<>();
        int groupEnd = 0;
        for (Course course : dayCourses) {
            if (group.isEmpty()) {
                group.add(course);
                groupEnd = course.endSection;
                continue;
            }
            if (course.startSection <= groupEnd) {
                group.add(course);
                groupEnd = Math.max(groupEnd, course.endSection);
            } else {
                result.addAll(colorize(group));
                group.clear();
                group.add(course);
                groupEnd = course.endSection;
            }
        }
        if (!group.isEmpty()) {
            result.addAll(colorize(group));
        }
        return result;
    }

    /** 组内按贪心分配车道，组内车道总数统一。 */
    private static List<Block> colorize(List<Course> group) {
        int size = group.size();
        if (size == 1) {
            List<Block> single = new ArrayList<>();
            single.add(new Block(group.get(0), 0, 1));
            return single;
        }
        int[] laneOf = new int[size];
        List<Integer> laneEnds = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            Course course = group.get(i);
            int lane = -1;
            for (int l = 0; l < laneEnds.size(); l++) {
                if (laneEnds.get(l) < course.startSection) {
                    lane = l;
                    break;
                }
            }
            if (lane < 0) {
                lane = laneEnds.size();
                laneEnds.add(course.endSection);
            } else {
                laneEnds.set(lane, course.endSection);
            }
            laneOf[i] = lane;
        }
        int lanes = laneEnds.size();
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            blocks.add(new Block(group.get(i), laneOf[i], lanes));
        }
        return blocks;
    }

    /** 网格需要的最大节次（至少 9 节，最多 12 节；有课程时按课程扩展）。 */
    public static int sectionCount(List<Course> courses, int week) {
        int max = 9;
        if (courses != null) {
            for (Course course : courses) {
                if (course.inWeek(week) && course.endSection > max) {
                    max = course.endSection;
                }
            }
        }
        if (max > SectionTimes.MAX_SECTIONS) {
            max = SectionTimes.MAX_SECTIONS;
        }
        return max;
    }

    /** 该周课程数。 */
    public static int courseCount(List<Course> courses, int week) {
        int count = 0;
        if (courses != null) {
            for (Course course : courses) {
                if (course.inWeek(week)) {
                    count++;
                }
            }
        }
        return count;
    }

    /** 两门课的周次是否有交集（空周次视为每周）。 */
    public static boolean weeksOverlap(Course left, Course right) {
        if (left == null || right == null) {
            return false;
        }
        if (left.weeks.isEmpty() || right.weeks.isEmpty()) {
            return true;
        }
        for (Integer week : left.weeks) {
            if (right.weeks.contains(week)) {
                return true;
            }
        }
        return false;
    }

    /** 找出与草稿同一天、同周且节次重叠的其它课程（exclude 通常是被编辑的课程本身）。 */
    public static List<Course> conflicts(List<Course> all, Course draft, Course exclude) {
        List<Course> result = new ArrayList<>();
        if (all == null || draft == null) {
            return result;
        }
        for (Course course : all) {
            if (course == exclude) {
                continue;
            }
            if (course.dayOfWeek != draft.dayOfWeek) {
                continue;
            }
            if (!weeksOverlap(course, draft)) {
                continue;
            }
            if (course.startSection <= draft.endSection
                    && course.endSection >= draft.startSection) {
                result.add(course);
            }
        }
        return result;
    }
}
