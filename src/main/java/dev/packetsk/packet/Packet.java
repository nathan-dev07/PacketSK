package dev.packetsk.packet;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.ProtocolPacketEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

import net.kyori.adventure.text.Component;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Packet extends Holder {
    private static final Map<PacketTypeCommon, Constructor<?>> EMPTY = new java.util.concurrent.ConcurrentHashMap<>();

    public final PacketKind kind;
    private final Class<? extends PacketWrapper<?>> wrapperClass;
    private PacketWrapper<?> wrapper;
    private ProtocolPacketEvent source;
    private boolean modified;

    private Packet(PacketTypeCommon type) {
        this.kind = PacketKind.of(type);
        this.wrapperClass = type.getWrapperClass();
    }

    public static Packet passing(ProtocolPacketEvent event) {
        Packet p = new Packet(event.getPacketType());
        p.source = event;
        return p;
    }

    public static Packet create(PacketTypeCommon type) {
        Packet p = new Packet(type);
        if (p.wrapperClass == null) throw new PacketException("'" + p.kind.fullName() + "' packets cannot be created, because PacketEvents does not know their contents");
        p.wrapper = p.empty(type);
        Map<PacketField, Object> initial = new LinkedHashMap<>();
        for (PacketField f : p.fields().values()) {
            Object v = Values.initial(f.type);
            if (v != null && f.missing(p.wrapper)) initial.put(f, v);
        }
        PacketField.write(p.wrapper, initial);
        if (p.wrapper instanceof WrapperPlayClientPlayerFlying) {
            boolean both = type == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION;
            p.set("position changed", List.of(both || type == PacketType.Play.Client.PLAYER_POSITION));
            p.set("rotation changed", List.of(both || type == PacketType.Play.Client.PLAYER_ROTATION));
        }
        return p;
    }

    private PacketWrapper<?> empty(PacketTypeCommon type) {
        try {
            Constructor<?> c = EMPTY.computeIfAbsent(type, t -> {
                try {
                    return sun.reflect.ReflectionFactory.getReflectionFactory()
                        .newConstructorForSerialization(wrapperClass, PacketWrapper.class.getConstructor(PacketTypeCommon.class));
                } catch (NoSuchMethodException e) {
                    throw new IllegalStateException("this version of PacketEvents is not supported", e);
                }
            });
            return (PacketWrapper<?>) c.newInstance(type);
        } catch (InvocationTargetException e) {
            throw new PacketException("'" + kind.fullName() + "' packets do not exist in this Minecraft version");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public Map<String, PacketField> fields() {
        return PacketField.of(wrapperClass);
    }

    public synchronized void load() {
        if (wrapper != null || wrapperClass == null || source == null) return;
        try {
            Class<?> event = source instanceof PacketReceiveEvent ? PacketReceiveEvent.class : com.github.retrooper.packetevents.event.PacketSendEvent.class;
            wrapper = wrapperClass.getConstructor(event).newInstance(source);
        } catch (InvocationTargetException e) {
            throw new PacketException("could not read this '" + kind.fullName() + "' packet: " + e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new PacketException("PacketEvents cannot read '" + kind.fullName() + "' packets");
        }
    }

    public synchronized void finish() {
        source = null;
    }

    public boolean modified() {
        return modified;
    }

    public PacketWrapper<?> wrapper() {
        load();
        if (wrapper == null) {
            throw new PacketException(wrapperClass == null ? "PacketEvents does not know the contents of '" + kind.fullName() + "' packets"
                : "this packet is already gone. Read its fields before waiting");
        }
        return wrapper;
    }

    @Override
    protected Object target() {
        return wrapper();
    }

    @Override
    protected void changed(Object target) {
        modified = true;
    }

    @Override
    public String title() {
        return "a '" + kind.fullName() + "' packet";
    }

    @Override
    public Map<String, Object> values() {
        return wrapperClass == null ? Map.of() : super.values();
    }

    public synchronized PacketWrapper<?> ready() {
        PacketWrapper<?> original = wrapper();
        PacketWrapper<?> copy = empty(kind.types().getFirst());
        PacketField.copy(original, copy);
        Object scratch = UnpooledByteBufAllocationHelper.buffer();
        try {
            copy.setBuffer(scratch);
            for (PacketField f : fields().values()) {
                if (f.type == Component.class && f.missing(copy)) throw new PacketException("this '" + kind.fullName() + "' packet is incomplete. Not set: " + f.name);
            }
            copy.write();
        } catch (PacketException e) {
            throw e;
        } catch (RuntimeException | StackOverflowError e) {
            List<String> missing = new ArrayList<>();
            for (PacketField f : fields().values()) {
                Object value = f.read(copy);
                if (value instanceof java.util.Optional<?> o) value = o.orElse(null);
                if (f.missing(copy)) missing.add(f.name);
                else if (value != null && Part.fits(value.getClass())) {
                    for (PacketField inner : PacketField.of(value.getClass()).values()) if (inner.missing(value)) missing.add(f.name + " " + inner.name);
                }
            }
            throw new PacketException(missing.isEmpty()
                ? "this '" + kind.fullName() + "' packet has an invalid value: " + (e instanceof IllegalStateException && e.getMessage() != null ? e.getMessage() : e.toString())
                : "this '" + kind.fullName() + "' packet is incomplete. Not set: " + String.join(", ", missing));
        } finally {
            ByteBufHelper.release(scratch);
            copy.setBuffer(null);
        }
        return copy;
    }

    @Override
    public String toString() {
        return kind.fullName() + " packet";
    }
}
