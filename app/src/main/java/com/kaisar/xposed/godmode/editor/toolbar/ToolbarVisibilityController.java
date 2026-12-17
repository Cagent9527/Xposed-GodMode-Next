package com.kaisar.xposed.godmode.editor.toolbar;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.kaisar.xposed.godmode.R;
import com.kaisar.xposed.godmode.editor.IRuleEditor;

import java.util.Set;

public final class ToolbarVisibilityController {

    private ToolbarVisibilityController() {
    }

    /**
     * 将工具栏可见性偏好应用到节点选择面板。
     * 在面板 View 创建完毕后调用。
     */
    public static void apply(View panel, String hostPackageName, IRuleEditor ruleEditor) {
        if (panel == null || hostPackageName == null || hostPackageName.length() == 0
                || ruleEditor == null) return;

        Set<String> hiddenItems = ToolbarPrefsManager.parseHiddenItems(
                ruleEditor.getToolbarHiddenItems(hostPackageName));

        if (hiddenItems.contains("pref_show_remove_mode")) {
            hideView(panel, R.id.remove_mode_toggle);
            hideView(panel, R.id.remove_menu);
        }
        if (hiddenItems.contains("pref_show_modify_mode")) {
            hideView(panel, R.id.modify_mode_toggle);
            hideView(panel, R.id.modify_menu);
        }
        if (hiddenItems.contains("pref_show_info_flow_mode")) {
            hideView(panel, R.id.info_flow_mode_toggle);
        }
        applyAppearance(panel, hiddenItems);
    }

    /** toolbar_scale= / toolbar_alpha= / toolbar_side=left 三个 token 控制工具条外观。 */
    private static void applyAppearance(View panel, Set<String> tokens) {
        float scale = 1f;
        float alpha = 1f;
        boolean leftSide = false;
        for (String token : tokens) {
            if (token == null) continue;
            try {
                if (token.startsWith("toolbar_scale=")) {
                    scale = clamp(Float.parseFloat(token.substring("toolbar_scale=".length())), 0.6f, 1.4f);
                } else if (token.startsWith("toolbar_alpha=")) {
                    alpha = clamp(Float.parseFloat(token.substring("toolbar_alpha=".length())), 0.3f, 1f);
                } else if (token.equals("toolbar_side=left")) {
                    leftSide = true;
                }
            } catch (NumberFormatException ignored) {
                // 非法数值沿用默认
            }
        }
        if (scale == 1f && alpha == 1f && !leftSide) return;
        View topContent = panel.findViewById(R.id.top_content);
        if (topContent == null) return;
        int targetGravity = (leftSide ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL;
        ViewGroup.LayoutParams lp = topContent.getLayoutParams();
        if (lp instanceof FrameLayout.LayoutParams) {
            ((FrameLayout.LayoutParams) lp).gravity = targetGravity;
            topContent.setLayoutParams(lp);
        }
        // 同步切换左右让位方向：贴左时默认不留右侧 padding，贴右时留出右侧让位空间
        int basePx = Math.round(4 * panel.getResources().getDisplayMetrics().density);
        int endPx = leftSide
                ? basePx
                : Math.round(8 * panel.getResources().getDisplayMetrics().density);
        if (leftSide) {
            topContent.setPadding(basePx, basePx, basePx, basePx);
        } else {
            topContent.setPadding(basePx, basePx, endPx, basePx);
        }
        final float finalScale = scale;
        final float finalAlpha = alpha;
        final boolean finalLeft = leftSide;
        topContent.post(() -> {
            if (!(topContent instanceof ViewGroup)) return;
            ViewGroup group = (ViewGroup) topContent;
            if (group.getChildCount() == 0) return;
            View column = group.getChildAt(0);
            column.setPivotX(finalLeft ? 0f : column.getWidth());
            column.setPivotY(column.getHeight() / 2f);
            column.setScaleX(finalScale);
            column.setScaleY(finalScale);
            column.setAlpha(finalAlpha);
        });
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void hideView(View parent, int viewId) {
        View view = parent.findViewById(viewId);
        if (view != null) {
            view.setVisibility(View.GONE);
        }
    }
}
