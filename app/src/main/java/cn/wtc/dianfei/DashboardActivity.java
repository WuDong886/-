package cn.wtc.dianfei;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.ValueCallback;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Dorm electricity + timetable dashboard. The timetable is read in an in-app WebView after the
 * student logs in to the school portal; no school password is ever read or stored here.
 */
public class DashboardActivity extends Activity {
    private static final String PORTAL_ROOT = "https://ww.wtc.edu.cn/https/77726476706e69737468656265737421fae05988767e7f447d468ca88d1b203b/admin";
    private static final String HOME_URL = PORTAL_ROOT + "?loginType=1";
    private static final String TT_BASE = PORTAL_ROOT + "/xsd/pkgl/xskb/queryKbForXsd";
    private static final String LIGHT_RECHARGE_PAGE = "https://epay.wtc.edu.cn/elecdetails5111E022.html";
    private static final String AC_RECHARGE_PAGE = "https://epay.wtc.edu.cn/elecdetailsCsdz5112E037.html";
    private static final String UA_DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    private static final int TAB_TIMETABLE = 0;
    private static final int TAB_ELECTRIC = 1;
    private static final int TAB_AIR = 2;
    private static final int ST_HOME = 0;
    private static final int ST_WEEK = 2;
    private static final int MAX_WEEK = 20;
    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private static final int C_BG = 0xFF0F1522;
    private static final int C_SURFACE = 0xFF182334;
    private static final int C_SURFACE_HI = 0xFF1E2C42;
    private static final int C_STROKE = 0xFF293A54;
    private static final int C_TEXT = 0xFFF5F8FC;
    private static final int C_MUTED = 0xFF93A5BD;
    private static final int C_DIM = 0xFF6F819B;
    private static final int C_BLUE = 0xFF6FA8FF;
    private static final int C_GREEN = 0xFF4ADE80;
    private static final int C_YELLOW = 0xFFFFD866;
    private static final int C_ORANGE = 0xFFFFC53D;
    private static final int C_RED = 0xFFFF6B6B;
    private static final int C_CYAN = 0xFF22D3EE;
    private static final int[] COURSE_COLORS = {
            0xFF60A5FA, 0xFF34D399, 0xFFFBBF24, 0xFFF472B6, 0xFFA78BFA, 0xFF22D3EE, 0xFFFB923C
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout pageHost;
    private View timetablePage;
    private View electricityPage;
    private View airPage;
    private LinearLayout ttContent;
    private LinearLayout navBar;
    private TextView navTimetable;
    private TextView navElectric;
    private TextView navAir;
    private TextView valueView;
    private TextView subView;
    private TextView refreshButton;
    private TextView powerLocation;
    private TextView powerSwitchButton;
    private View electricEmptyView;
    private LinearLayout electricDetails;
    private DormPickerView dormPicker;
    private int powerRefreshSeq = 0;
    private TextView acValueView;
    private TextView acSubView;
    private TextView acRefreshButton;
    private TextView acLocation;
    private TextView acSwitchButton;
    private View acEmptyView;
    private LinearLayout acDetails;
    private AcPickerView acPicker;
    private int acRefreshSeq = 0;
    private int currentTab = -1;
    private int selectedDay = -1;
    private int viewedWeek = -1;
    private boolean electricityBusy = false;

    private FrameLayout syncOverlay;
    private WebView webView;
    private TextView syncHint;
    private ProgressBar syncProgress;
    private boolean syncInProgress = false;
    private int syncStep = ST_HOME;
    private int syncGeneration = 0;
    private int emptyPolls = 0;
    private int pendingWeek = 0;
    private String pendingSemester = "";
    private String[] pendingDates = new String[7];

    private final Runnable probeTask = new Runnable() {
        @Override public void run() {
            probeCurrentPage();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(C_BG);
            getWindow().setNavigationBarColor(0xFF0B111C);
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        PowerStore.migrateLegacy(this, DormChoice.defaultChoice());
        buildRoot();
        PowerNotifier.ensureChannel(this);
        if (Build.VERSION.SDK_INT >= 33) {
            try { requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1); } catch (Throwable ignored) {}
        }
        String openTab = getIntent() == null ? null : getIntent().getStringExtra("open_tab");
        selectTab("electric".equals(openTab) ? TAB_ELECTRIC : ("air".equals(openTab) ? TAB_AIR : TAB_TIMETABLE));
        refreshElectricity();
        refreshAc();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String openTab = intent == null ? null : intent.getStringExtra("open_tab");
        if ("electric".equals(openTab)) {
            selectTab(TAB_ELECTRIC);
            refreshElectricity();
        } else if ("air".equals(openTab)) {
            selectTab(TAB_AIR);
            refreshAc();
        } else {
            selectedDay = TimetableStore.todayIndex(Calendar.getInstance());
            selectTab(TAB_TIMETABLE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentTab == TAB_TIMETABLE) showTimetable();
        if (currentTab == TAB_AIR) showAc();
    }

    @Override
    public void onBackPressed() {
        if (acPicker != null && acPicker.getVisibility() == View.VISIBLE) {
            acPicker.handleBack();
            return;
        }
        if (dormPicker != null && dormPicker.getVisibility() == View.VISIBLE) {
            dormPicker.handleBack();
            return;
        }
        if (syncOverlay != null && syncOverlay.getVisibility() == View.VISIBLE) {
            closeSync();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        syncInProgress = false;
        syncGeneration++;
        handler.removeCallbacksAndMessages(null);
        if (dormPicker != null) dormPicker.cancelPending();
        if (acPicker != null) acPicker.cancelPending();
        if (webView != null) {
            try { webView.stopLoading(); webView.destroy(); } catch (Throwable ignored) {}
            webView = null;
        }
        super.onDestroy();
    }

    // ---------------------------------------------------------------------
    // Theme helpers and root layout
    // ---------------------------------------------------------------------

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private GradientDrawable rounded(int fill, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable roundedStroke(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable g = rounded(fill, radiusDp);
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private GradientDrawable gradient(int start, int end, int radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView label(String text, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setLineSpacing(0f, 1.12f);
        return v;
    }

    private void add(LinearLayout parent, View child, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        parent.addView(child, p);
    }

    private void buildRoot() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(C_BG);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(MATCH, MATCH));
        column.addView(buildHeader(), new LinearLayout.LayoutParams(MATCH, WRAP));

        pageHost = new FrameLayout(this);
        column.addView(pageHost, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        timetablePage = buildTimetablePage();
        electricityPage = buildElectricityPage();
        airPage = buildAcPage();
        pageHost.addView(timetablePage, new FrameLayout.LayoutParams(MATCH, MATCH));
        pageHost.addView(electricityPage, new FrameLayout.LayoutParams(MATCH, MATCH));
        pageHost.addView(airPage, new FrameLayout.LayoutParams(MATCH, MATCH));
        column.addView(buildBottomNav(), new LinearLayout.LayoutParams(MATCH, dp(64)));

        syncOverlay = buildSyncOverlay();
        root.addView(syncOverlay, new FrameLayout.LayoutParams(MATCH, MATCH));
        syncOverlay.setVisibility(View.GONE);
        dormPicker = new DormPickerView(this);
        root.addView(dormPicker, new FrameLayout.LayoutParams(MATCH, MATCH));
        acPicker = new AcPickerView(this);
        root.addView(acPicker, new FrameLayout.LayoutParams(MATCH, MATCH));
        setContentView(root);
    }

    private View buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(20), dp(13), dp(16), dp(9));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        bar.addView(titles, new LinearLayout.LayoutParams(0, WRAP, 1f));
        titles.addView(label("栖光校园", 22f, C_TEXT, true));
        titles.addView(label("武职大 · 课表与宿舍电量", 11f, C_MUTED, false));

        TextView sync = label("同步课表", 13f, C_BLUE, true);
        sync.setGravity(Gravity.CENTER);
        sync.setPadding(dp(14), dp(8), dp(14), dp(8));
        sync.setBackground(roundedStroke(0xFF16273F, 0xFF2B4A77, 20, 1));
        sync.setClickable(true);
        sync.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startSync(); }
        });
        bar.addView(sync);
        return bar;
    }

    private View buildBottomNav() {
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(0xFF121A28);
        navBar.setPadding(dp(12), dp(7), dp(12), dp(8));
        navBar.setElevation(dp(10));
        navTimetable = label("课表", 15f, C_MUTED, true);
        navTimetable.setGravity(Gravity.CENTER);
        navTimetable.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTab(TAB_TIMETABLE); }
        });
        navElectric = label("电费", 15f, C_MUTED, true);
        navElectric.setGravity(Gravity.CENTER);
        navElectric.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTab(TAB_ELECTRIC); }
        });
        navAir = label("空调", 15f, C_MUTED, true);
        navAir.setGravity(Gravity.CENTER);
        navAir.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTab(TAB_AIR); }
        });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, MATCH, 1f);
        p1.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, MATCH, 1f);
        p2.setMargins(dp(4), 0, dp(4), 0);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, MATCH, 1f);
        p3.setMargins(dp(4), 0, 0, 0);
        navBar.addView(navTimetable, p1);
        navBar.addView(navElectric, p2);
        navBar.addView(navAir, p3);
        return navBar;
    }

    private void selectTab(int tab) {
        currentTab = tab;
        if (timetablePage != null) timetablePage.setVisibility(tab == TAB_TIMETABLE ? View.VISIBLE : View.GONE);
        if (electricityPage != null) electricityPage.setVisibility(tab == TAB_ELECTRIC ? View.VISIBLE : View.GONE);
        if (airPage != null) airPage.setVisibility(tab == TAB_AIR ? View.VISIBLE : View.GONE);
        if (navTimetable != null) {
            navTimetable.setTextColor(tab == TAB_TIMETABLE ? C_BLUE : C_MUTED);
            navTimetable.setBackground(tab == TAB_TIMETABLE ? roundedStroke(0xFF182A43, 0xFF2B4A77, 14, 1) : null);
        }
        if (navElectric != null) {
            navElectric.setTextColor(tab == TAB_ELECTRIC ? C_GREEN : C_MUTED);
            navElectric.setBackground(tab == TAB_ELECTRIC ? roundedStroke(0xFF172C2B, 0xFF28584C, 14, 1) : null);
        }
        if (navAir != null) {
            navAir.setTextColor(tab == TAB_AIR ? C_CYAN : C_MUTED);
            navAir.setBackground(tab == TAB_AIR ? roundedStroke(0xFF102E35, 0xFF176070, 14, 1) : null);
        }
        if (tab == TAB_TIMETABLE) showTimetable();
        if (tab == TAB_ELECTRIC) showElectricity();
        if (tab == TAB_AIR) showAc();
    }

    // ---------------------------------------------------------------------
    // Timetable tab
    // ---------------------------------------------------------------------

    private View buildTimetablePage() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(C_BG);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        ttContent = new LinearLayout(this);
        ttContent.setOrientation(LinearLayout.VERTICAL);
        ttContent.setPadding(dp(18), dp(7), dp(18), dp(28));
        sv.addView(ttContent, new ScrollView.LayoutParams(MATCH, WRAP));
        return sv;
    }

    private void showTimetable() {
        if (ttContent == null) return;
        ttContent.removeAllViews();
        TimetableStore.Plan plan = TimetableStore.load(this);
        if (plan == null) {
            renderEmptyTimetable();
            return;
        }
        Calendar now = Calendar.getInstance();
        int today = TimetableStore.todayIndex(now);
        if (selectedDay < 0 || selectedDay > 6) selectedDay = today;
        if (!plan.allWeeks || viewedWeek < 1 || viewedWeek > MAX_WEEK) viewedWeek = plan.week;
        int shownWeek = viewedWeek;
        boolean fresh = TimetableStore.isCurrentWeek(plan, now);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.BOTTOM);
        LinearLayout headingText = new LinearLayout(this);
        headingText.setOrientation(LinearLayout.VERTICAL);
        heading.addView(headingText, new LinearLayout.LayoutParams(0, WRAP, 1f));
        headingText.addView(label("第" + shownWeek + "周课表", 26f, C_TEXT, true));
        String term = plan.title.length() > 0 ? plan.title : plan.semester;
        String weekWord = shownWeek == plan.week ? "本周" : ("第" + shownWeek + "周");
        String sub = (term.length() > 0 ? term + " · " : "") + weekWord + " " + plan.distinctCourseCount(shownWeek) + " 门课";
        TextView subView = label(sub, 12f, C_MUTED, false);
        headingText.addView(subView);
        TextView age = label(TimetableStore.ageText(plan.syncedAt, System.currentTimeMillis()), 11f, fresh ? C_GREEN : C_ORANGE, true);
        age.setPadding(dp(8), dp(4), 0, dp(2));
        heading.addView(age);
        ttContent.addView(heading, new LinearLayout.LayoutParams(MATCH, WRAP));

        add(ttContent, buildWeekNavigator(plan, shownWeek), MATCH, WRAP, 0, 12, 0, 0);

        if (!fresh) {
            TextView warn = label("课表缓存已不是本周，点这里重新同步最新课表与教室。", 13f, C_YELLOW, true);
            warn.setPadding(dp(13), dp(10), dp(13), dp(10));
            warn.setBackground(roundedStroke(0xFF2B2417, 0xFF6B5320, 14, 1));
            warn.setClickable(true);
            warn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startSync(); }
            });
            add(ttContent, warn, MATCH, WRAP, 0, 12, 0, 0);
        }
        if (!plan.allWeeks) {
            TextView update = label("当前缓存只有第" + plan.week + "周。点这里重新同步全学期课表，之后就能随时切换其他周。", 13f, C_BLUE, true);
            update.setPadding(dp(13), dp(10), dp(13), dp(10));
            update.setBackground(roundedStroke(0xFF16273F, 0xFF2B4A77, 14, 1));
            update.setClickable(true);
            update.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startSync(); }
            });
            add(ttContent, update, MATCH, WRAP, 0, 12, 0, 0);
        }

        String[] viewDates = datesForViewedWeek(plan, shownWeek, now, fresh);
        add(ttContent, buildHeroCard(plan, now, fresh, shownWeek, selectedDay, today), MATCH, WRAP, 0, 16, 0, 0);
        add(ttContent, buildDayStrip(plan, shownWeek, today, viewDates), MATCH, WRAP, 0, 16, 0, 0);
        add(ttContent, buildDayHeader(plan, shownWeek, selectedDay, today, viewDates), MATCH, WRAP, 0, 18, 0, 10);

        ArrayList<TimetableStore.Course> courses = plan.coursesForDay(shownWeek, selectedDay);
        if (courses.isEmpty()) {
            ttContent.addView(buildFreeCard(plan, shownWeek, selectedDay, today));
        } else {
            for (int i = 0; i < courses.size(); i++) {
                add(ttContent, buildCourseCard(courses.get(i), i), MATCH, WRAP, 0, 0, 0, 11);
            }
        }

        String footerText = plan.allWeeks
                ? "全学期课表已缓存 · 点上方箭头切换周次，点右上角「同步课表」更新"
                : "数据来自学校教务系统，仅保存在本机\n点右上角「同步课表」可获取最新全学期安排";
        TextView footer = label(footerText, 11f, C_DIM, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(12), 0, 0);
        ttContent.addView(footer, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private String[] datesForViewedWeek(TimetableStore.Plan plan, int week, Calendar now, boolean fresh) {
        if (week == plan.week && plan.dates != null && (!fresh || !plan.allWeeks)) {
            String[] saved = new String[7];
            for (int i = 0; i < 7; i++) saved[i] = plan.dates[i] == null ? "" : plan.dates[i];
            return saved;
        }
        Calendar cal = (Calendar) now.clone();
        cal.add(Calendar.DAY_OF_MONTH, -TimetableStore.todayIndex(now) + (week - plan.week) * 7);
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd", Locale.CHINA);
        String[] out = new String[7];
        for (int i = 0; i < 7; i++) {
            out[i] = fmt.format(cal.getTime());
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return out;
    }

    private View buildWeekNavigator(final TimetableStore.Plan plan, final int week) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean canBrowse = plan.allWeeks;
        final boolean hasPrev = canBrowse && week > 1;
        final boolean hasNext = canBrowse && week < MAX_WEEK;

        TextView prev = label(hasPrev ? ("‹ 第" + (week - 1) + "周") : "‹ 上一周", 13f, hasPrev ? C_BLUE : C_DIM, hasPrev);
        prev.setGravity(Gravity.CENTER);
        prev.setPadding(0, dp(10), 0, dp(10));
        prev.setBackground(hasPrev ? roundedStroke(0xFF16273F, 0xFF2B4A77, 14, 1) : rounded(0xFF151D2C, 14));
        prev.setClickable(hasPrev);
        if (hasPrev) {
            prev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { viewedWeek = week - 1; showTimetable(); }
            });
        }
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        pp.rightMargin = dp(6);
        row.addView(prev, pp);

        TextView center = label(canBrowse ? ("第 " + week + " / " + MAX_WEEK + " 周") : ("仅第 " + plan.week + " 周"), 12f, C_MUTED, true);
        center.setGravity(Gravity.CENTER);
        row.addView(center, new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView next = label(hasNext ? ("第" + (week + 1) + "周 ›") : "下一周 ›", 13f, hasNext ? C_BLUE : C_DIM, hasNext);
        next.setGravity(Gravity.CENTER);
        next.setPadding(0, dp(10), 0, dp(10));
        next.setBackground(hasNext ? roundedStroke(0xFF16273F, 0xFF2B4A77, 14, 1) : rounded(0xFF151D2C, 14));
        next.setClickable(hasNext);
        if (hasNext) {
            next.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { viewedWeek = week + 1; showTimetable(); }
            });
        }
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, WRAP, 1f);
        np.leftMargin = dp(6);
        row.addView(next, np);
        return row;
    }

    private void renderEmptyTimetable() {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(0, dp(10), 0, 0);
        ttContent.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));
        top.addView(label("我的课表", 26f, C_TEXT, true));
        TextView lead = label("同步一次，下一节课在哪个教室一眼就能看到。", 14f, C_MUTED, false);
        lead.setPadding(0, dp(7), 0, 0);
        top.addView(lead);

        LinearLayout intro = new LinearLayout(this);
        intro.setOrientation(LinearLayout.VERTICAL);
        intro.setPadding(dp(20), dp(24), dp(20), dp(22));
        intro.setBackground(gradient(0xFF2563EB, 0xFF1B3FB8, 24));
        ttContent.addView(intro, new LinearLayout.LayoutParams(MATCH, WRAP));
        ((LinearLayout.LayoutParams) intro.getLayoutParams()).setMargins(0, dp(18), 0, 0);
        intro.addView(label("课表还没同步", 24f, 0xFFFFFFFF, true));
        TextView introSub = label("登录学校教务系统后，会自动读取全学期课表，并把每门课的教室放在最显眼的位置。", 14f, 0xFFE0ECFF, false);
        introSub.setPadding(0, dp(8), 0, dp(18));
        intro.addView(introSub);
        TextView go = label("登录教务 · 同步课表", 16f, 0xFF17306B, true);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(12), dp(13), dp(12), dp(13));
        go.setBackground(rounded(0xFFFFFFFF, 14));
        go.setClickable(true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startSync(); }
        });
        intro.addView(go, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.VERTICAL);
        steps.setPadding(dp(17), dp(16), dp(17), dp(14));
        steps.setBackground(roundedStroke(C_SURFACE, C_STROKE, 18, 1));
        ttContent.addView(steps, new LinearLayout.LayoutParams(MATCH, WRAP));
        ((LinearLayout.LayoutParams) steps.getLayoutParams()).setMargins(0, dp(15), 0, 0);
        steps.addView(label("第一次使用", 15f, C_TEXT, true));
        steps.addView(stepLine("1", "点「登录教务 · 同步课表」，在学校登录页完成登录。", 12));
        steps.addView(stepLine("2", "登录成功后自动抓取全学期课表与教室，可随时切换查看其他周。", 10));
        steps.addView(stepLine("3", "之后可直接离线查看；再次打开会自动沿用登录状态。", 10));
        steps.addView(stepLine("4", "账号密码只输入到学校页面，不会写入本应用。", 10));

        TextView widgetTip = label("小提示：同步成功后，回到桌面添加「今日课表」小组件，下一节课的教室会一直显示在桌面上。", 12f, C_MUTED, false);
        widgetTip.setPadding(dp(4), dp(16), dp(4), 0);
        ttContent.addView(widgetTip, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private TextView stepLine(String number, String text, int top) {
        TextView v = label(number + ".  " + text, 13f, C_MUTED, false);
        v.setPadding(0, dp(top), 0, 0);
        return v;
    }

    private View buildHeroCard(final TimetableStore.Plan plan, Calendar now, boolean fresh, int viewingWeek, int viewingDay, int today) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        String tag, course, room, meta;
        if (!fresh) {
            card.setBackground(gradient(0xFF6B4E16, 0xFF3D3020, 24));
            tag = "需要同步";
            course = "课表缓存已不是本周";
            room = "点这里同步课表";
            meta = TimetableStore.friendlySyncTime(plan.syncedAt);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startSync(); }
            });
        } else {
            card.setBackground(gradient(0xFF2563EB, 0xFF1B3FB8, 24));
            boolean currentContext = viewingWeek == plan.week && viewingDay == today;
            if (currentContext) {
                // On today's page the hero follows the clock: in class -> next class -> first class of the next day.
                TimetableStore.Hero hero = TimetableStore.nextHero(plan, now);
                if (hero.valid) {
                    tag = hero.tag;
                    course = hero.course.name;
                    room = hero.course.room.length() > 0 ? hero.course.room : "教室待定";
                    meta = hero.meta;
                    if (hero.course.teacher.length() > 0) meta += " · " + hero.course.teacher;
                    final int jumpDay = hero.day;
                    final int jumpWeek = plan.allWeeks && hero.day < today ? Math.min(MAX_WEEK, plan.week + 1) : plan.week;
                    if (jumpDay != viewingDay || jumpWeek != viewingWeek) {
                        card.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                selectedDay = jumpDay;
                                if (plan.allWeeks) viewedWeek = jumpWeek;
                                showTimetable();
                            }
                        });
                    }
                } else {
                    tag = "本周课表";
                    course = "接下来没有课程安排";
                    room = "好好休息";
                    meta = "本周共有 " + plan.distinctCourseCount(plan.week) + " 门课 · 已同步";
                }
            } else {
                // When browsing another weekday, keep the hero in that day's context so it never looks contradictory.
                ArrayList<TimetableStore.Course> viewed = plan.coursesForDay(viewingWeek, viewingDay);
                String prefix = viewingWeek == plan.week ? "" : ("第" + viewingWeek + "周 · ");
                if (viewed.isEmpty()) {
                    tag = prefix + TimetableStore.DAY_NAMES[viewingDay] + "没有课";
                    course = "这一天没有课程安排";
                    room = "好好休息";
                    meta = "切换周次或其他日期，看看别的安排";
                } else {
                    TimetableStore.Course first = viewed.get(0);
                    tag = prefix + TimetableStore.DAY_NAMES[viewingDay] + "第一门";
                    course = first.name;
                    room = first.room.length() > 0 ? first.room : "教室待定";
                    meta = TimetableStore.DAY_NAMES[viewingDay] + " " + first.periodText() + " · " + first.timeText();
                    if (first.teacher.length() > 0) meta += " · " + first.teacher;
                }
            }
        }
        card.setClickable(true);
        card.setElevation(dp(4));
        TextView tagView = label(tag, 13f, 0xFFD7E5FF, true);
        card.addView(tagView);
        TextView courseView = label(course, 24f, 0xFFFFFFFF, true);
        courseView.setPadding(0, dp(6), 0, 0);
        card.addView(courseView);
        LinearLayout roomRow = new LinearLayout(this);
        roomRow.setOrientation(LinearLayout.HORIZONTAL);
        roomRow.setGravity(Gravity.CENTER_VERTICAL);
        roomRow.setPadding(0, dp(11), 0, 0);
        TextView roomTag = label("教室", 12f, 0xFFE0ECFF, true);
        roomTag.setPadding(dp(8), dp(3), dp(8), dp(3));
        roomTag.setBackground(rounded(0x3DFFFFFF, 10));
        roomRow.addView(roomTag);
        TextView roomView = label(room, 25f, C_YELLOW, true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        rlp.leftMargin = dp(10);
        roomRow.addView(roomView, rlp);
        card.addView(roomRow, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView metaView = label(meta, 13f, 0xFFE0ECFF, false);
        metaView.setPadding(0, dp(10), 0, 0);
        card.addView(metaView);
        return card;
    }

    private View buildDayStrip(TimetableStore.Plan plan, int week, int today, String[] dates) {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setWeightSum(7f);
        boolean currentWeek = week == plan.week;
        for (int d = 0; d < 7; d++) {
            final int day = d;
            String date = dates != null && d < dates.length && dates[d] != null ? dates[d] : "";
            if (date.length() == 0) date = "—";
            TextView chip = label(TimetableStore.DAY_NAMES[d] + "\n" + date, 12f,
                    d == selectedDay ? 0xFFFFFFFF : ((currentWeek && d == today) ? C_BLUE : C_MUTED), d == selectedDay || (currentWeek && d == today));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, dp(8), 0, dp(8));
            chip.setLineSpacing(dp(2), 1.05f);
            if (d == selectedDay) {
                chip.setBackground(gradient(0xFF2F6FE4, 0xFF245CCB, 16));
                chip.setElevation(dp(2));
            } else if (currentWeek && d == today) {
                chip.setBackground(roundedStroke(0xFF17283F, 0xFF35609B, 16, 1));
            } else {
                chip.setBackground(rounded(C_SURFACE, 16));
            }
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedDay = day;
                    showTimetable();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            strip.addView(chip, lp);
        }
        return strip;
    }

    private View buildDayHeader(TimetableStore.Plan plan, int week, int day, int today, String[] dates) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String date = dates == null || dates[day] == null ? "" : dates[day];
        String title = TimetableStore.DAY_NAMES[day] + (date.length() > 0 ? " · " + date : "");
        row.addView(label(title, 17f, C_TEXT, true));
        if (week == plan.week && day == today) {
            TextView badge = label("今天", 11f, C_BLUE, true);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            badge.setBackground(roundedStroke(0xFF17283F, 0xFF35609B, 10, 1));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WRAP, WRAP);
            blp.leftMargin = dp(8);
            row.addView(badge, blp);
        }
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        int count = plan.coursesForDay(week, day).size();
        row.addView(label(count == 0 ? "无课" : ("共 " + count + " 段课"), 12f, C_MUTED, false));
        return row;
    }

    private View buildFreeCard(TimetableStore.Plan plan, int week, int day, int today) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(18), dp(28), dp(18), dp(28));
        card.setBackground(roundedStroke(C_SURFACE, C_STROKE, 18, 1));
        boolean isToday = week == plan.week && day == today;
        card.addView(label(isToday ? "今天没有课" : TimetableStore.DAY_NAMES[day] + "没有课", 19f, C_TEXT, true));
        TextView sub = label(week == plan.week ? "可以切换其他日期或周次看看。" : "这一周这一天没有安排，点上方箭头看看别的周。", 13f, C_MUTED, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(8), 0, 0);
        card.addView(sub);
        return card;
    }

    private int courseColor(String name) {
        int hash = 0;
        if (name != null) {
            for (int i = 0; i < name.length(); i++) hash = 31 * hash + name.charAt(i);
        }
        return COURSE_COLORS[Math.abs(hash) % COURSE_COLORS.length];
    }

    private View buildCourseCard(TimetableStore.Course c, int index) {
        int accent = COURSE_COLORS[Math.abs((c.name + c.room).hashCode()) % COURSE_COLORS.length];
        FrameLayout card = new FrameLayout(this);
        card.setBackground(roundedStroke(C_SURFACE, C_STROKE, 18, 1));
        card.setElevation(dp(1));

        View bar = new View(this);
        bar.setBackgroundColor(accent);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(4), MATCH);
        blp.gravity = Gravity.START;
        card.addView(bar, blp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(17), dp(13), dp(14), dp(14));
        FrameLayout.LayoutParams bodyLp = new FrameLayout.LayoutParams(MATCH, WRAP);
        bodyLp.leftMargin = dp(4);
        card.addView(body, bodyLp);

        String timing = c.timeText();
        String topLine = timing.length() > 0 ? timing + "  ·  " + c.periodText() : c.periodText();
        TextView time = label(topLine, 13f, accent, true);
        body.addView(time);

        TextView name = label(c.name, 18f, C_TEXT, true);
        name.setPadding(0, dp(4), 0, 0);
        body.addView(name);

        LinearLayout roomRow = new LinearLayout(this);
        roomRow.setOrientation(LinearLayout.HORIZONTAL);
        roomRow.setGravity(Gravity.CENTER_VERTICAL);
        roomRow.setPadding(0, dp(8), 0, 0);
        TextView roomTag = label("教室", 11f, C_MUTED, true);
        roomTag.setPadding(dp(7), dp(2), dp(7), dp(2));
        roomTag.setBackground(rounded(0xFF202D42, 8));
        roomRow.addView(roomTag);
        boolean hasRoom = c.room != null && c.room.trim().length() > 0;
        TextView room = label(hasRoom ? c.room : "待定", 21f, hasRoom ? C_YELLOW : C_ORANGE, true);
        LinearLayout.LayoutParams roomLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        roomLp.leftMargin = dp(8);
        roomRow.addView(room, roomLp);
        body.addView(roomRow);

        StringBuilder detail = new StringBuilder();
        if (c.teacher != null && c.teacher.length() > 0) detail.append(c.teacher);
        if (c.type != null && c.type.length() > 0) {
            if (detail.length() > 0) detail.append("  ·  ");
            detail.append(c.type);
        }
        if (detail.length() > 0) {
            TextView d = label(detail.toString(), 12.5f, C_MUTED, false);
            d.setPadding(0, dp(7), 0, 0);
            body.addView(d);
        }
        return card;
    }

    // ---------------------------------------------------------------------
    // Electricity tab (selectable campus/building/floor/room via the school's H5 APIs)
    // ---------------------------------------------------------------------

    private View buildElectricityPage() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(C_BG);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(7), dp(18), dp(28));
        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(label("宿舍电费", 26f, C_TEXT, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        powerSwitchButton = label("选择宿舍 ›", 13f, C_BLUE, true);
        powerSwitchButton.setPadding(dp(13), dp(8), dp(13), dp(8));
        powerSwitchButton.setBackground(roundedStroke(0xFF16273F, 0xFF2B4A77, 18, 1));
        powerSwitchButton.setClickable(true);
        powerSwitchButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openDormPicker(); }
        });
        titleRow.addView(powerSwitchButton);
        col.addView(titleRow, new LinearLayout.LayoutParams(MATCH, WRAP));
        DormChoice initialChoice = DormChoiceStore.load(this);
        powerLocation = label(initialChoice == null ? "尚未选择宿舍" : initialChoice.locationLine(), 12f, C_MUTED, false);
        powerLocation.setLineSpacing(0f, 1.2f);
        powerLocation.setPadding(0, dp(7), 0, 0);
        col.addView(powerLocation, new LinearLayout.LayoutParams(MATCH, WRAP));

        electricEmptyView = buildElectricEmptyState();
        col.addView(electricEmptyView, new LinearLayout.LayoutParams(MATCH, WRAP));
        ((LinearLayout.LayoutParams) electricEmptyView.getLayoutParams()).topMargin = dp(16);
        electricDetails = new LinearLayout(this);
        electricDetails.setOrientation(LinearLayout.VERTICAL);
        col.addView(electricDetails, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout meter = new LinearLayout(this);
        meter.setOrientation(LinearLayout.VERTICAL);
        meter.setGravity(Gravity.CENTER_HORIZONTAL);
        meter.setPadding(dp(18), dp(24), dp(18), dp(23));
        meter.setBackground(gradient(0xFF1A2A42, 0xFF162234, 24));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        mlp.topMargin = dp(16);
        electricDetails.addView(meter, mlp);
        TextView meterTag = label("剩余电量", 13f, C_MUTED, true);
        meter.addView(meterTag);
        valueView = label("--.-", 52f, C_TEXT, true);
        valueView.setGravity(Gravity.CENTER);
        valueView.setPadding(0, dp(2), 0, 0);
        meter.addView(valueView);
        subView = label("正在查询…", 13f, C_MUTED, false);
        subView.setGravity(Gravity.CENTER);
        subView.setPadding(0, dp(7), 0, 0);
        meter.addView(subView);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        brlp.topMargin = dp(16);
        electricDetails.addView(btnRow, brlp);
        refreshButton = label("立即刷新", 15f, 0xFFFFFFFF, true);
        refreshButton.setGravity(Gravity.CENTER);
        refreshButton.setPadding(0, dp(13), 0, dp(13));
        refreshButton.setBackground(gradient(0xFF2F6FE4, 0xFF245CCB, 14));
        refreshButton.setClickable(true);
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshElectricity(); }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        rlp.rightMargin = dp(6);
        btnRow.addView(refreshButton, rlp);

        TextView recharge = label("去充值", 15f, 0xFFDCE8FA, true);
        recharge.setGravity(Gravity.CENTER);
        recharge.setPadding(0, dp(13), 0, dp(13));
        recharge.setBackground(roundedStroke(0xFF1A2638, 0xFF334766, 14, 1));
        recharge.setClickable(true);
        recharge.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(LIGHT_RECHARGE_PAGE))); } catch (Throwable ignored) {}
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(6);
        btnRow.addView(recharge, clp);

        TextView battery = label("允许后台刷新（防漏提醒）", 14f, 0xFFDCE8FA, true);
        battery.setGravity(Gravity.CENTER);
        battery.setPadding(0, dp(13), 0, dp(13));
        battery.setBackground(roundedStroke(0xFF1A2638, 0xFF334766, 14, 1));
        battery.setClickable(true);
        battery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", Uri.parse("package:" + getPackageName())));
                } catch (Throwable ignored) {}
            }
        });
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        batLp.topMargin = dp(10);
        electricDetails.addView(battery, batLp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(17), dp(16), dp(17), dp(16));
        info.setBackground(roundedStroke(C_SURFACE, C_STROKE, 18, 1));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ilp.topMargin = dp(20);
        electricDetails.addView(info, ilp);
        info.addView(label("桌面小组件", 15f, C_TEXT, true));
        TextView tip = label("右上角「切换宿舍」可选择校区、楼栋、楼层和具体房间，每个房间的电量记录独立保存。\n\n长按桌面空白处 → 小组件 → 找到「宿舍电费」或「今日课表」。电费卡片每 30 分钟自动查询所选宿舍，低于 15 度会提醒；课表卡片显示下一节课的教室。", 13f, C_MUTED, false);
        tip.setLineSpacing(0f, 1.38f);
        tip.setPadding(0, dp(9), 0, 0);
        info.addView(tip);
        return sv;
    }

    private View buildElectricEmptyState() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(23), dp(20), dp(22));
        card.setBackground(gradient(0xFF24539B, 0xFF172D50, 24));
        card.addView(label("第一次使用", 13f, 0xFFD7E5FF, true));
        TextView title = label("还没有选择宿舍", 24f, 0xFFFFFFFF, true);
        title.setPadding(0, dp(6), 0, 0);
        card.addView(title);
        TextView desc = label("宿舍电费不再默认绑定房间。请先手动选择校区、楼栋、楼层和房间，选定后才会查询那里的电费。", 14f, 0xFFE0ECFF, false);
        desc.setLineSpacing(0f, 1.3f);
        desc.setPadding(0, dp(9), 0, dp(18));
        card.addView(desc);
        TextView choose = label("选择宿舍", 16f, 0xFF17306B, true);
        choose.setGravity(Gravity.CENTER);
        choose.setPadding(dp(12), dp(13), dp(12), dp(13));
        choose.setBackground(rounded(0xFFFFFFFF, 14));
        choose.setClickable(true);
        choose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openDormPicker(); }
        });
        card.addView(choose, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView tip = label("选择后会记住该房间，下次打开直接显示它的剩余电量；每个房间的电量记录独立保存。", 12f, 0xFFC8D9F2, false);
        tip.setLineSpacing(0f, 1.25f);
        tip.setPadding(0, dp(14), 0, 0);
        card.addView(tip);
        return card;
    }

    private void refreshElectricity() {
        if (refreshButton == null) return;
        final DormChoice choice = DormChoiceStore.load(this);
        if (choice == null) {
            powerRefreshSeq++;
            electricityBusy = false;
            refreshButton.setEnabled(true);
            refreshButton.setAlpha(1f);
            showElectricity();
            return;
        }
        final PowerStore store = new PowerStore(getApplicationContext(), choice);
        final int request = ++powerRefreshSeq;
        electricityBusy = true;
        refreshButton.setEnabled(false);
        refreshButton.setAlpha(0.55f);
        subView.setText("正在查询 " + choice.roomName + "…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    PowerApi.Result r = PowerApi.fetch(choice);
                    store.record(r.remain, r.used);
                    PowerNotifier.maybeNotify(getApplicationContext(), store, choice, r.remain);
                } catch (Throwable e) {
                    store.setError(PowerApi.friendlyError(e));
                }
                try { Widget.updateAll(getApplicationContext()); } catch (Throwable ignored) {}
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (request != powerRefreshSeq) return;
                        electricityBusy = false;
                        if (refreshButton != null) {
                            refreshButton.setEnabled(true);
                            refreshButton.setAlpha(1f);
                        }
                        showElectricity();
                    }
                });
            }
        }, "dianfei-main").start();
    }

    private void showElectricity() {
        if (valueView == null || subView == null) return;
        DormChoice choice = DormChoiceStore.load(this);
        boolean selected = choice != null;
        if (electricDetails != null) electricDetails.setVisibility(selected ? View.VISIBLE : View.GONE);
        if (electricEmptyView != null) electricEmptyView.setVisibility(selected ? View.GONE : View.VISIBLE);
        if (powerSwitchButton != null) powerSwitchButton.setText(selected ? "切换宿舍 ›" : "选择宿舍 ›");
        if (powerLocation != null) powerLocation.setText(selected ? choice.locationLine() : "尚未选择宿舍");
        if (!selected) {
            valueView.setText("--.-");
            valueView.setTextColor(C_MUTED);
            subView.setText("尚未选择宿舍");
            return;
        }
        PowerStore store = new PowerStore(this, choice);
        if (!store.hasData()) {
            valueView.setText("--.-");
            valueView.setTextColor(C_MUTED);
            subView.setText(TextUtils.isEmpty(store.error()) ? (choice.roomName + " · 查询失败，请检查网络") : store.error());
            return;
        }
        double remain = store.remain();
        valueView.setText(PowerNotifier.fmt(remain) + " 度");
        if (remain <= 8.0d) valueView.setTextColor(C_RED);
        else if (remain <= 15.0d) valueView.setTextColor(C_ORANGE);
        else valueView.setTextColor(C_GREEN);

        StringBuilder sb = new StringBuilder();
        double days = store.daysLeft();
        if (days > 0.0d) {
            sb.append("约可用 ");
            sb.append(days >= 10.0d ? String.valueOf(Math.round(days)) : PowerNotifier.fmt(days));
            sb.append(" 天");
        } else {
            sb.append("用量还在统计中");
        }
        double rate = store.rate();
        if (rate > 0.0d) {
            sb.append(" · 日均 ").append(PowerNotifier.fmt(rate)).append(" 度（按最近 ");
            sb.append(Math.round(store.rateHours())).append(" 小时）");
        }
        sb.append(" · ").append(PowerStore.timeText(store.updatedAt())).append(" 更新");
        if (!TextUtils.isEmpty(store.error())) sb.append("\n刷新失败：").append(store.error());
        subView.setText(sb.toString());
    }

    private void openDormPicker() {
        if (dormPicker == null) return;
        dormPicker.open(DormChoiceStore.load(this), new DormPickerView.Listener() {
            @Override public void onDormPicked(DormChoice choice) {
                DormChoiceStore.save(DashboardActivity.this, choice);
                if (powerLocation != null) powerLocation.setText(choice.locationLine());
                powerRefreshSeq++;
                electricityBusy = false;
                if (refreshButton != null) {
                    refreshButton.setEnabled(true);
                    refreshButton.setAlpha(1f);
                }
                showElectricity();
                try { Widget.updateAll(getApplicationContext()); } catch (Throwable ignored) {}
                Toast.makeText(DashboardActivity.this, "已切换到 " + choice.displayName(), Toast.LENGTH_LONG).show();
                refreshElectricity();
            }
        });
    }

    // ---------------------------------------------------------------------
    // Independent air-conditioning electricity tab (E037 / 空调用电)
    // ---------------------------------------------------------------------

    private View buildAcPage() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(C_BG);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(7), dp(18), dp(28));
        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(label("空调电费", 26f, C_TEXT, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        acSwitchButton = label("选择空调 ›", 13f, C_CYAN, true);
        acSwitchButton.setPadding(dp(13), dp(8), dp(13), dp(8));
        acSwitchButton.setBackground(roundedStroke(0xFF102E35, 0xFF176070, 18, 1));
        acSwitchButton.setClickable(true);
        acSwitchButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAcPicker(); }
        });
        titleRow.addView(acSwitchButton);
        col.addView(titleRow, new LinearLayout.LayoutParams(MATCH, WRAP));
        AcChoice initial = AcChoiceStore.load(this);
        acLocation = label(initial == null ? "尚未选择空调" : initial.locationLine(), 12f, C_MUTED, false);
        acLocation.setLineSpacing(0f, 1.2f);
        acLocation.setPadding(0, dp(7), 0, 0);
        col.addView(acLocation, new LinearLayout.LayoutParams(MATCH, WRAP));

        acEmptyView = buildAcEmptyState();
        col.addView(acEmptyView, new LinearLayout.LayoutParams(MATCH, WRAP));
        ((LinearLayout.LayoutParams) acEmptyView.getLayoutParams()).topMargin = dp(16);
        acDetails = new LinearLayout(this);
        acDetails.setOrientation(LinearLayout.VERTICAL);
        col.addView(acDetails, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout meter = new LinearLayout(this);
        meter.setOrientation(LinearLayout.VERTICAL);
        meter.setGravity(Gravity.CENTER_HORIZONTAL);
        meter.setPadding(dp(18), dp(24), dp(18), dp(23));
        meter.setBackground(gradient(0xFF12465A, 0xFF122B3B, 24));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        mlp.topMargin = dp(16);
        acDetails.addView(meter, mlp);
        meter.addView(label("空调剩余电量", 13f, C_MUTED, true));
        acValueView = label("--.-", 52f, C_CYAN, true);
        acValueView.setGravity(Gravity.CENTER);
        acValueView.setPadding(0, dp(2), 0, 0);
        meter.addView(acValueView);
        acSubView = label("正在查询…", 13f, C_MUTED, false);
        acSubView.setGravity(Gravity.CENTER);
        acSubView.setLineSpacing(0f, 1.25f);
        acSubView.setPadding(0, dp(7), 0, 0);
        meter.addView(acSubView);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        brlp.topMargin = dp(16);
        acDetails.addView(btnRow, brlp);
        acRefreshButton = label("立即刷新", 15f, 0xFFFFFFFF, true);
        acRefreshButton.setGravity(Gravity.CENTER);
        acRefreshButton.setPadding(0, dp(13), 0, dp(13));
        acRefreshButton.setBackground(gradient(0xFF0891B2, 0xFF0E7490, 14));
        acRefreshButton.setClickable(true);
        acRefreshButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshAc(); }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        rlp.rightMargin = dp(6);
        btnRow.addView(acRefreshButton, rlp);
        TextView recharge = label("去充值", 15f, 0xFFD9F7FF, true);
        recharge.setGravity(Gravity.CENTER);
        recharge.setPadding(0, dp(13), 0, dp(13));
        recharge.setBackground(roundedStroke(0xFF122B36, 0xFF1D596A, 14, 1));
        recharge.setClickable(true);
        recharge.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(AC_RECHARGE_PAGE))); } catch (Throwable ignored) {}
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(6);
        btnRow.addView(recharge, clp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(17), dp(16), dp(17), dp(16));
        info.setBackground(roundedStroke(C_SURFACE, C_STROKE, 18, 1));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ilp.topMargin = dp(20);
        acDetails.addView(info, ilp);
        info.addView(label("关于空调电费", 15f, C_TEXT, true));
        TextView tip = label("空调电费与照明电费分开计量、分别保存。这里选择的是空调表计，切换空调房间不会影响“电费”页的照明宿舍。\n\n剩余电量与折合电费来自学校电控平台，点“去充值”可进入学校空调充值页面。", 13f, C_MUTED, false);
        tip.setLineSpacing(0f, 1.38f);
        tip.setPadding(0, dp(9), 0, 0);
        info.addView(tip);
        return sv;
    }

    private View buildAcEmptyState() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(23), dp(20), dp(22));
        card.setBackground(gradient(0xFF0E5A6E, 0xFF15314C, 24));
        card.addView(label("第一次使用", 13f, 0xFFD5F7FF, true));
        TextView title = label("还没有选择空调", 24f, 0xFFFFFFFF, true);
        title.setPadding(0, dp(6), 0, 0);
        card.addView(title);
        TextView desc = label("空调电费需要单独选择房间。请先手动选择宿舍楼栋、楼层和空调房间，选定后才会查询对应的空调剩余电量。", 14f, 0xFFE0F5FF, false);
        desc.setLineSpacing(0f, 1.3f);
        desc.setPadding(0, dp(9), 0, dp(18));
        card.addView(desc);
        TextView choose = label("选择空调", 16f, 0xFF054453, true);
        choose.setGravity(Gravity.CENTER);
        choose.setPadding(dp(12), dp(13), dp(12), dp(13));
        choose.setBackground(rounded(0xFFFFFFFF, 14));
        choose.setClickable(true);
        choose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAcPicker(); }
        });
        card.addView(choose, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView tip = label("选择后会记住该空调房间，下次打开直接显示；照明电费与空调电费互不影响。", 12f, 0xFFC8EAF5, false);
        tip.setLineSpacing(0f, 1.25f);
        tip.setPadding(0, dp(14), 0, 0);
        card.addView(tip);
        return card;
    }

    private void refreshAc() {
        if (acRefreshButton == null) return;
        final AcChoice choice = AcChoiceStore.load(this);
        if (choice == null) {
            acRefreshSeq++;
            acRefreshButton.setEnabled(true);
            acRefreshButton.setAlpha(1f);
            showAc();
            return;
        }
        final AcStore store = new AcStore(getApplicationContext(), choice);
        final int request = ++acRefreshSeq;
        acRefreshButton.setEnabled(false);
        acRefreshButton.setAlpha(0.55f);
        if (acSubView != null) acSubView.setText("正在查询 " + choice.roomName + "…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    PowerApi.AcResult r = PowerApi.fetchAc(choice);
                    store.record(r);
                } catch (Throwable e) {
                    store.setError(PowerApi.friendlyError(e));
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (request != acRefreshSeq) return;
                        if (acRefreshButton != null) {
                            acRefreshButton.setEnabled(true);
                            acRefreshButton.setAlpha(1f);
                        }
                        showAc();
                    }
                });
            }
        }, "ac-main").start();
    }

    private void showAc() {
        if (acValueView == null || acSubView == null) return;
        AcChoice choice = AcChoiceStore.load(this);
        boolean selected = choice != null;
        if (acDetails != null) acDetails.setVisibility(selected ? View.VISIBLE : View.GONE);
        if (acEmptyView != null) acEmptyView.setVisibility(selected ? View.GONE : View.VISIBLE);
        if (acSwitchButton != null) acSwitchButton.setText(selected ? "切换空调 ›" : "选择空调 ›");
        if (acLocation != null) acLocation.setText(selected ? choice.locationLine() : "尚未选择空调");
        if (!selected) {
            acValueView.setText("--.-");
            acValueView.setTextColor(C_MUTED);
            acSubView.setText("尚未选择空调");
            return;
        }
        AcStore store = new AcStore(this, choice);
        if (!store.hasData()) {
            acValueView.setText("--.-");
            acValueView.setTextColor(C_MUTED);
            acSubView.setText(TextUtils.isEmpty(store.error()) ? (choice.roomName + " · 查询失败，请检查网络") : store.error());
            return;
        }
        double kwh = store.kwh();
        acValueView.setText(AcStore.fmt(kwh) + " 度");
        if (kwh <= 10.0d) acValueView.setTextColor(C_RED);
        else if (kwh <= 20.0d) acValueView.setTextColor(C_ORANGE);
        else acValueView.setTextColor(C_CYAN);
        StringBuilder sb = new StringBuilder();
        double yuan = store.yuan();
        if (!Double.isNaN(yuan) && yuan > 0.0d) sb.append("折合电费 ¥").append(AcStore.fmt(yuan)).append(" · ");
        sb.append(PowerStore.timeText(store.updatedAt())).append(" 更新");
        if (!TextUtils.isEmpty(store.error())) sb.append("\n刷新失败：").append(store.error());
        acSubView.setText(sb.toString());
    }

    private void openAcPicker() {
        if (acPicker == null) return;
        acPicker.open(AcChoiceStore.load(this), new AcPickerView.Listener() {
            @Override public void onAcPicked(AcChoice choice) {
                AcChoiceStore.save(DashboardActivity.this, choice);
                acRefreshSeq++;
                if (acRefreshButton != null) {
                    acRefreshButton.setEnabled(true);
                    acRefreshButton.setAlpha(1f);
                }
                showAc();
                Toast.makeText(DashboardActivity.this, "已切换到 " + choice.displayName(), Toast.LENGTH_LONG).show();
                refreshAc();
            }
        });
    }

    // ---------------------------------------------------------------------
    // In-app portal login + timetable extraction state machine
    // ---------------------------------------------------------------------

    private FrameLayout buildSyncOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(C_BG);
        overlay.setClickable(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        overlay.addView(col, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout titleBar = new LinearLayout(this);
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.setPadding(dp(18), dp(12), dp(14), dp(9));
        col.addView(titleBar, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView title = label("同步课表", 20f, C_TEXT, true);
        titleBar.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView close = label("关闭", 14f, C_BLUE, true);
        close.setPadding(dp(14), dp(8), dp(10), dp(8));
        close.setClickable(true);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSync(); }
        });
        titleBar.addView(close);

        syncProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        syncProgress.setIndeterminate(true);
        syncProgress.setMax(100);
        try { syncProgress.setIndeterminateTintList(ColorStateList.valueOf(C_BLUE)); } catch (Throwable ignored) {}
        col.addView(syncProgress, new LinearLayout.LayoutParams(MATCH, dp(3)));

        syncHint = label("正在打开教务系统…", 13f, C_BLUE, true);
        syncHint.setPadding(dp(18), dp(11), dp(18), dp(4));
        col.addView(syncHint, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView privacy = label("首次使用请在学校页面登录，登录成功后自动读取课表；账号密码不会写入本应用。", 11.5f, C_DIM, false);
        privacy.setPadding(dp(18), 0, dp(18), dp(9));
        col.addView(privacy, new LinearLayout.LayoutParams(MATCH, WRAP));

        webView = new WebView(this);
        webView.setBackgroundColor(0xFFFFFFFF);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setUserAgentString(UA_DESKTOP);
        if (Build.VERSION.SDK_INT >= 21) s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(webView, true);
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                if (!syncInProgress) return;
                if (syncStep == ST_HOME) syncHint.setText("正在打开教务系统…");
                else syncHint.setText("正在获取全学期课表与教室…");
                scheduleProbe(syncStep == ST_HOME ? 1400 : 900);
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!syncInProgress || error == null) return;
                if (Build.VERSION.SDK_INT >= 21 && request != null && request.isForMainFrame()) {
                    syncHint.setText("网络连接失败，正在重试…");
                    scheduleProbe(2800);
                }
            }
        });
        col.addView(webView, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return overlay;
    }

    private void startSync() {
        if (webView == null) return;
        if (syncInProgress) {
            syncOverlay.setVisibility(View.VISIBLE);
            return;
        }
        syncInProgress = true;
        syncGeneration++;
        syncStep = ST_HOME;
        emptyPolls = 0;
        pendingWeek = 0;
        pendingSemester = "";
        pendingDates = new String[]{"", "", "", "", "", "", ""};
        syncOverlay.setVisibility(View.VISIBLE);
        syncHint.setText("正在打开教务系统…");
        syncProgress.setVisibility(View.VISIBLE);
        handler.removeCallbacksAndMessages(null);
        try {
            webView.stopLoading();
            webView.loadUrl(HOME_URL);
        } catch (Throwable t) {
            syncHint.setText("无法打开教务系统：" + t.getMessage());
        }
    }

    private void closeSync() {
        syncInProgress = false;
        syncGeneration++;
        handler.removeCallbacksAndMessages(null);
        if (webView != null) {
            try { webView.stopLoading(); } catch (Throwable ignored) {}
        }
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
        if (syncOverlay != null) syncOverlay.setVisibility(View.GONE);
    }

    private void scheduleProbe(long delayMs) {
        handler.removeCallbacks(probeTask);
        handler.postDelayed(probeTask, delayMs);
    }

    private String readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return new String(out.toByteArray(), Charset.forName("UTF-8"));
    }

    private void probeCurrentPage() {
        if (!syncInProgress || webView == null) return;
        final int step = syncStep;
        final int generation = syncGeneration;
        String file = step == ST_HOME ? "probe_home.js" : "probe_schedule.js";
        String script;
        try {
            script = readAsset(file);
        } catch (Throwable t) {
            syncHint.setText("读取内置脚本失败：" + t.getMessage());
            return;
        }
        webView.evaluateJavascript(script, new ValueCallback<String>() {
            @Override public void onReceiveValue(String raw) {
                if (!syncInProgress || generation != syncGeneration || step != syncStep) return;
                handleProbe(raw, step);
            }
        });
    }

    private JSONObject decodeProbe(String raw) {
        if (raw == null) return null;
        try {
            Object first = new JSONTokener(raw).nextValue();
            String json = null;
            if (first instanceof String) json = (String) first;
            else if (first instanceof JSONObject) return (JSONObject) first;
            if (json == null) return null;
            Object second = new JSONTokener(json).nextValue();
            return second instanceof JSONObject ? (JSONObject) second : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private void handleProbe(String raw, int step) {
        JSONObject o = decodeProbe(raw);
        if (o == null) {
            scheduleProbe(1000);
            return;
        }
        String status = o.optString("status", "WAIT");
        if ("OK".equals(status)) {
            if (step == ST_HOME) {
                pendingWeek = o.optInt("week", 0);
                String sem = o.optString("semester", "");
                pendingSemester = sem;
                pendingDates = TimetableStore.defaultDatesForCurrentWeek(Calendar.getInstance());
                JSONArray ds = o.optJSONArray("dates");
                if (ds != null) {
                    for (int i = 0; i < 7 && i < ds.length(); i++) {
                        String v = ds.optString(i, "");
                        if (v != null && v.length() > 0) pendingDates[i] = v;
                    }
                }
                if (pendingWeek <= 0) { scheduleProbe(1200); return; }
                // The portal home already gave us the real teaching week. Fill in the current
                // academic term when the home page exposes it; otherwise derive it from the
                // calendar (Aug-Jan = first term, Feb-Jul = second term).
                if (pendingSemester.length() == 0) pendingSemester = guessSemester(Calendar.getInstance());
                loadFullTerm();
                return;
            }
            if (step == ST_WEEK) {
                finishSyncWithProbe(o);
                return;
            }
        }
        if ("EMPTY".equals(status) && step == ST_WEEK) {
            emptyPolls++;
            if (emptyPolls >= 18) {
                finishSyncWithProbe(o);
                return;
            }
            syncHint.setText("正在获取全学期课表与教室…");
            scheduleProbe(1100);
            return;
        }
        if ("WAIT".equals(status)) {
            String hint = o.optString("hint", "LOADING");
            if (step == ST_HOME) {
                if ("LOGIN".equals(hint)) syncHint.setText("请在学校登录页完成登录，登录成功后会自动读取课表");
                else syncHint.setText("正在打开教务系统…");
                scheduleProbe(1300);
            } else {
                syncHint.setText("正在获取全学期课表与教室…");
                scheduleProbe(1200);
            }
            return;
        }
        scheduleProbe(1800);
    }

    private String guessSemester(Calendar cal) {
        int y = cal.get(Calendar.YEAR);
        int m = cal.get(Calendar.MONTH) + 1;
        if (m >= 8) return y + "-" + (y + 1) + "-1";
        if (m == 1) return (y - 1) + "-" + y + "-1";
        return (y - 1) + "-" + y + "-2";
    }

    private void loadFullTerm() {
        syncStep = ST_WEEK;
        emptyPolls = 0;
        String url = TT_BASE + "?xnxq=" + Uri.encode(pendingSemester) + "&xskbxslx=0&sfxsjxbmc=0";
        syncHint.setText("正在获取全学期课表与教室…");
        try { webView.loadUrl(url); } catch (Throwable t) { scheduleProbe(1600); }
    }

    private void finishSyncWithProbe(JSONObject probe) {
        try {
            long now = System.currentTimeMillis();
            probe.put("week", pendingWeek);
            probe.put("semester", pendingSemester);
            probe.put("syncedAt", now);
            probe.put("allWeeks", true);
            JSONArray dates = new JSONArray();
            for (int i = 0; i < 7; i++) dates.put(pendingDates != null && i < pendingDates.length ? pendingDates[i] : "");
            probe.put("dates", dates);
            TimetableStore.Plan plan = TimetableStore.parsePlan(probe);
            if (plan.title == null || plan.title.length() == 0) plan.title = pendingSemester + " 学期";
            plan.syncedAt = now;
            plan.allWeeks = true;
            TimetableStore.save(this, plan);
            try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
            closeSync();
            selectedDay = TimetableStore.todayIndex(Calendar.getInstance());
            viewedWeek = plan.week;
            selectTab(TAB_TIMETABLE);
            try { Widget.updateAll(this); } catch (Throwable ignored) {}
            TimetableWidget.updateAll(this);
            String msg = plan.courses.isEmpty()
                    ? "同步完成：暂未读取到课程安排"
                    : ("同步成功：已缓存全学期 " + plan.distinctAllCourseCount() + " 门课，可切换第1-" + MAX_WEEK + "周");
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            syncHint.setText("课表解析失败：" + t.getMessage());
            scheduleProbe(2200);
        }
    }
}
