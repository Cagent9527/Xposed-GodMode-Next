package com.kaisar.xposed.godmode.editor.panel;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.kaisar.xposed.godmode.R;
import com.kaisar.xposed.godmode.engine.EditorInteractionMode;
import com.kaisar.xposed.godmode.engine.matcher.ViewTraversal;
import com.kaisar.xposed.godmode.engine.util.GmConstants;
import com.kaisar.xposed.godmode.engine.event.ActivityConfigurationSnapshot;
import com.kaisar.xposed.godmode.engine.util.Logger;
import com.kaisar.xposed.godmode.editor.overlay.MaskView;
import com.kaisar.xposed.godmode.editor.overlay.MagnifierOverlay;
import com.kaisar.xposed.godmode.editor.overlay.OutlineOverlay;
import com.kaisar.xposed.godmode.util.GmResources;
import com.kaisar.xposed.godmode.util.ViewUtils;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * 节点选择面板 — 视图树导航 + 选中/预览/移除/修改操作。
 * <p>
 * 按钮点击通过 {@link Callbacks} 接口转发给外界处理器，
 * 面板自身的 UI 操作（导航、位置切换）在内部完成。
 */
public class NodeSelectorPanel {

    private static final String TAG = "NodeSelectorPanel";

    // 交互模式（复用 EditorInteractionMode 常量）

    /**
     * 节点选择器面板的按钮回调接口。
     * <p>
     * 由 {@link #wireButtons} 在绑定按钮时调用，实现方负责处理具体业务逻辑。
     */
    public interface Callbacks {
        void onBlockRequested(Activity activity, ViewGroup container);
    void onBlockSimilarRequested(Activity activity, ViewGroup container);
    void onMagnifierCaptureRequested(View selectedView);
        void onPreviewRequested(Activity activity);
        void onModifyRequested(View selectedView, Activity activity, ViewGroup container);
        void onModifyPreviewRequested(Activity activity);
        void onUndoRequested(Activity activity);
        void onModeChanged(int mode);
        void onInfoFlowRequested();
    void onBrowseModeChanged(boolean enabled);
    }

    private View mPanelView;
    private int mCurrentIndex;
    /** Monotonic revision of explicit user selection changes in this panel. */
    private long mSelectionRevision;
    private List<WeakReference<View>> mViewNodes;
    private SeekBar mSeekBar;
    private MaskView mMaskView;
    private OutlineOverlay mOutlineView;
    private MagnifierOverlay mMagnifierView;
    private boolean mMagnifierEnabled;
    public interface CaptureProvider { Bitmap capture(View target); }
    private CaptureProvider mCaptureProvider;
    public void setCaptureProvider(CaptureProvider provider) { mCaptureProvider = provider; }
    /** 由编辑器写入放大镜快照（调用方负责剔除覆盖层）。 */
    public void setMagnifierCapture(Bitmap capture) {
        setMagnifierCapture(capture, null);
    }

    public void setMagnifierCapture(Bitmap capture, Rect targetScreenRect) {
        if (mMagnifierView != null) mMagnifierView.setCapture(capture, targetScreenRect, 1);
    }
    private boolean mHasUserSelection;
    private boolean mKeySelecting;
    private boolean mModifySessionLocked;
    private boolean mBrowsingMode;
    private boolean mInfoFlowMode;
    private TextView mStatusHeader;
    private boolean mModifyPreviewing;
    private boolean mUndoAvailable;
    /** 面板导航区是否处于展开（向左让位）状态，由 exchange 按钮切换。 */
    private boolean mNavigationPaneExpanded;
    /** The resource/configuration owner used by the current render. */
    private GmResources.UiContext mUiContext;
    private ActivityConfigurationSnapshot mRenderedConfiguration;
    private int mRenderedToolbarOrientation = -1;
    private Runnable mShowAnimationRunnable;

    // 面板导航区边距常量（dp），与布局初始 padding 保持一致
    /** 基线边距，对应布局 paddingLeft/Top/Bottom。 */
    private static final int PANEL_PADDING_DP = 4;
    /** 收起态末端留白，对应布局初始 paddingRight。 */
    private static final int END_PADDING_COLLAPSED_DP = 8;
    /** 展开态末端留白占屏宽比例（右侧空出约 1/6 屏宽）。 */
    private static final float END_PADDING_EXPANDED_FRACTION = 5f / 6f;

    /**
     * 显示节点选择面板。
     * @param viewNodes    视图树节点列表
     * @param activity     当前 Activity
     * @param container    DecorView 容器
     * @param overlayColor MaskView 遮罩颜色
     * @param seekBarListener SeekBar 变化回调
     */
    public void show(List<WeakReference<View>> viewNodes, Activity activity,
            ViewGroup container, int overlayColor,
            SeekBar.OnSeekBarChangeListener seekBarListener) {
        show(viewNodes, activity, container, overlayColor, seekBarListener, null);
    }

    /** Show the panel using the configuration that triggered the render. */
    public void show(List<WeakReference<View>> viewNodes, Activity activity,
            ViewGroup container, int overlayColor,
            SeekBar.OnSeekBarChangeListener seekBarListener,
            ActivityConfigurationSnapshot configurationSnapshot) {
        mViewNodes = viewNodes;
        mCurrentIndex = 0;
        mSelectionRevision = 0L;
        mHasUserSelection = false;
        mNavigationPaneExpanded = false;
        mBrowsingMode = false;
        mInfoFlowMode = false;
        mUiContext = null;
        mRenderedConfiguration = null;
        mRenderedToolbarOrientation = -1;
        mShowAnimationRunnable = null;
        mSeekBar = null;
        try {
            mMaskView = MaskView.makeMaskView(activity);
            mMaskView.setMaskOverlay(overlayColor);
            mMaskView.attachToContainer(container);
            mOutlineView = OutlineOverlay.make(activity);
            mOutlineView.setNodes(viewNodes);
            mOutlineView.attachToContainer(container);
            mMagnifierView = MagnifierOverlay.make(activity);
            mMagnifierView.attachToContainer(container);
            // 渲染上下文：资源/配置快照/主题三权收归模块，宿主仅提供窗口与容器。
            // 不再调用 injectInto（旧通路只污染宿主 AssetManager，对本面板无收益）。
            mUiContext = GmResources.createUiContext(activity, configurationSnapshot);
            mPanelView = GmResources.inflate(mUiContext, activity,
                    R.layout.panel_node_selector, container, false);
            GmResources.markAsGmComponent(mPanelView);
            // 确定性样式层：布局只承载结构，背景/图标/文字/颜色统一在此回填；
            // 逐项独立失败、结束汇总，任一失败不阻断面板显示。
            patchModuleResources(activity, mUiContext, mPanelView);
            installStatusHeader(mUiContext, mPanelView);
            mRenderedConfiguration = mUiContext.getConfigurationSnapshot();
            mRenderedToolbarOrientation = resolveToolbarOrientation(mPanelView);
            mSeekBar = mPanelView.findViewById(R.id.slider);
            ColorStateList blue = ColorStateList.valueOf(0xFF3482FF);
            ColorStateList track = ColorStateList.valueOf(0xFFE3E6EB);
            mSeekBar.setThumbTintList(blue);
            mSeekBar.setProgressTintList(blue);
            mSeekBar.setProgressBackgroundTintList(track);
            mSeekBar.setMax(Math.max(viewNodes.size() - 1, 0));
            mSeekBar.setOnSeekBarChangeListener(seekBarListener);
            updateUndoButton();
            container.addView(mPanelView);
            mPanelView.setAlpha(0);
            final View renderedPanel = mPanelView;
            mShowAnimationRunnable = () -> {
                if (mPanelView != renderedPanel || renderedPanel.getParent() == null) return;
                renderedPanel.setTranslationX(renderedPanel.getWidth() / 2.0f);
                renderedPanel.animate().alpha(1).translationX(0)
                        .setDuration(300)
                        .setInterpolator(new DecelerateInterpolator(1.0f)).start();
            };
            if (!renderedPanel.post(mShowAnimationRunnable)) {
                mShowAnimationRunnable = null;
            }
            mKeySelecting = true;
        } catch (Exception e) {
            Logger.e(TAG, "show: failed to attach node selector panel"
                    + " activity=" + (activity == null ? "null" : activity.getClass().getName()), e);
            if (mMaskView != null) { mMaskView.detachFromContainer(); mMaskView = null; }
            if (mOutlineView != null) { mOutlineView.detachFromContainer(); mOutlineView = null; }
        if (mMagnifierView != null) { mMagnifierView.clearCapture(); mMagnifierView.detachFromContainer(); mMagnifierView = null; }
        mMagnifierEnabled = false;
            mKeySelecting = false;
            View failedPanel = mPanelView;
            mPanelView = null;
            cancelPanelAnimation(failedPanel);
            if (failedPanel != null) {
                ViewParent parent = failedPanel.getParent();
                if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(failedPanel);
            }
            clearPanelRenderState();
        }
    }

    /** 关闭面板，带动画 */
    public void dismiss() {
        resetBrowsingMode();
        mKeySelecting = false;
        mModifySessionLocked = false;
        mModifyPreviewing = false;
        if (mMaskView != null) { mMaskView.detachFromContainer(); mMaskView = null; }
        if (mOutlineView != null) { mOutlineView.detachFromContainer(); mOutlineView = null; }
        if (mMagnifierView != null) { mMagnifierView.clearCapture(); mMagnifierView.detachFromContainer(); mMagnifierView = null; }
        mMagnifierEnabled = false;
        if (mPanelView != null) {
            View panel = mPanelView;
            mPanelView = null;
            cancelPanelAnimation(panel);
            panel.animate().alpha(0).setDuration(200).withEndAction(() -> {
                ViewParent parent = panel.getParent();
                if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(panel);
            }).start();
        }
        clearPanelRenderState();
    }

    /**
     * Synchronously removes the panel and mask for an atomic configuration rebuild.
     * Normal user dismissal continues to use the animated {@link #dismiss()} path.
     */
    public void dismissImmediatelyForRebuild() {
        resetBrowsingMode();
        mKeySelecting = false;
        mModifySessionLocked = false;
        mModifyPreviewing = false;
        if (mMaskView != null) {
            mMaskView.detachFromContainer();
            mMaskView = null;
        }
        if (mOutlineView != null) {
            mOutlineView.detachFromContainer();
            mOutlineView = null;
        }
        View panel = mPanelView;
        mPanelView = null;
        cancelPanelAnimation(panel);
        if (panel != null) {
            ViewParent parent = panel.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(panel);
        }
        clearPanelRenderState();
    }

    private void cancelPanelAnimation(View panel) {
        if (panel != null) {
            if (mShowAnimationRunnable != null) {
                panel.removeCallbacks(mShowAnimationRunnable);
            }
            panel.animate().cancel();
        }
        mShowAnimationRunnable = null;
    }

    private void clearPanelRenderState() {
        mStatusHeader = null;
        mViewNodes = null;
        mSeekBar = null;
        mUiContext = null;
        mRenderedConfiguration = null;
        mRenderedToolbarOrientation = -1;
    }

    /**
     * 绑定面板所有按钮的点击监听。
     * <p>
     * 面板自身的 UI 操作（导航、位置切换）在内部处理；
     * 需要业务逻辑的操作通过 {@code callbacks} 转发。
     *
     * @param activity  当前 Activity
     * @param container DecorView 容器
     * @param callbacks 业务回调
     */
    public void wireButtons(final Activity activity, final ViewGroup container,
            final Callbacks callbacks) {
        if (mPanelView == null) return;
        View removeMenu = mPanelView.findViewById(R.id.remove_menu);
        View modifyMenu = mPanelView.findViewById(R.id.modify_menu);

        // 移除按钮
        View btnBlock = mPanelView.findViewById(R.id.block);
        TooltipCompat.setTooltipText(btnBlock, mUiContext.getResources()
                .getText(R.string.accessibility_block));
        btnBlock.setOnClickListener(v -> {
            if (!mModifySessionLocked && mHasUserSelection && getSelectedView() != null) {
                callbacks.onBlockRequested(activity, container);
            }
        });
        View btnBlockSimilar = mPanelView.findViewById(R.id.block_similar);
        TooltipCompat.setTooltipText(btnBlockSimilar, mUiContext.getResources()
                .getText(R.string.accessibility_block_similar));
        btnBlockSimilar.setOnClickListener(v -> {
            if (!mModifySessionLocked && mHasUserSelection && getSelectedView() != null) {
                callbacks.onBlockSimilarRequested(activity, container);
            }
        });
        View btnMagnifier = mPanelView.findViewById(R.id.magnifier);
        TooltipCompat.setTooltipText(btnMagnifier, mUiContext.getResources()
                .getText(R.string.accessibility_magnifier));
        btnMagnifier.setOnClickListener(v -> {
            mMagnifierEnabled = !mMagnifierEnabled;
            if (mMagnifierView == null) return;
            mMagnifierView.setVisibility(mMagnifierEnabled ? View.VISIBLE : View.GONE);
            if (mMagnifierEnabled && getSelectedView() != null) {
                callbacks.onMagnifierCaptureRequested(getSelectedView());
            } else {
                mMagnifierView.clearCapture();
            }
            mMagnifierView.invalidate();
        });

        // 预览按钮
        View btnPreview = mPanelView.findViewById(R.id.preview);
        TooltipCompat.setTooltipText(btnPreview, mUiContext.getResources()
                .getText(R.string.accessibility_preview));
        btnPreview.setOnClickListener(v -> {
            if (!mModifySessionLocked && mHasUserSelection && getSelectedView() != null) {
                callbacks.onPreviewRequested(activity);
            }
        });

        // 修改按钮 — 打开属性编辑面板
        View btnModify = mPanelView.findViewById(R.id.modify);
        btnModify.setOnClickListener(v -> {
            if (mModifySessionLocked || !mHasUserSelection) return;
            View selectedView = getSelectedView();
            if (selectedView != null) {
                callbacks.onModifyRequested(selectedView, activity, container);
            }
        });

        // 修改预览按钮
        View btnModifyPreview = mPanelView.findViewById(R.id.modify_preview);
        btnModifyPreview.setEnabled(false);
        btnModifyPreview.setOnClickListener(v -> {
            if (mModifySessionLocked) callbacks.onModifyPreviewRequested(activity);
        });

        View undoButton = mPanelView.findViewById(R.id.undo);
        CharSequence undoDescription = mUiContext.getResources()
                .getText(R.string.accessibility_undo);
        undoButton.setContentDescription(undoDescription);
        TooltipCompat.setTooltipText(undoButton, undoDescription);
        undoButton.setOnClickListener(v -> {
            if (mUndoAvailable) callbacks.onUndoRequested(activity);
        });
        updateUndoButton();

        // 模式切换
        View removeModeBtn = mPanelView.findViewById(R.id.remove_mode_btn);
        View modifyModeBtn = mPanelView.findViewById(R.id.modify_mode_btn);

        removeModeBtn.setOnClickListener(v -> {
            if (mModifySessionLocked) return;
            boolean wasVisible = removeMenu.getVisibility() == View.VISIBLE;
            removeMenu.setVisibility(wasVisible ? View.GONE : View.VISIBLE);
            modifyMenu.setVisibility(View.GONE);
            if (!wasVisible) animateMenuIn(removeMenu);
            syncModeControls();
            updateModeButtonStyles();
            callbacks.onModeChanged(wasVisible ? EditorInteractionMode.INITIAL : EditorInteractionMode.REMOVE);
        });

        modifyModeBtn.setOnClickListener(v -> {
            if (mModifySessionLocked) return;
            boolean wasVisible = modifyMenu.getVisibility() == View.VISIBLE;
            modifyMenu.setVisibility(wasVisible ? View.GONE : View.VISIBLE);
            removeMenu.setVisibility(View.GONE);
            if (!wasVisible) animateMenuIn(modifyMenu);
            syncModeControls();
            updateModeButtonStyles();
            callbacks.onModeChanged(wasVisible ? EditorInteractionMode.INITIAL : EditorInteractionMode.MODIFY);
        });

        syncModeControls();

        // 面板位置切换 — 在贴边与向左让位（右侧空出约 1/6 屏宽）两种状态间切换
        View exchangeBtn = mPanelView.findViewById(R.id.exchange);
        ViewGroup topContent = mPanelView.findViewById(R.id.top_content);
        exchangeBtn.setOnClickListener(v -> {
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            int basePx = dpToPx(metrics, PANEL_PADDING_DP);
            int collapsedPx = dpToPx(metrics, END_PADDING_COLLAPSED_DP);
            int expandedPx = Math.round(metrics.widthPixels * END_PADDING_EXPANDED_FRACTION);
            mNavigationPaneExpanded = !mNavigationPaneExpanded;
            int endPx = mNavigationPaneExpanded ? collapsedPx : expandedPx;
            // 按当前实际 gravity 决定 padding 方向：贴左侧时向左让位，贴右侧时向右让位
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) topContent.getLayoutParams();
            if ((lp.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.START) {
                topContent.setPadding(mNavigationPaneExpanded ? expandedPx : basePx,
                        basePx, basePx, basePx);
            } else {
                topContent.setPadding(basePx, basePx,
                        mNavigationPaneExpanded ? collapsedPx : expandedPx, basePx);
            }
            topContent.post(() -> {
                if (topContent instanceof ViewGroup && ((ViewGroup) topContent).getChildCount() > 0) {
                    View column = ((ViewGroup) topContent).getChildAt(0);
                    column.setPivotX((lp.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.START
                            ? 0f : column.getWidth());
                }
            });
        });

        // 浏览模式：临时关闭触摸拦截，让宿主界面可滑动/点击，工具条保留用于切回编辑
        TextView browseModeBtn = mPanelView.findViewById(R.id.browse_mode_btn);
        if (browseModeBtn != null) {
            TooltipCompat.setTooltipText(browseModeBtn, mUiContext.getResources()
                    .getText(R.string.accessibility_browse_mode));
            browseModeBtn.setOnClickListener(v -> {
                mBrowsingMode = !mBrowsingMode;
                browseModeBtn.setText(mUiContext.getResources().getText(
                        mBrowsingMode ? R.string.mode_browse_on : R.string.mode_browse_off));
                applyBrowsingModeToOverlays();
                updateModeButtonStyles();
                callbacks.onBrowseModeChanged(mBrowsingMode);
            });
        }

        // 信息流模式
        TextView infoFlowBtn = mPanelView.findViewById(R.id.info_flow_mode_btn);
        if (infoFlowBtn != null) {
            infoFlowBtn.setOnClickListener(v -> callbacks.onInfoFlowRequested());
        }

        // 上/下导航
        mPanelView.findViewById(R.id.Up).setOnClickListener(v -> navigatePrevious());
        mPanelView.findViewById(R.id.Down).setOnClickListener(v -> navigateNext());
    }

    // ---- 访问器 ----

    public View getPanelView() { return mPanelView; }
    public SeekBar getSeekBar() { return mSeekBar; }
    public MaskView getMaskView() { return mMaskView; }
    public boolean isKeySelecting() { return mKeySelecting; }

    public void setHasUserSelection(boolean v) { mHasUserSelection = v; }
    public boolean hasUserSelection() { return mHasUserSelection; }

    public View getSelectedView() {
        if (mViewNodes != null && mCurrentIndex < mViewNodes.size()) {
            WeakReference<View> ref = mViewNodes.get(mCurrentIndex);
            return ref != null ? ref.get() : null;
        }
        return null;
    }

    public void setCurrentIndex(int index) {
        if (mViewNodes != null && index >= 0 && index < mViewNodes.size()) {
            if (mCurrentIndex != index) mSelectionRevision++;
            mCurrentIndex = index;
            updateStatusHeader();
            if (mSeekBar != null) {
                int before = mSeekBar.getProgress();
                mSeekBar.setProgress(index);
                // 进度未变化时 SeekBar 不回调，这里补一次遮罩刷新，保证边框始终跟随选中项。
                if (before == index) refreshMaskToSelection();
            }
        }
    }

    /** 供 SeekBar.onProgressChanged 内部使用，不触发 setProgress 循环。 */
    public void setCurrentIndexSilent(int index) {
        if (mViewNodes != null && index >= 0 && index < mViewNodes.size()) {
            mCurrentIndex = index;
            updateStatusHeader();
        }
    }

    public int getCurrentIndex() { return mCurrentIndex; }
    public long getSelectionRevision() { return mSelectionRevision; }
    public boolean isShowing() { return mPanelView != null; }

    /** Lock target navigation and non-edit actions while a property edit is active. */
    public void setModifySessionLocked(boolean locked) {
        mModifySessionLocked = locked;
        if (!locked) mModifyPreviewing = false;
        if (mPanelView == null) return;
        setEnabled(R.id.block, !locked);
        setEnabled(R.id.block_similar, !locked);
        setEnabled(R.id.preview, !locked);
        setEnabled(R.id.modify, !locked);
        setEnabled(R.id.remove_mode_btn, !locked);
        setEnabled(R.id.modify_mode_btn, !locked);
        setEnabled(R.id.Up, !locked);
        setEnabled(R.id.Down, !locked);
        setEnabled(R.id.modify_preview, locked);
        mSeekBar.setEnabled(!locked);
        setEnabled(R.id.info_flow_mode_btn, !locked);
        syncModeControls();
    }

    /**
     * Restores the modify-mode toolbar after the property editor session ends.
     * The global editor mode and orchestrator state are owned by EditorOrchestrator;
     * this method only restores this panel's menu and control presentation to MODIFY
     * (modify expanded, remove collapsed) so save/cancel keeps the modify mode.
     */
    public void restoreModifyMode() {
        mModifyPreviewing = false;
        if (mPanelView == null) return;
        View removeMenu = mPanelView.findViewById(R.id.remove_menu);
        View modifyMenu = mPanelView.findViewById(R.id.modify_menu);
        if (removeMenu != null) removeMenu.setVisibility(View.GONE);
        if (modifyMenu != null) modifyMenu.setVisibility(View.VISIBLE);
        syncModeControls();
    }

    /** 浏览模式下隐藏所有编辑器覆盖层，只保留工具条用于切回编辑。 */
    private void applyBrowsingModeToOverlays() {
        if (mMaskView != null) {
            mMaskView.setVisibility(mBrowsingMode ? View.GONE : View.VISIBLE);
        }
        if (mOutlineView != null) {
            mOutlineView.setVisibility(mBrowsingMode ? View.GONE : View.VISIBLE);
        }
        if (mMagnifierView != null) {
            mMagnifierView.setVisibility(mBrowsingMode || !mMagnifierEnabled
                    ? View.GONE : View.VISIBLE);
        }
    }

    /** 面板被外部关闭时同步浏览模式状态。 */
    public void resetBrowsingMode() {
        mBrowsingMode = false;
        applyBrowsingModeToOverlays();
    }

    /** 在工具条顶部插入动态状态胶囊（不进布局 XML，避免新增生态 id）。 */
    private void installStatusHeader(GmResources.UiContext uiContext, View panelView) {
        View topContent = panelView.findViewById(R.id.top_content);
        if (!(topContent instanceof ViewGroup) || ((ViewGroup) topContent).getChildCount() == 0) return;
        View toolbarColumn = ((ViewGroup) topContent).getChildAt(0);
        if (!(toolbarColumn instanceof ViewGroup)) return;
        TextView status = new TextView(uiContext.getContext());
        status.setTag(GmConstants.TAG_GM_CMP);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(0xFF3482FF);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        status.setTypeface(null, android.graphics.Typeface.BOLD);
        try {
            status.setBackground(uiContext.getResources().getDrawable(
                    R.drawable.miuix_pill_primary_soft, uiContext.getContext().getTheme()));
        } catch (Throwable ignored) { }
        int h = Math.round(26 * uiContext.getContext().getResources().getDisplayMetrics().density);
        ((ViewGroup) toolbarColumn).addView(status, 0,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        mStatusHeader = status;
        updateStatusHeader();
    }

    /** 更新动态创建的节点状态胶囊。 */
    private void updateStatusHeader() {
        if (mStatusHeader == null) return;
        int total = mViewNodes == null ? 0 : mViewNodes.size();
        mStatusHeader.setText(total == 0 ? "无节点"
                : "节点 " + (mCurrentIndex + 1) + "/" + total);
    }

    /** Re-highlights the currently selected view. No-op when detached. */
    public void refreshMaskToSelection() {
        if (mPanelView == null || mMaskView == null) return;
        View selected = getSelectedView();
        if (mOutlineView != null) mOutlineView.setSelected(selected);
        if (mMagnifierEnabled && mMagnifierView != null && selected != null) {
            if (mCaptureProvider != null) {
                int[] loc = new int[2];
                selected.getLocationOnScreen(loc);
                Rect target = new Rect(loc[0], loc[1],
                        loc[0] + selected.getWidth(), loc[1] + selected.getHeight());
                mMagnifierView.setCapture(mCaptureProvider.capture(selected), target, 1);
            }
        }
        if (selected == null || !selected.isAttachedToWindow()) {
            mMaskView.updateOverlayBounds(new Rect());
            return;
        }
        mMaskView.setMaskOverlay(ViewTraversal.isInRecyclerView(selected)
                ? GmConstants.OVERLAY_COLOR_ORANGE
                : GmConstants.OVERLAY_COLOR_RED);
        mMaskView.updateOverlayBounds(ViewUtils.getLocationInContainer(selected, mMaskView));
    }

    public boolean isModifySessionLocked() { return mModifySessionLocked; }

    /** Update the toolbar state for the edit-panel preview toggle. */
    public void setModifyPreviewing(boolean previewing) {
        mModifyPreviewing = previewing;
        if (mPanelView == null) return;
        View button = mPanelView.findViewById(R.id.modify_preview);
        if (button instanceof ImageButton) {
            ImageButton ib = (ImageButton) button;
            try {
                if (mUiContext != null) {
                    ib.setImageDrawable(mUiContext.getResources().getDrawable(
                            previewing ? R.drawable.ic_preview_exit : R.drawable.ic_preview,
                            mUiContext.getContext().getTheme()));
                } else {
                    ib.setImageResource(previewing
                            ? R.drawable.ic_preview_exit : R.drawable.ic_preview);
                }
            } catch (Exception ignored) {
                // 图标回退失败保留原图。
            }
        }
        try {
            TooltipCompat.setTooltipText(button, mUiContext.getResources().getText(previewing
                    ? R.string.accessibility_modify_preview_exit
                    : R.string.accessibility_modify_preview));
        } catch (Exception ignored) {
            // Resource fallback is best-effort and must not break the editor toolbar.
        }
    }

    public boolean isModifyPreviewing() { return mModifyPreviewing; }

    /** Whether the current panel was rendered for a different configuration. */
    public boolean isConfigurationStale(ActivityConfigurationSnapshot current) {
        if (mPanelView == null || current == null) return false;
        return mRenderedConfiguration == null || !mRenderedConfiguration.equals(current);
    }

    public int getRenderedToolbarOrientation() {
        return mRenderedToolbarOrientation;
    }

    /** Applies the authoritative undo projection and in-flight state to the toolbar button. */
    public void setUndoAvailable(boolean available) {
        mUndoAvailable = available;
        updateUndoButton();
    }

    public void setModifyPreviewEnabled(boolean enabled) {
        if (mPanelView == null) return;
        View preview = mPanelView.findViewById(R.id.modify_preview);
        if (preview != null) preview.setEnabled(enabled && mModifySessionLocked);
    }

    public List<WeakReference<View>> getViewNodes() { return mViewNodes; }

    // ---- 导航 ----

    /** 按 delta 步进导航（+1 或 -1），更新 SeekBar，不做越界。 */
    public void navigate(int delta) {
        if (mModifySessionLocked) return;
        if (mViewNodes == null || mSeekBar == null) return;
        int next = mCurrentIndex + delta;
        if (next < 0 || next >= mViewNodes.size()) return;
        if (mCurrentIndex != next) mSelectionRevision++;
        mCurrentIndex = next;
        mSeekBar.setProgress(next);
    }

    public void navigateNext() { navigate(+1); }
    public void navigatePrevious() { navigate(-1); }

    /** Records a user-driven SeekBar selection after the silent index update. */
    public void markUserSelectionChanged() {
        mSelectionRevision++;
    }

    /**
     * Projects a committed removal onto the node list without overwriting a newer user
     * selection made while the animation/IPC transaction was in flight.
     */
    public void applyRemoveProjection(View removedView, int fallbackIndex,
            long expectedSelectionRevision) {
        if (mModifySessionLocked) return;
        if (mViewNodes == null || mSeekBar == null) return;

        View selectedBefore = getSelectedView();
        int removedIndex = findViewIndex(removedView);
        if (removedIndex < 0 && removedView == null
                && fallbackIndex >= 0 && fallbackIndex < mViewNodes.size()) {
            removedIndex = fallbackIndex;
        }
        if (removedIndex >= 0) {
            mViewNodes.remove(removedIndex);
        }
        mSeekBar.setMax(Math.max(mViewNodes.size() - 1, 0));

        if (mViewNodes.isEmpty()) {
            mCurrentIndex = 0;
            return;
        }

        boolean shouldMoveSelection = removedIndex >= 0
                && (selectedBefore == removedView
                || mSelectionRevision == expectedSelectionRevision);
        if (shouldMoveSelection) {
            int nextIndex = removedIndex >= 0
                    ? Math.min(removedIndex, mViewNodes.size() - 1)
                    : Math.min(mCurrentIndex, mViewNodes.size() - 1);
            mCurrentIndex = Math.max(nextIndex, 0);
            mSeekBar.setProgress(mCurrentIndex);
            return;
        }

        // Preserve a newer user selection by its object identity. Never reuse the stale index.
        int preservedIndex = findViewIndex(selectedBefore);
        if (preservedIndex >= 0) {
            mCurrentIndex = preservedIndex;
            // Keep the SeekBar value in sync without generating a redundant mask update.
            if (mSeekBar.getProgress() != preservedIndex) {
                mSeekBar.setProgress(preservedIndex);
            }
        } else {
            // The selected View was already detached/collected. Do not guess a replacement.
            mCurrentIndex = Math.min(mCurrentIndex, mViewNodes.size() - 1);
        }
    }

    private int findViewIndex(View target) {
        if (target == null || mViewNodes == null) return -1;
        for (int i = 0; i < mViewNodes.size(); i++) {
            WeakReference<View> ref = mViewNodes.get(i);
            if (ref != null && ref.get() == target) return i;
        }
        return -1;
    }

    private void setEnabled(int id, boolean enabled) {
        View view = mPanelView.findViewById(id);
        if (view != null) view.setEnabled(enabled);
    }

    /** Keeps operation-mode buttons consistent with menu visibility and session lock. */
    private void syncModeControls() {
        if (mPanelView == null) return;
        View removeMenu = mPanelView.findViewById(R.id.remove_menu);
        View modifyMenu = mPanelView.findViewById(R.id.modify_menu);
        View removeModeBtn = mPanelView.findViewById(R.id.remove_mode_btn);
        View modifyModeBtn = mPanelView.findViewById(R.id.modify_mode_btn);
        if (removeModeBtn == null || modifyModeBtn == null) return;
        if (mModifySessionLocked) {
            removeModeBtn.setEnabled(false);
            modifyModeBtn.setEnabled(false);
            return;
        }
        boolean removeVisible = removeMenu != null && removeMenu.getVisibility() == View.VISIBLE;
        boolean modifyVisible = modifyMenu != null && modifyMenu.getVisibility() == View.VISIBLE;
        removeModeBtn.setEnabled(!modifyVisible);
        modifyModeBtn.setEnabled(!removeVisible);
        applyModePill(removeModeBtn, removeVisible);
        applyModePill(modifyModeBtn, modifyVisible);
    }

    /** Miuix 风格胶囊：展开态主色蓝底白字，收起态浅灰底深字。 */
    private void applyModePill(View button, boolean active) {
        if (!(button instanceof TextView)) return;
        TextView tv = (TextView) button;
        try {
            if (mUiContext != null) {
                tv.setBackground(mUiContext.getResources().getDrawable(
                        active ? R.drawable.miuix_pill_primary : R.drawable.miuix_pill,
                        mUiContext.getContext().getTheme()));
            } else {
                tv.setBackgroundResource(active
                        ? R.drawable.miuix_pill_primary : R.drawable.miuix_pill);
            }
        } catch (Exception ignored) {
            try {
                tv.setBackgroundResource(active
                        ? R.drawable.miuix_pill_primary : R.drawable.miuix_pill);
            } catch (Exception ignoredAgain) {
                // 背景失败时保持原有即可，文字颜色仍生效。
            }
        }
        tv.setTextColor(active ? 0xFFFFFFFF : 0xFF1F1F1F);
    }

    /** 信息流开关的 Miuix 胶囊样式（开：浅蓝底主色字；关：浅灰底次色字）。 */
    public void applyInfoFlowButtonStyle(boolean enabled) {
        mInfoFlowMode = enabled;
        if (mPanelView == null) return;
        View v = mPanelView.findViewById(R.id.info_flow_mode_btn);
        if (!(v instanceof TextView)) return;
        TextView tv = (TextView) v;
        try {
            if (mUiContext != null) {
                tv.setBackground(mUiContext.getResources().getDrawable(
                        enabled ? R.drawable.miuix_pill_primary_soft : R.drawable.miuix_pill,
                        mUiContext.getContext().getTheme()));
            } else {
                tv.setBackgroundResource(enabled
                        ? R.drawable.miuix_pill_primary_soft : R.drawable.miuix_pill);
            }
        } catch (Exception ignored) {
            // 背景失败不影响文字切换。
        }
        tv.setTextColor(enabled ? 0xFF3482FF : 0xFF8C93B0);
        updateModeButtonStyles();
    }

    private static int dpToPx(DisplayMetrics metrics, int dp) {
        return Math.round(dp * metrics.density);
    }

    private void updateUndoButton() {
        if (mPanelView == null) return;
        View undo = mPanelView.findViewById(R.id.undo);
        if (undo != null) undo.setEnabled(mUndoAvailable);
    }

    // =========================================================================
    // 确定性样式层 — 布局只承载结构，背景/图标/文字/颜色统一在此回填。
    // 资源一律取自本次 show 创建的 uiContext（模块资源＋模块主题＋宿主配置快照），
    // 不碰宿主 Resources，不依赖 injectInto。逐项独立失败，结束汇总报数。
    // =========================================================================

    /** 样式契约映射：涟漪背景目标（每 View 独立实例，见回填体）。 */
    static final int[] RIPPLE_VIEW_IDS = {
            R.id.exchange, R.id.browse_mode_btn, R.id.info_flow_mode_btn,
            R.id.remove_mode_btn, R.id.modify_mode_btn,
            R.id.block, R.id.block_similar, R.id.magnifier, R.id.preview,
            R.id.modify, R.id.modify_preview, R.id.undo,
            R.id.Up, R.id.Down
    };
    /** 样式契约映射：{viewId, drawableRes}。 */
    static final int[][] SRC_BACKFILLS = {
            {R.id.exchange, R.drawable.ic_exchange_side},
            {R.id.block, R.drawable.ic_block},
            {R.id.block_similar, R.drawable.ic_block_similar},
            {R.id.magnifier, R.drawable.ic_magnifier},
            {R.id.undo, R.drawable.ic_undo},
            {R.id.Up, R.drawable.up},
            {R.id.Down, R.drawable.down},
            {R.id.modify, R.drawable.ic_modify},
            {R.id.preview, R.drawable.ic_preview},
            {R.id.modify_preview, R.drawable.ic_preview},
    };
    /** 样式契约映射：{viewId, stringRes}。 */
    static final int[][] TEXT_BACKFILLS = {
            {R.id.remove_mode_btn, R.string.mode_remove},
            {R.id.modify_mode_btn, R.string.mode_modify},
            {R.id.info_flow_mode_btn, R.string.mode_info_flow_off},
            {R.id.browse_mode_btn, R.string.mode_browse_off},
    };
    /** 样式契约映射：宿主自取自身框架图标的目标。 */
    static final int[] HOST_FRAMEWORK_SRC_IDS = {};
    /** Tooltip/content-description resources are restored independently. */
    private static final int[][] ACCESSIBILITY_BACKFILLS = {
            {R.id.block, R.string.accessibility_block},
            {R.id.block_similar, R.string.accessibility_block_similar},
            {R.id.magnifier, R.string.accessibility_magnifier},
            {R.id.preview, R.string.accessibility_preview},
            {R.id.modify, R.string.accessibility_modify},
            {R.id.modify_preview, R.string.accessibility_modify_preview},
            {R.id.undo, R.string.accessibility_undo},
            {R.id.exchange, R.string.accessibility_exchange},
            {R.id.browse_mode_btn, R.string.accessibility_browse_mode},
            {R.id.Up, R.string.accessibility_up},
            {R.id.Down, R.string.accessibility_down},
    };

    private enum PatchResult {
        APPLIED, ALREADY_PRESENT, OPTIONAL_SKIPPED, MISSING_REQUIRED, FAILED
    }

    /**
     * Counts each declared style/accessibility patch operation; expected is
     * not a count of every visual resource present in the toolbar.
     */
    private static final class StyleStats {
        int expected;
        int applied;
        int alreadyPresent;
        int optionalSkipped;
        int missingRequired;
        int failed;

        void record(PatchResult result) {
            expected++;
            switch (result) {
                case APPLIED: applied++; break;
                case ALREADY_PRESENT: alreadyPresent++; break;
                case OPTIONAL_SKIPPED: optionalSkipped++; break;
                case MISSING_REQUIRED: missingRequired++; break;
                case FAILED: failed++; break;
                default: break;
            }
        }

        boolean hasFailure() {
            return missingRequired > 0 || failed > 0;
        }
    }

    /**
     * 程序化回填布局内 @null 化的背景/图标/文字/颜色，无条件调用。
     *
     * @param activity  宿主 Activity（仅用于取宿主自身框架图标与日志定位）
     * @param uiContext 本次 show 的渲染上下文（模块资源/主题/配置快照三权归属）
     * @param panelView 已 inflate 的面板根视图
     */
    private static void patchModuleResources(Activity activity,
            GmResources.UiContext uiContext, View panelView) {
        if (panelView == null || uiContext == null) return;
        final android.content.res.Resources uiRes = uiContext.getResources();
        StyleStats stats = new StyleStats();
        try {
            // ── 主工具栏背景 rounded_bg_full ──
            // 布局: panel_view(FrameLayout) > top_content(LinearLayout) > toolbar_column
            View topContent = panelView.findViewById(R.id.top_content);
            View toolbarColumn = topContent instanceof ViewGroup
                    && ((ViewGroup) topContent).getChildCount() > 0
                    ? ((ViewGroup) topContent).getChildAt(0) : null;
            if (toolbarColumn == null) {
                stats.record(PatchResult.MISSING_REQUIRED);
            } else if (toolbarColumn.getBackground() != null) {
                stats.record(PatchResult.ALREADY_PRESENT);
            } else {
                try {
                    toolbarColumn.setBackground(uiRes.getDrawable(
                            R.drawable.toolbar_card_bg, uiContext.getContext().getTheme()));
                    toolbarColumn.setElevation(10f * uiContext.getContext().getResources()
                            .getDisplayMetrics().density);
                    stats.record(PatchResult.APPLIED);
                } catch (Exception e) {
                    stats.record(PatchResult.FAILED);
                    Logger.d(TAG, "toolbar background fallback failed", e);
                }
            }

            // ── 按钮背景 ripple（每 View 独立实例：RippleDrawable 有状态，
            // 共享同一实例会导致跨按钮状态串扰）──
            // 颜色权威：GmPanelTheme.colorControlHighlight（中性灰），与宿主主题无关；
            // 改涟漪色只改主题一处，勿改 XML 颜色。
            for (int id : RIPPLE_VIEW_IDS) {
                View v = panelView.findViewById(id);
                if (v == null) {
                    stats.record(PatchResult.MISSING_REQUIRED);
                    continue;
                }
                if (v.getBackground() != null) {
                    stats.record(PatchResult.ALREADY_PRESENT);
                    continue;
                }
                try {
                    android.graphics.drawable.Drawable ripple =
                            uiRes.getDrawable(R.drawable.btn_gm_neutral,
                                    uiContext.getContext().getTheme());
                    if (ripple.getConstantState() != null) {
                        ripple = ripple.getConstantState().newDrawable(
                                uiRes, uiContext.getContext().getTheme());
                    }
                    v.setBackground(ripple);
                    stats.record(PatchResult.APPLIED);
                } catch (Exception e) {
                    stats.record(PatchResult.FAILED);
                    Logger.d(TAG, "toolbar resource fallback failed", e);
                }
            }

            // ── ImageButton src drawable ──
            for (int[] entry : SRC_BACKFILLS) {
                stats.record(patchImageButtonSrc(uiContext, panelView, entry[0], entry[1]));
            }

            // ── 图标按钮统一着色：主色灰，与浅色卡片背景对比清晰 ──
            android.content.res.ColorStateList iconTint =
                    android.content.res.ColorStateList.valueOf(0xFF5F6672);
            for (int[] entry : SRC_BACKFILLS) {
                View v = panelView.findViewById(entry[0]);
                if (v instanceof android.widget.ImageButton) {
                    ((android.widget.ImageButton) v).setImageTintList(iconTint);
                }
            }

            // ── 框架图标 preview/modify_preview（宿主自取自身框架图，必然可用）──
            if (activity != null) {
                try {
                    android.graphics.drawable.Drawable previewIcon = activity.getResources()
                            .getDrawable(android.R.drawable.ic_menu_view, activity.getTheme());
                    for (int id : HOST_FRAMEWORK_SRC_IDS) {
                        View v = panelView.findViewById(id);
                        if (!(v instanceof ImageButton)) {
                            stats.record(PatchResult.MISSING_REQUIRED);
                        } else if (previewIcon == null) {
                            stats.record(PatchResult.OPTIONAL_SKIPPED);
                        } else {
                            ImageButton ib = (ImageButton) v;
                            if (ib.getDrawable() != null) {
                                stats.record(PatchResult.ALREADY_PRESENT);
                            } else {
                                try {
                                    if (previewIcon.getConstantState() != null) {
                                        ib.setImageDrawable(previewIcon.getConstantState()
                                                .newDrawable(activity.getResources(),
                                                        activity.getTheme()));
                                    } else {
                                        ib.setImageDrawable(previewIcon);
                                    }
                                    stats.record(PatchResult.APPLIED);
                                } catch (Exception e) {
                                    stats.record(PatchResult.FAILED);
                                    Logger.d(TAG, "host toolbar icon fallback failed", e);
                                }
                            }
                        }
                    }
                } catch (Exception e) {
                    for (int ignored : HOST_FRAMEWORK_SRC_IDS) {
                        stats.record(PatchResult.FAILED);
                    }
                    Logger.d(TAG, "toolbar resource fallback failed", e);
                }
            } else {
                for (int ignored : HOST_FRAMEWORK_SRC_IDS) {
                    stats.record(PatchResult.OPTIONAL_SKIPPED);
                }
            }

            // ── TextView text（空或 "@id" 占位符才覆盖）──
            for (int[] entry : TEXT_BACKFILLS) {
                stats.record(patchTextViewText(uiRes, panelView, entry[0], entry[1]));
            }

            // ── 信息流按钮文字颜色（布局内已摘除，失败保留主题默认）──
            try {
                View infoFlowBtn = panelView.findViewById(R.id.info_flow_mode_btn);
                if (!(infoFlowBtn instanceof TextView)) {
                    stats.record(PatchResult.MISSING_REQUIRED);
                } else {
                    ((TextView) infoFlowBtn).setTextColor(
                            uiRes.getColorStateList(R.color.info_flow_btn_text,
                                    uiContext.getContext().getTheme()));
                    stats.record(PatchResult.APPLIED);
                }
            } catch (Exception e) {
                stats.record(PatchResult.FAILED);
                Logger.d(TAG, "toolbar resource fallback failed", e);
            }

            // ── 模式按钮初始样式：灰底，稍后由 updateModeButtonStyles 按状态切换 ──
            applyModeButtonBackground(uiContext, panelView, R.id.browse_mode_btn, false);
            applyModeButtonBackground(uiContext, panelView, R.id.info_flow_mode_btn, false);
            applyModeButtonBackground(uiContext, panelView, R.id.remove_mode_btn, false);
            applyModeButtonBackground(uiContext, panelView, R.id.modify_mode_btn, false);

            // ── Tooltip / ContentDescription：每个契约项独立统计 ──
            for (int[] entry : ACCESSIBILITY_BACKFILLS) {
                stats.record(patchAccessibility(uiRes, panelView, entry[0], entry[1]));
            }
        } catch (Exception e) {
            stats.record(PatchResult.FAILED);
            Logger.d(TAG, "toolbar style pass failed", e);
        } finally {
            String summary = "toolbar style complete"
                    + " source=" + (uiContext.isFallback()
                            ? "CONFIGURED_ASSET_FALLBACK" : "PACKAGE")
                    + " orientation=" + formatConfigurationOrientation(
                            uiContext.getConfigurationSnapshot())
                    + " toolbarOrientation=" + formatToolbarOrientation(
                            resolveToolbarOrientation(panelView))
                    + " expected=" + stats.expected
                    + " applied=" + stats.applied
                    + " alreadyPresent=" + stats.alreadyPresent
                    + " optionalSkipped=" + stats.optionalSkipped
                    + " missingRequired=" + stats.missingRequired
                    + " failed=" + stats.failed;
            if (stats.hasFailure()) Logger.w(TAG, summary);
            else Logger.i(TAG, summary);
        }
    }

    /** 模式按钮背景：选中蓝底白字，未选中灰底深字。 */
    private static void applyModeButtonBackground(GmResources.UiContext uiContext,
            View panelView, int viewId, boolean active) {
        View v = panelView.findViewById(viewId);
        if (!(v instanceof TextView)) return;
        TextView tv = (TextView) v;
        try {
            tv.setBackground(uiRes(uiContext).getDrawable(
                    active ? R.drawable.toolbar_mode_active : R.drawable.toolbar_mode_normal,
                    uiContext.getContext().getTheme()));
        } catch (Throwable ignored) { }
        tv.setTextColor(active ? 0xFFFFFFFF : 0xFF3C4043);
    }

    private static android.content.res.Resources uiRes(GmResources.UiContext uiContext) {
        return uiContext.getResources();
    }

    /** 子菜单展开淡入动画：避免按钮瞬间堆叠，视觉更平滑。 */
    private static void animateMenuIn(View menu) {
        if (menu == null) return;
        menu.setAlpha(0f);
        menu.setTranslationY(-6f);
        menu.animate().alpha(1f).translationY(0f).setDuration(180)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.2f)).start();
    }

    /** 按当前状态刷新四个模式按钮的选中样式。 */
    private void updateModeButtonStyles() {
        View panel = mPanelView;
        if (panel == null || mUiContext == null) return;
        applyModeButtonBackground(mUiContext, panel, R.id.browse_mode_btn, mBrowsingMode);
        applyModeButtonBackground(mUiContext, panel, R.id.info_flow_mode_btn, mInfoFlowMode);
        applyModeButtonBackground(mUiContext, panel, R.id.remove_mode_btn,
                panel.findViewById(R.id.remove_menu) != null
                        && panel.findViewById(R.id.remove_menu).getVisibility() == View.VISIBLE);
        applyModeButtonBackground(mUiContext, panel, R.id.modify_mode_btn,
                panel.findViewById(R.id.modify_menu) != null
                        && panel.findViewById(R.id.modify_menu).getVisibility() == View.VISIBLE);
    }

    private static PatchResult patchImageButtonSrc(GmResources.UiContext uiContext,
            View panelView, int viewId, int drawableResId) {
        View v = panelView.findViewById(viewId);
        if (!(v instanceof ImageButton)) return PatchResult.MISSING_REQUIRED;
        ImageButton ib = (ImageButton) v;
        if (ib.getDrawable() != null) return PatchResult.ALREADY_PRESENT;
        try {
            android.graphics.drawable.Drawable d = uiContext.getResources()
                    .getDrawable(drawableResId, uiContext.getContext().getTheme());
            if (d == null) return PatchResult.FAILED;
            ib.setImageDrawable(d);
            return PatchResult.APPLIED;
        } catch (Exception e) {
            Logger.d(TAG, "toolbar resource fallback failed", e);
            return PatchResult.FAILED;
        }
    }

    /** Empty or numeric @-placeholders are replaced from the current UiContext. */
    private static PatchResult patchTextViewText(android.content.res.Resources uiRes,
            View panelView, int viewId, int stringResId) {
        View v = panelView.findViewById(viewId);
        if (!(v instanceof TextView)) return PatchResult.MISSING_REQUIRED;
        TextView tv = (TextView) v;
        if (!isMissingText(tv.getText())) return PatchResult.ALREADY_PRESENT;
        try {
            CharSequence text = uiRes.getText(stringResId);
            if (text == null) return PatchResult.FAILED;
            tv.setText(text);
            return PatchResult.APPLIED;
        } catch (Exception e) {
            Logger.d(TAG, "toolbar resource fallback failed", e);
            return PatchResult.FAILED;
        }
    }

    private static PatchResult patchAccessibility(android.content.res.Resources uiRes,
            View panelView, int viewId, int stringResId) {
        View view = panelView.findViewById(viewId);
        if (view == null) return PatchResult.MISSING_REQUIRED;
        try {
            CharSequence text = uiRes.getText(stringResId);
            if (text == null) return PatchResult.FAILED;
            // The existing value is only a statistic: the module value is still
            // assigned so accessibility follows the current UiContext contract.
            boolean alreadyPresent = !isMissingText(view.getContentDescription());
            view.setContentDescription(text);
            TooltipCompat.setTooltipText(view, text);
            return alreadyPresent ? PatchResult.ALREADY_PRESENT : PatchResult.APPLIED;
        } catch (Exception e) {
            Logger.d(TAG, "toolbar accessibility fallback failed", e);
            return PatchResult.FAILED;
        }
    }

    private static int resolveToolbarOrientation(View panelView) {
        if (panelView == null) return -1;
        View topContent = panelView.findViewById(R.id.top_content);
        if (!(topContent instanceof ViewGroup)) return -1;
        ViewGroup group = (ViewGroup) topContent;
        if (group.getChildCount() == 0) return -1;
        View toolbar = group.getChildAt(0);
        return toolbar instanceof LinearLayout
                ? ((LinearLayout) toolbar).getOrientation() : -1;
    }

    private static String formatConfigurationOrientation(
            ActivityConfigurationSnapshot snapshot) {
        if (snapshot == null) return "UNKNOWN";
        switch (snapshot.getOrientation()) {
            case Configuration.ORIENTATION_PORTRAIT:
                return "PORTRAIT";
            case Configuration.ORIENTATION_LANDSCAPE:
                return "LANDSCAPE";
            default:
                return "UNKNOWN";
        }
    }

    private static String formatToolbarOrientation(int orientation) {
        if (orientation == LinearLayout.VERTICAL) return "VERTICAL";
        if (orientation == LinearLayout.HORIZONTAL) return "HORIZONTAL";
        return "UNKNOWN";
    }

    /**
     * MIUI 下解析失败的字符串不会留空，而是被填成 "@&lt;resId&gt;" 占位符
     *（如移除模式按钮显示 "@-1793982322"），同样视为缺失予以覆盖。
     */
    static boolean isMissingText(CharSequence text) {
        if (text == null || text.length() == 0) return true;
        CharSequence raw = text;
        if (raw == null || raw.length() < 2 || raw.charAt(0) != '@') return false;
        try {
            Long.parseLong(raw.subSequence(1, raw.length()).toString());
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
