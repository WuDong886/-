package cn.wtc.dianfei;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Full-screen picker for the independent air-conditioning meter: building -> floor -> room -> meter. */
final class AcPickerView extends FrameLayout {
    interface Listener { void onAcPicked(AcChoice choice); }

    private static final int STEP_BUILD = 0;
    private static final int STEP_FLOOR = 1;
    private static final int STEP_ROOM = 2;
    private static final int C_BG = 0xFF0F1522;
    private static final int C_SURFACE = 0xFF182334;
    private static final int C_STROKE = 0xFF293A54;
    private static final int C_TEXT = 0xFFF5F8FC;
    private static final int C_MUTED = 0xFF93A5BD;
    private static final int C_DIM = 0xFF6F819B;
    private static final int C_ACCENT = 0xFF22D3EE;
    private static final int C_SELECTED = 0xFF12343D;
    private static final int C_SELECTED_STROKE = 0xFF1C8FA3;
    private static final int C_RED = 0xFFFF8A8A;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView backBtn;
    private final TextView breadcrumb;
    private final TextView status;
    private final ProgressBar loading;
    private final LinearLayout list;
    private final ScrollView scroll;
    private Listener listener;
    private AcChoice original;
    private int generation = 0;
    private boolean loadingActive = false;
    private String loadingCrumb = "";
    private int step = STEP_BUILD;
    private int retryKind = 0;
    private PowerApi.Option pendingRoom;

    private List<PowerApi.Option> builds = new ArrayList<PowerApi.Option>();
    private List<PowerApi.Option> floors = new ArrayList<PowerApi.Option>();
    private List<PowerApi.Option> rooms = new ArrayList<PowerApi.Option>();
    private String selBuildId = "", selBuildName = "";
    private String selFloorId = "", selFloorName = "";
    private String selRoomId = "";

    AcPickerView(Context context) {
        super(context);
        setBackgroundColor(C_BG);
        setClickable(true);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        addView(root, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(12), dp(14), dp(8));
        root.addView(bar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        backBtn = text("‹ 返回", 14f, C_ACCENT, true);
        backBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
        backBtn.setClickable(true);
        backBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { goBack(); }
        });
        bar.addView(backBtn, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        TextView title = text("选择空调", 20f, C_TEXT, true);
        title.setPadding(dp(8), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView cancel = text("取消", 14f, C_MUTED, true);
        cancel.setPadding(dp(12), dp(8), dp(10), dp(8));
        cancel.setClickable(true);
        cancel.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { dismiss(); }
        });
        bar.addView(cancel);

        breadcrumb = text("", 12f, C_ACCENT, true);
        breadcrumb.setPadding(dp(18), dp(3), dp(18), dp(4));
        root.addView(breadcrumb, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        status = text("", 13f, C_MUTED, false);
        status.setLineSpacing(0f, 1.2f);
        status.setPadding(dp(18), dp(2), dp(18), dp(10));
        root.addView(status, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        loading = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        loading.setIndeterminate(true);
        loading.setMax(100);
        root.addView(loading, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(3)));

        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(14), dp(16), dp(28));
        scroll.addView(list, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        setVisibility(GONE);
    }

    void open(AcChoice current, Listener callback) {
        listener = callback;
        original = current;
        pendingRoom = null;
        if (current == null) {
            builds = new ArrayList<PowerApi.Option>(); floors = new ArrayList<PowerApi.Option>(); rooms = new ArrayList<PowerApi.Option>();
            selBuildId = ""; selBuildName = ""; selFloorId = ""; selFloorName = ""; selRoomId = "";
        } else {
            selBuildId = current.buildId; selBuildName = current.buildName;
            selFloorId = current.floorId; selFloorName = current.floorName; selRoomId = current.roomId;
        }
        setVisibility(VISIBLE);
        prefetchCurrentPath();
    }

    void dismiss() { generation++; loadingActive = false; listener = null; setVisibility(GONE); }
    void cancelPending() { generation++; loadingActive = false; }

    boolean handleBack() {
        if (getVisibility() != VISIBLE) return false;
        if (loadingActive || step == STEP_BUILD) dismiss(); else goBack();
        return true;
    }

    private void prefetchCurrentPath() {
        final AcChoice base = original;
        final int gen = beginLoading(base == null ? "正在读取空调楼栋列表…" : "正在读取楼栋、楼层和房间…",
                base == null ? "楼栋 › 楼层 › 房间" : base.locationLine());
        retryKind = 0;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<PowerApi.Option> b = PowerApi.queryAcBuilds();
                    if (base == null) {
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (gen != generation) return;
                                loadingActive = false;
                                builds = b; floors = new ArrayList<PowerApi.Option>(); rooms = new ArrayList<PowerApi.Option>();
                                if (builds.isEmpty()) { showError("学校接口没有返回空调楼栋，请稍后重试。"); return; }
                                step = STEP_BUILD; renderStep();
                            }
                        });
                        return;
                    }
                    final List<PowerApi.Option> f = PowerApi.queryAcFloors(base.buildId);
                    final List<PowerApi.Option> r = PowerApi.queryAcRooms(base.buildId, base.floorId);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (gen != generation) return;
                            loadingActive = false;
                            builds = b; floors = f; rooms = r;
                            selBuildId = base.buildId; selBuildName = base.buildName;
                            selFloorId = base.floorId; selFloorName = base.floorName; selRoomId = base.roomId;
                            step = STEP_ROOM; renderStep();
                        }
                    });
                } catch (Throwable e) { showErrorOnMain(gen, "读取空调宿舍列表失败：" + PowerApi.friendlyError(e)); }
            }
        }, "ac-prefetch").start();
    }

    private void loadFloors(final PowerApi.Option build) {
        final int gen = beginLoading("正在读取空调楼层…", build.name);
        retryKind = 1;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<PowerApi.Option> result = PowerApi.queryAcFloors(build.id);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (gen != generation) return;
                            loadingActive = false; floors = result; rooms = new ArrayList<PowerApi.Option>();
                            selBuildId = build.id; selBuildName = build.name; selFloorId = ""; selFloorName = ""; selRoomId = "";
                            step = STEP_FLOOR; renderStep();
                        }
                    });
                } catch (Throwable e) { showErrorOnMain(gen, "读取空调楼层失败：" + PowerApi.friendlyError(e)); }
            }
        }, "ac-floors").start();
    }

    private void loadRooms(final PowerApi.Option floor) {
        final int gen = beginLoading("正在读取空调房间…", selBuildName + " › " + floor.name);
        retryKind = 2;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<PowerApi.Option> result = PowerApi.queryAcRooms(selBuildId, floor.id);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (gen != generation) return;
                            loadingActive = false; rooms = result;
                            selFloorId = floor.id; selFloorName = floor.name; selRoomId = "";
                            step = STEP_ROOM; renderStep();
                        }
                    });
                } catch (Throwable e) { showErrorOnMain(gen, "读取空调房间失败：" + PowerApi.friendlyError(e)); }
            }
        }, "ac-rooms").start();
    }

    private void loadMeterAndFinish(final PowerApi.Option room) {
        pendingRoom = room;
        final int gen = beginLoading("正在读取空调表计信息…", selBuildName + " › " + selFloorName + " › " + room.name);
        retryKind = 3;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<PowerApi.Option> meters = PowerApi.queryAcMeters(room.id);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (gen != generation) return;
                            loadingActive = false;
                            if (meters.isEmpty()) {
                                loading.setVisibility(GONE);
                                showError("这间宿舍暂时没有可查询的空调电表，请换一间试试。");
                                return;
                            }
                            PowerApi.Option meter = meters.get(0);
                            for (int i = 0; i < meters.size(); i++) {
                                String n = meters.get(i).name;
                                if (n.contains("空调") || n.contains("电")) { meter = meters.get(i); break; }
                            }
                            AcChoice choice = new AcChoice(selBuildId, selBuildName, selFloorId, selFloorName,
                                    room.id, room.name, meter.id, meter.name);
                            Listener cb = listener;
                            generation++;
                            setVisibility(GONE);
                            listener = null;
                            if (cb != null) cb.onAcPicked(choice);
                        }
                    });
                } catch (Throwable e) { showErrorOnMain(gen, "读取空调表计失败：" + PowerApi.friendlyError(e)); }
            }
        }, "ac-meter").start();
    }

    private int beginLoading(String message, String crumb) {
        generation++;
        loadingActive = true;
        loading.setVisibility(VISIBLE);
        status.setText(message);
        breadcrumb.setText(crumb);
        loadingCrumb = crumb == null ? "" : crumb;
        backBtn.setVisibility(step > STEP_BUILD ? VISIBLE : GONE);
        list.removeAllViews();
        scroll.scrollTo(0, 0);
        return generation;
    }

    private void showErrorOnMain(final int gen, final String message) {
        main.post(new Runnable() {
            @Override public void run() {
                if (gen != generation) return;
                loadingActive = false;
                loading.setVisibility(GONE);
                breadcrumb.setText(loadingCrumb);
                showError(message);
            }
        });
    }

    private void showError(String message) {
        loading.setVisibility(GONE);
        list.removeAllViews();
        status.setText("暂时没有读到空调宿舍列表，请确认网络后重试。");
        TextView err = text(message, 14f, C_RED, false);
        err.setLineSpacing(0f, 1.25f);
        err.setPadding(dp(16), dp(16), dp(16), dp(16));
        err.setBackground(roundedStroke(0xFF2A1D22, 0xFF6B3A44, 16, 1));
        list.addView(err, rowParams());
        TextView retry = text("重试", 15f, 0xFF043947, true);
        retry.setGravity(Gravity.CENTER);
        retry.setPadding(0, dp(13), 0, dp(13));
        retry.setBackground(rounded(0xFF67E8F9, 14));
        retry.setClickable(true);
        retry.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { retry(); }
        });
        LinearLayout.LayoutParams rp = rowParams(); rp.topMargin = dp(8);
        list.addView(retry, rp);
        backBtn.setVisibility(step > STEP_BUILD ? VISIBLE : GONE);
    }

    private void retry() {
        if (retryKind == 0) prefetchCurrentPath();
        else if (retryKind == 1) loadFloors(new PowerApi.Option(selBuildId, selBuildName));
        else if (retryKind == 2) loadRooms(new PowerApi.Option(selFloorId, selFloorName));
        else if (retryKind == 3 && pendingRoom != null) loadMeterAndFinish(pendingRoom);
    }

    private void goBack() {
        if (loadingActive) return;
        if (step > STEP_BUILD) { step--; renderStep(); }
    }

    private void renderStep() {
        loading.setVisibility(GONE);
        loadingActive = false;
        list.removeAllViews();
        scroll.scrollTo(0, 0);
        backBtn.setVisibility(step > STEP_BUILD ? VISIBLE : GONE);
        if (step == STEP_ROOM) {
            breadcrumb.setText(selBuildName + " › " + selFloorName);
            status.setText((selRoomId.length() > 0 && original != null ? ("选择空调 · 当前：" + original.roomName) : "选择空调房间") + "（点「返回」可换楼层/楼栋）");
            renderOptions(rooms, selRoomId, STEP_ROOM);
        } else if (step == STEP_FLOOR) {
            breadcrumb.setText(selBuildName);
            status.setText("选择空调楼层");
            renderOptions(floors, selFloorId, STEP_FLOOR);
        } else {
            breadcrumb.setText("楼栋 › 楼层 › 房间");
            status.setText("选择宿舍楼栋");
            renderOptions(builds, selBuildId, STEP_BUILD);
        }
    }

    private void renderOptions(List<PowerApi.Option> options, String selectedId, final int which) {
        if (options == null || options.isEmpty()) {
            TextView empty = text("这里暂时没有可选项。", 14f, C_MUTED, false);
            empty.setPadding(dp(16), dp(18), dp(16), dp(18));
            empty.setBackground(roundedStroke(C_SURFACE, C_STROKE, 16, 1));
            list.addView(empty, rowParams());
            return;
        }
        for (int i = 0; i < options.size(); i++) {
            final PowerApi.Option opt = options.get(i);
            boolean selected = opt.id != null && opt.id.equals(selectedId);
            TextView row = text(opt.name + (selected ? "   ✓ 当前" : ""), 16f, selected ? 0xFFFFFFFF : C_TEXT, selected);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(17), 0, dp(14), 0);
            row.setMinHeight(dp(54));
            row.setBackground(selected ? roundedStroke(C_SELECTED, C_SELECTED_STROKE, 16, 1)
                    : roundedStroke(C_SURFACE, C_STROKE, 16, 1));
            row.setClickable(true);
            row.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { onPickedOption(which, opt); }
            });
            list.addView(row, rowParams());
        }
    }

    private void onPickedOption(int which, PowerApi.Option opt) {
        if (which == STEP_ROOM) loadMeterAndFinish(opt);
        else if (which == STEP_FLOOR) loadRooms(opt);
        else loadFloors(opt);
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(9);
        return p;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView v = new TextView(getContext());
        v.setText(s); v.setTextSize(sp); v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private int dp(int v) { return Math.round(getResources().getDisplayMetrics().density * v); }

    private GradientDrawable rounded(int fill, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable roundedStroke(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable g = rounded(fill, radiusDp);
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }
}
