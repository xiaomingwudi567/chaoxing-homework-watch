package com.cxwatch;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/** 主界面：暖色主题（方案 C） */
public class MainActivity extends Activity {

    // 界面控件
    private RingView ring;
    private TextView mainHint, mainName, mainCourse, mainDue;
    private TextView pillLogin, pillWidget;
    private TextView pendingCount, statusLine;
    private LinearLayout listContainer;
    private ImageView qrView;
    private Button btnRefresh, btnStart, btnBattery, btnRelogin, btnLogout, btnPaste, btnCourses;

    private Handler ui = new Handler(Looper.getMainLooper());
    private Feedback fb;
    private TextView toastBanner;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        bindViews();
        wireActions();
        requestNotifPermission();
        WatchService.createChannels(this);
        if (Repo.hasLogin(this)) WatchService.ensureRunning(this);
        refresh();
        if (App.DIAG && getIntent() != null && getIntent().getBooleanExtra("diag", false)) {
            ui.postDelayed(this::runDiag, 900);
        }
        if (App.DIAG && getIntent() != null && getIntent().getBooleanExtra("selectall", false)) {
            ui.postDelayed(this::debugSelectAll, 600);
        }
        if (App.DIAG && getIntent() != null && getIntent().getBooleanExtra("clearselect", false)) {
            ui.postDelayed(() -> {
                Courses.saveSelected(this, new java.util.ArrayList<>());
                refresh();
            }, 500);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        // 只有点了「保存」（RESULT_OK）才同步；直接返回不抓取
        if (req == 100 && res == RESULT_OK) {
            refresh();
            if (!Courses.selected(this).isEmpty()) doRefresh(btnRefresh);
        }
    }

    @Override
    protected void onDestroy() {
        if (fb != null) fb.release();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void bindViews() {
        ring = (RingView) findViewById(R.id.ring);
        mainHint = (TextView) findViewById(R.id.main_hint);
        mainName = (TextView) findViewById(R.id.main_name);
        mainCourse = (TextView) findViewById(R.id.main_course);
        mainDue = (TextView) findViewById(R.id.main_due);
        pillLogin = (TextView) findViewById(R.id.pill_login);
        pillWidget = (TextView) findViewById(R.id.pill_widget);
        pendingCount = (TextView) findViewById(R.id.pending_count);
        statusLine = (TextView) findViewById(R.id.status_line);
        listContainer = (LinearLayout) findViewById(R.id.list_container);
        btnRefresh = (Button) findViewById(R.id.btn_refresh);
        btnStart = (Button) findViewById(R.id.btn_start);
        btnBattery = (Button) findViewById(R.id.btn_battery);
        btnRelogin = (Button) findViewById(R.id.btn_relogin);
        btnLogout = (Button) findViewById(R.id.btn_logout);
        btnPaste = (Button) findViewById(R.id.btn_paste);
        btnCourses = (Button) findViewById(R.id.btn_courses);
        toastBanner = (TextView) findViewById(R.id.toast_banner);
        fb = new Feedback(this, toastBanner);
        // 整个界面的可点控件都挂上按压手感（含之后动态加的卡片）
        fb.attach(btnRefresh, btnStart, btnBattery, btnRelogin, btnLogout, btnPaste, btnCourses);
        fb.attachTree(findViewById(android.R.id.content));

        // 二维码图片动态插入到主卡下方（登录时才显示）
        qrView = new ImageView(this);
        qrView.setAdjustViewBounds(true);
        qrView.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        ViewGroup parent = (ViewGroup) btnRefresh.getParent();
        parent.addView(qrView, parent.indexOfChild(btnRefresh), lp);
    }

    private void wireActions() {
        btnRefresh.setOnClickListener(v -> {
            fb.click(v);
            doRefresh(v);
        });
        btnStart.setOnClickListener(v -> {
            fb.click(v);
            WatchService.start(this);
            fb.success(v);
            toast("哨兵已启动，倒计时已挂到下拉栏");
            flashText(btnStart, "已启动 ✓");
            refresh();
        });
        btnBattery.setOnClickListener(v -> {
            fb.click(v);
            fb.banner("正在打开系统省电设置…", false);
            openBattery();
        });
        btnRelogin.setOnClickListener(v -> {
            fb.click(v);
            doLogin(v);
        });
        btnLogout.setOnClickListener(v -> {
            fb.click(v);
            new AlertDialog.Builder(this)
                    .setMessage("清除已保存的学习通登录态？")
                    .setPositiveButton("清除", (d, w) -> {
                        Repo.prefs(this).edit().remove(Repo.KEY_COOKIES)
                                .remove(Repo.KEY_ITEMS).apply();
                        fb.banner("已退出登录", false);
                        flashText(btnLogout, "已清除 ✓");
                        refresh();
                    })
                    .setNegativeButton("取消", null).show();
        });
        btnPaste.setOnClickListener(v -> {
            fb.click(v);
            showPasteDialog();
        });
        // 藏起来的诊断入口：长按底部状态行 3 秒
        statusLine.setOnLongClickListener(v -> {
            if (fb != null) {
                fb.click(v);
                fb.banner("正在导出抓取诊断…", false);
            }
            runDiag();
            return true;
        });

        btnCourses.setOnClickListener(v -> {
            fb.click(v);
            startActivityForResult(new Intent(this, CoursePickerActivity.class), 100);
        });
    }

    /** 测试用：拉全部课程并全选，然后跑一次诊断 */
    private void debugSelectAll() {
        new Thread(() -> {
            try {
                List<Courses.Course> got = Courses.fetchCourseList(this);
                Courses.saveSelected(this, got);
                Repo.diag("测试: 拉取课程列表 " + got.size() + " 门 → 已全选");
            } catch (Throwable t) {
                Repo.diag("测试: 拉取课程列表失败 " + t);
            }
            runDiag();
        }).start();
    }

    // ---------- 抓取诊断 ----------

    /**
     * 跑一次带埋点的抓取：只看、不写缓存，用来定位“为什么少了一条”。
     * 结果写进 App 外部私有目录的 txt，同时弹窗可复制。
     */
    private void runDiag() {
        // 必须回到主线程操作 View（debugSelectAll 会从工作线程调用）
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ui.post(this::runDiag);
            return;
        }
        if (!Repo.hasLogin(this)) {
            toastErr("还没绑定学习通，先扫码", statusLine);
            return;
        }
        if (fb != null) fb.banner("正在跑一次带诊断的抓取…", false);

        new Thread(() -> {
            String body;
            String crash = null;
            try {
                CookieJar.load(Repo.cookieHeader(this));
                Repo.diagBegin();
                StringBuilder sum = new StringBuilder();
                try {
                    Repo.FetchResult r = Repo.fetchSelected(this, true);
                    sum.append("勾选课程 ").append(Courses.selected(this).size()).append(" 门\n")
                       .append("活动流条目 ").append(r.actCount).append(" 条\n")
                       .append("作业模块 成功 ").append(r.hwOk)
                       .append(" / 失败 ").append(r.hwFail)
                       .append(" / 跳过 ").append(r.hwSkipped).append(" 门\n");
                    for (String e : r.errors) sum.append("  失败: ").append(e).append("\n");
                    sum.append("合并后 ").append(r.items.size()).append(" 条（含已完成）\n");
                    int pending = 0;
                    for (Repo.Item it : r.items) {
                        long nowS = System.currentTimeMillis() / 1000;
                        if (!it.done && it.endTs > nowS) {
                            pending++;
                            if (pending <= 15) {
                                sum.append("  · ").append(it.course).append(" / ").append(it.name)
                                   .append("  截止=").append(new java.text.SimpleDateFormat(
                                           "yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
                                           .format(new java.util.Date(it.endTs * 1000)))
                                   .append("  来源=").append(it.src).append("\n");
                            }
                        }
                    }
                    sum.append("未交且未过期 ").append(pending).append(" 门\n");
                    for (Repo.Item it : Repo.pending(this)) {
                        double lv = Repo.levelOf(it.leftHours());
                        JSONObject fd = Repo.fired(this);
                        sum.append("  [档位] ").append(it.name)
                           .append(" 剩 ").append(String.format(java.util.Locale.US, "%.2f", it.leftHours()))
                           .append("h 档=").append(lv)
                           .append(" 已记=").append(fd.optJSONArray(it.key()))
                           .append("\n");
                    }
                } catch (Throwable t) {
                    crash = "抓取抛异常: " + t;
                }
                body = Repo.diagEnd();
                if (body == null || body.isEmpty()) body = "";
                body = sum + "\n" + body;
            } catch (Throwable t) {
                body = "";
                crash = "初始化异常: " + t;
            }
            final String log = header() + "\n" + body + (crash == null ? "" : ("\n" + crash));
            final String path = writeDiagFile(log);
            ui.post(() -> {
                if (fb != null) fb.success(statusLine);
                // 顺带试发一条提醒：用来确认通知权限/渠道是否正常
                if (!Repo.pending(this).isEmpty()) {
                    WatchService.fireAlert(this, Repo.pending(this).get(0));
                }
                // 再发一条"紧急档"样例（剩 1 小时）：用来验证响铃 + 振动
                Repo.Item urgent = new Repo.Item();
                urgent.course = "测试课程（非真实作业）";
                urgent.name = "紧急提醒测试 · 剩 1 小时";
                urgent.endTs = System.currentTimeMillis() / 1000 + 3600;
                urgent.classId = 999999;
                urgent.type = 35;
                urgent.src = Repo.SRC_ACT;
                WatchService.fireAlert(this, urgent);

                Repo.Item mid = new Repo.Item();
                mid.course = "测试课程（非真实作业）";
                mid.name = "12/24 小时档测试 · 剩 20 小时";
                mid.endTs = System.currentTimeMillis() / 1000 + 20 * 3600;
                mid.classId = 999998;
                mid.type = 35;
                mid.src = Repo.SRC_ACT;
                WatchService.fireAlert(this, mid);
                if (fb != null) fb.banner("已试发日常 + 紧急 + 20 小时三档提醒", false);
                showDiagDialog(log, path);
            });
        }).start();
    }

    private String header() {
        String ver = "?";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        return "作业哨兵抓取诊断 v" + ver
                + "\n时间 " + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                        java.util.Locale.CHINA).format(new java.util.Date())
                + "\n设备 " + Build.MANUFACTURER + " " + Build.MODEL
                + " / Android " + Build.VERSION.RELEASE
                + "\nUID " + Repo.prefs(this).getString(Repo.KEY_UID, "-")
                + "  缓存中未交 " + Repo.pending(this).size() + " 门"
                + "\n--------------------------------";
    }

    private String writeDiagFile(String text) {
        try {
            java.io.File dir = getExternalFilesDir(null);
            if (dir == null) return "(无外部目录)";
            if (!dir.exists()) dir.mkdirs();
            String name = "抓取诊断-"
                    + new java.text.SimpleDateFormat("MMdd-HHmmss", java.util.Locale.CHINA)
                    .format(new java.util.Date()) + ".txt";
            java.io.File f = new java.io.File(dir, name);
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
            fos.write(text.getBytes("UTF-8"));
            fos.close();
            pruneDiagFiles(dir);
            return f.getAbsolutePath();
        } catch (Throwable t) {
            return "(写文件失败: " + t + ")";
        }
    }

    /** 只保留最近 10 份、7 天内的诊断文件 */
    private void pruneDiagFiles(java.io.File dir) {
        try {
            java.io.File[] all = dir.listFiles((d, name) -> name.startsWith("抓取诊断-")
                    && name.endsWith(".txt"));
            if (all == null) return;
            java.util.Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            long weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000;
            for (int i = 0; i < all.length; i++) {
                if (i >= 10 || all[i].lastModified() < weekAgo) all[i].delete();
            }
        } catch (Throwable ignored) {
        }
    }

    private void showDiagDialog(String log, String path) {
        TextView tv = new TextView(this);
        tv.setTextSize(11);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(16), dp(12), dp(16), dp(12));
        tv.setText(log + "\n\n保存于:\n" + path);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(tv);

        new AlertDialog.Builder(this)
                .setTitle("抓取诊断")
                .setView(sv)
                .setPositiveButton("复制", (d, w) -> {
                    try {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("诊断", log));
                        toast("诊断内容已复制");
                    } catch (Throwable t) {
                        toastErr("复制失败", statusLine);
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    // ---------- 操作回执 ----------

    /** 成功类提示：悬浮提示条 + 系统 Toast（双保险，滚到哪都看得见） */
    private void toast(String text) {
        if (fb != null) fb.banner(text, false);
        try {
            android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    /** 失败类提示：红色提示条 + 错误音效 + 抖动 + Toast */
    private void toastErr(String text, View src) {
        if (fb != null) {
            fb.bannerError(text);
            if (src != null) fb.error(src);
        }
        try {
            android.widget.Toast.makeText(this, "⚠ " + text, android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }

    /** 按钮文字临时换成"已完成"这类回执，再换回来 */
    private void flashText(final Button b, final String tmp) {
        if (b == null) return;
        final CharSequence old = b.getTag(R.id.fx_prev_text) instanceof CharSequence
                ? (CharSequence) b.getTag(R.id.fx_prev_text) : b.getText();
        b.setTag(R.id.fx_prev_text, old);
        b.setText(tmp);
        ui.postDelayed(() -> {
            if (b.getTag(R.id.fx_prev_text) == old) b.setText(old);
        }, 1200);
    }

    /** 进入"正在干活"状态：按钮立刻变字 + 变淡，用户不可能还以为没点上 */
    private void setBusy(Button b, String busyText) {
        if (b == null) return;
        if (b.getTag(R.id.fx_prev_text) == null) b.setTag(R.id.fx_prev_text, b.getText());
        b.setText(busyText);
        b.setEnabled(false);
        b.setAlpha(0.72f);
    }

    private void clearBusy(Button b) {
        if (b == null) return;
        Object old = b.getTag(R.id.fx_prev_text);
        if (old instanceof CharSequence) b.setText((CharSequence) old);
        b.setTag(R.id.fx_prev_text, null);
        b.setEnabled(true);
        b.setAlpha(1f);
    }

    // ---------- 界面刷新 ----------

    private void refresh() {
        String crash = Repo.prefs(this).getString(App.KEY_CRASH, "");
        if (crash != null && !crash.isEmpty()) {
            statusLine.setText("上次崩溃：\n" + crash);
            statusLine.setTextColor(0xFFD9501A);
            return;
        }

        boolean logged = Repo.hasLogin(this);
        pillLogin.setText(logged ? "● 已绑定" : "● 未绑定");
        pillWidget.setText("小组件 " + widgetCount());
        btnRelogin.setText(logged ? "重新扫码登录" : "扫码绑定学习通");
        btnStart.setVisibility(logged ? View.VISIBLE : View.GONE);
        btnLogout.setVisibility(logged ? View.VISIBLE : View.GONE);
        btnPaste.setVisibility(logged ? View.GONE : View.VISIBLE);

        List<Repo.Item> pending = Repo.pending(this);
        pendingCount.setText(pending.size() + " 门");

        if (pending.isEmpty()) {
            mainHint.setText(logged ? "当前状态" : "还没绑定");
            ring.setData("✓", logged ? "暂无待交" : "点下方绑定", 100);
            ring.setColors(0xFFFFEDE0, 0xFFB7E4C7, 0xFF2E7D52, 0xFF8E6A55);
            mainName.setText(logged ? "暂无未交作业" : "先扫码绑定学习通");
            mainCourse.setText(logged ? "哨兵正在值守" : "绑定后才能抓取作业");
            mainDue.setText("—");
        } else {
            Repo.Item top = pending.get(0);
            int pct = top.progressPct();
            if (pct < 0) pct = 0;
            mainHint.setText("最近一门未交");
            ring.setData(Repo.humanShort(top.leftHours()), "已用 " + pct + "%", pct);
            ring.setColors(0xFFFFEDE0, 0xFFFF7A45, 0xFF4A2A18, 0xFFA98470);
            mainName.setText(top.name);
            mainCourse.setText(top.course);
            mainDue.setText(WatchService.fmtEnd(top.endTs));
        }

        buildList(pending, logged);

        StringBuilder sb = new StringBuilder();
        if (logged) {
            long up = Repo.prefs(this).getLong(Repo.KEY_UPDATED, 0);
            sb.append("UID ").append(Repo.prefs(this).getString(Repo.KEY_UID, "-"));
            if (up > 0) {
                sb.append("   更新于 ")
                        .append(new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                                .format(new java.util.Date(up)));
            }
            sb.append("\n").append(widgetDiag());
        } else {
            sb.append("绑定后哨兵会自己抓作业、自己提醒，清后台也不受影响。");
        }
        int nSel = Courses.selected(this).size();
        if (logged) {
            sb.append("\n正在盯 ").append(nSel).append(" 门课程");
            if (nSel == 0) sb.append("（还没勾选，点下方「管理课程」）");
        }
        statusLine.setTextColor(0xFFB99A88);
        statusLine.setText(sb.toString());
    }

    /** 未交作业卡片列表 */
    private void buildList(List<Repo.Item> pending, boolean logged) {
        listContainer.removeAllViews();
        if (pending.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText(logged ? "暂无未交且未过期的作业。" : "绑定后这里会列出所有未交作业。");
            tv.setTextColor(0xFFA98470);
            tv.setTextSize(13);
            tv.setPadding(dp(18), dp(18), dp(18), dp(18));
            tv.setBackgroundResource(R.drawable.card_soft);
            listContainer.addView(tv);
            return;
        }

        for (int i = 0; i < pending.size(); i++) {
            final Repo.Item it = pending.get(i);
            double h = it.leftHours();

            LinearLayout outer = new LinearLayout(this);
            outer.setOrientation(LinearLayout.HORIZONTAL);
            outer.setBackgroundResource(R.drawable.card_white);
            outer.setPadding(dp(16), dp(16), dp(16), dp(16));
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) olp.topMargin = dp(10);
            outer.setLayoutParams(olp);

            View bar = new View(this);
            bar.setBackgroundResource(R.drawable.accent_bar);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(4),
                    ViewGroup.LayoutParams.MATCH_PARENT);
            bar.setLayoutParams(blp);
            if (h <= 2) bar.setBackgroundColor(0xFFE03131);
            else if (h <= 12) bar.setBackgroundColor(0xFFFF7A45);
            else bar.setBackgroundColor(0xFFFFB27A);
            outer.addView(bar);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = dp(14);
            col.setLayoutParams(clp);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView left = new TextView(this);
            left.setText(Repo.humanShort(h));
            left.setTextSize(21);
            left.setTextColor(h <= 2 ? 0xFFE03131 : 0xFFFF7A45);
            left.setTypeface(null, android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            left.setLayoutParams(llp);
            row.addView(left);

            TextView tag = new TextView(this);
            tag.setText(h <= 2 ? "紧急" : "待提交");
            tag.setTextSize(11);
            tag.setTextColor(0xFFD9501A);
            tag.setBackgroundResource(R.drawable.tag_bg);
            tag.setPadding(dp(10), dp(4), dp(10), dp(4));
            row.addView(tag);

            col.addView(row);

            TextView nm = new TextView(this);
            nm.setText(it.name);
            nm.setTextSize(15);
            nm.setTextColor(0xFF4A2A18);
            nm.setMaxLines(2);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = dp(6);
            nm.setLayoutParams(nlp);
            col.addView(nm);

            TextView cs = new TextView(this);
            cs.setText(it.course);
            cs.setTextSize(12);
            cs.setTextColor(0xFF8E6A55);
            cs.setMaxLines(1);
            LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cslp.topMargin = dp(3);
            cs.setLayoutParams(cslp);
            col.addView(cs);

            TextView due = new TextView(this);
            due.setText("截止 " + WatchService.fmtEnd(it.endTs));
            due.setTextSize(11);
            due.setTextColor(0xFFB99A88);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(3);
            due.setLayoutParams(dlp);
            col.addView(due);

            outer.addView(col);
            listContainer.addView(outer);
        }
    }

    private String widgetCount() {
        try {
            android.appwidget.AppWidgetManager m =
                    android.appwidget.AppWidgetManager.getInstance(this);
            java.util.List<android.appwidget.AppWidgetProviderInfo> all = m.getInstalledProviders();
            int mine = 0;
            for (android.appwidget.AppWidgetProviderInfo i : all) {
                if (i.provider != null && getPackageName().equals(i.provider.getPackageName())) mine++;
            }
            return mine > 0 ? ("已装 " + mine) : "未装";
        } catch (Throwable t) {
            return "未知";
        }
    }

    private String widgetDiag() {
        try {
            android.appwidget.AppWidgetManager m =
                    android.appwidget.AppWidgetManager.getInstance(this);
            java.util.List<android.appwidget.AppWidgetProviderInfo> all = m.getInstalledProviders();
            int mine = 0;
            for (android.appwidget.AppWidgetProviderInfo i : all) {
                if (i.provider != null && getPackageName().equals(i.provider.getPackageName())) mine++;
            }
            return mine > 0 ? ("小组件：已注册 " + mine + " 个") : "小组件：未注册";
        } catch (Throwable t) {
            return "小组件：查询失败";
        }
    }

    // ---------- 扫码登录 ----------

    static void trace(Context c, String msg) {
        try {
            String old = Repo.prefs(c).getString("trace", "");
            String line = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA)
                    .format(new java.util.Date()) + " " + msg + "\n";
            String all = (old + line);
            if (all.length() > 3000) all = all.substring(all.length() - 3000);
            Repo.prefs(c).edit().putString("trace", all).apply();
            java.io.File ext = c.getExternalFilesDir(null);
            if (ext != null) {
                if (!ext.exists()) ext.mkdirs();
                java.io.FileOutputStream f = new java.io.FileOutputStream(
                        new java.io.File(ext, "trace.log"), true);
                f.write(line.getBytes("UTF-8"));
                f.close();
            }
        } catch (Exception ignored) {
        }
    }

    private void doLogin(View src) {
        trace(this, "doLogin: start");
        setBusy(btnRelogin, "正在获取二维码…");
        statusLine.setText("正在生成二维码…");
        if (fb != null) fb.banner("正在向学习通要登录二维码…", false);
        CookieJar.clear();
        new Thread(() -> {
            try {
                trace(this, "doLogin: fetching qr");
                String[] q = fetchQr();
                trace(this, "doLogin: got qr");
                final String uuid = q[0];
                final String enc = q[1];
                ui.post(() -> {
                    statusLine.setText("用学习通 App 扫上面的码，扫完在手机上点「确认登录」。\n（5 分钟内有效，失效会自动换新码）");
                    clearBusy(btnRelogin);
                    if (fb != null) {
                        fb.success(btnRelogin);
                        fb.banner("二维码已就绪，用学习通扫一扫", false);
                    }
                });
                pollLogin(uuid, enc);
            } catch (Throwable e) {
                trace(this, "doLogin: FAIL " + e);
                ui.post(() -> {
                    statusLine.setText("生成二维码失败：" + type2(e) + " " + e.getMessage());
                    clearBusy(btnRelogin);
                    toastErr("二维码生成失败，可改用「粘贴 COOKIE 绑定」", btnRelogin);
                });
            }
        }).start();
    }

    /** 拿一个全新的二维码：(uuid, enc) */
    private String[] fetchQr() throws Exception {
        String html = Repo.httpGet(
                "https://passport2.chaoxing.com/login?fid=&newversion=true&refer=https%3A%2F%2Fi.chaoxing.com",
                CookieJar.header().isEmpty() ? null : CookieJar.header(), null);
        final String uuid = grab(html, "uuid");
        final String enc = grab(html, "enc");
        if (uuid == null || enc == null) throw new Exception("登录页结构变化");

        // 同一个会话里取图，否则服务端会判「会话归属不符」
        final Bitmap bmp = loadBitmap(
                "https://passport2.chaoxing.com/createqr?uuid=" + uuid + "&fid=-1",
                CookieJar.header());
        if (bmp == null) throw new Exception("二维码图片解码失败");

        ui.post(() -> {
            qrView.setImageBitmap(bmp);
            qrView.setVisibility(View.VISIBLE);
        });
        return new String[]{uuid, enc};
    }

    private void pollLogin(String uuid, String enc) {
        long deadline = System.currentTimeMillis() + 300_000;
        String curUuid = uuid, curEnc = enc;
        int refreshes = 0;
        String last = "";
        String lastErr = "";

        while (System.currentTimeMillis() < deadline) {
            try {
                String wrap = Repo.httpPost(
                        "https://passport2.chaoxing.com/getauthstatus", CookieJar.header(),
                        "enc=" + curEnc + "&uuid=" + curUuid);
                JSONObject w = new JSONObject(wrap);
                String body = w.optString("body");

                if (body == null || !body.trim().startsWith("{")) {
                    lastErr = "服务端返回非 JSON";
                    sleep(2000);
                    continue;
                }
                JSONObject j = new JSONObject(body);
                String st = String.valueOf(j.opt("status")).toLowerCase();
                if (st.equals("true") || st.equals("1")) {
                    finishLogin(CookieJar.header());
                    return;
                }

                int t = -1;
                Object to = j.opt("type");
                if (to instanceof Number) t = ((Number) to).intValue();
                else if (to instanceof String) {
                    try { t = Integer.parseInt((String) to); } catch (Exception ignored) {}
                }

                String msg = j.optString("mes", "");
                final String shown = msg.isEmpty() ? "等待扫码…" : msg;
                if (!shown.equals(last)) {
                    last = shown;
                    ui.post(() -> statusLine.setText(shown));
                }

                if (t == 2) {
                    // 会话/二维码失效：自动换一张新码继续等，不打断用户
                    if (refreshes >= 5) {
                        lastErr = "多次换码仍失效";
                        break;
                    }
                    refreshes++;
                    ui.post(() -> statusLine.setText("二维码已刷新，请扫新的这张"));
                    try {
                        String[] q = fetchQr();
                        curUuid = q[0];
                        curEnc = q[1];
                    } catch (Exception e) {
                        lastErr = "换码失败:" + type(e);
                        break;
                    }
                    sleep(1500);
                    continue;
                }
            } catch (Exception e) {
                lastErr = type(e) + ":" + (e.getMessage() == null ? "" : e.getMessage());
                if (lastErr.length() > 60) lastErr = lastErr.substring(0, 60);
            }
            sleep(2000);
        }

        final String err = lastErr;
        ui.post(() -> {
            qrView.setVisibility(View.GONE);
            clearBusy(btnRelogin);
            statusLine.setText(err.isEmpty()
                    ? "二维码超时，点「扫码绑定学习通」重试。"
                    : "扫码失败：" + err + "\n可以点「粘贴 Cookie 绑定」换条路。");
            toastErr(err.isEmpty() ? "二维码超时，请重试" : "扫码失败：" + err, btnRelogin);
        });
    }

    private void finishLogin(String cookie) {
        ui.post(() -> statusLine.setText("登录成功，正在抓作业…"));
        try {
            // 登录成功后访问一次个人空间，补全后续接口要用的 cookie
            Repo.httpGet("https://i.chaoxing.com/base", CookieJar.header(), null);

            String uid = CookieJar.get("_uid");
            if (uid == null) uid = CookieJar.get("UID");
            if (uid == null) uid = "";

            Repo.saveCookies(this, CookieJar.header(), uid);

            Repo.FetchResult fr = Repo.fetchSelected(this, true);
            List<Repo.Item> list = fr.loginExpired ? null : fr.items;
            if (list != null) {
                Repo.saveItems(this, list);
                final int pendingCount = Repo.pending(this).size();
                ui.post(() -> {
                    qrView.setVisibility(View.GONE);
                    clearBusy(btnRelogin);
                    if (fb != null) {
                        fb.success(btnRelogin);
                        fb.banner("绑定成功，抓到 " + pendingCount + " 门未交作业", false);
                    }
                    WatchService.start(this);
                    WidgetProvider.refreshAll(this);
                    refresh();
                });
            } else {
                ui.post(() -> {
                    statusLine.setText("登录成功但抓取失败，试试点「立即刷新」。");
                    qrView.setVisibility(View.GONE);
                    clearBusy(btnRelogin);
                    refresh();
                });
            }
        } catch (Exception e) {
            ui.post(() -> {
                statusLine.setText("登录成功，抓取出错：" + e.getMessage());
                clearBusy(btnRelogin);
                refresh();
            });
        }
    }

    /** 备用绑定：直接粘贴浏览器里的 Cookie 串 */
    private void showPasteDialog() {
        final EditText input = new EditText(this);
        input.setHint("_uid=xxx; fid=xxx; ...");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        input.setGravity(Gravity.TOP | Gravity.START);
        int pad = dp(16);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("粘贴 Cookie")
                .setMessage("从电脑浏览器登录 i.chaoxing.com 后，"
                        + "按 F12 → Network → 任意请求 → Request Headers → Cookie，整段复制过来。")
                .setView(input)
                .setPositiveButton("绑定", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    if (raw.isEmpty()) return;
                    bindWithCookie(raw);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void bindWithCookie(String rawCookie) {
        statusLine.setText("正在验证 Cookie…");
        new Thread(() -> {
            try {
                String ck = rawCookie;
                if (ck.regionMatches(true, 0, "Cookie:", 0, 7)) ck = ck.substring(7).trim();
                CookieJar.load(ck);

                List<Repo.Item> list = Repo.fetchAll(this);
                if (list == null) {
                    ui.post(() -> {
                        statusLine.setText("Cookie 无效或已过期，请重新复制。");
                        toastErr("Cookie 无效或已过期", btnPaste);
                    });
                    return;
                }
                String uid = CookieJar.get("_uid");
                if (uid == null) uid = CookieJar.get("UID");
                Repo.saveCookies(this, CookieJar.header(), uid == null ? "" : uid);
                Repo.saveItems(this, list);
                final int n = Repo.pending(this).size();
                ui.post(() -> {
                    toast("绑定成功，抓到 " + n + " 门未交作业");
                    WatchService.start(this);
                    WidgetProvider.refreshAll(this);
                    refresh();
                });
            } catch (Exception e) {
                ui.post(() -> {
                    statusLine.setText("验证失败：" + e.getMessage());
                    toastErr("验证失败：" + type(e), btnPaste);
                });
            }
        }).start();
    }

    private void doRefresh(View src) {
        if (!Repo.hasLogin(this)) {
            toastErr("先扫码绑定学习通", src);
            return;
        }
        if (Courses.selected(this).isEmpty()) {
            toastErr("先到「管理课程」勾选要盯的课", src);
            return;
        }
        setBusy(btnRefresh, "正在同步…");
        if (fb != null) fb.banner("正在同步勾选的课程…", false);
        CookieJar.load(Repo.cookieHeader(this));
        statusLine.setText("正在刷新…");
        new Thread(() -> {
            try {
                Repo.FetchResult r = Repo.fetchSelected(this, true);
                if (r.loginExpired) {
                    ui.post(() -> {
                        clearBusy(btnRefresh);
                        statusLine.setText("登录已过期，请重新扫码。");
                        toastErr("学习通登录已过期，请重新扫码", btnRefresh);
                        refresh();
                    });
                    return;
                }
                Repo.saveItems(this, r.items);
                WatchService.checkAlerts(this);
                final int n = Repo.pending(this).size();
                final String tail = r.errors.isEmpty() ? ""
                        : ("，" + r.errors.size() + " 门课抓取失败");
                ui.post(() -> {
                    clearBusy(btnRefresh);
                    if (fb != null) {
                        if (r.errors.isEmpty()) fb.success(src); else fb.error(src);
                        fb.banner("同步完成，" + n + " 门待交" + tail, !r.errors.isEmpty());
                    }
                    WidgetProvider.refreshAll(this);
                    refresh();
                    if (Repo.prefs(this).getBoolean(Repo.KEY_ENABLED, false))
                        WatchService.start(this);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    clearBusy(btnRefresh);
                    statusLine.setText("刷新失败：" + e.getMessage());
                    toastErr("刷新失败：" + type(e), btnRefresh);
                    refresh();
                });
            }
        }).start();
    }

    // ---------- 权限与后台保活 ----------

    private void requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
            }
        }
    }

    private void openBattery() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            }
        } catch (Exception ignored) {
        }
        new AlertDialog.Builder(this)
                .setTitle("防止被清理")
                .setMessage("在小米手机上还需要手动做三件事：\n\n"
                        + "1. 设置 → 应用设置 → 作业哨兵 → 省电策略 → 无限制\n"
                        + "2. 最近任务里长按本应用卡片 → 加锁\n"
                        + "3. 自启动 → 允许\n\n"
                        + "这样清后台、重启手机它都会自己活过来。")
                .setPositiveButton("去应用详情", (d, w) -> {
                    try {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        i.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("知道了", null)
                .show();
    }

    // ---------- 小工具 ----------

    static String grab(String html, String id) {
        if (html == null) return null;
        String pat1 = "id=\"" + id + "\"";
        int i = html.indexOf(pat1);
        if (i < 0) return null;
        int end = html.indexOf('>', i);
        int start = html.lastIndexOf('<', i);
        if (end < 0 || start < 0) return null;
        String tag = html.substring(start, end + 1);
        int vi = tag.indexOf("value=\"");
        if (vi < 0) return null;
        int vs = vi + 7;
        int ve = tag.indexOf('"', vs);
        return ve > vs ? tag.substring(vs, ve) : null;
    }

    /** 把 Set-Cookie 串合并成 Cookie 头 */
    static String mergeCookies(String setCookie) {
        if (setCookie == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String part : setCookie.split(";")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            if (s.contains("=") && !s.toLowerCase().startsWith("path=")
                    && !s.toLowerCase().startsWith("domain=")
                    && !s.toLowerCase().startsWith("expires=")
                    && !s.toLowerCase().startsWith("max-age=")) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(s);
            }
        }
        return sb.toString();
    }

    /**
     * 取二维码图片。
     * 必须带上同一个会话的 cookie：服务端把 uuid 绑定在会话上，
     * 用另一个会话去拿图会让 getauthstatus 直接判「会话失效」。
     */
    static Bitmap loadBitmap(String url, String cookie) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", Repo.UA);
        conn.setRequestProperty("Referer", "https://passport2.chaoxing.com/login");
        String ck = (cookie == null || cookie.isEmpty()) ? CookieJar.header() : cookie;
        if (ck != null && !ck.isEmpty()) conn.setRequestProperty("Cookie", ck);
        CookieJar.absorb(conn);
        try (InputStream is = conn.getInputStream()) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            byte[] b = bos.toByteArray();
            return BitmapFactory.decodeByteArray(b, 0, b.length);
        }
    }

    static String type(Exception e) {
        return e.getClass().getSimpleName();
    }

    static String type2(Throwable e) {
        return e.getClass().getSimpleName();
    }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }
}
