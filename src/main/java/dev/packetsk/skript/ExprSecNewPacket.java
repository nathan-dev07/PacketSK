package dev.packetsk.skript;

import ch.njol.skript.ScriptLoader;
import ch.njol.skript.Skript;
import ch.njol.skript.config.Node;
import ch.njol.skript.config.SectionNode;
import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Example;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.expressions.base.SectionExpression;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.Literal;
import ch.njol.skript.lang.ParseContext;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.TriggerItem;
import ch.njol.skript.lang.util.SimpleLiteral;
import ch.njol.skript.log.SkriptLogger;
import ch.njol.skript.util.LiteralUtils;
import ch.njol.util.Kleenean;
import dev.packetsk.packet.Holder;
import dev.packetsk.packet.Names;
import dev.packetsk.packet.Packet;
import dev.packetsk.packet.PacketException;
import dev.packetsk.packet.PacketField;
import dev.packetsk.packet.PacketKind;
import dev.packetsk.packet.Part;
import dev.packetsk.packet.Values;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Name("New Packet")
@Description("""
    Creates a packet. Fill in its fields below it, or later with 'set packet field ... of {_packet}'.
    Things inside of packets, such as a piece of equipment, are made the same way with 'packet part' at the end.
    Numbers start at 0, lists start empty and everything else has to be set before the packet can be sent.""")
@Example("""
    set {_packet} to a new entity status packet:
        entity id: protocol id of player
        status: 35
    send packet {_packet} to player""")
@Example("""
    set {_helmet} to a new equipment packet part:
        slot: helmet
        item: diamond helmet
    set {_packet} to a new entity equipment packet:
        entity id: protocol id of target entity
        equipment: {_helmet}
    send packet {_packet} to player""")
@Since("0.1")
public class ExprSecNewPacket extends SectionExpression<Holder> {

    static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprSecNewPacket.class, Holder.class)
            .supplier(ExprSecNewPacket::new)
            .priority(SyntaxInfo.SIMPLE)
            .addPatterns("[a[n]] new <.+> packet part", "[a[n]] new %*packettype% packet")
            .build());
    }

    private @Nullable PacketKind kind;
    private Class<?> type;
    private String title;
    private final Map<String, Expression<?>> values = new LinkedHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int pattern, Kleenean delayed, ParseResult result, @Nullable SectionNode node, @Nullable List<TriggerItem> items) {
        if (pattern == 0) {
            title = Names.normalize(result.regexes.getFirst().group());
            type = Part.creatable().get(title);
            if (type == null) {
                String close = Names.closest(title, Part.creatable().keySet());
                Skript.error("There is no packet part called '" + title + "'." + (close != null ? " Did you mean '" + close + "'?" : " Use '/packetsk fields <packet type>' to see what a packet needs"));
                return false;
            }
        } else {
            kind = ((Literal<PacketKind>) exprs[0]).getSingle();
            title = kind.toString();
            if (kind.ambiguous()) {
                Skript.error("There are two kinds of '" + kind + "' packets. Write 'new clientbound " + kind + " packet' (to the player) or 'new serverbound " + kind + " packet' (from the player)");
                return false;
            }
            if (!kind.exists()) {
                Skript.error("'" + kind + "' packets do not exist in this Minecraft version");
                return false;
            }
            type = kind.types().getFirst().getWrapperClass();
            if (type == null) {
                Skript.error("'" + kind + "' packets cannot be created, because PacketEvents does not know their contents");
                return false;
            }
        }
        if (node == null) return true;

        Map<String, PacketField> fields = PacketField.of(type);
        boolean valid = true;
        Node before = SkriptLogger.getNode();
        for (Node line : node) {
            SkriptLogger.setNode(line);
            valid &= entry(line, fields);
        }
        SkriptLogger.setNode(before);
        return valid;
    }

    private boolean entry(Node line, Map<String, PacketField> fields) {
        String text = line.getKey() == null ? "" : ScriptLoader.replaceOptions(line.getKey());
        int colon = text.indexOf(':');
        if (colon < 1 || line instanceof SectionNode) {
            Skript.error("Expected 'field: value', for example '" + (fields.isEmpty() ? "health" : fields.keySet().iterator().next()) + ": ...'");
            return false;
        }
        String name = Names.normalize(text.substring(0, colon)), value = text.substring(colon + 1).strip();
        PacketField field = Holder.find(fields, name);
        if (field == null) {
            String close = Names.closest(name, Holder.names(fields));
            Skript.error("'" + title + (kind == null ? "' packet parts" : "' packets") + " have no field called '" + name + "'. " + (close != null ? "Did you mean '" + close + "'?" : "There is: " + String.join(", ", fields.keySet())));
            return false;
        }
        if (!Values.writable(field.type)) {
            Skript.error("The field '" + name + "' cannot be set from a script yet");
            return false;
        }
        Expression<?> e;
        if (Values.named(field.type, value)) {
            e = new SimpleLiteral<>(value, false);
        } else {
            e = new SkriptParser(value, SkriptParser.ALL_FLAGS, ParseContext.DEFAULT).parseExpression(Object.class);
            if (e != null && LiteralUtils.hasUnparsedLiteral(e)) e = LiteralUtils.defendExpression(e);
        }
        if (e == null || LiteralUtils.hasUnparsedLiteral(e)) {
            Skript.error("Can't understand this value: '" + value + "'. The field '" + name + "' is: " + Values.describe(field.type));
            return false;
        }
        if (!e.isSingle() && !Values.isList(field.type)) {
            Skript.error("The field '" + name + "' holds a single value, but this is a list");
            return false;
        }
        if (e instanceof Literal<?> literal) {
            try {
                if (Values.raw(field.type) != Object.class) Values.toPacket(field, Arrays.asList(literal.getAll()));
            } catch (PacketException x) {
                Skript.error(x.getMessage());
                return false;
            }
        }
        if (values.put(name, e) != null) {
            Skript.error("The field '" + name + "' is set twice");
            return false;
        }
        return true;
    }

    @Override
    protected Holder @Nullable [] get(Event event) {
        try {
            Holder made = kind != null ? Packet.create(kind.types().getFirst()) : Part.create(type);
            Map<String, List<Object>> all = new LinkedHashMap<>();
            for (Map.Entry<String, Expression<?>> e : values.entrySet()) {
                Object[] v = e.getValue().getArray(event);
                if (v.length == 0 && !Values.isList(Holder.find(made.fields(), e.getKey()).type)) {
                    error("The field '" + e.getKey() + "' was left out, because its value is not set");
                    continue;
                }
                all.put(e.getKey(), Arrays.asList(v));
            }
            made.setAll(all);
            return new Holder[] {made};
        } catch (PacketException e) {
            error(e.getMessage());
            return new Holder[0];
        }
    }

    @Override
    public boolean isSingle() {
        return true;
    }

    @Override
    public Class<? extends Holder> getReturnType() {
        return kind != null ? Packet.class : Part.class;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "a new " + title + (kind != null ? " packet" : " packet part");
    }
}
