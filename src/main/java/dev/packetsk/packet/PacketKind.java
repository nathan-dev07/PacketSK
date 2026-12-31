package dev.packetsk.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.PacketSide;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

public record PacketKind(String name, List<PacketTypeCommon> types) {
    private static final Map<String, String> RENAMED = Map.of("animation", "punch", "punch", "animation");
    private static final Map<String, PacketKind> BY_NAME = new LinkedHashMap<>();
    private static final Map<PacketTypeCommon, PacketKind> BY_TYPE = new LinkedHashMap<>();

    static {
        add("", PacketType.Play.Server.values());
        add("", PacketType.Play.Client.values());
        add("configuration ", PacketType.Configuration.Server.values());
        add("configuration ", PacketType.Configuration.Client.values());
        add("login ", PacketType.Login.Server.values());
        add("login ", PacketType.Login.Client.values());
        add("status ", PacketType.Status.Server.values());
        add("status ", PacketType.Status.Client.values());
        add("handshake ", PacketType.Handshaking.Client.values());
    }

    private static void add(String prefix, PacketTypeCommon[] types) {
        for (PacketTypeCommon type : types) {
            String name = Names.words(type.getName());
            if (!name.startsWith(prefix)) name = prefix + name;
            if (type == PacketType.Play.Client.CHAT_COMMAND_UNSIGNED) name = "chat command";
            if (type == PacketType.Play.Client.CHAT_COMMAND) name = "signed chat command";
            BY_TYPE.put(type, new PacketKind(name, List.of(type)));
            PacketKind other = BY_NAME.get(name);
            List<PacketTypeCommon> all = new ArrayList<>(other == null ? List.of() : other.types);
            if (all.stream().noneMatch(t -> t.getSide() == type.getSide())) all.add(type);
            BY_NAME.put(name, new PacketKind(name, List.copyOf(all)));
        }
    }

    public static PacketKind of(PacketTypeCommon type) {
        PacketKind kind = BY_TYPE.get(type);
        return kind != null ? kind : new PacketKind(Names.words(type.getName()), List.of(type));
    }

    public static PacketKind parse(String input) {
        PacketKind kind = lookup(input);
        if (kind != null && kind.exists()) return kind;
        String other = RENAMED.get(kind != null ? kind.name() : Names.normalize(input).replace("serverbound ", ""));
        if (other != null && lookup(other) instanceof PacketKind renamed && renamed.exists()) return renamed;
        return kind;
    }

    private static PacketKind lookup(String input) {
        String name = Names.normalize(input);
        PacketSide side = null;
        if (name.startsWith("clientbound ")) side = PacketSide.SERVER;
        else if (name.startsWith("serverbound ")) side = PacketSide.CLIENT;
        if (side != null) name = name.substring(12);
        PacketKind kind = BY_NAME.get(name);
        return kind == null || side == null ? kind : kind.only(side);
    }

    public PacketKind only(PacketSide side) {
        PacketTypeCommon type = type(side);
        return type == null ? null : new PacketKind(name, List.of(type));
    }

    public PacketTypeCommon type(PacketSide side) {
        for (PacketTypeCommon t : types) if (t.getSide() == side) return t;
        return null;
    }

    public boolean exists() {
        ClientVersion version = PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
        return types.stream().anyMatch(t -> t.getId(version) >= 0);
    }

    public boolean ambiguous() {
        return types.size() > 1;
    }

    public boolean overlaps(PacketKind other) {
        for (PacketTypeCommon t : types) if (other.types.contains(t)) return true;
        return false;
    }

    public static Collection<String> names() {
        return new TreeSet<>(BY_NAME.keySet());
    }

    public static Collection<PacketKind> all() {
        return BY_TYPE.values();
    }

    public String fullName() {
        PacketKind plain = BY_NAME.get(name);
        if (ambiguous() || plain == null || !plain.ambiguous()) return name;
        return (types.getFirst().getSide() == PacketSide.SERVER ? "clientbound " : "serverbound ") + name;
    }

    @Override
    public String toString() {
        return name;
    }
}
