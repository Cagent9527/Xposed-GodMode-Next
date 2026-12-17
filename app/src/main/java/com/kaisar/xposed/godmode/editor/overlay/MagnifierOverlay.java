package com.kaisar.xposed.godmode.editor.overlay;

import static com.kaisar.xposed.godmode.engine.util.GmConstants.TAG_GM_CMP;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;

import com.kaisar.xposed.godmode.util.BitmapUtils;

/**
 * 编辑模式放大镜 — 把当前选中控件放大显示在一个带边框的浮窗里（贴在控件上方/下方），
 * 方便辨认小图标、小字号控件的真实内容。开关关闭时不绘制。
 */
public final class MagnifierOverlay extends View implements OverlayWidget {

    private static final int PANEL_DP = 140;
    private static final float MAX_SCALE = 5f;
    private static final int BG_COLOR = 0xE6202124;
    private static final int BORDER_COLOR = 0xFFFFFFFF;
    private static final int LABEL_COLOR = 0xFFD0D0D0;

    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mPanel = new RectF();
    private final Rect mSrc = new Rect();
    private final RectF mDst = new RectF();
    private Bitmap mCapture;
    private Rect mTargetRect;
    private int mScaleDenom = 1;

    private MagnifierOverlay(Context context) {
        super(context);
        setTag(TAG_GM_CMP);
        mFillPaint.setColor(BG_COLOR);
        mBorderPaint.setStyle(Paint.Style.STROKE);
        mBorderPaint.setColor(BORDER_COLOR);
        float density = context.getResources().getDisplayMetrics().density;
        mBorderPaint.setStrokeWidth(Math.max(1.5f, density * 1.5f));
        mLabelPaint.setColor(LABEL_COLOR);
        mLabelPaint.setTextSize(Math.max(9f, density * 9f));
        setVisibility(View.GONE);
    }

    public static MagnifierOverlay make(Context context) {
        MagnifierOverlay overlay = new MagnifierOverlay(context);
        overlay.setLayoutParams(new ViewGroup.MarginLayoutParams(
                ViewGroup.MarginLayoutParams.MATCH_PARENT,
                ViewGroup.MarginLayoutParams.MATCH_PARENT));
        return overlay;
    }

    /**
     * 更新放大镜内容。
     * @param capture 整屏快照（已剔除编辑器覆盖层）
     * @param targetRect 目标控件在屏幕坐标系中的边界
     * @param scaleDenom 已缩小的倍数（1=未缩小）
     */
    public void setCapture(Bitmap capture, Rect targetRect, int scaleDenom) {
        if (mCapture != null && mCapture != capture) mCapture.recycle();
        mCapture = capture;
        mTargetRect = targetRect == null ? null : new Rect(targetRect);
        mScaleDenom = Math.max(1, scaleDenom);
        invalidate();
    }

    public void setCapture(Bitmap capture) {
        setCapture(capture, null, 1);
    }

    public void clearCapture() {
        setCapture(null, null, 1);
    }

    @Override
    public View getView() {
        return this;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Bitmap capture = mCapture;
        if (capture == null || capture.isRecycled() || mTargetRect == null) return;
        float density = getResources().getDisplayMetrics().density;
        float panelSize = PANEL_DP * density;
        float margin = 8f * density;
        float w = getWidth();
        float h = getHeight();

        // 优先贴在目标控件下方，下方放不下就放上方
        float top = mTargetRect.bottom + margin;
        if (top + panelSize > h) top = mTargetRect.top - margin - panelSize;
        if (top < margin) top = margin;
        float left = mTargetRect.left + mTargetRect.width() / 2f - panelSize / 2f;
        left = Math.max(margin, Math.min(left, w - margin - panelSize));
        mPanel.set(left, top, left + panelSize, top + panelSize);

        // 目标区域在快照中的坐标（快照按屏幕原点绘制，可能已按 scaleDenom 缩小）
        mSrc.set(
                Math.max(0, mTargetRect.left / mScaleDenom - 2),
                Math.max(0, mTargetRect.top / mScaleDenom - 2),
                Math.min(capture.getWidth(), (mTargetRect.right + mScaleDenom) / mScaleDenom + 2),
                Math.min(capture.getHeight(), (mTargetRect.bottom + mScaleDenom) / mScaleDenom + 2));
        if (mSrc.width() <= 0 || mSrc.height() <= 0) return;

        // 圆角底板
        mFillPaint.setColor(BG_COLOR);
        canvas.drawRoundRect(mPanel, 12f * density, 12f * density, mFillPaint);

        // 等比放大
        float scale = Math.min(MAX_SCALE,
                Math.min(panelSize / mSrc.width(), panelSize / mSrc.height()));
        float dw = mSrc.width() * scale;
        float dh = mSrc.height() * scale;
        mDst.set(
                mPanel.left + (panelSize - dw) / 2f,
                mPanel.top + (panelSize - dh) / 2f,
                mPanel.left + (panelSize - dw) / 2f + dw,
                mPanel.top + (panelSize - dh) / 2f + dh);
        canvas.save();
        canvas.clipRect(mPanel);
        canvas.drawBitmap(capture, mSrc, mDst, null);
        canvas.restore();

        // 边框
        canvas.drawRoundRect(mPanel, 12f * density, 12f * density, mBorderPaint);

        // 标签
        canvas.drawText("放大 " + Math.round(scale) + "x",
                mPanel.left + 8f * density,
                mPanel.bottom - 6f * density, mLabelPaint);
    }
}
