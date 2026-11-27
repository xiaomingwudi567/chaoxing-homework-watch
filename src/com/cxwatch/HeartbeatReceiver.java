package com.cxwatch;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 心跳闹钟：每 15 分钟被系统唤醒一次，顺手把服务拉起来。
 * 即使被 MIUI 清掉后台，也能在下一轮自己活过来。
 */
public class HeartbeatReceiver extends BroadcastReceiver {

    public static final long INTERVAL_MS = 10 * 60 * 1000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        // 醒了先干活
        if (Repo.hasLogin(context) && Repo.prefs(context).getBoolean(Repo.KEY_ENABLED, false)) {
            WatchService.start(context);
        }
        // 再排下一次
        schedule(context);
    }

    /** 排定下一次心跳 */
    public static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = pending(c);
            long at = System.currentTimeMillis() + INTERVAL_MS;

            if (Build.VERSION.SDK_INT >= 23) {
                // 允许免优化时用精确闹钟；否则退化为不精确，系统仍会唤醒
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Exception ignored) {
        }
    }

    public static void cancel(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pending(c));
        } catch (Exception ignored) {
        }
    }

    static PendingIntent pending(Context c) {
        Intent i = new Intent(c, HeartbeatReceiver.class);
        i.setAction("com.cxwatch.HEARTBEAT");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 77, i, flags);
    }
}
