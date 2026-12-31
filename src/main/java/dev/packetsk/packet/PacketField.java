package dev.packetsk.packet;

import com.github.retrooper.packetevents.wrapper.PacketWrapper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class PacketField {
    private static final Map<Class<?>, Map<String, PacketField>> CACHE = new ConcurrentHashMap<>();

    public final String name;
    public final Type type;
    private final Method getter, setter;
    private final Field field;

    private PacketField(String name, Type type, Method getter, Method setter, Field field) {
        this.name = name;
        this.type = type;
        this.getter = getter;
        this.setter = setter;
        this.field = field;
    }

    public static Map<String, PacketField> of(Class<?> wrapper) {
        return wrapper == null ? Map.of() : CACHE.computeIfAbsent(wrapper, PacketField::scan);
    }

    private static Map<String, PacketField> scan(Class<?> wrapper) {
        List<Class<?>> classes = new ArrayList<>();
        for (Class<?> c = wrapper; c != null && c != PacketWrapper.class && c != Object.class; c = c.getSuperclass()) classes.addFirst(c);

        Map<String, Field> stored = new LinkedHashMap<>();
        for (Class<?> c : classes) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && !f.isSynthetic()) stored.put(Names.words(f.getName()), f);
            }
        }
        Map<String, PacketField> found = new LinkedHashMap<>();
        for (Class<?> c : classes) {
            for (Method m : c.getDeclaredMethods()) {
                String base = property(m);
                if (base == null || m.getReturnType().getSimpleName().equals("LegacyComponent")) continue;
                Method set = setter(wrapper, base, m.getReturnType());
                Field f = stored.get(Names.words(base));
                if (f != null && f.getType() != m.getReturnType()) f = null;
                if (set == null && f == null) continue;
                String name = Names.words(base);
                found.put(name, new PacketField(name, m.getGenericReturnType(), m, set, set == null ? f : null));
            }
        }
        Map<String, PacketField> out = new LinkedHashMap<>();
        Map<String, String> renamed = new LinkedHashMap<>();
        stored.forEach((name, f) -> {
            if (found.containsKey(name)) return;
            List<String> others = found.values().stream().filter(x -> !stored.containsKey(x.name) && raw(x) == f.getType()).map(x -> x.name).toList();
            long same = stored.entrySet().stream().filter(x -> !found.containsKey(x.getKey()) && x.getValue().getType() == f.getType()).count();
            if (others.size() == 1 && same == 1) renamed.put(name, others.getFirst());
        });
        stored.forEach((name, f) -> {
            name = renamed.getOrDefault(name, name);
            PacketField better = found.remove(name);
            out.put(name, better != null ? better : new PacketField(name, f.getGenericType(), null, null, f));
        });
        found.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> out.put(e.getKey(), e.getValue()));
        for (PacketField f : out.values()) {
            if (f.field != null) f.field.setAccessible(true);
            if (f.getter != null) f.getter.setAccessible(true);
            if (f.setter != null) f.setter.setAccessible(true);
        }
        return out;
    }

    private static Class<?> raw(PacketField f) {
        return f.getter.getReturnType();
    }

    private static String property(Method m) {
        if (m.getParameterCount() != 0 || !Modifier.isPublic(m.getModifiers()) || Modifier.isStatic(m.getModifiers())
            || m.isSynthetic() || m.isAnnotationPresent(Deprecated.class)) return null;
        String n = m.getName();
        if (n.startsWith("get") && n.length() > 3) return n.substring(3);
        if (m.getReturnType() != boolean.class) return null;
        return n.startsWith("is") && n.length() > 2 ? n.substring(2) : n.startsWith("has") && n.length() > 3 ? n.substring(3) : null;
    }

    private static Method setter(Class<?> wrapper, String base, Class<?> type) {
        try {
            return wrapper.getMethod("set" + base, type);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    PacketField as(Type precise) {
        return new PacketField(name, precise, getter, setter, field);
    }

    Object read(Object target) {
        try {
            return getter != null ? getter.invoke(target) : field.get(target);
        } catch (InvocationTargetException e) {
            return null;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("cannot read " + name, e);
        }
    }

    static Object write(Object target, Map<PacketField, Object> values) {
        Map<Field, Object> fixed = new LinkedHashMap<>();
        values.forEach((f, value) -> {
            try {
                if (f.setter != null) f.setter.invoke(target, value);
                else if (Modifier.isFinal(f.field.getModifiers())) fixed.put(f.field, value);
                else f.field.set(target, value);
            } catch (InvocationTargetException e) {
                throw new PacketException("the field '" + f.name + "' cannot be set to that: " + e.getCause().getMessage());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("cannot change " + f.name, e);
            }
        });
        return fixed.isEmpty() ? target : rebuild(target, fixed);
    }

    private static void refill(Map<Object, Object> map, Map<?, ?> content) {
        Map<Object, Object> copy = new LinkedHashMap<>(content);
        map.clear();
        map.putAll(copy);
    }

    @SuppressWarnings("unchecked")
    private static Object rebuild(Object old, Map<Field, Object> changes) {
        changes.entrySet().removeIf(e -> {
            try {
                Object now = e.getKey().get(old);
                if (now instanceof Map<?, ?> && e.getValue() instanceof Map<?, ?> m) {
                    refill((Map<Object, Object>) now, m);
                    return true;
                }
                if (now instanceof Collection<?> && e.getValue() instanceof Collection<?> c) {
                    List<Object> copy = new ArrayList<>(c);
                    ((Collection<Object>) now).clear();
                    ((Collection<Object>) now).addAll(copy);
                    return true;
                }
            } catch (UnsupportedOperationException x) {
            } catch (IllegalAccessException x) {
                throw new IllegalStateException(x);
            }
            return false;
        });
        if (changes.isEmpty()) return old;
        Field[] all = Arrays.stream(old.getClass().getDeclaredFields()).filter(f -> !Modifier.isStatic(f.getModifiers()) && !f.isSynthetic()).toArray(Field[]::new);
        try {
            Constructor<?> c = old.getClass().getDeclaredConstructor(Arrays.stream(all).map(Field::getType).toArray(Class[]::new));
            Object[] arguments = new Object[all.length];
            for (int i = 0; i < all.length; i++) {
                all[i].setAccessible(true);
                arguments[i] = changes.containsKey(all[i]) ? changes.get(all[i]) : all[i].get(old);
            }
            c.setAccessible(true);
            return c.newInstance(arguments);
        } catch (InvocationTargetException e) {
            throw new PacketException("'" + Names.words(old.getClass().getSimpleName()) + "' cannot have these values: " + e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new PacketException("'" + Names.words(old.getClass().getSimpleName()) + "' cannot be changed. PacketEvents does not allow it");
        }
    }

    static void copy(PacketWrapper<?> from, PacketWrapper<?> to) {
        try {
            for (Class<?> c = from.getClass(); c != PacketWrapper.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    f.set(to, f.get(from));
                }
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    boolean missing(Object target) {
        return !(type instanceof Class<?> c && c.isPrimitive()) && read(target) == null;
    }
}
