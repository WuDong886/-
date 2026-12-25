package cn.wtc.dianfei;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;
import android.text.TextUtils;
import android.widget.RemoteViews;

/** Dorm electricity widget. Replaces the original fixed-528 implementation with the selected room. */
public class Widget extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "cn.wtc.dianfei.REFRESH";
    private static final Object LOCK = new Object();
    private static final long PERIOD_MS = 1800000L;
    private static final int REQ_ALARM = 10;

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    schedule(app);
                    refresh(app);
                } finally {
                    pending.finish();
                }
            }
        }, "power-widget").start();
    }

    @Override
    public void onEnabled(Context context) {
        final Context app = context.getApplicationContext();
        schedule(app);
        new Thread(new Runnable() {
            @Override public void run() { refresh(app); }
        }, "power-widget-first").start();
    }

    @Override
    public void onDisabled(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(alarmIntent(context));
    }

    public static void schedule(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 60000L, PERIOD_MS, alarmIntent(context));
    }

    private static PendingIntent alarmIntent(Context context) {
        return PendingIntent.getBroadcast(context, REQ_ALARM,
                new Intent(context, Widget.class).setAction(ACTION_REFRESH), 201326592);
    }

    public static void refresh(Context context) {
        synchronized (LOCK) {
            DormChoice choice = DormChoiceStore.load(context);
            if (choice == null) {
                // Nothing to query before the student manually chooses a room for the first time.
                updateAll(context);
                return;
            }
            PowerStore store = new PowerStore(context, choice);
            try {
                PowerApi.Result r = PowerApi.fetch(choice);
                store.record(r.remain, r.used);
                PowerNotifier.maybeNotify(context, store, choice, r.remain);
            } catch (Throwable e) {
                store.setError(PowerApi.friendlyError(e));
            }
            updateAll(context);
        }
    }

    public static void updateAll(Context context) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, Widget.class));
            for (int i = 0; i < ids.length; i++) manager.updateAppWidget(ids[i], build(context));
        } catch (Throwable ignored) {}
    }

    private static int id(Context c, String name, String type) {
        return c.getResources().getIdentifier(name, type, c.getPackageName());
    }

    private static RemoteViews build(Context context) {
        PowerStore.migrateLegacy(context, DormChoice.defaultChoice());
        DormChoice choice = DormChoiceStore.load(context);
        RemoteViews rv = new RemoteViews(context.getPackageName(), id(context, "widget", "layout"));
        int idTitle = id(context, "title", "id");
        int idValue = id(context, "value", "id");
        int idSub = id(context, "sub", "id");
        int idRoot = id(context, "root", "id");
        int idRefresh = id(context, "refresh", "id");
        if (choice == null) {
            rv.setTextViewText(idTitle, "宿舍电费");
            rv.setTextViewText(idValue, "--.-");
            rv.setTextColor(idValue, Color.parseColor("#93A5BD"));
            rv.setTextViewText(idSub, "点此先选择宿舍");
            Intent open = new Intent(context, DashboardActivity.class).putExtra("open_tab", "electric");
            open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            rv.setOnClickPendingIntent(idRoot, PendingIntent.getActivity(context, 1, open, 201326592));
            rv.setOnClickPendingIntent(idRefresh, PendingIntent.getActivity(context, 1, open, 201326592));
            return rv;
        }
        PowerStore store = new PowerStore(context, choice);
        rv.setTextViewText(idTitle, choice.widgetTitle());
        double remain = store.remain();
        String err = store.error();
        if (store.hasData() && !Double.isNaN(remain)) {
            rv.setTextViewText(idValue, PowerNotifier.fmt(remain) + " 度");
            int color = remain <= 8.0d ? Color.parseColor("#FF6B6B")
                    : (remain <= 15.0d ? Color.parseColor("#FFC53D") : Color.parseColor("#4ADE80"));
            rv.setTextColor(idValue, color);
            StringBuilder sb = new StringBuilder();
            double days = store.daysLeft();
            if (days > 0.0d) {
                sb.append("约 ").append(days >= 10.0d ? String.valueOf(Math.round(days)) : PowerNotifier.fmt(days)).append(" 天");
            }
            double rate = store.rate();
            if (rate > 0.0d) sb.append(" · 日均 ").append(PowerNotifier.fmt(rate)).append(" 度");
            sb.append(" · ").append(PowerStore.timeText(store.updatedAt())).append(" 更新");
            if (!TextUtils.isEmpty(err)) sb.append(" · 刷新失败");
            rv.setTextViewText(idSub, sb.toString());
        } else if (!TextUtils.isEmpty(err)) {
            rv.setTextViewText(idValue, "--.-");
            rv.setTextColor(idValue, Color.parseColor("#93A5BD"));
            rv.setTextViewText(idSub, err.length() > 22 ? err.substring(0, 22) : err);
        }
        Intent open = new Intent(context, DashboardActivity.class).putExtra("open_tab", "electric");
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        rv.setOnClickPendingIntent(idRoot, PendingIntent.getActivity(context, 1, open, 201326592));
        rv.setOnClickPendingIntent(idRefresh, PendingIntent.getBroadcast(context, 2,
                new Intent(context, Widget.class).setAction(ACTION_REFRESH), 201326592));
        return rv;
    }
}
