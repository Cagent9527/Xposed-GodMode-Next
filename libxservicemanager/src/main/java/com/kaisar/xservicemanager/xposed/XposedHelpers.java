package com.kaisar.xservicemanager.xposed;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * libxposed 102 模块用的反射小工具，替代旧 XposedHelpers 的常用静态方法
 * （findClass / findMethodExact / callMethod / callStaticMethod / getObjectField）。
 */
public final class XposedHelpers {

    private XposedHelpers() {
    }

    public static void findAndHookMethod(Class<?> clazz, String methodName, Object... parameterTypesAndCallback) {
        XposedBridge.findAndHookMethod(clazz, methodName, parameterTypesAndCallback);
    }

    public static Class<?> findClass(String className, ClassLoader classLoader) {
        try {
            return Class.forName(className, false, classLoader);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Unable to find class " + className, e);
        }
    }

    static Class<?> resolveType(Object type) {
        if (type instanceof Class) return (Class<?>) type;
        if (type instanceof String) {
            return findClass((String) type, XposedHelpers.class.getClassLoader());
        }
        throw new IllegalArgumentException("Unsupported parameter type: " + type);
    }

    public static Method findMethodExact(Class<?> clazz, String methodName, Class<?>... parameterTypes) {
        Method method = findMethod(clazz, methodName, parameterTypes);
        if (method == null) {
            throw new NoSuchMethodError(clazz.getName() + "#" + methodName);
        }
        method.setAccessible(true);
        return method;
    }

    private static Method findMethod(Class<?> clazz, String methodName, Class<?>[] parameterTypes) {
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod(methodName, parameterTypes);
            } catch (NoSuchMethodException ignored) {
            }
            for (Class<?> itf : c.getInterfaces()) {
                try {
                    return itf.getDeclaredMethod(methodName, parameterTypes);
                } catch (NoSuchMethodException ignored) {
                }
            }
        }
        return null;
    }

    public static Object callMethod(Object obj, String methodName, Object... args) {
        if (obj == null) throw new NullPointerException("callMethod on null receiver: " + methodName);
        Method method = findMethodBestMatch(obj.getClass(), methodName, args);
        return invoke(method, obj, args);
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) {
        Method method = findMethodBestMatch(clazz, methodName, args);
        return invoke(method, null, args);
    }

    private static Method findMethodBestMatch(Class<?> clazz, String methodName, Object[] args) {
        int argCount = args == null ? 0 : args.length;
        int bestScore = Integer.MIN_VALUE;
        Method best = null;
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(methodName) || m.getParameterCount() != argCount) continue;
                int score = score(m.getParameterTypes(), args);
                if (score > bestScore) {
                    bestScore = score;
                    best = m;
                }
            }
            if (best != null) break;
        }
        if (best == null) {
            throw new NoSuchMethodError(clazz.getName() + "#" + methodName + "/" + argCount);
        }
        best.setAccessible(true);
        return best;
    }

    private static int score(Class<?>[] types, Object[] args) {
        int score = 0;
        for (int i = 0; i < types.length; i++) {
            Object arg = args[i];
            Class<?> type = types[i];
            if (arg == null) {
                if (type.isPrimitive()) return Integer.MIN_VALUE;
                score += 1;
                continue;
            }
            Class<?> actual = arg.getClass();
            if (type == actual) {
                score += 10;
            } else if (type.isAssignableFrom(actual)) {
                score += 5;
            } else if (wrap(type) == actual) {
                score += 4;
            } else if (isNumeric(wrap(type)) && isNumeric(actual)
                    && numericRank(wrap(type)) >= numericRank(actual)) {
                // 基本类型拓宽（int -> long / float / double 等）
                score += 3;
            } else {
                return Integer.MIN_VALUE;
            }
        }
        return score;
    }

    private static boolean isNumeric(Class<?> type) {
        return writeRank(type) > 0;
    }

    private static int numericRank(Class<?> type) {
        return writeRank(type);
    }

    private static int writeRank(Class<?> type) {
        if (type == byte.class || type == Byte.class) return 1;
        if (type == short.class || type == Short.class) return 2;
        if (type == char.class || type == Character.class) return 2;
        if (type == int.class || type == Integer.class) return 3;
        if (type == long.class || type == Long.class) return 4;
        if (type == float.class || type == Float.class) return 5;
        if (type == double.class || type == Double.class) return 6;
        return 0;
    }

    private static Class<?> wrap(Class<?> type) {
        if (!type.isPrimitive()) return type;
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == boolean.class) return Boolean.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == char.class) return Character.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        if (type == void.class) return Void.class;
        return type;
    }

    private static Object invoke(Method method, Object receiver, Object[] args) {
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new RuntimeException(cause);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    public static Object getObjectField(Object obj, String fieldName) {
        if (obj == null) throw new NullPointerException("getObjectField on null receiver: " + fieldName);
        for (Class<?> c = obj.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field.get(obj);
            } catch (NoSuchFieldException ignored) {
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        }
        throw new NoSuchFieldError(obj.getClass().getName() + "#" + fieldName);
    }
}
