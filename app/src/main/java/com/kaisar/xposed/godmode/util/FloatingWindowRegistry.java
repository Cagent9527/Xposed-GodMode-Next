package com.kaisar.xposed.godmode.util;

import android.view.View;
import android.view.WindowManager;

import com.kaisar.xposed.godmode.engine.matcher.ViewTraversal;
import com.kaisar.xposed.godmode.engine.util.GmConstants;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * 悬浮窗（独立 Window）根视图登记表。
 * <p>
 * Activity 窗口由 RuleLifecycleManager 通过生命周期事件管理；通过 WindowManager 添加的
 * Dialog / PopupWindow / 系统悬浮窗等独立窗口没有 Activity 生命周期，需要由 WindowHooks
 * 在 addView 时登记根视图，供规则运行时与编辑器使用。
 * <p>
 * 全部持有弱引用，窗口销毁后自动释放，避免泄漏宿主视图。
 */
public final class FloatingWindowRegistry {

    private static final WeakHashMap<View, Integer> sRoots = new WeakHashMap<>();

    private FloatingWindowRegistry() {
    }

    /** 登记一个独立窗口根视图及其窗口类型。 */
    public static synchronized void registerRoot(View root, int windowType) {
        if (root == null) return;
        sRoots.put(root, windowType);
    }

    /** 取消登记。 */
    public static synchronized void unregisterRoot(View root) {
        if (root == null) return;
        sRoots.remove(root);
    }

    /** 查询视图所在独立窗口的根视图；不属于独立窗口时返回 null。 */
    public static View findRootFor(View view) {
        if (view == null) return null;
        View root = ViewTraversal.findTopParentView(view);
        if (root == null) return null;
        synchronized (FloatingWindowRegistry.class) {
            if (sRoots.containsKey(root)) return root;
        }
        return null;
    }

    /** 视图是否位于已登记的悬浮窗（独立 Window）内。 */
    public static boolean isInFloatingWindow(View view) {
        return findRootFor(view) != null;
    }

    /** 按窗口类型返回规则作用域 key（Dialog / Popup / 系统悬浮窗）。 */
    public static String scopeKeyForType(int windowType) {
        if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION
                || windowType == WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG) {
            return GmConstants.SCOPE_FLOATING_DIALOG;
        }
        if (windowType >= WindowManager.LayoutParams.FIRST_SUB_WINDOW
                && windowType <= WindowManager.LayoutParams.LAST_SUB_WINDOW) {
            return GmConstants.SCOPE_FLOATING_POPUP;
        }
        return GmConstants.SCOPE_FLOATING_OVERLAY;
    }

    /** 视图所在独立窗口的规则作用域 key；不在独立窗口时返回 null。 */
    public static String scopeKeyForView(View view) {
        View root = findRootFor(view);
        if (root == null) return null;
        return scopeKeyForType(getWindowType(root));
    }

    /** 当前仍存活且已附着的悬浮窗根视图列表。 */
    public static List<View> getActiveRoots() {
        List<WeakReference<View>> refs = new ArrayList<>();
        synchronized (FloatingWindowRegistry.class) {
            for (View root : sRoots.keySet()) {
                if (root != null) refs.add(new WeakReference<>(root));
            }
        }
        List<View> result = new ArrayList<>();
        for (WeakReference<View> ref : refs) {
            View root = ref.get();
            if (root != null && root.isAttachedToWindow()) {
                result.add(root);
            }
        }
        return result;
    }

    /** 指定窗口类型的独立窗口根视图列表（内部使用）。 */
    public static int getWindowType(View root) {
        if (root == null) return -1;
        synchronized (FloatingWindowRegistry.class) {
            Integer type = sRoots.get(root);
            return type == null ? -1 : type;
        }
    }
}
