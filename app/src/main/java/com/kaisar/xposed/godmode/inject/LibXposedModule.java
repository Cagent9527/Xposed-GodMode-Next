package com.kaisar.xposed.godmode.inject;

import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;

import androidx.annotation.NonNull;

import com.kaisar.xposed.godmode.engine.util.Logger;
import com.kaisar.xposed.godmode.util.ModuleResources;
import com.kaisar.xservicemanager.xposed.XposedBridge;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * libxposed API 102 现代模块入口（META-INF/xposed/java_init.list）。
 *
 * <p>所有 Hook 均经 {@link XposedBridge}（XposedInterface.hook().intercept()）注册，
 * 不再依赖任何 {@code de.robv.android.xposed} 旧类；现代模块的类加载器不提供旧 API。</p>
 */
public final class LibXposedModule extends XposedModule {

    private static final String TAG = "LibXposedModule";

    private static volatile String sProcessName = "";

    public LibXposedModule() {
        super();
    }

    @Override
    public void onModuleLoaded(@NonNull XposedModuleInterface.ModuleLoadedParam param) {
        sProcessName = param.getProcessName();
        XposedBridge.install(this);
        initModuleResources();
        Logger.i(TAG, "module loaded process=" + sProcessName
                + " systemServer=" + param.isSystemServer());
    }

    @Override
    public void onSystemServerStarting(@NonNull XposedModuleInterface.SystemServerStartingParam param) {
        Logger.i(TAG, "onSystemServerStarting");
        try {
            ModuleBootstrap.handleSystemServerStarting();
        } catch (Throwable t) {
            Logger.e(TAG, "system server dispatch failed", t);
        }
    }

    @Override
    public void onPackageLoaded(@NonNull XposedModuleInterface.PackageLoadedParam param) {
        if (!param.isFirstPackage()) return;
        try {
            ModuleBootstrap.handlePackageLoaded(
                    param.getPackageName(), sProcessName, param.getDefaultClassLoader());
        } catch (Throwable t) {
            Logger.e(TAG, "package dispatch failed pkg=" + param.getPackageName(), t);
        }
    }

    private void initModuleResources() {
        try {
            ApplicationInfo info = getModuleApplicationInfo();
            String modulePath = info != null ? info.sourceDir : null;
            if (modulePath == null) {
                Logger.e(TAG, "module sourceDir unavailable");
                return;
            }
            Resources moduleRes = null;
            try {
                AssetManager am = AssetManager.class.getDeclaredConstructor().newInstance();
                Method addAssetPath = AssetManager.class.getDeclaredMethod("addAssetPath", String.class);
                addAssetPath.invoke(am, modulePath);
                moduleRes = new Resources(am, null, null);
            } catch (Exception e) {
                Logger.e(TAG, "failed to create module Resources via reflection", e);
            }
            ModuleResources.init(modulePath, moduleRes);
        } catch (Throwable t) {
            Logger.e(TAG, "initModuleResources failed", t);
        }
    }
}
