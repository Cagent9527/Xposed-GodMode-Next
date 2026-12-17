package com.kaisar.xservicemanager.xposed;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import io.github.libxposed.api.XposedInterface;

/**
 * libxposed 102 模块上的 Hook 适配层：
 * 以 XposedInterface.hook(...).intercept(Hooker) 注册，保留 XC_MethodHook 风格回调。
 */
public final class XposedBridge {

    private static volatile XposedInterface sXposed;
    private static final List<XposedInterface.HookHandle> sHandles = new CopyOnWriteArrayList<>();

    private XposedBridge() {
    }

    /** 由现代模块入口在 onModuleLoaded 里把 XposedModule（XposedInterface）装进来。 */
    public static void install(XposedInterface xposed) {
        sXposed = xposed;
    }

    public static XposedInterface get() {
        XposedInterface xposed = sXposed;
        if (xposed == null) throw new IllegalStateException("libxposed framework not attached");
        return xposed;
    }

    public static XposedInterface.HookHandle findAndHookMethod(
            Class<?> clazz, String methodName, Object... parameterTypesAndCallback) {
        if (parameterTypesAndCallback == null || parameterTypesAndCallback.length == 0) {
            throw new IllegalArgumentException("callback is required");
        }
        Object last = parameterTypesAndCallback[parameterTypesAndCallback.length - 1];
        if (!(last instanceof XC_MethodHook)) {
            throw new IllegalArgumentException("callback must be an XC_MethodHook and be the last argument");
        }
        XC_MethodHook callback = (XC_MethodHook) last;
        Class<?>[] parameterTypes = new Class<?>[parameterTypesAndCallback.length - 1];
        for (int i = 0; i < parameterTypes.length; i++) {
            parameterTypes[i] = XposedHelpers.resolveType(parameterTypesAndCallback[i]);
        }
        Method method = XposedHelpers.findMethodExact(clazz, methodName, parameterTypes);
        XposedInterface.HookHandle handle = get().hook(method).intercept(new HookerAdapter(method, callback));
        if (handle != null) {
            sHandles.add(handle);
        }
        return handle;
    }

    static final class HookerAdapter implements XposedInterface.Hooker {

        private final Method mMethod;
        private final XC_MethodHook mCallback;

        HookerAdapter(Method method, XC_MethodHook callback) {
            mMethod = method;
            mCallback = callback;
        }

        @Override
        public Object intercept(XposedInterface.Chain chain) throws Throwable {
            Object[] originalArgs = chain.getArgs().toArray();
            XC_MethodHook.MethodHookParam param =
                    new XC_MethodHook.MethodHookParam(chain.getThisObject(), originalArgs, mMethod);
            mCallback.beforeHookedMethod(param);
            if (param.hasResult()) {
                if (param.throwable != null) throw param.throwable;
                return param.result;
            }
            Object[] proceedArgs = param.args != null ? param.args : originalArgs;
            param.result = chain.proceed(proceedArgs);
            mCallback.afterHookedMethod(param);
            if (param.throwable != null) throw param.throwable;
            return param.result;
        }
    }
}
