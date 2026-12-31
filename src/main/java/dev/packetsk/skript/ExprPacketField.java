package dev.packetsk.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.classes.Changer.ChangeMode;
import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Example;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.VariableString;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.skript.log.ErrorQuality;
import ch.njol.util.Kleenean;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import dev.packetsk.packet.Holder;
import dev.packetsk.packet.Names;
import dev.packetsk.packet.PacketException;
import dev.packetsk.packet.PacketField;
import dev.packetsk.packet.PacketKind;
import dev.packetsk.packet.Part;
import dev.packetsk.packet.Values;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Name("Packet Field")
@Description("""
    A value inside a packet. Use '/packetsk fields <packet type>' to see what a packet has.
    In a packet event this is the packet passing through, and changing a field changes what arrives.
    Some fields are made of parts with fields of their own. Reach those by adding their name, such as
    'packet field team info prefix', or by looping a list and using 'packet field ... of loop-value'.
    Write the name as text to use one from a variable.""")
@Example("""
    on packet send update health:
        set packet field health to 1""")
@Example("set packet field entity id of {_packet} to protocol id of player")
@Example("broadcast packet field \"%{_name}%\"")
@Since("0.1")
public class ExprPacketField extends SimpleExpression<Object> {

    static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprPacketField.class, Object.class)
            .supplier(ExprPacketField::new)
            .priority(SyntaxInfo.SIMPLE)
            .addPatterns(
                "[the] packet field <[a-zA-Z][a-zA-Z0-9 _]*> (of|from) %packet/packetpart%",
                "[the] packet field <[a-zA-Z][a-zA-Z0-9 _]*>",
                "[the] packet field %string% (of|from) %packet/packetpart%",
                "[the] packet field %string%")
            .build());
    }

    private @Nullable Expression<String> dynamicName;
    private String name;
    private @Nullable Expression<Object> packet;
    private boolean list;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int pattern, Kleenean delayed, ParseResult result) {
        boolean dynamic = pattern > 1;
        boolean explicit = pattern % 2 == 0;
        if (dynamic) dynamicName = (Expression<String>) exprs[0];
        else name = Names.normalize(result.regexes.getFirst().group());
        if (explicit) packet = (Expression<Object>) exprs[dynamic ? 1 : 0];

        Set<PacketTypeCommon> types = null;
        if (!explicit) {
            if (!getParser().isCurrentEvent(PacketEvent.class)) {
                Skript.error("There is no packet here. Outside of packet events, say which one you mean: 'packet field ... of {_packet}'", ErrorQuality.SEMANTIC_ERROR);
                return false;
            }
            if (getParser().getCurrentStructure() instanceof EvtPacket event) {
                types = event.types();
                if (!delayed.isFalse()) event.readLater();
            }
        }
        if (dynamicName instanceof VariableString text && text.isSimple()) {
            name = Names.normalize(text.toString(null));
            dynamicName = null;
        }
        return dynamicName != null || known(types);
    }

    private boolean known(@Nullable Set<PacketTypeCommon> types) {
        List<PacketField> found = new ArrayList<>();
        Set<String> options = new LinkedHashSet<>();
        List<Class<?>> candidates = new ArrayList<>();
        if (types != null) {
            for (PacketTypeCommon type : types) candidates.add(type.getWrapperClass());
        } else {
            for (PacketKind kind : PacketKind.all()) candidates.add(kind.types().getFirst().getWrapperClass());
            if (packet != null) candidates.addAll(Part.creatable().values());
        }
        for (Class<?> c : candidates) {
            var fields = PacketField.of(c);
            options.addAll(types == null ? fields.keySet() : Holder.names(fields));
            PacketField f = Holder.find(fields, name);
            if (f != null) found.add(f);
        }
        if (found.isEmpty()) {
            String close = Names.closest(name, options);
            String who = types == null ? "No packet has a" : types.size() == 1 ? "'" + PacketKind.of(types.iterator().next()) + "' packets have no" : "None of these packets has a";
            Skript.error(who + " field called '" + name + "'."
                + (close != null ? " Did you mean '" + close + "'?" : types != null ? options.isEmpty() ? " There are no fields in it" : " There is: " + String.join(", ", options) : ""), ErrorQuality.SEMANTIC_ERROR);
            return false;
        }
        list = found.stream().allMatch(f -> Values.isList(f.type));
        return true;
    }

    private @Nullable Holder packet(Event event) {
        if (packet != null) return packet.getSingle(event) instanceof Holder h ? h : null;
        return event instanceof PacketEvent e ? e.packet : null;
    }

    private @Nullable String name(Event event) {
        if (dynamicName == null) return name;
        String n = dynamicName.getSingle(event);
        return n == null ? null : Names.normalize(n);
    }

    @Override
    protected Object @Nullable [] get(Event event) {
        Holder p = packet(event);
        String n = name(event);
        if (p == null || n == null) return new Object[0];
        try {
            Object value = p.get(n);
            if (value instanceof Collection<?> c) {
                Object[] all = c.stream().filter(Objects::nonNull).toArray();
                if (all.length > 1 && !list) {
                    error("The field '" + n + "' of " + p.title() + " is a list, but this line can only use one value. Write the name directly in a line for that packet type");
                    return new Object[0];
                }
                return all;
            }
            return value == null ? new Object[0] : new Object[] {value};
        } catch (PacketException e) {
            error(e.getMessage());
            return new Object[0];
        }
    }

    @Override
    public Class<?> @Nullable [] acceptChange(ChangeMode mode) {
        if (packet == null && getParser().getHasDelayBefore().isTrue()) {
            Skript.error("This packet has already been delivered, because the trigger waited before this line. Change it before the 'wait'", ErrorQuality.SEMANTIC_ERROR);
            return null;
        }
        return switch (mode) {
            case SET -> new Class<?>[] {list ? Object[].class : Object.class};
            case ADD, REMOVE -> list ? new Class<?>[] {Object[].class} : new Class<?>[] {Number.class};
            case DELETE -> new Class<?>[0];
            default -> null;
        };
    }

    @Override
    public void change(Event event, Object @Nullable [] delta, ChangeMode mode) {
        Holder p = packet(event);
        String n = name(event);
        if (p == null || n == null) return;
        try {
            if (mode == ChangeMode.DELETE) {
                p.clear(n);
                return;
            }
            List<Object> values = delta == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(delta));
            if (mode == ChangeMode.ADD || mode == ChangeMode.REMOVE) values = modified(p.get(n), values, mode == ChangeMode.ADD);
            p.set(n, values);
        } catch (PacketException e) {
            error(e.getMessage());
        }
    }

    private static List<Object> modified(@Nullable Object current, List<Object> delta, boolean add) {
        if (current instanceof Collection<?> c) {
            List<Object> all = new ArrayList<>(c);
            for (Object d : delta) {
                if (add) all.add(d);
                else all.removeIf(x -> x instanceof Number a && d instanceof Number b ? a.doubleValue() == b.doubleValue() : x.equals(d));
            }
            return all;
        }
        double sum = current instanceof Number n ? n.doubleValue() : 0;
        for (Object d : delta) {
            if (!(d instanceof Number n)) throw new PacketException("only numbers can be added to or removed from this field");
            sum += add ? n.doubleValue() : -n.doubleValue();
        }
        return new ArrayList<>(List.of(sum));
    }

    @Override
    public boolean isSingle() {
        return !list;
    }

    @Override
    public Class<?> getReturnType() {
        return Object.class;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "packet field " + (dynamicName != null ? dynamicName.toString(event, debug) : name) + (packet != null ? " of " + packet.toString(event, debug) : "");
    }
}
