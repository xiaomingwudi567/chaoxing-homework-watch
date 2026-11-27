package com.cxwatch;

import android.app.Activity;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.TextView;

/**
 * 操作反馈：音效 + 按压缩放 + 阴影弹起 + 触感 + 悬浮提示条 + 失败抖动。
 *
 * 目标：手指点下去的那一瞬间，眼睛、耳朵、手同时收到回应，
 * 不需要用户猜「我到底点到了没有」。
 *
 * 音效走 SoundPool 播放内置 wav（不依赖系统"触摸音效"开关），
 * 没加载完时退化到 ToneGenerator，两者都失败就只留视觉反馈。
 */
public class Feedback {

    private static final Handler UI = new Handler(Looper.getMainLooper());

    private final Activity act;
    private final TextView banner;

    private SoundPool pool;
    private int idClick, idOk, idErr;
    private volatile boolean readyClick, readyOk, readyErr;
    private ToneGenerator tone;

    private Runnable hideTask;
    private int sheetHeight;

    public Feedback(Activity a, TextView banner) {
        this.act = a;
        this.banner = banner;
        initSound();
    }

    // ---------------- 音效 ----------------

    private void initSound() {
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    // 用 MEDIA 通道：MIUI 关掉"触摸音效"时前者会被静音，
                    // 而本应用的按钮回执必须听得到。
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            pool = new SoundPool.Builder().setMaxStreams(4)
                    .setAudioAttributes(attrs).build();
            pool.setOnLoadCompleteListener((p, sampleId, status) -> {
                if (status != 0) return;
                if (sampleId == idClick) readyClick = true;
                else if (sampleId == idOk) readyOk = true;
                else if (sampleId == idErr) readyErr = true;
            });
            idClick = pool.load(act, R.raw.fx_click, 1);
            idOk = pool.load(act, R.raw.fx_ok, 1);
            idErr = pool.load(act, R.raw.fx_err, 1);
        } catch (Throwable ignored) {
            pool = null;
        }
        try {
            tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 75);
        } catch (Throwable ignored) {
            tone = null;
        }
    }

    private void play(int id, boolean ready, float vol, int toneType, int toneMs) {
        try {
            if (ready && pool != null) {
                pool.play(id, vol, vol, 1, 0, 1f);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (tone != null) tone.startTone(toneType, toneMs);
        } catch (Throwable ignored) {
        }
    }

    /** 松开资源：Activity 销毁时调用 */
    public void release() {
        try {
            if (pool != null) pool.release();
        } catch (Throwable ignored) {
        }
        pool = null;
        try {
            if (tone != null) tone.release();
        } catch (Throwable ignored) {
        }
        tone = null;
    }

    // ---------------- 按压手感 ----------------

    /** 给指定控件挂上按压手感（波纹由背景 ripple 负责，这里补缩放 + 阴影） */
    public void attach(View... views) {
        if (views == null) return;
        for (final View v : views) {
            if (v == null) continue;
            bindPress(v);
        }
    }

    /** 递归给整棵 View 树里的可点控件挂手感（含后加的列表卡片） */
    public void attachTree(View root) {
        if (root == null) return;
        walk(root);
    }

    private void walk(View v) {
        if (v == null) return;
        if (v instanceof Button) {
            bindPress(v);
        } else if (v.isClickable() && !(v instanceof ViewGroup)) {
            bindPress(v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i));
        }
    }

    private void bindPress(final View v) {
        if (v.getTag(R.id.fx_bound) != null) return;
        v.setTag(R.id.fx_bound, Boolean.TRUE);
        v.setClickable(true);
        v.setFocusable(true);

        final float sx = v.getScaleX(), sy = v.getScaleY();

        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().scaleX(sx * 0.945f).scaleY(sy * 0.945f)
                            .alpha(0.88f)
                            .setDuration(70)
                            .setInterpolator(new AccelerateDecelerateInterpolator())
                            .start();
                    if (Build.VERSION.SDK_INT >= 21) view.setTranslationZ(dp(6));
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.animate().cancel();
                    view.animate().scaleX(sx).scaleY(sy).alpha(1f)
                            .setDuration(180)
                            .setInterpolator(new OvershootInterpolator(2.2f))
                            .start();
                    if (Build.VERSION.SDK_INT >= 21) view.setTranslationZ(0f);
                    break;
            }
            return false;   // 交还给原点击处理，业务逻辑不受影响
        });
    }

    /** 点下去的即时反馈：音效 + 触感 + 一次可见的"弹一下" */
    public void click(View v) {
        play(idClick, readyClick, 0.85f, ToneGenerator.TONE_PROP_BEEP, 45);
        haptic(HapticFeedbackConstants.VIRTUAL_KEY);
        pop(v);
    }

    /** 成功：上行双音 + 一次短震动 */
    public void success(View v) {
        play(idOk, readyOk, 0.90f, ToneGenerator.TONE_PROP_ACK, 90);
        vibrate(26);
        pop(v);
    }

    /** 失败：低沉双音 + 两下震动 + 控件左右抖一下 */
    public void error(View v) {
        play(idErr, readyErr, 0.95f, ToneGenerator.TONE_PROP_NACK, 160);
        vibrate(new long[]{0, 24, 70, 24});
        shake(v);
    }

    private void pop(View v) {
        if (v == null) return;
        final float sx = v.getScaleX(), sy = v.getScaleY();
        v.animate().cancel();
        v.animate().scaleX(sx * 1.035f).scaleY(sy * 1.035f).setDuration(90)
                .withEndAction(() -> v.animate().scaleX(sx).scaleY(sy)
                        .setDuration(170)
                        .setInterpolator(new OvershootInterpolator(2.5f))
                        .start())
                .start();
    }

    private void shake(View v) {
        if (v == null) return;
        final float[] seq = {-dp(7), dp(7), -dp(4), dp(4), 0};
        android.animation.ObjectAnimator oa = android.animation.ObjectAnimator
                .ofFloat(v, "translationX", seq);
        oa.setDuration(260);
        oa.start();
    }

    private void haptic(int constant) {
        try {
            View any = banner != null ? banner : act.getWindow().getDecorView();
            any.performHapticFeedback(constant,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Throwable ignored) {
        }
    }

    private void vibrate(long ms) {
        vibrate(new long[]{0, ms});
    }

    private void vibrate(long[] pattern) {
        try {
            Vibrator vib = (Vibrator) act.getSystemService(Activity.VIBRATOR_SERVICE);
            if (vib == null || !vib.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                vib.vibrate(pattern, -1);
            }
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 悬浮提示条 ----------------

    /**
     * 悬浮提示条：固定在屏幕顶部、盖在内容之上（不随列表滚动），
     * 从上方滑入 + 弹一下 + 3 秒后淡出。
     * 这是"点了有反应"最主要的视觉证据。
     */
    public void banner(final String text, final boolean isError) {
        if (banner == null) return;
        UI.post(() -> {
            if (hideTask != null) UI.removeCallbacks(hideTask);
            banner.setText(isError ? "⚠  " + text : "✓  " + text);
            banner.setBackgroundResource(isError
                    ? R.drawable.banner_error_bg : R.drawable.banner_bg);
            banner.setVisibility(View.VISIBLE);
            banner.setAlpha(0f);
            banner.setScaleX(0.94f);
            banner.setScaleY(0.94f);
            banner.setTranslationY(-bannerHeight());
            if (Build.VERSION.SDK_INT >= 21) banner.setElevation(dp(14));

            banner.animate().cancel();
            banner.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(240)
                    .setInterpolator(new OvershootInterpolator(1.6f))
                    .start();

            hideTask = () -> banner.animate().alpha(0f).translationY(-dp(14))
                    .setDuration(200)
                    .withEndAction(() -> {
                        banner.setVisibility(View.GONE);
                        banner.setTranslationY(0f);
                    })
                    .start();
            UI.postDelayed(hideTask, isError ? 3600 : 2800);
        });
    }

    /** 失败时用红色横幅 */
    public void bannerError(String text) {
        banner(text, true);
    }

    private int bannerHeight() {
        if (sheetHeight <= 0) {
            sheetHeight = dp(banner == null ? 48 : Math.max(48, banner.getHeight()));
        }
        return sheetHeight;
    }

    public int dp(float v) {
        return (int) (v * act.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 兼容老调用：某些地方仍用系统音效 */
    @Deprecated
    public void clickSystemSound(View v) {
        try {
            v.playSoundEffect(SoundEffectConstants.CLICK);
        } catch (Throwable ignored) {
        }
    }
}
