package dev.packetsk.packet;

import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.mapper.MappedEntity;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public final class Part extends Holder {
    private static final List<String> OTHERS = List.of(
        "particle.data.ParticleBlockStateData", "particle.data.ParticleColorData", "particle.data.ParticleDustColorTransitionData", "particle.data.ParticleDustData",
        "particle.data.ParticleItemStackData", "particle.data.ParticlePowerData", "particle.data.ParticleSculkChargeData", "particle.data.ParticleShriekData",
        "particle.data.ParticleSpellData", "particle.data.ParticleTrailData", "particle.data.ParticleVibrationData", "particle.data.ParticleBubbleColumnUpData",
        "particle.data.ParticleWaterCurrentDownData", "particle.data.ParticleGeyserData", "particle.data.ParticleGeyserBaseData", "nbt.NBTCompound", "nbt.NBTList",
        "nbt.NBTString", "nbt.NBTByte", "nbt.NBTShort", "nbt.NBTInt", "nbt.NBTLong", "nbt.NBTFloat", "nbt.NBTDouble");

    private static Map<String, Class<?>> creatable;

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private Object value;
    private final Consumer<Object> owner;

    Part(Object value, Consumer<Object> owner) {
        this.value = value;
        this.owner = owner;
    }

    public static final class Entry {
        public Object key, value;
    }

    static boolean fits(Class<?> c) {
        return !c.isEnum() && !c.isArray() && !c.isInterface() && (c == Entry.class || c.getName().startsWith("com.github.retrooper.packetevents.")) && !Values.simple(c);
    }

    static boolean fitsValue(Object v) {
        return fits(v.getClass()) || v instanceof MappedEntity m && !m.isRegistered();
    }

    public static Part create(Class<?> type) {
        Part part = new Part(blank(type), v -> {});
        Map<PacketField, Object> initial = new LinkedHashMap<>();
        for (PacketField f : part.fields().values()) {
            Object v = Values.initial(f.type);
            if (v != null && f.missing(part.value)) initial.put(f, v);
        }
        try {
            part.value = PacketField.write(part.value, initial);
        } catch (PacketException ignored) {
        }
        return part;
    }

    static Object blank(Class<?> type) {
        if (!fits(type) || Modifier.isAbstract(type.getModifiers())) throw new PacketException("this part of the packet is not set, so it has no fields to change");
        if (type == WrapperPlayServerTeams.ScoreBoardTeamInfo.class) {
            return new WrapperPlayServerTeams.ScoreBoardTeamInfo(Component.empty(), Component.empty(), Component.empty(), WrapperPlayServerTeams.NameTagVisibility.ALWAYS,
                WrapperPlayServerTeams.CollisionRule.ALWAYS, NamedTextColor.WHITE, WrapperPlayServerTeams.OptionData.NONE);
        }
        if (type == WrapperPlayServerPlayerInfoUpdate.PlayerInfo.class) return new WrapperPlayServerPlayerInfoUpdate.PlayerInfo((UserProfile) null, true, 0, GameMode.SURVIVAL, null, null);
        try {
            try {
                Constructor<?> plain = type.getDeclaredConstructor();
                plain.setAccessible(true);
                return plain.newInstance();
            } catch (NoSuchMethodException e) {
            }
            Constructor<?> c = sun.reflect.ReflectionFactory.getReflectionFactory().newConstructorForSerialization(type, Object.class.getConstructor());
            return c.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static synchronized Map<String, Class<?>> creatable() {
        if (creatable == null) {
            Map<String, Class<?>> found = new TreeMap<>();
            found.put("entry", Entry.class);
            for (PacketKind kind : PacketKind.all()) {
                PacketField.of(kind.types().getFirst().getWrapperClass()).values().forEach(f -> collect(f.type, found));
            }
            for (var f : EntityDataTypes.class.getFields()) collect(f.getGenericType(), found);
            for (String name : OTHERS) {
                try {
                    collect(Class.forName("com.github.retrooper.packetevents.protocol." + name), found);
                } catch (ClassNotFoundException e) {
                }
            }
            creatable = found;
        }
        return creatable;
    }

    private static void collect(Type type, Map<String, Class<?>> found) {
        if (type instanceof ParameterizedType p) for (Type t : p.getActualTypeArguments()) collect(t, found);
        Class<?> c = Values.raw(type);
        while (c.isArray()) c = c.getComponentType();
        if (!fits(c) || Modifier.isAbstract(c.getModifiers()) || found.putIfAbsent(nameOf(c), c) != null) return;
        PacketField.of(c).values().forEach(f -> collect(f.type, found));
    }

    public static Map<String, PacketField> inside(Type type) {
        Class<?> c = Values.raw(Values.isList(type) ? Values.elementOf(type) : Values.unwrap(type));
        return fits(c) ? PacketField.of(c) : Map.of();
    }

    static String nameOf(Class<?> c) {
        return Names.words(c.getSimpleName());
    }

    public String name() {
        return nameOf(value.getClass());
    }

    @Override
    public Map<String, PacketField> fields() {
        return PacketField.of(value.getClass());
    }

    @Override
    protected Object target() {
        return value;
    }

    @Override
    protected void changed(Object target) {
        value = target;
        owner.accept(target);
    }

    @Override
    public String title() {
        return "a '" + name() + "' packet part";
    }

    @Override
    public String toString() {
        if (value instanceof MappedEntity m && m.isRegistered()) return m.getName().toString();
        int depth = DEPTH.get();
        if (depth >= 4) return name() + " (...)";
        DEPTH.set(depth + 1);
        try {
            return describe();
        } finally {
            DEPTH.set(depth);
        }
    }

    private String describe() {
        return name() + " (" + values().entrySet().stream().map(e -> e.getKey() + " = " + show(e.getValue())).collect(Collectors.joining(", ")) + ")";
    }

    public static String show(Object value) {
        if (value == null) return "<none>";
        if (value instanceof Collection<?> c) {
            List<?> all = List.copyOf(c.stream().map(Part::show).toList());
            return all.size() <= 50 ? all.stream().map(String::valueOf).collect(Collectors.joining(", ", "[", "]"))
                : all.subList(0, 50).stream().map(String::valueOf).collect(Collectors.joining(", ", "[", ", and " + (all.size() - 50) + " more]"));
        }
        return Values.text.apply(value);
    }
}
