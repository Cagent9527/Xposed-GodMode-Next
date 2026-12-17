package com.kaisar.xposed.godmode.editor.overlay;

import static com.kaisar.xposed.godmode.engine.util.GmConstants.TAG_GM_CMP;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

import com.kaisar.xposed.godmode.util.BitmapUtils;

/**
 * 编辑模式放大镜 — 在右上角显示当前选中控件的放大快照，
 * 便于辨认小图标、小字号控件的实际内容。
 */
public final class MagnifierOverlay extends View implements OverlayWidget {

    private static final int PANEL_DP = 120;
    private static final float MAX_SCALE = 4f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mPanel = new RectF();
    private Bitmap mCapture;

    private MagnifierOverlay(Context context) {
        super(context);
        setTag(TAG_GM_CMP);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setColor(0xCCFFFFFF);
        mPaint.setStrokeWidth(Math.max(1f, context.getResources().getDisplayMetrics().density));
    }

    public static MagnifierOverlay make(Context context) {
        MagnifierOverlay overlay = new MagnifierOverlay(context);
        overlay.setLayoutParams(new ViewGroup.MarginLayoutParams(
                ViewGroup.MarginLayoutParams.MATCH_PARENT,
                ViewGroup.MarginLayoutParams.MATCH_PARENT));
        overlay.setVisibility(View.GONE);
        return overlay;
    }

    /** 更新放大内容：capture 为选中控件（剔除编辑器覆盖层）的快照。 */
    public void setCapture(Bitmap capture) {
        if (mCapture != null && mCapture != capture) mCapture.recycle();
        mCapture = capture;
        invalidate();
    }

    public void clearCapture() {
        setCapture(null);
    }

    @Override
    public View getView() {
        return this;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Bitmap capture = mCapture;
        if (capture == null || capture.isRecycled()) return;
        float density = getResources().getDisplayMetrics().density;
        float size = PANEL_DP * density;
        float margin = 8f * density;
        mPanel.set(getWidth() - size - margin, margin, getWidth() - margin, margin + size);

        canvas.save();
        canvas.clipRect(mPanel);
        // 等比放大并居中
        float scale = Math.min(MAX_SCALE,
                Math.min(size / Math.max(1, capture.getWidth()),
                        size / Math.max(1, capture.getHeight())));
        float w = capture.getWidth() * scale;
        float h = capture.getHeight() * scale;
        RectF dst = new RectF(
                mPanel.left + (size - w) / 2f,
                mPanel.top + (size - h) / 2f,
                mPanel.left + (size - w) / 2f + w,
                mPanel.top + (size - h) / 2f + h);
        canvas.drawBitmap(capture, null, dst, null);
        canvas.restore();
        canvas.drawRect(mPanel, mPaint);
    }
}
