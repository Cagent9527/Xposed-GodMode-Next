package com.kaisar.xposed.godmode.editor.overlay;

import static com.kaisar.xposed.godmode.engine.util.GmConstants.TAG_GM_CMP;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * 编辑模式的组件边框层：为视图树中的每个可见节点画出蓝色轮廓，
 * 当前选中的节点用更粗的红色轮廓标示（与 {@link MaskView} 的半透明红底配合）。
 * 对应旧版编辑时“所有组件都带边框”的观感。
 */
public final class OutlineOverlay extends View implements OverlayWidget {

    /** 普通节点轮廓（蓝）。 */
    private static final int OUTLINE_COLOR = 0xCC1E88E5;
    /** 选中节点轮廓（红）。 */
    private static final int SELECTED_COLOR = 0xE6FF1744;

    private final Paint mOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSelectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect mRect = new Rect();
    private final int[] mLocation = new int[2];

    private List<WeakReference<View>> mNodes;
    private WeakReference<View> mSelected = new WeakReference<>(null);
    private boolean mObserversAttached;

    private final ViewTreeObserver.OnScrollChangedListener mScrollListener =
            new ViewTreeObserver.OnScrollChangedListener() {
                @Override public void onScrollChanged() {
                    invalidate();
                }
            };

    private final ViewTreeObserver.OnGlobalLayoutListener mLayoutListener =
            new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    invalidate();
                }
            };

    private OutlineOverlay(Context context) {
        super(context);
        setTag(TAG_GM_CMP);
        float density = context.getResources().getDisplayMetrics().density;
        mOutlinePaint.setStyle(Paint.Style.STROKE);
        mOutlinePaint.setColor(OUTLINE_COLOR);
        mOutlinePaint.setStrokeWidth(Math.max(1f, density));
        mSelectedPaint.setStyle(Paint.Style.STROKE);
        mSelectedPaint.setColor(SELECTED_COLOR);
        mSelectedPaint.setStrokeWidth(Math.max(2f, density * 2f));
    }

    public static OutlineOverlay make(Context context) {
        OutlineOverlay overlay = new OutlineOverlay(context);
        overlay.setLayoutParams(new ViewGroup.MarginLayoutParams(
                ViewGroup.MarginLayoutParams.MATCH_PARENT,
                ViewGroup.MarginLayoutParams.MATCH_PARENT));
        return overlay;
    }

    public void setNodes(List<WeakReference<View>> nodes) {
        mNodes = nodes;
        invalidate();
    }

    public void setSelected(View selected) {
        mSelected = new WeakReference<>(selected);
        invalidate();
    }

    @Override
    public View getView() {
        return this;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        List<WeakReference<View>> nodes = mNodes;
        if (nodes == null) return;
        View selected = mSelected == null ? null : mSelected.get();
        int width = getWidth();
        int height = getHeight();
        for (int i = 0, size = nodes.size(); i < size; i++) {
            WeakReference<View> ref = nodes.get(i);
            View v = ref == null ? null : ref.get();
            if (v == null || v == this || v.getVisibility() != View.VISIBLE) continue;
            if (TAG_GM_CMP.equals(v.getTag())) continue;
            if (!v.isAttachedToWindow()) continue;
            if (v.getWidth() <= 0 || v.getHeight() <= 0) continue;
            v.getLocationOnScreen(mLocation);
            int[] selfLocation = new int[2];
            getLocationOnScreen(selfLocation);
            int left = mLocation[0] - selfLocation[0];
            int top = mLocation[1] - selfLocation[1];
            mRect.set(left, top, left + v.getWidth(), top + v.getHeight());
            if (mRect.right <= 0 || mRect.bottom <= 0
                    || mRect.left >= width || mRect.top >= height) {
                continue;
            }
            canvas.drawRect(mRect, v == selected ? mSelectedPaint : mOutlinePaint);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attachObservers();
    }

    @Override
    protected void onDetachedFromWindow() {
        detachObservers();
        super.onDetachedFromWindow();
    }

    private void attachObservers() {
        if (mObserversAttached) return;
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer != null && observer.isAlive()) {
            observer.addOnScrollChangedListener(mScrollListener);
            observer.addOnGlobalLayoutListener(mLayoutListener);
            mObserversAttached = true;
        }
    }

    private void detachObservers() {
        if (!mObserversAttached) return;
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer != null && observer.isAlive()) {
            observer.removeOnScrollChangedListener(mScrollListener);
            observer.removeOnGlobalLayoutListener(mLayoutListener);
        }
        mObserversAttached = false;
    }
}
