package com.kaisar.xposed.godmode.editor.panel;

import android.view.View;
import android.widget.SeekBar;

import com.kaisar.xposed.godmode.editor.overlay.MaskView;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * SeekBar 事件处理器 — 从 KeyInterceptor 提取的独立 SeekBar 交互逻辑。
 * <p>
 * 负责在节点选择器面板的 SeekBar 滑动时更新遮罩层和视图选中索引。
 */
public final class SeekBarHandler implements SeekBar.OnSeekBarChangeListener {

    private final NodeSelectorPanel mNodePanel;
    private final PropertyEditorPanel mPropertyEditor;

    public SeekBarHandler(NodeSelectorPanel nodePanel, PropertyEditorPanel propertyEditor) {
        this.mNodePanel = nodePanel;
        this.mPropertyEditor = propertyEditor;
    }

    @Override
    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        if (mPropertyEditor.isShowing()) return;
        List<WeakReference<View>> viewNodes = mNodePanel.getViewNodes();
        MaskView maskView = mNodePanel.getMaskView();
        if (viewNodes != null && progress < viewNodes.size()) {
            mNodePanel.setCurrentIndexSilent(progress);
            if (fromUser) {
                mNodePanel.setHasUserSelection(true);
                mNodePanel.markUserSelectionChanged();
            }
            View view = viewNodes.get(mNodePanel.getCurrentIndex()).get();
            if (view != null && maskView != null) {
                // 遮罩颜色（含 RecyclerView 可重复规则橙色）与边框高亮统一由面板按选中项刷新。
                mNodePanel.refreshMaskToSelection();
            }
        }
    }

    @Override
    public void onStartTrackingTouch(SeekBar seekBar) {
        View panelView = mNodePanel.getPanelView();
        if (panelView != null) panelView.setAlpha(0.2f);
    }

    @Override
    public void onStopTrackingTouch(SeekBar seekBar) {
        View panelView = mNodePanel.getPanelView();
        if (panelView != null) panelView.setAlpha(1f);
    }
}
