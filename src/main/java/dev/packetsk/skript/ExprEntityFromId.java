package dev.packetsk.skript;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Example;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Entity From Protocol ID")
@Description("""
    Finds the entity a packet refers to. Players can be found right away. For other entities, wait a tick first,
    because they may only be looked up on the main thread.""")
@Example("""
    on packet receive interact entity:
        set {_id} to packet field entity id
        wait 1 tick
        broadcast "%player% clicked %entity with protocol id {_id}%\"""")
@Since("0.1")
public class ExprEntityFromId extends SimpleExpression<Entity> {

    static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprEntityFromId.class, Entity.class)
            .supplier(ExprEntityFromId::new)
            .priority(SyntaxInfo.SIMPLE)
            .addPatterns("[the] entity (from|with) protocol id %number%")
            .build());
    }

    private Expression<Number> id;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] exprs, int pattern, Kleenean delayed, ParseResult result) {
        id = (Expression<Number>) exprs[0];
        return true;
    }

    @Override
    protected Entity @Nullable [] get(Event event) {
        Number n = id.getSingle(event);
        if (n == null) return new Entity[0];
        for (Player p : Bukkit.getOnlinePlayers()) if (p.getEntityId() == n.intValue()) return new Entity[] {p};
        if (!Bukkit.isPrimaryThread()) {
            error("Only players can be looked up here. Add 'wait 1 tick' before this line to find other entities");
            return new Entity[0];
        }
        for (World world : Bukkit.getWorlds()) {
            for (Entity e : world.getEntities()) if (e.getEntityId() == n.intValue()) return new Entity[] {e};
        }
        return new Entity[0];
    }

    @Override
    public boolean isSingle() {
        return true;
    }

    @Override
    public Class<? extends Entity> getReturnType() {
        return Entity.class;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "entity with protocol id " + id.toString(event, debug);
    }
}
