package dev.packetsk.skript;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Example;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.protocol.PacketSide;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import dev.packetsk.packet.Packet;
import dev.packetsk.packet.PacketException;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Send Packet")
@Description("""
    Sends packets to players, or makes the server believe it got a packet from a player.
    With 'silently', packet events are not called for them. Use this when sending a packet inside the event for
    the same packet type, otherwise the script would trigger itself forever.""")
@Example("send packet {_packet} to player")
@Example("send packet event-packet silently to all players")
@Example("receive packet {_packet} from player")
@Since("0.1")
public class EffSendPacket extends Effect {

    static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSendPacket.class)
            .supplier(EffSendPacket::new)
            .addPatterns(
                "send packet[s] %packets% [:silently] to %players%",
                "send packet[s] %packets% to %players% :silently",
                "(receive|simulate) packet[s] %packets% [:silently] from %players%",
                "(receive|simulate) packet[s] %packets% from %players% :silently")
            .build());
    }

    private Expression<Packet> packets;
    private Expression<Player> players;
    private boolean send, silent;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int pattern, Kleenean delayed, ParseResult result) {
        packets = (Expression<Packet>) exprs[0];
        players = (Expression<Player>) exprs[1];
        send = pattern < 2;
        silent = result.hasTag("silently");
        return true;
    }

    @Override
    protected void execute(Event event) {
        PlayerManager manager = PacketEvents.getAPI().getPlayerManager();
        for (Packet packet : packets.getArray(event)) {
            try {
                PacketSide needed = send ? PacketSide.SERVER : PacketSide.CLIENT;
                if (packet.kind.type(needed) == null) {
                    throw new PacketException("a '" + packet.kind + "' packet " + (send
                        ? "goes from players to the server, so it cannot be sent to a player. Use 'receive packet ... from ...'"
                        : "goes from the server to players, so it cannot come from a player. Use 'send packet ... to ...'"));
                }
                PacketWrapper<?> ready = packet.ready();
                for (Player player : players.getArray(event)) {
                    ready.setBuffer(null);
                    if (send) {
                        if (silent) manager.sendPacketSilently(player, ready);
                        else manager.sendPacket(player, ready);
                    } else if (silent) manager.receivePacketSilently(player, ready);
                    else manager.receivePacket(player, ready);
                }
            } catch (PacketException e) {
                error(e.getMessage());
            }
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return (send ? "send" : "receive") + " packet " + packets.toString(event, debug) + (silent ? " silently" : "")
            + (send ? " to " : " from ") + players.toString(event, debug);
    }
}
