package com.cxwatch;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 全局崩溃捕获：把堆栈写到应用私有目录 + SharedPreferences，
 * 下次启动直接显示在界面上，不依赖 logcat。
 */
public class App extends Application {

    public static final String KEY_CRASH = "last_crash";

    /**
     * true  = 诊断版：主界面多一个「抓取诊断」按钮，可导出逐课日志
     * false = 用户版：不显示诊断入口，也不产生任何诊断日志
     * 两个版本的差异仅此一处。
     */
    public static final boolean DIAG = true;

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                sw.write("时间: " + new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA)
                        .format(new Date()) + "\n");
                sw.write("线程: " + t.getName() + "\n");
                sw.write("设备: " + Build.MANUFACTURER + " " + Build.MODEL
                        + " / Android " + Build.VERSION.RELEASE + "\n\n");
                e.printStackTrace(new PrintWriter(sw));

                String text = sw.toString();
                if (text.length() > 4000) text = text.substring(0, 4000);

                getSharedPreferences(Repo.PREFS, Context.MODE_PRIVATE)
                        .edit().putString(KEY_CRASH, text).apply();
                try {
                    java.io.FileOutputStream fos = openFileOutput("crash.txt", MODE_PRIVATE);
                    fos.write(text.getBytes("UTF-8"));
                    fos.close();
                } catch (Exception ignored) {
                }
                // 关键：同时写到外部私有目录，方便从电脑/本机读取
                try {
                    java.io.File ext = getExternalFilesDir(null);
                    if (ext != null) {
                        if (!ext.exists()) ext.mkdirs();
                        java.io.FileOutputStream fos2 =
                                new java.io.FileOutputStream(new java.io.File(ext, "crash.txt"));
                        fos2.write(text.getBytes("UTF-8"));
                        fos2.close();
                    }
                } catch (Exception ignored) {
                }
            } catch (Exception ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }
}
