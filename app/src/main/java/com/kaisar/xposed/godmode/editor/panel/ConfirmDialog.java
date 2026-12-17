package com.kaisar.xposed.godmode.editor.panel;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.kaisar.xposed.godmode.R;
import com.kaisar.xposed.godmode.engine.util.GmConstants;
import com.kaisar.xposed.godmode.engine.util.Logger;
import com.kaisar.xposed.godmode.util.GmResources;

/**
 * 编辑器内自绘确认弹窗 — 模块渲染上下文 + Miuix 浅色卡片样式。
 * <p>
 * 不使用系统 AlertDialog：宿主主题会把按钮／文案污染成不可预期样式（实测正文变蓝色花体）。
 * 全部视图程序化构建并回填模块资源，与 panel_modify / panel_node_selector 同一套约定。
 * <p>
 * 所有子视图都必须打 {@link GmConstants#TAG_GM_CMP}，否则编辑模式的触摸 Hook
 * 会把弹窗上的点击当作“选择控件”吞掉，表现为按钮点不动。
 */
public final class ConfirmDialog {

    private static final String TAG = "ConfirmDialog";
    private static final int CARD_BG = 0xFFFFFFFF;
    private static final int TITLE_COLOR = 0xFF1B1B1F;
    private static final int MESSAGE_COLOR = 0xFF6B6F7A;
    private static final int PRIMARY_COLOR = 0xFF3482FF;
    private static final int PRIMARY_TEXT = 0xFFFFFFFF;
    private static final int SECONDARY_BG = 0xFFF1F2F4;
    private static final int SECONDARY_TEXT = 0xFF3C4043;

    private ConfirmDialog() {
    }

    /** 显示确认弹窗。 */
    public static void show(Activity activity, String title, String message,
            String confirm, String cancel, Runnable onConfirm) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            GmResources.UiContext uiContext = GmResources.createUiContext(activity);
            final float density = uiContext.getContext().getResources().getDisplayMetrics().density;

            // 遮罩：拦截触控，所有子 View 打 GM 标记
            final FrameLayout scrim = new FrameLayout(uiContext.getContext());
            mark(scrim);
            scrim.setBackgroundColor(Color.parseColor("#72000000"));
            scrim.setClickable(true);
            scrim.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout card = new LinearLayout(uiContext.getContext());
            mark(card);
            card.setOrientation(LinearLayout.VERTICAL);
            int pad = Math.round(20 * density);
            card.setPadding(pad, pad, pad, pad);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(CARD_BG);
            cardBg.setCornerRadius(20f * density);
            card.setBackground(cardBg);
            card.setElevation(10f * density);
            int horizontalMargin = Math.round(24 * density);
            FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                    Math.round(300 * density), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            cardLp.leftMargin = horizontalMargin;
            cardLp.rightMargin = horizontalMargin;
            card.setLayoutParams(cardLp);

            // 标题
            TextView titleView = new TextView(uiContext.getContext());
            mark(titleView);
            titleView.setText(title);
            titleView.setTextColor(TITLE_COLOR);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            titleView.setTypeface(null, Typeface.BOLD);
            titleView.setGravity(Gravity.START);
            card.addView(titleView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // 正文
            TextView messageView = new TextView(uiContext.getContext());
            mark(messageView);
            messageView.setText(message);
            messageView.setTextColor(MESSAGE_COLOR);
            messageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            messageView.setLineSpacing(Math.round(3 * density), 1f);
            messageView.setGravity(Gravity.START);
            LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            msgLp.topMargin = Math.round(10 * density);
            card.addView(messageView, msgLp);

            // 按钮行
            LinearLayout buttons = new LinearLayout(uiContext.getContext());
            mark(buttons);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btnRowLp.topMargin = Math.round(20 * density);
            card.addView(buttons, btnRowLp);

            final Runnable dismiss = () -> {
                if (scrim.getParent() instanceof ViewGroup) {
                    ((ViewGroup) scrim.getParent()).removeView(scrim);
                }
            };

            TextView cancelButton = buildButton(uiContext, cancel,
                    SECONDARY_BG, SECONDARY_TEXT, density, false);
            cancelButton.setOnClickListener(v -> dismiss.run());
            LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                    0, Math.round(40 * density), 1f);
            cancelLp.rightMargin = Math.round(6 * density);
            buttons.addView(cancelButton, cancelLp);

            TextView confirmButton = buildButton(uiContext, confirm,
                    PRIMARY_COLOR, PRIMARY_TEXT, density, true);
            confirmButton.setOnClickListener(v -> {
                dismiss.run();
                if (onConfirm != null) onConfirm.run();
            });
            LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(
                    0, Math.round(40 * density), 1f);
            confirmLp.leftMargin = Math.round(6 * density);
            buttons.addView(confirmButton, confirmLp);

            scrim.addView(card);
            ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
            root.addView(scrim);
        } catch (Throwable failure) {
            Logger.w(TAG, "confirm dialog show failed", failure);
        }
    }

    private static TextView buildButton(GmResources.UiContext uiContext, String text,
            int bgColor, int textColor, float density, boolean primary) {
        TextView button = new TextView(uiContext.getContext());
        mark(button);
        button.setText(text);
        button.setTextColor(textColor);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setTypeface(null, primary ? Typeface.BOLD : Typeface.NORMAL);
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(20f * density);
        button.setBackground(bg);
        return button;
    }

    private static void mark(View view) {
        view.setTag(GmConstants.TAG_GM_CMP);
    }
}
