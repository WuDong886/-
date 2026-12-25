package cn.wtc.dianfei;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** Persists the independently selected air-conditioning meter; null means "not chosen yet". */
final class AcChoiceStore {
    private static final String PREF = "ac_choice_v1";
    private static final String KEY = "selected_ac";

    private AcChoiceStore() {}

    static AcChoice load(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, "");
        if (raw == null || raw.length() == 0) return null;
        try { return AcChoice.fromJson(new JSONObject(raw)); } catch (Throwable ignored) { return null; }
    }

    static void save(Context context, AcChoice choice) {
        if (choice == null) return;
        context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(KEY, choice.toJson().toString()).apply();
    }
}
