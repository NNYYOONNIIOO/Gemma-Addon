package io.github.gemmaaddon;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Cached access to specific, version-dependent mod members. Nothing is loaded until its integration registers. */
final class ReadAccess {
    private static final Map<String, Optional<Class<?>>> TYPES = new HashMap<>();
    private static final ClassValue<Map<String, Optional<Field>>> FIELDS = new ClassValue<Map<String, Optional<Field>>>() {
        @Override protected Map<String, Optional<Field>> computeValue(Class<?> type) { return new HashMap<>(); }
    };
    private static final ClassValue<Map<String, Optional<Method>>> METHODS = new ClassValue<Map<String, Optional<Method>>>() {
        @Override protected Map<String, Optional<Method>> computeValue(Class<?> type) { return new HashMap<>(); }
    };
    private ReadAccess() {}

    static synchronized Class<?> type(String name) {
        return TYPES.computeIfAbsent(name, key -> {
            try { return Optional.of(Class.forName(key, false, ReadAccess.class.getClassLoader())); }
            catch (ClassNotFoundException | LinkageError e) { return Optional.empty(); }
        }).orElse(null);
    }
    static Class<?>[] types(String... names) {
        return Arrays.stream(names).map(ReadAccess::type).filter(c -> c != null).toArray(Class<?>[]::new);
    }
    static boolean is(Object value, String name) {
        Class<?> type = type(name);
        return type != null && type.isInstance(value);
    }
    static Field field(Class<?> owner, String name) {
        if (owner == null) return null;
        Map<String, Optional<Field>> map = FIELDS.get(owner);
        synchronized (map) {
            return map.computeIfAbsent(name, key -> {
                for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
                    try {
                        Field found = c.getDeclaredField(key);
                        found.setAccessible(true);
                        return Optional.of(found);
                    } catch (NoSuchFieldException ignored) { }
                }
                return Optional.empty();
            }).orElse(null);
        }
    }
    static Object get(Object self, String... names) {
        if (self == null) return null;
        Class<?> type = self instanceof Class ? (Class<?>) self : self.getClass();
        for (String name : names) {
            Field f = field(type, name);
            if (f == null || (self instanceof Class && !Modifier.isStatic(f.getModifiers()))) continue;
            try { return f.get(self instanceof Class ? null : self); }
            catch (IllegalAccessException ignored) { }
        }
        return null;
    }
    static Object call(Object self, String name, Object... args) {
        if (self == null) return null;
        boolean onlyStatic = self instanceof Class;
        Class<?> type = onlyStatic ? (Class<?>) self : self.getClass();
        StringBuilder key = new StringBuilder(onlyStatic ? "+" : "-").append(name);
        for (Object arg : args) key.append(';').append(arg == null ? "null" : arg.getClass().getName());
        Map<String, Optional<Method>> cache = METHODS.get(type);
        Method method;
        synchronized (cache) {
            method = cache.computeIfAbsent(key.toString(), k -> Optional.ofNullable(find(type, name, onlyStatic, args))).orElse(null);
        }
        if (method == null) return null;
        try { return method.invoke(onlyStatic ? null : self, args); }
        catch (ReflectiveOperationException | IllegalArgumentException | LinkageError ignored) { return null; }
    }
    private static Method find(Class<?> type, String name, boolean onlyStatic, Object[] args) {
        try {
            Method best = find(type.getMethods(), name, onlyStatic, args);
            if (best != null) return best;
        } catch (LinkageError ignored) { }
        // One optional integration signature may be absent even when the tile is usable.
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Method best = find(c.getDeclaredMethods(), name, onlyStatic, args);
                if (best != null) return best;
            } catch (LinkageError ignored) { }
            for (Class<?> base : c.getInterfaces()) {
                Method best = find(base, name, onlyStatic, args);
                if (best != null) return best;
            }
        }
        return null;
    }
    private static Method find(Method[] methods, String name, boolean onlyStatic, Object[] args) {
        Method best = null;
        int score = -1;
        for (Method m : methods) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length || (onlyStatic && !Modifier.isStatic(m.getModifiers()))) continue;
            Class<?>[] parameters = m.getParameterTypes();
            int exact = 0;
            boolean matches = true;
            for (int i = 0; i < args.length; i++) {
                if (args[i] == null) { matches &= !parameters[i].isPrimitive(); continue; }
                Class<?> p = box(parameters[i]);
                if (!p.isInstance(args[i])) { matches = false; break; }
                if (p == args[i].getClass()) exact++;
            }
            if (matches && exact > score) { best = m; score = exact; }
        }
        if (best != null) best.setAccessible(true);
        return best;
    }
    private static Class<?> box(Class<?> type) {
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == double.class) return Double.class;
        if (type == float.class) return Float.class;
        if (type == boolean.class) return Boolean.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == char.class) return Character.class;
        return type;
    }
    static String enumName(Object value) { return value instanceof Enum ? ((Enum<?>) value).name() : ""; }
    static Number number(Object value) { return value instanceof Number ? (Number) value : null; }
    static boolean yes(Object value) { return Boolean.TRUE.equals(value); }
}
