package com.kaisar.xposed.godmode.ipc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.kaisar.xposed.godmode.engine.util.Logger;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * libxposed 102 现代模块作用域客户端。
 *
 * <p>只有 APK 含 META-INF/xposed/java_init.list 的现代模块，LSPosed 才会在模块 uid
 * 启动时把 IXposedService binder 下发到 {@code <packageName>.XposedService} provider
 * （由 io.github.libxposed:service 提供）。收到后本类即可：
 * getScope() 读取真实作用域、requestScope() 弹出「允许/拒绝/不再询问」系统通知申请作用域、
 * removeScope() 移除授权。</p>
 */
public final class LibXposedScope {

    private static final String TAG = "LibXposedScope";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final CopyOnWriteArraySet<Runnable> sListeners = new CopyOnWriteArraySet<>();
    private static volatile XposedService sService;
    private static volatile Set<String> sScope = Collections.emptySet();
    private static volatile boolean sInstalled;

    private LibXposedScope() {
    }

    public static void install(Context context) {
        if (sInstalled) return;
        sInstalled = true;
        try {
            XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
                @Override
                public void onServiceBind(@NonNull XposedService service) {
                    sService = service;
                    Logger.i(TAG, "XposedService bound");
                    refresh();
                }

                @Override
                public void onServiceDied(@NonNull XposedService service) {
                    if (sService == service) sService = null;
                    Logger.w(TAG, "XposedService died");
                }
            });
        } catch (Throwable t) {
            Logger.w(TAG, "install XposedServiceHelper failed", t);
        }
    }

    public static boolean isReady() {
        return sService != null;
    }

    @NonNull
    public static Set<String> getScope() {
        return sScope;
    }

    /** 连接时返回 "框架名 版本 (API n)"，未连接返回 null。 */
    @Nullable
    public static String frameworkSummary() {
        XposedService service = sService;
        if (service == null) return null;
        try {
            return service.getFrameworkName() + " " + service.getFrameworkVersion()
                    + " (API " + service.getApiVersion() + ")";
        } catch (Throwable t) {
            Logger.w(TAG, "frameworkSummary failed", t);
            return null;
        }
    }

    public static void addListener(@NonNull Runnable listener) {
        sListeners.add(listener);
    }

    public static void removeListener(@NonNull Runnable listener) {
        sListeners.remove(listener);
    }

    /** 同步刷新作用域缓存；返回刷新后的集合（未连接时返回旧值）。 */
    @NonNull
    public static Set<String> refresh() {
        XposedService service = sService;
        if (service == null) return sScope;
        try {
            List<String> scope = service.getScope();
            Set<String> next = ConcurrentHashMap.newKeySet();
            if (scope != null) next.addAll(scope);
            sScope = Collections.unmodifiableSet(next);
        } catch (Throwable t) {
            Logger.w(TAG, "getScope failed", t);
        }
        notifyChanged();
        return sScope;
    }

    /** 通过 IXposedService.requestScope 触发 LSPosed「允许/拒绝/不再询问」通知。 */
    public static void requestScope(@NonNull String packageName,
                                    @Nullable XposedService.OnScopeEventListener callback) {
        XposedService service = sService;
        if (service == null) {
            if (callback != null) callback.onScopeRequestFailed("XposedService 未连接");
            return;
        }
        try {
            service.requestScope(Collections.singletonList(packageName),
                    new XposedService.OnScopeEventListener() {
                        @Override
                        public void onScopeRequestApproved(@NonNull List<String> approved) {
                            refresh();
                            if (callback != null) callback.onScopeRequestApproved(approved);
                        }

                        @Override
                        public void onScopeRequestFailed(@NonNull String message) {
                            if (callback != null) callback.onScopeRequestFailed(message);
                        }
                    });
        } catch (Throwable t) {
            Logger.w(TAG, "requestScope failed pkg=" + packageName, t);
            if (callback != null) callback.onScopeRequestFailed(String.valueOf(t.getMessage()));
        }
    }

    private static void notifyChanged() {
        MAIN.post(() -> {
            for (Runnable listener : sListeners) {
                try {
                    listener.run();
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
