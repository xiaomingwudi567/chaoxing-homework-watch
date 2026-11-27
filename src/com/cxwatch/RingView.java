package com.cxwatch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/**
 * 进度圆环：环在外圈，文字严格限制在内圈里，永远不会压到环。
 * 纯自绘，不依赖任何第三方库，避免版本兼容问题。
 */
public class RingView extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bigPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF oval = new RectF();

    private String bigText = "--";
    private String smallText = "";
    private int progress = 0;      // 0..100
    private float strokeDp = 13f;
    private int trackColor = 0xFFFFEDE0;
    private int arcColor = 0xFFFF7A45;
    private int bigColor = 0xFF4A2A18;
    private int smallColor = 0xFFA98470;

    public RingView(Context c) {
        super(c);
        init();
    }

    public RingView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    public RingView(Context c, AttributeSet a, int def) {
        super(c, a, def);
        init();
    }

    private void init() {
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        bigPaint.setTextAlign(Paint.Align.CENTER);
        bigPaint.setTypeface(Typeface.DEFAULT_BOLD);
        smallPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setData(String big, String small, int pct) {
        this.bigText = (big == null || big.isEmpty()) ? "--" : big;
        this.smallText = small == null ? "" : small;
        this.progress = Math.max(0, Math.min(100, pct));
        invalidate();
    }

    public void setColors(int track, int arc, int big, int small) {
        this.trackColor = track;
        this.arcColor = arc;
        this.bigColor = big;
        this.smallColor = small;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float density = getResources().getDisplayMetrics().density;
        float sw = strokeDp * density;

        // 圆环外接矩形：贴住短边，留出 stroke 的一半避免被裁
        float size = Math.min(w, h) - sw;
        float cx = w / 2f;
        float cy = h / 2f;
        oval.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);

        trackPaint.setStrokeWidth(sw);
        trackPaint.setColor(trackColor);
        canvas.drawArc(oval, 0, 360, false, trackPaint);

        arcPaint.setStrokeWidth(sw);
        arcPaint.setColor(arcColor);
        canvas.drawArc(oval, -90, 360f * progress / 100f, false, arcPaint);

        // 内圈可用宽度：直径减掉两侧环宽，再留视觉余量
        float inner = size - sw * 2f;
        float maxTextWidth = inner * 0.86f;

        // 大字号自适应缩小，保证不越过内圈
        float bigSize = inner * 0.34f;
        bigPaint.setColor(bigColor);
        bigPaint.setTextSize(bigSize);
        while (bigPaint.measureText(bigText) > maxTextWidth && bigSize > 8f) {
            bigSize -= 1f;
            bigPaint.setTextSize(bigSize);
        }

        float smallSize = inner * 0.135f;
        smallPaint.setColor(smallColor);
        smallPaint.setTextSize(smallSize);
        while (smallPaint.measureText(smallText) > maxTextWidth && smallSize > 6f) {
            smallSize -= 0.5f;
            smallPaint.setTextSize(smallSize);
        }

        // 两行整体在圆心垂直居中
        Paint.FontMetrics bm = bigPaint.getFontMetrics();
        Paint.FontMetrics sm = smallPaint.getFontMetrics();
        float gap = inner * 0.045f;
        float bH = bm.descent - bm.ascent;
        float sH = sm.descent - sm.ascent;
        float total = bH + gap + sH;
        float top = cy - total / 2f;

        float bBase = top - bm.ascent;
        float sBase = top + bH + gap - sm.ascent;

        canvas.drawText(bigText, cx, bBase, bigPaint);
        if (!smallText.isEmpty()) canvas.drawText(smallText, cx, sBase, smallPaint);
    }
}
