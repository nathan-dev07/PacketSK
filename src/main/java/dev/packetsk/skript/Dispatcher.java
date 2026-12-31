package dev.packetsk.skript;

import ch.njol.skript.lang.SkriptEvent.ListeningBehavior;
import ch.njol.skript.lang.Trigger;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.event.ProtocolPacketEvent;
import com.github.retrooper.packetevents.protocol.PacketSide;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import dev.packetsk.packet.Packet;
import org.bukkit.Bukkit;
import org.bukkit.event.EventPriority;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

public final class Dispatcher {
    record Listener(Trigger trigger, EventPriority priority, ListeningBehavior behavior, boolean send, boolean receive, Set<PacketTypeCommon> types) {}

    private record Table(Map<PacketTypeCommon, Listener[]> byType, Listener[] allSent, Listener[] allReceived) {
        private static final Listener[] NONE = {};
        static final Table EMPTY = new Table(Map.of(), NONE, NONE);

        Listener[] of(PacketTypeCommon type) {
            Listener[] l = byType.get(type);
            return l != null ? l : type.getSide() == PacketSide.SERVER ? allSent : allReceived;
        }
    }

    private final List<Listener> listeners = new ArrayList<>();
    private volatile Map<EventPriority, Table> tables = emptyTables();
    private final List<PacketListenerAbstract> registered = new ArrayList<>();

    public void start() {
        for (EventPriority p : EventPriority.values()) {
            PacketListenerAbstract l = new PacketListenerAbstract(PacketListenerPriority.valueOf(p.name())) {
                @Override
                public void onPacketSend(PacketSendEvent event) {
                    handle(p, event, true);
                }

                @Override
                public void onPacketReceive(PacketReceiveEvent event) {
                    handle(p, event, false);
                }
            };
            registered.add(l);
            PacketEvents.getAPI().getEventManager().registerListener(l);
        }
    }

    public void stop() {
        registered.forEach(PacketEvents.getAPI().getEventManager()::unregisterListener);
        registered.clear();
    }

    synchronized void add(Listener listener) {
        listeners.add(listener);
        rebuild(listener.priority);
    }

    synchronized void remove(Trigger trigger) {
        List<Listener> gone = listeners.stream().filter(l -> l.trigger == trigger).toList();
        listeners.removeAll(gone);
        gone.forEach(l -> rebuild(l.priority));
    }

    private void rebuild(EventPriority priority) {
        List<Listener> mine = listeners.stream().filter(l -> l.priority == priority).toList();
        Map<PacketTypeCommon, Listener[]> byType = new HashMap<>();
        for (Listener named : mine) {
            if (named.types == null) continue;
            for (PacketTypeCommon type : named.types) {
                byType.computeIfAbsent(type, t -> mine.stream()
                    .filter(l -> (t.getSide() == PacketSide.SERVER ? l.send : l.receive) && (l.types == null || l.types.contains(t)))
                    .toArray(Listener[]::new));
            }
        }
        Table table = new Table(byType,
            mine.stream().filter(l -> l.types == null && l.send).toArray(Listener[]::new),
            mine.stream().filter(l -> l.types == null && l.receive).toArray(Listener[]::new));
        Map<EventPriority, Table> next = new EnumMap<>(tables);
        next.put(priority, table);
        tables = next;
    }

    private static Map<EventPriority, Table> emptyTables() {
        Map<EventPriority, Table> all = new EnumMap<>(EventPriority.class);
        for (EventPriority p : EventPriority.values()) all.put(p, Table.EMPTY);
        return all;
    }

    void handle(EventPriority priority, ProtocolPacketEvent event, boolean send) {
        Listener[] wanted = tables.get(priority).of(event.getPacketType());
        if (wanted.length == 0) return;
        Packet packet = Packet.passing(event);
        try {
            for (Listener l : wanted) {
                if (!l.behavior.matches(event.isCancelled())) continue;
                PacketEvent e = new PacketEvent(event, send, packet);
                if (l.trigger.getEvent() instanceof EvtPacket evt && evt.readsLater()) packet.load();
                l.trigger.execute(e);
            }
            if (packet.modified()) event.markForReEncode(true);
        } catch (RuntimeException e) {
            Bukkit.getLogger().log(Level.SEVERE, "[PacketSK] A script failed while handling a " + packet, e);
        } finally {
            packet.finish();
        }
    }
}
