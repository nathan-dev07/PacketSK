package dev.packetsk.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Literal;
import ch.njol.skript.lang.SkriptEvent;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import com.github.retrooper.packetevents.protocol.PacketSide;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import dev.packetsk.packet.Names;
import dev.packetsk.packet.PacketKind;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.bukkit.registration.BukkitSyntaxInfos;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

public class EvtPacket extends SkriptEvent {
    private static Dispatcher dispatcher;

    static void register(SyntaxRegistry registry, Dispatcher packets) {
        dispatcher = packets;
        registry.register(BukkitSyntaxInfos.Event.KEY, BukkitSyntaxInfos.Event.builder(EvtPacket.class, "Packet")
            .supplier(EvtPacket::new)
            .addEvent(PacketEvent.class)
            .addPatterns(
                "packet (:send|:receive) [all]",
                "packet all",
                "packet (:send|:receive) %*packettypes%",
                "packet %*packettypes%",
                "packet [send|receive] <.+>")
            .addDescription(
                "Called when the server sends a packet to a player ('send') or gets one from a player ('receive').",
                "Naming the packet types here is much faster than checking 'packet-type' in the trigger.",
                "Runs outside of the main thread: wait a tick before changing the world.")
            .addExample("on packet send update health:\n\tset packet field health to 1")
            .addExample("on packet receive chat message or chat command:\n\tcancel event")
            .addSince("0.1")
            .build());
    }

    private boolean send, receive;
    private @Nullable Set<PacketTypeCommon> types;
    private String description;
    private boolean readsLater;

    @Override
    public boolean init(Literal<?>[] args, int pattern, ParseResult result) {
        send = !result.hasTag("receive");
        receive = !result.hasTag("send");
        description = "packet" + (send && receive ? "" : send ? " send" : " receive");
        if (pattern < 2) {
            description += " all";
            return true;
        }
        if (pattern == 4) {
            for (String part : result.regexes.getFirst().group().split(",|\\bor\\b")) {
                if (part.isBlank() || PacketKind.parse(part) != null) continue;
                String close = Names.closest(Names.normalize(part), PacketKind.names());
                Skript.error("There is no packet type called '" + part.strip() + "'." + (close != null ? " Did you mean '" + close + "'?" : " Use '/packetsk list <word>' to search"));
            }
            return false;
        }
        types = new LinkedHashSet<>();
        PacketKind[] kinds = (PacketKind[]) args[0].getAll();
        for (PacketKind kind : kinds) {
            PacketTypeCommon out = send ? kind.type(PacketSide.SERVER) : null, in = receive ? kind.type(PacketSide.CLIENT) : null;
            if (out == null && in == null) {
                Skript.error("'" + kind + "' is never " + (send ? "sent by the server. Did you mean 'on packet receive " : "sent by players. Did you mean 'on packet send ") + kind + "'?");
                return false;
            }
            if (!kind.exists()) {
                Skript.error("'" + kind + "' packets do not exist in this Minecraft version");
                return false;
            }
            if (out != null) types.add(out);
            if (in != null) types.add(in);
        }
        description += " " + java.util.Arrays.stream(kinds).map(PacketKind::toString).collect(Collectors.joining(" or "));
        return true;
    }

    @Override
    public boolean postLoad() {
        dispatcher.add(new Dispatcher.Listener(trigger, getEventPriority(), getListeningBehavior(), send, receive, types));
        return true;
    }

    @Override
    public void unload() {
        dispatcher.remove(trigger);
    }

    @Override
    public boolean check(Event event) {
        return true;
    }

    @Nullable Set<PacketTypeCommon> types() {
        return types;
    }

    void readLater() {
        readsLater = true;
    }

    boolean readsLater() {
        return readsLater;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return description;
    }
}
