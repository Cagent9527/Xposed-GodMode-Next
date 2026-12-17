package com.kaisar.xposed.godmode.inject;

import android.text.TextUtils;

import com.kaisar.xposed.godmode.R;
import com.kaisar.xposed.godmode.engine.Property;
import com.kaisar.xposed.godmode.engine.event.EventBus;
import com.kaisar.xposed.godmode.engine.util.Logger;
import com.kaisar.xposed.godmode.editor.EditorOrchestrator;
import com.kaisar.xposed.godmode.editor.RuleEditorClient;
import com.kaisar.xposed.godmode.platform.xposed.XposedContextBaseAccessor;
import com.kaisar.xposed.godmode.util.BlockListChecker;
import com.kaisar.xposed.godmode.util.ViewUtils;

/**
 * GodMode 的加载路由（libxposed API 102 现代模块入口由 {@link LibXposedModule} 驱动）。
 * <p>
 * 路由规则：
 * <ul>
 *   <li>system_server 启动回调 → 委托给 {@link ServiceBootstrapper} 注入系统服务</li>
 *   <li>普通应用首包主进程 → 委托给 {@link AppInjector} 注入目标进程</li>
 * </ul>
 */
public final class ModuleBootstrap {

    private static final String TAG = "ModuleBootstrap";

    static {
        // Keep the Xposed fallback at the composition root; generic View helpers remain free of
        // direct Xposed imports and can use the public Android accessor in JVM tests.
        ViewUtils.setContextBaseAccessor(new XposedContextBaseAccessor());
    }

    // ===== 静态开关和编辑器 =====
    private final static Property<Boolean> switchProp = new Property<>(false);
    private static final EventBus sEventBus = EventBus.getDefault();
    private static final EditorOrchestrator sEditorOrchestrator = new EditorOrchestrator(switchProp, RuleEditorClient.getInstance());

    // ===== 运行时状态 =====
    private static volatile String sPackageName;
    private static volatile State sState = State.UNKNOWN;

    private enum State { UNKNOWN, ALLOWED, BLOCKED }

    // ===== 静态 getter =====

    /** 获取编辑器开关属性 */
    public static Property<Boolean> getSwitchProp() { return switchProp; }

    /** 查询编辑器开关状态 */
    public static boolean isSwitchEnabled() { return switchProp.get(); }

    /** 获取编辑器编排器实例 */
    public static EditorOrchestrator getEditorOrchestrator() { return sEditorOrchestrator; }

    /** 获取当前应用包名（可能为 null） */
    public static String getPackageName() {
        return sPackageName;
    }

    /** 获取 EventBus 实例 */
    public static EventBus getEventBus() { return sEventBus; }

    // =========================================================================
    // libxposed 102 回调路由
    // =========================================================================

    /** 系统服务启动回调（等价旧 android 包 handleLoadPackage）。 */
    public static void handleSystemServerStarting() {
        if (R.string.res_inject_success >>> 24 == 0x7f) {
            Logger.e(TAG, "package id must NOT be 0x7f, reject loading...");
            return;
        }
        sPackageName = "android";
        Logger.i(TAG, "injecting RuleServiceServer into system_server");
        ServiceBootstrapper.bootstrap();
    }

    /** 应用包加载回调（仅首包主进程生效）。 */
    public static void handlePackageLoaded(String packageName, String processName, ClassLoader classLoader) {
        if (R.string.res_inject_success >>> 24 == 0x7f) {
            Logger.e(TAG, "package id must NOT be 0x7f, reject loading...");
            return;
        }
        if (TextUtils.isEmpty(packageName)) return;
        if (!TextUtils.equals(packageName, processName)) {
            Logger.d(TAG, "skip non-main process: pkg=" + packageName
                    + " process=" + processName);
            return;
        }
        if (BlockListChecker.isBlocked(packageName)) {
            Logger.d(TAG, "skip blocked package before hooks: " + packageName);
            return;
        }
        sPackageName = packageName;
        new AppInjector().inject(packageName);
    }

    // =========================================================================
    // 状态管理 — 通知编辑模式变更和规则变更
    // =========================================================================

    public static void notifyEditModeChanged(boolean enable) {
        if (sPackageName == null) {
            Logger.w(TAG, "edit mode change ignored: package not ready");
            return;
        }
        if (sState == State.UNKNOWN) {
            sState = BlockListChecker.isBlocked(sPackageName)
                    ? State.BLOCKED : State.ALLOWED;
        }
        Logger.i(TAG, "edit mode " + enable + " state=" + sState
                + " pkg=" + sPackageName);
        if (sState == State.ALLOWED) {
            switchProp.set(enable);
        }
        HookRegistry.setEditorEnabled(sState == State.ALLOWED && enable);
        sEditorOrchestrator.setDisplay(enable);
    }
}
