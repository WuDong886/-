package cn.wtc.dianfei;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** Persists the selected campus/building/floor/room and remembers the last choice. */
final class DormChoiceStore {
    private static final String PREF = "power_choice_v1";
    private static final String KEY_SELECTED = "selected_room";

    private DormChoiceStore() {}

    static DormChoice load(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_SELECTED, "");
        if (raw != null && raw.length() > 0) {
            try { return DormChoice.fromJson(new JSONObject(raw)); } catch (Throwable ignored) {}
        }
        // No pre-selected dormitory: first use must be an explicit manual choice.
        return null;
    }

    static void save(Context context, DormChoice choice) {
        if (choice == null) return;
        context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(KEY_SELECTED, choice.toJson().toString()).apply();
    }
}
