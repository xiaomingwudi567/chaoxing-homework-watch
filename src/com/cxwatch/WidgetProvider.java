package com.cxwatch;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.util.List;

/** 桌面小组件：一眼看到最近一门的剩余时间，点一下刷新 */
public class WidgetProvider extends AppWidgetProvider {

    public static final String ACTION_REFRESH = "com.cxwatch.WIDGET_REFRESH";

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] ids) {
        // 系统每次刷新 widget 都是一次免费的唤醒机会：顺手确认哨兵活着
        WatchService.ensureRunning(context);
        HeartbeatReceiver.schedule(context);
        RemoteViews v = build(context);
        for (int id : ids) {
            try {
                mgr.updateAppWidget(id, v);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_REFRESH.equals(action)) {
            // 点小组件：先在本地重新算一遍（立即见效），再后台抓一次
            refreshAll(context);
            new Thread(() -> {
                try {
                    if (Repo.hasLogin(context)) {
                        CookieJar.load(Repo.cookieHeader(context));
                        Repo.FetchResult r = Repo.fetchSelected(context, true);
                        if (!r.loginExpired) {
                            Repo.saveItems(context, r.items);
                            WatchService.checkAlerts(context);
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    refreshAll(context);
                }
            }).start();
            return;
        }
        super.onReceive(context, intent);
        refreshAll(context);
    }

    public static void refreshAll(Context c) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(c);
            ComponentName cn = new ComponentName(c, WidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            RemoteViews v = build(c);
            for (int id : ids) {
                try {
                    mgr.updateAppWidget(id, v);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    static RemoteViews build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        List<Repo.Item> pending = Repo.pending(c);

        if (pending.isEmpty()) {
            boolean logged = Repo.hasLogin(c);
            v.setTextViewText(R.id.w_left, logged ? "✓" : "--");
            v.setTextViewText(R.id.w_name, logged ? "暂无未交作业" : "点我绑定学习通");
            v.setTextViewText(R.id.w_course, logged ? "哨兵正常值守" : "");
            v.setTextViewText(R.id.w_pct, "");
            v.setViewVisibility(R.id.w_bar, android.view.View.GONE);
        } else {
            Repo.Item top = pending.get(0);
            double left = top.leftHours();
            v.setTextViewText(R.id.w_left, Repo.humanShort(left));
            v.setTextViewText(R.id.w_name, top.name);

            String course = top.course;
            if (pending.size() > 1) course += "  ·  另有 " + (pending.size() - 1) + " 门";
            v.setTextViewText(R.id.w_course, course);

            int pct = top.progressPct();
            if (pct >= 0) {
                v.setTextViewText(R.id.w_pct, "已用 " + pct + "%");
                v.setViewVisibility(R.id.w_bar, android.view.View.VISIBLE);
                v.setProgressBar(R.id.w_bar, 100, pct, false);
            } else {
                v.setTextViewText(R.id.w_pct, "");
                v.setViewVisibility(R.id.w_bar, android.view.View.GONE);
            }
        }

        // 点一下 = 刷新（不进 App，不打断你）
        Intent refresh = new Intent(c, WidgetProvider.class);
        refresh.setAction(ACTION_REFRESH);
        PendingIntent piRefresh = PendingIntent.getBroadcast(c, 10, refresh,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_left, piRefresh);
        v.setOnClickPendingIntent(R.id.w_name, piRefresh);
        v.setOnClickPendingIntent(R.id.w_course, piRefresh);
        v.setOnClickPendingIntent(R.id.w_pct, piRefresh);

        // 标题点开 App
        Intent open = new Intent(c, MainActivity.class);
        PendingIntent piOpen = PendingIntent.getActivity(c, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_title, piOpen);
        return v;
    }

}
