package com.kaisar.xposed.godmode.inject.hooks;

import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import com.kaisar.xposed.godmode.engine.util.GmConstants;
import com.kaisar.xposed.godmode.engine.util.Logger;
import com.kaisar.xposed.godmode.orchestrator.RuleLifecycleManager;
import com.kaisar.xposed.godmode.util.FloatingWindowRegistry;

import com.kaisar.xservicemanager.xposed.XC_MethodHook;
import com.kaisar.xservicemanager.xposed.XposedHelpers;

import java.lang.reflect.Method;

/**
 * 独立窗口（悬浮窗 / Dialog / PopupWindow）Hook — 捕获通过 WindowManager 添加的
 * 非 Activity 主窗口根视图，登记到 {@link FloatingWindowRegistry} 并交由
 * {@link RuleLifecycleManager} 应用悬浮窗作用域规则。
 */
public final class WindowHooks {

    private static final String TAG = "WindowHooks";

    private WindowHooks() {
    }

    /** 安装 WindowManagerImpl.addView 的全部重载钩子。 */
    public static void install() throws Throwable {
        Class<?> wmImpl = XposedHelpers.findClass("android.view.WindowManagerImpl",
                ClassLoader.getSystemClassLoader());
        boolean hooked = false;
        for (Method method : wmImpl.getDeclaredMethods()) {
            if (!"addView".equals(method.getName())) continue;
            Class<?>[] types = method.getParameterTypes();
            if (types.length < 2 || types[0] != View.class
                    || types[1] != ViewGroup.LayoutParams.class) {
                continue;
            }
            Object[] args = new Object[types.length + 1];
            System.arraycopy(types, 0, args, 0, types.length);
            args[types.length] = new AddViewHook();
            XposedHelpers.findAndHookMethod(wmImpl, "addView", args);
            hooked = true;
        }
        if (!hooked) {
            throw new NoSuchMethodException("WindowManagerImpl.addView");
        }
        Logger.i(TAG, "WindowManagerImpl.addView hooked");
    }

    private static final class AddViewHook extends XC_MethodHook {
        @Override
        protected void afterHookedMethod(MethodHookParam param) {
            try {
                if (param.args == null || param.args.length < 2) return;
                if (!(param.args[0] instanceof View)) return;
                if (!(param.args[1] instanceof WindowManager.LayoutParams)) return;
                View view = (View) param.args[0];
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) param.args[1];
                // 跳过 Activity 主窗口（其生命周期由 Activity 钩子管理）
                if (lp.type == WindowManager.LayoutParams.TYPE_BASE_APPLICATION) return;
                if (GmConstants.TAG_GM_CMP.equals(view.getTag())) return;
                FloatingWindowRegistry.registerRoot(view, lp.type);
                RuleLifecycleManager.getInstance().onFloatingWindowAdded(view);
            } catch (Throwable failure) {
                Logger.w(TAG, "window addView hook failed", failure);
            }
        }
    }
}
