package dev.packetsk.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Example;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.skript.log.ErrorQuality;
import ch.njol.util.Kleenean;
import dev.packetsk.packet.Holder;
import dev.packetsk.packet.Packet;
import dev.packetsk.packet.PacketException;
import dev.packetsk.packet.PacketKind;
import dev.packetsk.packet.Part;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Packet Information")
@Description("""
    - 'packet-type': which packet it is
    - 'packet-direction': "send" (from the server to the player) or "receive" (from the player to the server)
    - 'packet fields': all fields with their values as texts, handy to find out what a packet contains
    - 'packet field names': only the names""")
@Example("""
    on packet all:
        if packet-type is update health or entity status:
            broadcast "%packet-direction% %packet-type%: %packet fields%\"""")
@Since("0.1")
public class ExprPacketInfo extends SimpleExpression<Object> {
    private static final int TYPE = 0, DIRECTION = 1, NAMES = 2, FIELDS = 3;

    static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprPacketInfo.class, Object.class)
            .supplier(ExprPacketInfo::new)
            .priority(SyntaxInfo.SIMPLE)
            .addPatterns(
                "[the] packet[-| ]type [of %-packet%]",
                "[the] packet[-| ]direction",
                "[all] [the] packet field names [of %-packet/packetpart%]",
                "[all] [the] packet fields [of %-packet/packetpart%]")
            .build());
    }

    private int what;
    private @Nullable Expression<Object> packet;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int pattern, Kleenean delayed, ParseResult result) {
        what = pattern;
        if (exprs.length > 0) packet = (Expression<Object>) exprs[0];
        if (packet == null) {
            if (!getParser().isCurrentEvent(PacketEvent.class)) {
                Skript.error("There is no packet here. This can only be used in packet events" + (what == DIRECTION ? "" : ", or with 'of {_packet}'"), ErrorQuality.SEMANTIC_ERROR);
                return false;
            }
            if (what == FIELDS && !delayed.isFalse() && getParser().getCurrentStructure() instanceof EvtPacket event) event.readLater();
        }
        return true;
    }

    @Override
    protected Object @Nullable [] get(Event event) {
        PacketEvent e = event instanceof PacketEvent x ? x : null;
        if (what == DIRECTION) return e == null ? new String[0] : new String[] {e.direction()};
        Object source = packet != null ? packet.getSingle(event) : e == null ? null : e.packet;
        if (!(source instanceof Holder p)) return new Object[0];
        try {
            return switch (what) {
                case TYPE -> p instanceof Packet x ? new PacketKind[] {x.kind} : new PacketKind[0];
                case NAMES -> p.fields().keySet().toArray(new String[0]);
                default -> p.values().entrySet().stream().map(v -> v.getKey() + " = " + Part.show(v.getValue())).toArray(String[]::new);
            };
        } catch (PacketException x) {
            error(x.getMessage());
            return new Object[0];
        }
    }

    @Override
    public boolean isSingle() {
        return what < NAMES;
    }

    @Override
    public Class<?> getReturnType() {
        return what == TYPE ? PacketKind.class : String.class;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        String s = switch (what) {
            case TYPE -> "packet-type";
            case DIRECTION -> "packet-direction";
            case NAMES -> "packet field names";
            default -> "packet fields";
        };
        return s + (packet != null ? " of " + packet.toString(event, debug) : "");
    }
}
