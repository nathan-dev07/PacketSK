package dev.packetsk.packet;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Featured {
    private static final Map<String, String> DESCRIPTIONS = new LinkedHashMap<>();

    static {
        send("update health", "Health and hunger shown to the player.");
        send("entity status", "Plays a special effect, such as the totem animation (status 35).");
        send("entity animation", "Makes an entity swing its arm, wake up or show critical hits.");
        send("entity velocity", "Gives an entity a push.");
        send("hurt animation", "Tilts the camera as if the entity was hurt.");
        send("destroy entities", "Removes entities from the player's view.");
        send("camera", "Lets the player see through the eyes of an entity.");
        send("block change", "Shows a block. The world itself does not change.");
        send("set slot", "Shows an item in a slot of the inventory or an open window.");
        send("system chat message", "A message in chat or, as an overlay, above the hotbar.");
        send("action bar", "A message above the hotbar.");
        send("set experience", "The experience bar and level.");
        receive("chat message", "The player wrote something in chat.");
        receive("chat command", "The player ran a command. The text comes without the slash. Commands such as /msg are 'signed chat command'.");
        receive("held item change", "The player switched to another hotbar slot (0 to 8).");
        receive("player digging", "The player started or stopped breaking a block, dropped an item or swapped hands.");
        receive("interact entity", "The player right-clicked an entity. Before Minecraft 26.1 also left clicks, see 'attack'.");
        receive("attack", "The player hit an entity. New in Minecraft 26.1.");
        receive("entity action", "The player started or stopped sprinting, left a bed or similar.");
        receive("animation", "The player swung an arm.");
        receive("punch", "The player swung an arm. New in Minecraft 26.3, before that it was 'animation'.");
        receive("player input", "Which movement keys the player is holding.");
    }

    private Featured() {}

    private static void send(String name, String description) {
        DESCRIPTIONS.put("send " + name, description);
    }

    private static void receive(String name, String description) {
        DESCRIPTIONS.put("receive " + name, description);
    }

    public static String of(PacketKind kind) {
        if (kind.ambiguous()) return null;
        boolean send = kind.types().getFirst().getSide() == com.github.retrooper.packetevents.protocol.PacketSide.SERVER;
        return DESCRIPTIONS.get((send ? "send " : "receive ") + kind.name());
    }

    public static Map<String, String> all() {
        return DESCRIPTIONS;
    }
}
