package cn.wtc.dianfei;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONObject;

/** Local cache and scheduling rules for the full-term timetable. */
final class TimetableStore {
    private static final String PREF = "timetable_v2";
    private static final String KEY_PLAN = "plan_json";
    static final String[] DAY_NAMES = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    static final class Course {
        int day;
        int startPeriod;
        int endPeriod;
        String startTime = "";
        String endTime = "";
        String code = "";
        String name = "";
        String teacher = "";
        String room = "";
        String type = "";
        String weeks = "";
        int[] activeWeeks = new int[0];

        boolean activeAt(int week) {
            if (activeWeeks == null) return false;
            for (int i = 0; i < activeWeeks.length; i++) if (activeWeeks[i] == week) return true;
            return false;
        }

        String periodText() {
            return startPeriod == endPeriod ? ("第" + startPeriod + "节") : ("第" + startPeriod + "-" + endPeriod + "节");
        }

        String timeText() {
            if (startTime.length() == 0) return "";
            return endTime.length() == 0 ? startTime : (startTime + "–" + endTime);
        }

        int startMinutes() { return parseMinutes(startTime, 0); }
        int endMinutes() { return parseMinutes(endTime, 23 * 60 + 59); }
    }

    static final class Plan {
        int week;
        String semester = "";
        String title = "";
        long syncedAt;
        boolean allWeeks = false;
        String[] dates = {"", "", "", "", "", "", ""};
        final ArrayList<Course> courses = new ArrayList<Course>();

        /**
         * Returns the classes active in one teaching week. The stored full-term data may contain
         * separate blocks for slightly different week ranges; adjacent active blocks of the same
         * class are merged for display (but never across the lunch break).
         */
        ArrayList<Course> coursesForWeek(int week) {
            ArrayList<Course> active = new ArrayList<Course>();
            for (int i = 0; i < courses.size(); i++) {
                Course c = courses.get(i);
                if (c.activeAt(week)) active.add(c);
            }
            Collections.sort(active, new Comparator<Course>() {
                @Override public int compare(Course a, Course b) {
                    if (a.day != b.day) return a.day - b.day;
                    if (a.startPeriod != b.startPeriod) return a.startPeriod - b.startPeriod;
                    int n = a.name.compareTo(b.name);
                    if (n != 0) return n;
                    return a.room.compareTo(b.room);
                }
            });
            ArrayList<Course> merged = new ArrayList<Course>();
            for (int i = 0; i < active.size(); i++) {
                Course c = active.get(i);
                Course last = merged.isEmpty() ? null : merged.get(merged.size() - 1);
                if (last != null && sameRunningBlock(last, c)) {
                    last.endPeriod = c.endPeriod;
                    if (c.endTime.length() > 0) last.endTime = c.endTime;
                } else {
                    merged.add(copyCourse(c));
                }
            }
            return merged;
        }

        private static boolean sameRunningBlock(Course a, Course b) {
            if (a.day != b.day || a.endPeriod + 1 != b.startPeriod) return false;
            if (a.endPeriod == 4 && b.startPeriod == 5) return false;
            return eq(a.code, b.code) && eq(a.name, b.name) && eq(a.teacher, b.teacher)
                    && eq(a.room, b.room) && eq(a.type, b.type);
        }

        ArrayList<Course> coursesForDay(int week, int day) {
            ArrayList<Course> all = coursesForWeek(week);
            ArrayList<Course> out = new ArrayList<Course>();
            for (int i = 0; i < all.size(); i++) if (all.get(i).day == day) out.add(all.get(i));
            return out;
        }

        int distinctCourseCount(int week) {
            ArrayList<String> names = new ArrayList<String>();
            ArrayList<Course> list = coursesForWeek(week);
            for (int i = 0; i < list.size(); i++) {
                String key = list.get(i).name + "|" + list.get(i).code;
                if (!names.contains(key)) names.add(key);
            }
            return names.size();
        }

        int distinctAllCourseCount() {
            ArrayList<String> names = new ArrayList<String>();
            for (int i = 0; i < courses.size(); i++) {
                String key = courses.get(i).name + "|" + courses.get(i).code;
                if (!names.contains(key)) names.add(key);
            }
            return names.size();
        }

        int highestTeachingWeek() {
            int max = week;
            for (int i = 0; i < courses.size(); i++) {
                int[] a = courses.get(i).activeWeeks;
                if (a == null) continue;
                for (int j = 0; j < a.length; j++) if (a[j] > max) max = a[j];
            }
            return max;
        }
    }

    static final class Hero {
        boolean valid;
        boolean ongoing;
        boolean stale;
        int day = -1;
        Course course;
        String tag = "";
        String meta = "";
    }

    private TimetableStore() {}

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static Course copyCourse(Course c) {
        Course d = new Course();
        d.day = c.day; d.startPeriod = c.startPeriod; d.endPeriod = c.endPeriod;
        d.startTime = c.startTime; d.endTime = c.endTime;
        d.code = c.code; d.name = c.name; d.teacher = c.teacher; d.room = c.room; d.type = c.type;
        d.weeks = c.weeks;
        d.activeWeeks = c.activeWeeks == null ? new int[0] : c.activeWeeks.clone();
        return d;
    }

    static Plan load(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_PLAN, "");
        if (raw == null || raw.length() == 0) return null;
        try {
            return parsePlan(new JSONObject(raw));
        } catch (Throwable t) {
            return null;
        }
    }

    static void save(Context context, Plan plan) {
        try {
            JSONObject obj = toJson(plan);
            context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit().putString(KEY_PLAN, obj.toString()).apply();
        } catch (Throwable ignored) {}
    }

    static void clear(Context context) {
        context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply();
    }

    static JSONObject toJson(Plan p) throws Exception {
        JSONObject o = new JSONObject();
        o.put("week", p.week);
        o.put("semester", p.semester);
        o.put("title", p.title);
        o.put("syncedAt", p.syncedAt);
        o.put("allWeeks", p.allWeeks);
        JSONArray dates = new JSONArray();
        for (int i = 0; i < 7; i++) dates.put(p.dates != null && i < p.dates.length && p.dates[i] != null ? p.dates[i] : "");
        o.put("dates", dates);
        JSONArray arr = new JSONArray();
        for (int i = 0; i < p.courses.size(); i++) {
            Course c = p.courses.get(i);
            JSONObject co = new JSONObject();
            co.put("day", c.day);
            co.put("startPeriod", c.startPeriod);
            co.put("endPeriod", c.endPeriod);
            co.put("startTime", c.startTime);
            co.put("endTime", c.endTime);
            co.put("code", c.code);
            co.put("name", c.name);
            co.put("teacher", c.teacher);
            co.put("room", c.room);
            co.put("type", c.type);
            co.put("weeks", c.weeks);
            JSONArray aw = new JSONArray();
            if (c.activeWeeks != null) for (int j = 0; j < c.activeWeeks.length; j++) aw.put(c.activeWeeks[j]);
            co.put("activeWeeks", aw);
            arr.put(co);
        }
        o.put("courses", arr);
        return o;
    }

    static Plan parsePlan(JSONObject obj) {
        Plan p = new Plan();
        p.week = obj.optInt("week", 0);
        p.semester = obj.optString("semester", "");
        p.title = obj.optString("title", "");
        p.syncedAt = obj.optLong("syncedAt", 0L);
        p.allWeeks = obj.optBoolean("allWeeks", false);
        JSONArray dates = obj.optJSONArray("dates");
        if (dates != null) {
            for (int i = 0; i < 7 && i < dates.length(); i++) p.dates[i] = dates.optString(i, "");
        }
        JSONArray arr = obj.optJSONArray("courses");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject co = arr.optJSONObject(i);
                if (co == null) continue;
                Course c = new Course();
                c.day = co.optInt("day", 0);
                c.startPeriod = co.optInt("startPeriod", co.optInt("start", 1));
                c.endPeriod = co.optInt("endPeriod", co.optInt("end", c.startPeriod));
                c.startTime = co.optString("startTime", "");
                c.endTime = co.optString("endTime", "");
                c.code = co.optString("code", "");
                c.name = co.optString("name", "");
                c.teacher = co.optString("teacher", "");
                c.room = co.optString("room", "");
                c.type = co.optString("type", "");
                c.weeks = co.optString("weeks", "");
                JSONArray aw = co.optJSONArray("activeWeeks");
                TreeSet<Integer> set = new TreeSet<Integer>();
                if (aw != null) {
                    for (int j = 0; j < aw.length(); j++) {
                        int w = aw.optInt(j, 0);
                        if (w >= 1 && w <= 30) set.add(w);
                    }
                }
                // v1.2 and earlier only cached the current week; treat those cards as active in that week.
                if (aw == null && p.week >= 1) set.add(p.week);
                c.activeWeeks = new int[set.size()];
                int idx = 0;
                for (Integer w : set) c.activeWeeks[idx++] = w;
                if (c.day >= 0 && c.day < 7 && c.name.length() > 0 && c.startPeriod >= 1 && c.activeWeeks.length > 0) p.courses.add(c);
            }
        }
        return p;
    }

    static int parseMinutes(String hhmm, int fallback) {
        try {
            String[] parts = hhmm.split(":");
            if (parts.length != 2) return fallback;
            return Integer.parseInt(parts[0].trim()) * 60 + Integer.parseInt(parts[1].trim());
        } catch (Throwable t) {
            return fallback;
        }
    }

    static int todayIndex(Calendar cal) {
        int sundayBased = cal.get(Calendar.DAY_OF_WEEK);
        return (sundayBased + 5) % 7;
    }

    static String[] defaultDatesForCurrentWeek(Calendar cal) {
        String[] out = new String[7];
        Calendar monday = (Calendar) cal.clone();
        monday.add(Calendar.DAY_OF_MONTH, -todayIndex(cal));
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd", Locale.CHINA);
        for (int i = 0; i < 7; i++) {
            out[i] = fmt.format(monday.getTime());
            monday.add(Calendar.DAY_OF_MONTH, 1);
        }
        return out;
    }

    /** Returns true only when cached weekday dates still match the real calendar week. */
    static boolean isCurrentWeek(Plan p, Calendar now) {
        if (p == null || p.dates == null) return false;
        String[] expected = defaultDatesForCurrentWeek(now);
        int matched = 0;
        for (int i = 0; i < 7; i++) {
            String raw = p.dates[i] == null ? "" : p.dates[i].trim().replace('/', '-').replace('.', '-');
            if (raw.length() > 0 && raw.equals(expected[i])) matched++;
        }
        return matched >= 5;
    }

    static Hero nextHero(Plan p, Calendar now) {
        Hero h = new Hero();
        if (p == null || p.courses == null || p.courses.isEmpty()) return h;
        h.stale = !isCurrentWeek(p, now);
        int today = todayIndex(now);
        int minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);

        ArrayList<Course> all = p.coursesForDay(p.week, today);
        Course current = null;
        Course upcoming = null;
        for (int i = 0; i < all.size(); i++) {
            Course c = all.get(i);
            int s = c.startMinutes();
            int e = c.endMinutes();
            if (s <= minutes && minutes <= e) {
                if (current == null || s < current.startMinutes()) current = c;
            } else if (s > minutes) {
                if (upcoming == null || s < upcoming.startMinutes()) upcoming = c;
            }
        }
        if (current != null) {
            h.valid = true; h.ongoing = true; h.day = today; h.course = current;
            h.tag = "正在上课";
            h.meta = DAY_NAMES[today] + " " + current.periodText() + " · " + current.timeText();
            return h;
        }
        if (upcoming != null) {
            h.valid = true; h.day = today; h.course = upcoming;
            h.tag = "下一节";
            h.meta = DAY_NAMES[today] + " " + upcoming.periodText() + " · " + upcoming.timeText();
            return h;
        }
        for (int offset = 1; offset <= 7; offset++) {
            int d = (today + offset) % 7;
            ArrayList<Course> dayList = p.coursesForDay(p.week, d);
            if (dayList.isEmpty()) continue;
            Course first = dayList.get(0);
            h.valid = true; h.day = d; h.course = first;
            h.tag = offset == 1 ? "明天第一门" : (DAY_NAMES[d] + "第一门");
            h.meta = DAY_NAMES[d] + " " + first.periodText() + " · " + first.timeText();
            return h;
        }
        return h;
    }

    static String friendlySyncTime(long ts) {
        if (ts <= 0) return "尚未同步";
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ts)) + " 同步";
    }

    static String ageText(long ts, long now) {
        if (ts <= 0) return "尚未同步";
        long diff = Math.max(0L, now - ts);
        long min = diff / 60000L;
        if (min < 1) return "刚刚同步";
        if (min < 60) return min + " 分钟前同步";
        long hr = min / 60L;
        if (hr < 24) return hr + " 小时前同步";
        return (hr / 24L) + " 天前同步";
    }
}
