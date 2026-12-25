package cn.wtc.dianfei;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.view.View;
import android.widget.RemoteViews;
import java.util.Calendar;

/** 4x2 home-screen widget: always answers "where is my next class?". */
public class TimetableWidget extends AppWidgetProvider {
    private static final int REQ_OPEN = 1207;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        if (appWidgetIds == null) return;
        for (int i = 0; i < appWidgetIds.length; i++) {
            manager.updateAppWidget(appWidgetIds[i], build(context));
        }
    }

    @Override
    public void onEnabled(Context context) {
        updateAll(context);
    }

    public static void updateAll(Context context) {
        try {
            Context app = context.getApplicationContext();
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            int[] ids = manager.getAppWidgetIds(new ComponentName(app, TimetableWidget.class));
            for (int i = 0; i < ids.length; i++) {
                manager.updateAppWidget(ids[i], build(app));
            }
        } catch (Throwable ignored) {}
    }

    private static int resId(Context c, String name, String type) {
        return c.getResources().getIdentifier(name, type, c.getPackageName());
    }

    private static RemoteViews build(Context context) {
        RemoteViews rv = new RemoteViews(context.getPackageName(), resId(context, "widget_timetable", "layout"));
        int idTitle = resId(context, "tt_title", "id");
        int idWeek = resId(context, "tt_week", "id");
        int idTag = resId(context, "tt_tag", "id");
        int idCourse = resId(context, "tt_course", "id");
        int idRoom = resId(context, "tt_room", "id");
        int idTime = resId(context, "tt_time", "id");
        int idRoot = resId(context, "tt_root", "id");

        String title = "下一节课";
        String weekText = "未同步";
        String tag = "点这里打开 App";
        String course = "还没有课表";
        String room = "教室 --";
        String meta = "登录教务后自动显示下一节课和教室";
        int roomColor = Color.parseColor("#FFD866");

        TimetableStore.Plan plan = TimetableStore.load(context);
        Calendar now = Calendar.getInstance();
        if (plan != null) {
            boolean fresh = TimetableStore.isCurrentWeek(plan, now);
            weekText = "第" + plan.week + "周";
            if (!fresh) {
                title = "课表需要同步";
                weekText = "缓存 · 第" + plan.week + "周";
                tag = "课表已不是本周";
                course = "打开 App 点「同步」";
                room = "教室 --";
                roomColor = Color.parseColor("#FFC53D");
                meta = "同步后立即恢复下一节课与教室";
            } else {
                TimetableStore.Hero hero = TimetableStore.nextHero(plan, now);
                if (hero.valid) {
                    title = "今日课表";
                    tag = hero.tag;
                    course = hero.course.name;
                    room = hero.course.room.length() > 0 ? ("教室  " + hero.course.room) : "教室待定";
                    if (hero.course.room.length() == 0) roomColor = Color.parseColor("#FFC53D");
                    meta = hero.meta;
                    if (hero.course.teacher.length() > 0) meta += " · " + hero.course.teacher;
                } else {
                    title = "今日课表";
                    tag = "本周课表已读完";
                    course = "暂时没有后续课程";
                    room = "好好休息";
                    roomColor = Color.parseColor("#4ADE80");
                    meta = TimetableStore.friendlySyncTime(plan.syncedAt);
                }
            }
        }
        if (idTitle != 0) rv.setTextViewText(idTitle, title);
        if (idWeek != 0) rv.setTextViewText(idWeek, weekText);
        if (idTag != 0) rv.setTextViewText(idTag, tag);
        if (idCourse != 0) rv.setTextViewText(idCourse, course);
        if (idRoom != 0) {
            rv.setTextViewText(idRoom, room);
            rv.setTextColor(idRoom, roomColor);
        }
        if (idTime != 0) rv.setTextViewText(idTime, meta);
        int rootId = idRoot != 0 ? idRoot : resId(context, "widget_timetable", "layout");
        Intent open = new Intent(context, DashboardActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, REQ_OPEN, open, 201326592);
        rv.setOnClickPendingIntent(rootId, pi);
        return rv;
    }
}
