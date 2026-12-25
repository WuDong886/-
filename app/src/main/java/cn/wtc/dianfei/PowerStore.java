package cn.wtc.dianfei;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Per-room electricity cache and usage-rate estimator. Each room has isolated samples. */
final class PowerStore {
    private static final String PREFIX = "power_room_";
    private static final long HOUR = 3600000L;
    private static final long KEEP_MS = 172800000L;
    private final SharedPreferences sp;

    PowerStore(Context context, DormChoice choice) {
        this.sp = context.getApplicationContext().getSharedPreferences(PREFIX + choice.key(), Context.MODE_PRIVATE);
    }

    /** One-time copy of the original single-room cache (528 room) into its new per-room store. */
    static void migrateLegacy(Context context, DormChoice legacyChoice) {
        try {
            SharedPreferences choiceSp = context.getApplicationContext().getSharedPreferences("power_choice_v1", Context.MODE_PRIVATE);
            if (choiceSp.getBoolean("legacy_cache_migrated", false)) return;
            SharedPreferences oldSp = context.getApplicationContext().getSharedPreferences("dianfei", Context.MODE_PRIVATE);
            if (oldSp.contains("ts")) {
                SharedPreferences dst = context.getApplicationContext().getSharedPreferences(PREFIX + legacyChoice.key(), Context.MODE_PRIVATE);
                if (!dst.contains("ts")) {
                    SharedPreferences.Editor ed = dst.edit();
                    Map<String, ?> all = oldSp.getAll();
                    for (Map.Entry<String, ?> en : all.entrySet()) {
                        Object v = en.getValue();
                        if (v instanceof Long) ed.putLong(en.getKey(), (Long) v);
                        else if (v instanceof String) ed.putString(en.getKey(), (String) v);
                    }
                    ed.apply();
                }
            }
            choiceSp.edit().putBoolean("legacy_cache_migrated", true).apply();
        } catch (Throwable ignored) {}
    }

    synchronized boolean hasData() {
        return sp.getLong("ts", 0L) > 0L;
    }

    synchronized double remain() {
        return Double.longBitsToDouble(sp.getLong("remain_bits", Double.doubleToLongBits(Double.NaN)));
    }

    synchronized double used() {
        return Double.longBitsToDouble(sp.getLong("used_bits", Double.doubleToLongBits(0.0d)));
    }

    synchronized long updatedAt() { return sp.getLong("ts", 0L); }

    synchronized String error() { return sp.getString("error", ""); }

    synchronized void setError(String message) {
        sp.edit().putString("error", message == null ? "" : message).apply();
    }

    synchronized void markNotified() {
        sp.edit().putString("notified_day", today()).apply();
    }

    synchronized boolean notifiedToday() {
        return today().equals(sp.getString("notified_day", ""));
    }

    synchronized String today() {
        return new SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(new Date());
    }

    static String timeText(long ts) {
        if (ts <= 0L) return "";
        return new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(ts));
    }

    synchronized void record(double remain, double used) {
        long now = System.currentTimeMillis();
        List<long[]> samples = parseSamples(sp.getString("samples", ""));
        ArrayList<long[]> keep = new ArrayList<long[]>();
        StringBuilder sb = new StringBuilder();
        double previous = Double.NaN;
        for (int i = 0; i < samples.size(); i++) {
            long[] s = samples.get(i);
            double energy = s[1] / 100.0d;
            if (s[0] < now && now - s[0] <= KEEP_MS) {
                if (!Double.isNaN(previous) && energy < previous - 0.01d) {
                    keep.clear();
                    sb.setLength(0);
                }
                keep.add(s);
                sb.append(s[0]).append(',').append(Math.round(energy * 100.0d)).append(';');
                previous = energy;
            }
        }
        if (!Double.isNaN(previous) && used < previous - 0.01d) {
            keep.clear();
            sb.setLength(0);
        }
        sb.append(now).append(',').append(Math.round(used * 100.0d)).append(';');
        sp.edit()
                .putLong("remain_bits", Double.doubleToLongBits(remain))
                .putLong("used_bits", Double.doubleToLongBits(used))
                .putLong("ts", now)
                .putString("samples", sb.toString())
                .remove("error")
                .apply();
    }

    private static List<long[]> parseSamples(String raw) {
        ArrayList<long[]> out = new ArrayList<long[]>();
        if (raw == null || raw.length() == 0) return out;
        String[] parts = raw.split(";");
        for (int i = 0; i < parts.length; i++) {
            int comma = parts[i].indexOf(',');
            if (comma <= 0) continue;
            try {
                out.add(new long[]{Long.parseLong(parts[i].substring(0, comma)), Long.parseLong(parts[i].substring(comma + 1))});
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /** Returns {hoursSinceReference, kWhPerDay}, or null while there is not enough history. */
    private double[] pick() {
        long now = System.currentTimeMillis();
        double used = used();
        List<long[]> samples = parseSamples(sp.getString("samples", ""));
        long anchorTs = 0L;
        double anchorEnergy = 0.0d;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < samples.size(); i++) {
            long[] s = samples.get(i);
            double hours = (now - s[0]) / (double) HOUR;
            if (hours >= 12.0d && hours <= 48.0d) {
                double distance = Math.abs(hours - 24.0d);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    anchorTs = s[0];
                    anchorEnergy = s[1] / 100.0d;
                }
            }
        }
        if (anchorTs == 0L) {
            double[] thresholds = {6.0d, 2.0d};
            for (int t = 0; t < thresholds.length && anchorTs == 0L; t++) {
                for (int i = 0; i < samples.size(); i++) {
                    long[] s = samples.get(i);
                    if ((now - s[0]) / (double) HOUR >= thresholds[t]) {
                        anchorTs = s[0];
                        anchorEnergy = s[1] / 100.0d;
                        break;
                    }
                }
            }
        }
        if (anchorTs == 0L) return null;
        double hours = (now - anchorTs) / (double) HOUR;
        if (hours < 0.5d || used < anchorEnergy) return null;
        double perDay = (used - anchorEnergy) / (hours / 24.0d);
        return new double[]{hours, perDay};
    }

    synchronized double rate() {
        double[] p = pick();
        return p == null ? 0.0d : p[1];
    }

    synchronized double rateHours() {
        double[] p = pick();
        return p == null ? 0.0d : p[0];
    }

    synchronized double daysLeft() {
        double remain = remain();
        double rate = rate();
        if (!Double.isNaN(remain) && rate > 0.01d && rate <= 200.0d) return Math.max(0.0d, remain / rate);
        return 0.0d;
    }
}
