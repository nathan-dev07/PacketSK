package dev.packetsk.packet;

import com.github.retrooper.packetevents.protocol.entity.EntityPositionData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataType;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.mapper.MappedEntity;
import com.github.retrooper.packetevents.protocol.particle.data.ParticleData;
import com.github.retrooper.packetevents.protocol.score.ScoreFormat;
import com.github.retrooper.packetevents.protocol.sound.Sound;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.util.mappings.VersionedRegistry;
import ch.njol.skript.util.Date;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.util.Vector;

import java.lang.reflect.Array;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class Values {
    public static volatile BiFunction<Object, Class<?>, Object> converter = (value, to) -> to.isInstance(value) ? to.cast(value) : null;
    public static volatile Function<Object, String> text = String::valueOf;

    private Values() {}

    public static Class<?> raw(Type type) {
        return switch (type) {
            case Class<?> c -> c;
            case ParameterizedType p -> raw(p.getRawType());
            case GenericArrayType a -> raw(a.getGenericComponentType()).arrayType();
            case WildcardType w -> raw(w.getUpperBounds()[0]);
            case TypeVariable<?> v -> raw(v.getBounds()[0]);
            default -> Object.class;
        };
    }

    private static Type argument(Type type) {
        return type instanceof ParameterizedType p && p.getActualTypeArguments().length > 0 ? p.getActualTypeArguments()[0] : Object.class;
    }

    static Type unwrap(Type type) {
        return raw(type) == Optional.class ? argument(type) : type;
    }

    private static Type element(Type type) {
        Class<?> c = raw(type);
        if (c.isArray()) return type instanceof GenericArrayType a ? a.getGenericComponentType() : c.getComponentType();
        return Collection.class.isAssignableFrom(c) ? argument(type) : null;
    }

    static Type elementOf(Type list) {
        Type element = element(unwrap(list));
        return element != null ? element : Object.class;
    }

    public static boolean isList(Type type) {
        return element(unwrap(type)) != null || Map.class.isAssignableFrom(raw(unwrap(type)));
    }

    static boolean simple(Class<?> c) {
        return c == Vector3d.class || c == Vector3f.class || c == Vector3i.class || c == ItemStack.class || c == WrappedBlockState.class
            || c == EntityType.class || c == Sound.class || c == ResourceLocation.class || registry(c) != null;
    }

    private interface Registry {
        Object get(String name) throws ReflectiveOperationException;
    }

    private static final Map<Class<?>, Optional<Registry>> REGISTRIES = new ConcurrentHashMap<>();

    private static Registry registry(Class<?> c) {
        return REGISTRIES.computeIfAbsent(c, x -> {
            if (!MappedEntity.class.isAssignableFrom(x) && x != StateType.class) return Optional.empty();
            try {
                Class<?> constants = Class.forName(x.getName() + "s", true, x.getClassLoader());
                if (x == StateType.class) {
                    Method m = constants.getMethod("getByName", String.class);
                    return Optional.of(name -> m.invoke(null, name.substring(name.indexOf(':') + 1)));
                }
                VersionedRegistry<?> all = (VersionedRegistry<?>) constants.getMethod("getRegistry").invoke(null);
                return Optional.of(all::getByName);
            } catch (ReflectiveOperationException e) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static Object constant(Registry registry, String word) {
        try {
            for (String attempt : List.of(key(word), key(word.replace(' ', '-')), key(word.replace(' ', '.')))) {
                Object found = registry.get(attempt);
                if (found != null) return found;
            }
            return null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public static boolean named(Type type, String word) {
        Class<?> c = raw(unwrap(type));
        return (c.isEnum() || c == NamedTextColor.class || registry(c) != null) && convert(c, word) != null;
    }

    static Type contentOf(EntityDataType<?> type) {
        if (type == null) throw new PacketException("the field 'type' has to be set before 'value'");
        for (var f : EntityDataTypes.class.getFields()) {
            try {
                if (Modifier.isStatic(f.getModifiers()) && f.get(null) == type) return argument(f.getGenericType());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return Object.class;
    }

    private static boolean isNumber(Class<?> c) {
        return c.isPrimitive() ? c != boolean.class && c != char.class && c != void.class : Number.class.isAssignableFrom(c);
    }

    public static String describe(Type type) {
        Type inner = unwrap(type);
        Type element = element(inner);
        if (Map.class.isAssignableFrom(raw(inner))) {
            Type[] types = inner instanceof ParameterizedType p ? p.getActualTypeArguments() : new Type[] {Object.class, Object.class};
            return "list of packet parts 'entry' (key: " + describe(types[0]) + ", value: " + describe(types[1]) + ")";
        }
        if (element != null) return "list of " + describeSingle(element);
        return describeSingle(inner) + (inner != type ? " (optional)" : "");
    }

    private static String describeSingle(Type type) {
        Class<?> c = raw(type);
        if (c == float.class || c == double.class || c == Float.class || c == Double.class) return "number";
        if (isNumber(c)) return "whole number";
        if (c == boolean.class || c == Boolean.class) return "true/false";
        if (c == String.class) return "text";
        if (c == UUID.class) return "uuid";
        if (c == Component.class) return "formatted text";
        if (c == Vector3d.class || c == Vector3f.class) return "vector or location";
        if (c == Vector3i.class) return "vector or block";
        if (c == ItemStack.class) return "item";
        if (c == WrappedBlockState.class) return "block data";
        if (c == EntityType.class) return "entity type";
        if (c == Sound.class) return "sound name";
        if (c == ResourceLocation.class) return "key, like \"minecraft:stone\"";
        if (c.isEnum()) return "one of: " + Arrays.stream(c.getEnumConstants()).map(e -> Names.words(((Enum<?>) e).name())).collect(Collectors.joining(", "));
        if (c == NamedTextColor.class) return "one of: " + String.join(", ", NamedTextColor.NAMES.keys()).replace('_', ' ');
        if (c == JsonObject.class) return "json text";
        if (c == Instant.class) return "date";
        if (c == ScoreFormat.class) return "formatted text, or \"blank\" to hide it";
        if (registry(c) != null) return Part.nameOf(c) + " name";
        if (c.getName().startsWith("com.github.retrooper.")) return "packet part '" + Part.nameOf(c) + "'";
        if (c == Object.class) return "depends on the type";
        return "read only (" + Names.words(c.getSimpleName()) + ")";
    }

    public static boolean writable(Type type) {
        if (Map.class.isAssignableFrom(raw(unwrap(type)))) {
            for (Type t : types(type)) if (!writable(t)) return false;
            return true;
        }
        Type element = element(unwrap(type));
        return !describeSingle(element != null ? element : unwrap(type)).startsWith("read only");
    }

    static Object toScript(Object v, Type type, Consumer<Object> owner) {
        if (v == null) return null;
        if (v instanceof Optional<?> o) return toScript(o.orElse(null), unwrap(type), owner);
        if (v.getClass().isArray()) {
            List<Object> all = new ArrayList<>();
            for (int i = 0; i < Array.getLength(v); i++) all.add(Array.get(v, i));
            return elements(v, all, type, owner);
        }
        if (v instanceof Map<?, ?> m) {
            List<Object> all = new ArrayList<>();
            m.forEach((key, value) -> {
                Part.Entry e = new Part.Entry();
                e.key = key;
                e.value = value;
                all.add(new Part(e, x -> {
                    Map<Object, Object> changed = new LinkedHashMap<>(m);
                    if (!Objects.equals(e.key, key)) changed.remove(key);
                    Type[] types = types(type);
                    changed.put(any(types[0], e.key), any(types[1], e.value));
                    owner.accept(changed);
                }));
            });
            return all;
        }
        if (v instanceof Collection<?> c) return elements(v, new ArrayList<>(c), type, owner);
        return switch (v) {
            case Float f -> Double.parseDouble(f.toString());
            case Double d -> d;
            case Number n -> n.longValue();
            case Vector3d p -> new Vector(p.getX(), p.getY(), p.getZ());
            case Vector3f p -> new Vector(Double.parseDouble(p.getX() + ""), Double.parseDouble(p.getY() + ""), Double.parseDouble(p.getZ() + ""));
            case Vector3i p -> new Vector(p.getX(), p.getY(), p.getZ());
            case ItemStack i -> SpigotConversionUtil.toBukkitItemStack(i);
            case WrappedBlockState s -> SpigotConversionUtil.toBukkitBlockData(s);
            case ResourceLocation r -> r.toString();
            case Sound s -> s.getSoundId().toString();
            case Enum<?> e -> Names.words(e.name());
            case NamedTextColor c -> Names.words(c.toString());
            case StateType s -> Names.words(s.getName());
            case MappedEntity m when registry(raw(type)) != null && m.isRegistered() -> Names.words(m.getName().getKey());
            case JsonObject j -> j.toString();
            case Instant i -> new Date(i.toEpochMilli());
            default -> Part.fitsValue(v) ? new Part(v, owner) : v;
        };
    }

    private static Object elements(Object container, List<Object> all, Type type, Consumer<Object> owner) {
        Type element = Objects.requireNonNullElse(element(unwrap(type)), Object.class);
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            int index = i;
            out.add(toScript(all.get(i), element, changed -> {
                if (changed == all.get(index)) {
                    owner.accept(container);
                } else {
                    all.set(index, changed);
                    owner.accept(collect(raw(unwrap(type)), element, new ArrayList<>(all)));
                }
            }));
        }
        return out;
    }

    private static Type[] types(Type map) {
        return unwrap(map) instanceof ParameterizedType p ? p.getActualTypeArguments() : new Type[] {Object.class, Object.class};
    }

    public static Object toPacket(PacketField field, List<Object> values) {
        Type type = field.type;
        if (raw(type) == Optional.class) {
            return values.isEmpty() ? Optional.empty() : Optional.of(plain(field, argument(type), values));
        }
        return plain(field, type, values);
    }

    private static Object plain(PacketField field, Type type, List<Object> values) {
        Type element = element(type);
        Class<?> c = raw(type);
        if (Map.class.isAssignableFrom(c)) return map(field, type, values);
        if (element == null) {
            if (values.size() != 1) throw new PacketException("the field '" + field.name + "' holds one value, but got " + values.size());
            return single(field, type, values.getFirst());
        }
        List<Object> converted = new ArrayList<>();
        for (Object v : values) converted.add(single(field, element, v));
        return collect(c, element, converted);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object collect(Class<?> c, Type element, List<Object> values) {
        if (c.isArray()) {
            Object array = Array.newInstance(c.getComponentType(), values.size());
            for (int i = 0; i < values.size(); i++) Array.set(array, i, values.get(i));
            return array;
        }
        if (EnumSet.class.isAssignableFrom(c)) {
            EnumSet set = EnumSet.noneOf((Class) raw(element));
            set.addAll(values);
            return set;
        }
        return Set.class.isAssignableFrom(c) ? new LinkedHashSet<>(values) : values;
    }

    private static Object map(PacketField field, Type type, List<Object> entries) {
        Type[] types = types(type);
        Map<Object, Object> out = new LinkedHashMap<>();
        for (Object v : entries) {
            if (!(v instanceof Part p && p.target() instanceof Part.Entry e)) throw new PacketException("the field '" + field.name + "' has to be: " + describe(type));
            out.put(any(types[0], e.key), any(types[1], e.value));
        }
        return out;
    }

    private static Object any(Type type, Object v) {
        if (v == null || raw(type).isInstance(v)) return v;
        PacketField nameless = PacketField.of(Part.Entry.class).get("value").as(type);
        return toPacket(nameless, v instanceof Collection<?> c ? new ArrayList<>(c) : new ArrayList<>(List.of(v)));
    }

    private static Object single(PacketField field, Type type, Object v) {
        Class<?> c = raw(type);
        if (raw(type) == Optional.class) return Optional.of(single(field, argument(type), v));
        if (v instanceof Part p && c.isInstance(p.target())) return p.target();
        if (c.isInstance(v) && c != Object.class) return v;
        if (c == Object.class) return v instanceof Part p ? p.target() : v;
        Object r = convert(c, v);
        if (r == null) {
            throw new PacketException("the field '" + field.name + "' cannot be set to '" + text.apply(v) + "'. It has to be: " + describe(field.type));
        }
        return r;
    }

    private static <T> T as(Object v, Class<T> type) {
        return type.isInstance(v) ? type.cast(v) : type.cast(converter.apply(v, type));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object convert(Class<?> c, Object v) {
        if (isNumber(c)) return number(c, as(v, Number.class));
        if (c == boolean.class || c == Boolean.class) return as(v, Boolean.class);
        if (c == String.class) return text.apply(v);
        if (c == UUID.class) {
            if (v instanceof org.bukkit.OfflinePlayer p) return p.getUniqueId();
            if (v instanceof org.bukkit.entity.Entity e) return e.getUniqueId();
            try {
                return UUID.fromString(text.apply(v));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        if (c == Component.class) {
            Component component = as(v, Component.class);
            return component != null ? component : Component.text(text.apply(v));
        }
        if (c == Vector3d.class || c == Vector3f.class || c == Vector3i.class) return vector(c, v);
        if (c == ItemStack.class) {
            org.bukkit.inventory.ItemStack item = as(v, org.bukkit.inventory.ItemStack.class);
            return item == null ? null : SpigotConversionUtil.fromBukkitItemStack(item);
        }
        if (c == WrappedBlockState.class) {
            BlockData data = v instanceof Block b ? b.getBlockData() : as(v, BlockData.class);
            if (data == null) {
                org.bukkit.inventory.ItemStack item = as(v, org.bukkit.inventory.ItemStack.class);
                Material m = item == null ? null : item.getType();
                if (m != null && m.isBlock()) data = m.createBlockData();
            }
            return data == null ? null : SpigotConversionUtil.fromBukkitBlockData(data);
        }
        String word = Names.normalize(text.apply(v));
        if (c.isEnum()) {
            for (Object constant : c.getEnumConstants()) if (Names.words(((Enum) constant).name()).equals(word)) return constant;
            return null;
        }
        if (c == NamedTextColor.class) return NamedTextColor.NAMES.value(word.replace(' ', '_'));
        if (c == JsonObject.class) {
            try {
                return JsonParser.parseString(text.apply(v)).getAsJsonObject();
            } catch (RuntimeException e) {
                return null;
            }
        }
        if (c == com.github.retrooper.packetevents.protocol.world.Location.class) {
            Location l = v instanceof Vector ? null : as(v, Location.class);
            Object at = l == null ? vector(Vector3d.class, v) : null;
            if (at != null) return new com.github.retrooper.packetevents.protocol.world.Location((Vector3d) at, 0, 0);
            return l == null ? null : new com.github.retrooper.packetevents.protocol.world.Location(l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        }
        if (c == Instant.class) return v instanceof java.util.Date d ? Instant.ofEpochMilli(d.getTime()) : null;
        if (c == ScoreFormat.class) return word.equals("blank") ? ScoreFormat.blankScore() : ScoreFormat.fixedScore((Component) convert(Component.class, v));
        if (registry(c) != null) return constant(registry(c), word);
        if (c == EntityType.class) return EntityTypes.getByName(key(word));
        if (c == Sound.class) return Sounds.getByNameOrCreate(key(word));
        if (c == ResourceLocation.class) return new ResourceLocation(key(word));
        return null;
    }

    private static String key(String word) {
        String key = word.replace(' ', '_').toLowerCase(Locale.ENGLISH);
        return key.contains(":") ? key : "minecraft:" + key;
    }

    private static Object number(Class<?> c, Number n) {
        if (n == null) return null;
        if (c == int.class || c == Integer.class) return n.intValue();
        if (c == long.class || c == Long.class) return n.longValue();
        if (c == float.class || c == Float.class) return n.floatValue();
        if (c == double.class || c == Double.class) return n.doubleValue();
        if (c == short.class || c == Short.class) return n.shortValue();
        if (c == byte.class || c == Byte.class) return n.byteValue();
        return null;
    }

    private static Object vector(Class<?> c, Object v) {
        double x, y, z;
        if (v instanceof Block b) {
            x = b.getX();
            y = b.getY();
            z = b.getZ();
        } else {
            Location l = v instanceof Vector ? null : as(v, Location.class);
            Vector p = l != null ? l.toVector() : as(v, Vector.class);
            if (p == null) return null;
            x = p.getX();
            y = p.getY();
            z = p.getZ();
        }
        if (c == Vector3d.class) return new Vector3d(x, y, z);
        if (c == Vector3f.class) return new Vector3f((float) x, (float) y, (float) z);
        return new Vector3i((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    static Object initial(Type type) {
        Class<?> c = raw(type);
        if (c == Optional.class) return Optional.empty();
        if (c == List.class || c == Collection.class) return new ArrayList<>();
        if (c == Set.class) return new LinkedHashSet<>();
        if (c == Map.class) return new LinkedHashMap<>();
        if (c == EnumSet.class) return collect(c, element(type), new ArrayList<>());
        if (c == com.github.retrooper.packetevents.protocol.world.Location.class) return new com.github.retrooper.packetevents.protocol.world.Location(0, 0, 0, 0, 0);
        if (c == EntityPositionData.class) return new EntityPositionData(Vector3d.zero(), Vector3d.zero(), 0, 0);
        if (c == RelativeFlag.class) return RelativeFlag.NONE;
        if (c == BitSet.class) return new BitSet();
        if (c == ParticleData.class) return ParticleData.emptyData();
        return null;
    }
}
