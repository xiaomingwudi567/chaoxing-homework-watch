package com.cxwatch;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 常驻哨兵：前台服务 + 常驻通知 + 阶梯提醒。
 * 不依赖 DSH：清后台、重启手机都能自己活过来。
 */
public class WatchService extends Service {

    public static final String CH_ALERT = "cx_alert";
    public static final String CH_WATCH = "cx_watch";
    public static final int ID_WATCH = 1001;

    private static final long TICK_MS = 60 * 1000L;      // 每分钟刷新通知
    private static final long FETCH_MS = 20 * 60 * 1000L;   // 活动流：每 20 分钟
    private static final long HW_MS = 2 * 60 * 60 * 1000L;  // 作业模块：每 2 小时

    private Handler handler;
    private Runnable ticker;
    private long lastFetch = 0;
    private long lastHw = 0;
    private boolean fetching = false;

    public static void start(Context c) {
        Intent i = new Intent(c, WatchService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignored) {
        }
    }

    public static void stop(Context c) {
        HeartbeatReceiver.cancel(c);
        c.stopService(new Intent(c, WatchService.class));
        Repo.prefs(c).edit().putBoolean(Repo.KEY_ENABLED, false).apply();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels(this);
        handler = new Handler(Looper.getMainLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // START_STICKY：进程被杀后系统会尝试重建
        Notification n = buildWatchNotification(this);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID_WATCH, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(ID_WATCH, n);
        }

        Repo.prefs(this).edit().putBoolean(Repo.KEY_ENABLED, true).apply();
        HeartbeatReceiver.schedule(this);

        if (ticker == null) {
            ticker = new Runnable() {
                public void run() {
                    onTick();
                    handler.postDelayed(this, TICK_MS);
                }
            };
            handler.post(ticker);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (handler != null && ticker != null) handler.removeCallbacks(ticker);
        ticker = null;
        // 被系统杀掉时，尽量把自己排回去（若用户主动停止则不重启）
        if (Repo.prefs(this).getBoolean(Repo.KEY_ENABLED, false)) {
            HeartbeatReceiver.schedule(this);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------- 每次心跳 ----------

    private void onTick() {
        try {
            // 1. 刷新常驻通知上的倒计时
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(ID_WATCH, buildWatchNotification(this));

            // 2. 到点抓取数据
            long now = System.currentTimeMillis();
            if (!fetching && (lastFetch == 0 || now - lastFetch > FETCH_MS)) {
                lastFetch = now;
                final boolean hwDue = (now - lastHw > HW_MS) || lastHw == 0;
                if (hwDue) lastHw = now;
                if (Repo.hasLogin(this) && !Courses.selected(this).isEmpty()
                        && !Repo.diagActive()) {
                    fetching = true;
                    new Thread(new Runnable() {
                        public void run() {
                            try {
                                CookieJar.load(Repo.cookieHeader(WatchService.this));
                                Repo.FetchResult r =
                                        Repo.fetchSelected(WatchService.this, hwDue);
                                if (r.loginExpired) {
                                    notifyCookieExpired(WatchService.this);
                                } else if (!r.items.isEmpty() || !Courses.selected(WatchService.this).isEmpty()) {
                                    Repo.saveItems(WatchService.this, r.items);
                                    checkAlerts(WatchService.this);
                                    WidgetProvider.refreshAll(WatchService.this);
                                }
                            } catch (Exception ignored) {
                            } finally {
                                fetching = false;
                            }
                        }
                    }).start();
                }
            }

            // 3. 每轮都检查一次阶梯（本地时间推进也算）
            checkAlerts(this);
            WidgetProvider.refreshAll(this);
        } catch (Exception ignored) {
        }
    }

    // ---------- 阶梯提醒 ----------

    public static void checkAlerts(Context c) {
        List<Repo.Item> pending = Repo.pending(c);
        JSONObject fired = Repo.fired(c);
        JSONObject next = new JSONObject();
        boolean changed = false;

        for (Repo.Item it : pending) {
            String key = it.key();
            double lv = Repo.levelOf(it.leftHours());
            if (lv < 0) continue;

            JSONArray wasArr = fired.optJSONArray(key);
            java.util.Set<Double> was = new java.util.HashSet<>();
            if (wasArr != null) {
                for (int i = 0; i < wasArr.length(); i++) was.add(wasArr.optDouble(i));
            }
            try {
                if (!was.contains(lv)) {
                    // 越过的更宽档位也一起标记
                    for (double th : Repo.LADDER) if (th >= lv) was.add(th);
                    changed = true;
                    fireAlert(c, it);
                }
                JSONArray arr = new JSONArray();
                for (double d : was) arr.put(d);
                next.put(key, arr);
            } catch (Exception ignored) {
            }
        }

        if (changed || next.length() != fired.length()) {
            Repo.saveFired(c, next);
        }
    }

    static void fireAlert(Context c, Repo.Item it) {
        double left = it.leftHours();
        String emoji = left <= 2 ? "🚨" : (left <= 12 ? "⏰" : (left <= 24 ? "🔔" : "📌"));
        String title = emoji + " 剩 " + Repo.human(left) + " · " + cut(it.name, 14);
        String text = it.course + "\n截止 " + fmtEnd(it.endTs);

        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, (int) (it.endTs % 100000), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_ALERT) : new Notification.Builder(c);
        b.setContentTitle(title)
                .setContentText(text.replace("\n", " · "))
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setAutoCancel(true)
                .setContentIntent(pi);
        // 24 小时及以内都响铃 + 振动（含 12h / 2h 等更紧的档位）
        if (left <= 24) b.setDefaults(Notification.DEFAULT_ALL);

        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        nm.notify(2000 + (int) (it.endTs % 1000), b.build());
    }

    static void notifyCookieExpired(Context c) {
        long now = System.currentTimeMillis();
        long last = Repo.prefs(c).getLong("cookie_alert_at", 0);
        if (now - last < 6 * 3600 * 1000L) return;
        Repo.prefs(c).edit().putLong("cookie_alert_at", now).apply();

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_ALERT) : new Notification.Builder(c);
        b.setContentTitle("🔑 作业哨兵：登录过期")
                .setContentText("打开作业哨兵，重新扫码登录")
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 9,
                        new Intent(c, MainActivity.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        nm.notify(3001, b.build());
    }

    // ---------- 常驻通知（倒计时挂在这里） ----------

    public static Notification buildWatchNotification(Context c) {
        List<Repo.Item> pending = Repo.pending(c);

        String title;
        String text;
        String big;
        int small = android.R.drawable.ic_menu_recent_history;

        if (pending.isEmpty()) {
            if (!Repo.hasLogin(c)) {
                title = "作业哨兵 · 未登录";
                text = "点开扫码绑定学习通";
                big = "还没绑定学习通账号，点开 App 扫码即可。";
            } else {
                title = "作业哨兵 · 暂无未交作业";
                text = "守着呢";
                big = "当前没有未交且未过期的作业。";
            }
        } else {
            Repo.Item top = pending.get(0);
            double left = top.leftHours();
            title = "⏳ " + Repo.human(left) + " · " + cut(top.name, 16);

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(4, pending.size()); i++) {
                Repo.Item it = pending.get(i);
                if (i > 0) sb.append("\n");
                sb.append("· ").append(Repo.humanShort(it.leftHours())).append("  ")
                        .append(cut(it.name, 16)).append(" — ").append(it.course);
            }
            big = sb.toString();
            text = pending.size() == 1
                    ? top.course + " · 截止 " + fmtEnd(top.endTs)
                    : pending.size() + " 门待交 · 最近：" + cut(top.name, 12);
        }

        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent refresh = new Intent(c, WatchService.class);
        refresh.setAction("refresh");

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_WATCH) : new Notification.Builder(c);
        b.setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(big))
                .setSmallIcon(small)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(pi);

        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    // ---------- 工具 ----------

    public static void createChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);

        NotificationChannel alert = new NotificationChannel(
                CH_ALERT, "作业截止提醒", NotificationManager.IMPORTANCE_HIGH);
        alert.setDescription("作业快截止时弹出");
        alert.enableVibration(true);
        nm.createNotificationChannel(alert);

        NotificationChannel watch = new NotificationChannel(
                CH_WATCH, "常驻倒计时", NotificationManager.IMPORTANCE_LOW);
        watch.setDescription("下拉栏常驻的作业倒计时");
        watch.setShowBadge(false);
        nm.createNotificationChannel(watch);
    }

    static String cut(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    static String fmtEnd(long ts) {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA);
        return f.format(new java.util.Date(ts * 1000));
    }

    /** 开机/更新后拉起自己 */
    public static void ensureRunning(Context c) {
        if (Repo.prefs(c).getBoolean(Repo.KEY_ENABLED, false) || Repo.hasLogin(c)) {
            start(c);
        }
    }
}
