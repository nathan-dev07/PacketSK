package dev.packetsk.packet;

import com.github.retrooper.packetevents.protocol.entity.data.EntityData;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public abstract class Holder {
    public abstract Map<String, PacketField> fields();

    protected abstract Object target();

    protected abstract void changed(Object target);

    public abstract String title();

    public Object get(String name) {
        PacketField f = fields().get(name);
        if (f != null) return Values.toScript(f.read(target()), typeOf(f), v -> store(f, v));
        Part inner = inner(name, false);
        return inner == null ? null : inner.get(rest(name));
    }

    public void set(String name, List<Object> values) {
        PacketField f = fields().get(name);
        if (f != null) {
            store(f, Values.toPacket(f.as(typeOf(f)), values));
            return;
        }
        Part inner = inner(name, true);
        if (inner == null) throw new PacketException(title() + " has no field '" + name + "'");
        inner.set(rest(name), values);
    }

    public void clear(String name) {
        PacketField f = fields().get(name);
        if (f == null) {
            Part inner = inner(name, false);
            if (inner != null) inner.clear(rest(name));
        } else if (Values.isList(f.type)) {
            set(name, List.of());
        } else if (Values.raw(f.type).isPrimitive()) {
            throw new PacketException("the field '" + name + "' always has a value, so it cannot be deleted");
        } else {
            store(f, null);
        }
    }

    public void setAll(Map<String, List<Object>> values) {
        Map<PacketField, Object> direct = new LinkedHashMap<>();
        Map<String, List<Object>> nested = new LinkedHashMap<>();
        values.forEach((name, v) -> {
            PacketField f = fields().get(name);
            if (f == null) nested.put(name, v);
            else if (f.type instanceof Class<?> || !(target() instanceof EntityData<?>)) direct.put(f, Values.toPacket(f, v));
            else {
                changed(PacketField.write(target(), direct));
                direct.clear();
                direct.put(f, Values.toPacket(f.as(typeOf(f)), v));
            }
        });
        if (!direct.isEmpty()) changed(PacketField.write(target(), direct));
        nested.forEach(this::set);
    }

    private void store(PacketField f, Object value) {
        Object v = Values.raw(f.type) == Optional.class && !(value instanceof Optional<?>) ? Optional.ofNullable(value) : value;
        Map<PacketField, Object> one = new LinkedHashMap<>();
        one.put(f, v);
        changed(PacketField.write(target(), one));
    }

    private Type typeOf(PacketField f) {
        return f.name.equals("value") && target() instanceof EntityData<?> data ? Values.contentOf(data.getType()) : f.type;
    }

    public Map<String, Object> values() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String name : fields().keySet()) {
            Object value;
            try {
                value = get(name);
            } catch (PacketException e) {
                throw e;
            } catch (RuntimeException e) {
                value = String.valueOf(fields().get(name).read(target()));
            }
            out.put(name, value);
        }
        return out;
    }

    private String outer(String name) {
        return outer(fields(), name);
    }

    private static String outer(Map<String, PacketField> fields, String name) {
        for (int i = name.lastIndexOf(' '); i > 0; i = name.lastIndexOf(' ', i - 1)) {
            if (fields.containsKey(name.substring(0, i))) return name.substring(0, i);
        }
        return null;
    }

    private String rest(String name) {
        return name.substring(outer(name).length() + 1);
    }

    private Part inner(String name, boolean create) {
        String outer = outer(name);
        if (outer == null) return null;
        PacketField f = fields().get(outer);
        Object value = f.read(target());
        if (value instanceof Optional<?> o) value = o.orElse(null);
        if (value == null && create) value = Part.blank(Values.raw(Values.unwrap(typeOf(f))));
        return value != null && Part.fits(value.getClass()) ? new Part(value, v -> store(f, v)) : null;
    }

    public static PacketField find(Map<String, PacketField> fields, String name) {
        PacketField f = fields.get(name);
        if (f != null) return f;
        String outer = outer(fields, name);
        if (outer == null) return null;
        Class<?> c = Values.raw(Values.unwrap(fields.get(outer).type));
        return Part.fits(c) ? find(PacketField.of(c), name.substring(outer.length() + 1)) : null;
    }

    public static List<String> names(Map<String, PacketField> fields) {
        List<String> out = new ArrayList<>();
        fields.forEach((name, f) -> {
            out.add(name);
            Class<?> c = Values.raw(Values.unwrap(f.type));
            if (Part.fits(c)) PacketField.of(c).keySet().forEach(n -> out.add(name + " " + n));
        });
        return out;
    }
}
