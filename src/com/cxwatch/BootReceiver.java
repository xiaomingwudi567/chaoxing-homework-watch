package com.cxwatch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        WatchService.ensureRunning(context);
        HeartbeatReceiver.schedule(context);
        WidgetProvider.refreshAll(context);
    }
}
