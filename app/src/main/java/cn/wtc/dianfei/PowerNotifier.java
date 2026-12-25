package cn.wtc.dianfei;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.Locale;

/** Low-balance notification for the currently selected dormitory room. */
final class PowerNotifier {
    private static final String CHANNEL_ID = "dianfei";
    private static final int NOTIFICATION_ID = 528;

    private PowerNotifier() {}

    static String fmt(double value) {
        return String.format(Locale.CHINA, "%.1f", value);
    }

    static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Object service = context.getSystemService("notification");
            Class<?> channelClass = Class.forName("android.app.NotificationChannel");
            service.getClass().getMethod("createNotificationChannel", channelClass)
                    .invoke(service, channelClass.getConstructor(String.class, CharSequence.class, Integer.TYPE)
                            .newInstance(CHANNEL_ID, "电费提醒", 4));
        } catch (Throwable ignored) {}
    }

    static void maybeNotify(Context context, PowerStore store, DormChoice choice, double remain) {
        if (Double.isNaN(remain) || remain > 15.0d || store.notifiedToday()) return;
        ensureChannel(context);
        StringBuilder sb = new StringBuilder(choice.roomName).append("剩余 ").append(fmt(remain)).append(" 度");
        double days = store.daysLeft();
        if (days > 0.0d) {
            sb.append("，约 ");
            sb.append(days >= 10.0d ? String.valueOf(Math.round(days)) : fmt(days));
            sb.append(" 天");
        }
        sb.append("，记得充值");
        Intent open = new Intent(context, DashboardActivity.class);
        open.putExtra("open_tab", "electric");
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, 3, open, 201326592);
        Notification.Builder builder;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                builder = (Notification.Builder) Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(context, CHANNEL_ID);
            } else builder = new Notification.Builder(context);
        } catch (Throwable t) {
            builder = new Notification.Builder(context);
        }
        builder.setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("宿舍电费快用完了")
                .setContentText(sb.toString())
                .setAutoCancel(true)
                .setContentIntent(pi);
        NotificationManager manager = (NotificationManager) context.getSystemService("notification");
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, builder.build());
            store.markNotified();
        }
    }
}
