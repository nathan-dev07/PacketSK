package dev.packetsk.skript;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Example;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.expressions.base.SimplePropertyExpression;
import org.bukkit.entity.Entity;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Protocol ID")
@Description("The number packets use to refer to an entity. It changes every time the entity is loaded, so don't save it.")
@Example("set packet field entity id of {_packet} to protocol id of player")
@Since("0.1")
public class ExprProtocolId extends SimplePropertyExpression<Entity, Integer> {

    static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, infoBuilder(ExprProtocolId.class, Integer.class, "(protocol|packet entity) id", "entities", false)
            .supplier(ExprProtocolId::new)
            .build());
    }

    @Override
    public Integer convert(Entity entity) {
        return entity.getEntityId();
    }

    @Override
    protected String getPropertyName() {
        return "protocol id";
    }

    @Override
    public Class<? extends Integer> getReturnType() {
        return Integer.class;
    }
}
