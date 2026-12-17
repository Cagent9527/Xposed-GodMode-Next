package com.kaisar.xservicemanager.xposed;

import java.lang.reflect.Member;

/**
 * libxposed 102 兼容回调：保留原 XC_MethodHook 形态（before/afterHookedMethod + MethodHookParam）。
 * 由 {@link XposedBridge} 适配到 XposedInterface.Hooker。
 */
public abstract class XC_MethodHook {

    public static final class MethodHookParam {
        public Object thisObject;
        public Object[] args;
        public Member method;
        Object result;
        Throwable throwable;
        boolean resultSet;

        public MethodHookParam(Object thisObject, Object[] args, Member method) {
            this.thisObject = thisObject;
            this.args = args;
            this.method = method;
        }

        public Object getResult() { return result; }

        public void setResult(Object result) {
            this.result = result;
            this.throwable = null;
            this.resultSet = true;
        }

        public Throwable getThrowable() { return throwable; }

        public boolean hasThrowable() { return throwable != null; }

        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
            this.resultSet = true;
        }

        public boolean hasResult() { return resultSet || throwable != null; }
    }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
    }

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
    }
}
