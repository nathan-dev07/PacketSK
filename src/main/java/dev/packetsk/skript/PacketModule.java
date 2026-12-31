package dev.packetsk.skript;

import ch.njol.skript.classes.ClassInfo;
import ch.njol.skript.classes.Parser;
import ch.njol.skript.expressions.base.EventValueExpression;
import ch.njol.skript.lang.ParseContext;
import ch.njol.skript.registrations.Classes;
import dev.packetsk.packet.Packet;
import dev.packetsk.packet.PacketKind;
import dev.packetsk.packet.Part;
import dev.packetsk.packet.Values;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.addon.AddonModule;
import org.skriptlang.skript.addon.SkriptAddon;
import org.skriptlang.skript.bukkit.lang.eventvalue.EventValue;
import org.skriptlang.skript.bukkit.lang.eventvalue.EventValueRegistry;
import org.skriptlang.skript.lang.comparator.Comparators;
import org.skriptlang.skript.lang.comparator.Relation;
import org.skriptlang.skript.lang.converter.Converters;

public final class PacketModule implements AddonModule {
    private final Dispatcher dispatcher;

    public PacketModule(Dispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Override
    public String name() {
        return "packets";
    }

    @Override
    public void init(SkriptAddon addon) {
        Classes.registerClass(new ClassInfo<>(PacketKind.class, "packettype")
            .user("packet ?types?")
            .name("Packet Type")
            .description("A kind of packet. '/packetsk list' shows all of them. Some exist in both directions; put 'clientbound' (to the player) or 'serverbound' (from the player) in front to tell them apart.")
            .usage("update health, chat message, clientbound keep alive, ...")
            .examples("on packet send update health:")
            .since("0.1")
            .after("itemtype", "entitydata", "entitytype", "damagecause", "sound", "visualeffect", "gameeffect")
            .parser(new Parser<>() {
                @Override
                public @Nullable PacketKind parse(String s, ParseContext context) {
                    return PacketKind.parse(s);
                }

                @Override
                public String toString(PacketKind kind, int flags) {
                    return kind.toString();
                }

                @Override
                public String toVariableNameString(PacketKind kind) {
                    return kind.fullName();
                }
            }));
        Classes.registerClass(new ClassInfo<>(Packet.class, "packet")
            .user("packets?")
            .name("Packet")
            .description("A message between the server and a player's game.")
            .since("0.1")
            .defaultExpression(new EventValueExpression<>(Packet.class))
            .parser(new Parser<>() {
                @Override
                public boolean canParse(ParseContext context) {
                    return false;
                }

                @Override
                public String toString(Packet packet, int flags) {
                    return packet.toString();
                }

                @Override
                public String toVariableNameString(Packet packet) {
                    return "packet:" + System.identityHashCode(packet);
                }
            }));
        Classes.registerClass(new ClassInfo<>(Part.class, "packetpart")
            .user("packet ?parts?")
            .name("Packet Part")
            .description("A value inside a packet that has fields itself, such as one piece of equipment.")
            .since("0.1")
            .parser(new Parser<>() {
                @Override
                public boolean canParse(ParseContext context) {
                    return false;
                }

                @Override
                public String toString(Part part, int flags) {
                    return part.toString();
                }

                @Override
                public String toVariableNameString(Part part) {
                    return "packetpart:" + System.identityHashCode(part);
                }
            }));
        Comparators.registerComparator(PacketKind.class, PacketKind.class, (a, b) -> Relation.get(a.overlaps(b)));
        Values.converter = Converters::convert;
        Values.text = v -> v instanceof String s ? s : Classes.toString(v);
    }

    @Override
    public void load(SkriptAddon addon) {
        EventValueRegistry values = addon.registry(EventValueRegistry.class);
        values.register(EventValue.builder(PacketEvent.class, Player.class).getter(PacketEvent::player).build());
        values.register(EventValue.builder(PacketEvent.class, Packet.class).getter(PacketEvent::keep).build());
        register(addon,
            registry -> EvtPacket.register(registry, dispatcher),
            ExprPacketField::register,
            ExprPacketInfo::register,
            ExprSecNewPacket::register,
            ExprProtocolId::register,
            ExprEntityFromId::register,
            EffSendPacket::register);
    }
}
