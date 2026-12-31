package dev.packetsk.skript;

import com.github.retrooper.packetevents.event.ProtocolPacketEvent;
import dev.packetsk.packet.Packet;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class PacketEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final ProtocolPacketEvent event;
    private final boolean send;
    public final Packet packet;

    public PacketEvent(ProtocolPacketEvent event, boolean send, Packet packet) {
        super(!Bukkit.isPrimaryThread());
        this.event = event;
        this.send = send;
        this.packet = packet;
    }

    public @Nullable Player player() {
        return event.getPlayer() instanceof Player p ? p : null;
    }

    public String direction() {
        return send ? "send" : "receive";
    }

    public Packet keep() {
        packet.load();
        return packet;
    }

    @Override
    public boolean isCancelled() {
        return event.isCancelled();
    }

    @Override
    public void setCancelled(boolean cancel) {
        event.setCancelled(cancel);
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
