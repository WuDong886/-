package cn.wtc.dianfei;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

/** Last successful air-conditioning reading for each independently selected meter. */
final class AcStore {
    private static final String PREFIX = "ac_room_";
    private final SharedPreferences sp;

    AcStore(Context context, AcChoice choice) {
        sp = context.getApplicationContext().getSharedPreferences(PREFIX + choice.key(), Context.MODE_PRIVATE);
    }

    synchronized boolean hasData() { return sp.getLong("ts", 0L) > 0L; }
    synchronized long updatedAt() { return sp.getLong("ts", 0L); }
    synchronized String error() { return sp.getString("error", ""); }
    synchronized void setError(String msg) { sp.edit().putString("error", msg == null ? "" : msg).apply(); }

    synchronized double kwh() { return parse(sp.getString("kwh", "")); }
    synchronized double yuan() { return parse(sp.getString("yuan", "")); }

    synchronized void record(PowerApi.AcResult r) {
        sp.edit().putString("kwh", String.format(Locale.US, "%.4f", r.kwh))
                .putString("yuan", String.format(Locale.US, "%.4f", r.yuan))
                .putLong("ts", System.currentTimeMillis())
                .remove("error").apply();
    }

    private static double parse(String s) {
        try { return Double.parseDouble(s); } catch (Throwable t) { return Double.NaN; }
    }

    static String fmt(double value) { return String.format(Locale.CHINA, "%.2f", value); }
}
