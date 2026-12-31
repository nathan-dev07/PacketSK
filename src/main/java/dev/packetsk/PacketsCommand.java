package dev.packetsk;

import com.github.retrooper.packetevents.protocol.PacketSide;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.packetsk.packet.Featured;
import dev.packetsk.packet.Names;
import dev.packetsk.packet.PacketField;
import dev.packetsk.packet.PacketKind;
import dev.packetsk.packet.Part;
import dev.packetsk.packet.Values;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class PacketsCommand implements TabExecutor {
    private final PacketSK plugin;

    PacketsCommand(PacketSK plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String rest = args.length < 2 ? "" : String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        switch (args.length == 0 ? "" : args[0].toLowerCase()) {
            case "fields" -> fields(sender, rest);
            case "list" -> list(sender, Names.normalize(rest));
            case "export" -> export(sender);
            default -> {
                say(sender, "/packetsk list [search] - packet types, also searches their fields", NamedTextColor.GRAY);
                say(sender, "/packetsk fields <packet type> - what a packet contains", NamedTextColor.GRAY);
                say(sender, "/packetsk export - write everything to packets.json", NamedTextColor.GRAY);
            }
        }
        return true;
    }

    private static void say(CommandSender to, String text, NamedTextColor color) {
        to.sendMessage(Component.text(text, color));
    }

    private void list(CommandSender sender, String search) {
        List<PacketKind> found = PacketKind.all().stream().filter(PacketKind::exists)
            .filter(k -> search.isEmpty() ? Featured.of(k) != null : k.name().contains(search) || PacketField.of(k.types().getFirst().getWrapperClass()).keySet().stream().anyMatch(f -> f.contains(search)))
            .toList();
        if (found.isEmpty()) {
            say(sender, "No packet or field contains '" + search + "'.", NamedTextColor.RED);
            return;
        }
        if (search.isEmpty()) say(sender, "The most common packets. There are " + PacketKind.all().stream().filter(PacketKind::exists).count() + " in total, search with /packetsk list <word>:", NamedTextColor.GOLD);
        for (PacketKind k : found.subList(0, Math.min(40, found.size()))) {
            boolean send = k.types().getFirst().getSide() == PacketSide.SERVER;
            sender.sendMessage(Component.text(send ? "send " : "receive ", send ? NamedTextColor.AQUA : NamedTextColor.GREEN)
                .append(Component.text(k.name(), NamedTextColor.WHITE))
                .append(Component.text(" " + String.join(", ", PacketField.of(k.types().getFirst().getWrapperClass()).keySet()), NamedTextColor.DARK_GRAY)));
        }
        if (found.size() > 40) say(sender, "... and " + (found.size() - 40) + " more", NamedTextColor.GRAY);
    }

    private void fields(CommandSender sender, String name) {
        PacketKind kind = PacketKind.parse(name);
        if (kind == null) {
            String close = Names.closest(Names.normalize(name), PacketKind.names());
            say(sender, "There is no packet type called '" + name + "'." + (close == null ? "" : " Did you mean '" + close + "'?"), NamedTextColor.RED);
            return;
        }
        for (PacketTypeCommon type : kind.types()) {
            boolean send = type.getSide() == PacketSide.SERVER;
            say(sender, kind.name() + (send ? " (send)" : " (receive)"), NamedTextColor.GOLD);
            if (Featured.of(PacketKind.of(type)) instanceof String d) say(sender, d, NamedTextColor.GRAY);
            if (!PacketKind.of(type).exists()) say(sender, " This Minecraft version does not have it.", NamedTextColor.RED);
            if (type.getWrapperClass() == null) say(sender, " PacketEvents does not know its contents. It can be detected and cancelled, but not read.", NamedTextColor.RED);
            Map<String, PacketField> fields = PacketField.of(type.getWrapperClass());
            for (PacketField f : fields.values()) {
                line(sender, " ", f);
                Part.inside(f.type).values().forEach(inner -> line(sender, "    ", inner));
            }
        }
    }

    private static void line(CommandSender sender, String indent, PacketField f) {
        sender.sendMessage(Component.text(indent + f.name, NamedTextColor.WHITE).append(Component.text(": " + Values.describe(f.type), NamedTextColor.GRAY)));
    }

    private static JsonArray describe(Map<String, PacketField> fields, int depth) {
        JsonArray out = new JsonArray();
        for (PacketField f : fields.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("name", f.name);
            o.addProperty("type", Values.describe(f.type));
            o.addProperty("list", Values.isList(f.type));
            o.addProperty("writable", Values.writable(f.type));
            Map<String, PacketField> inner = Part.inside(f.type);
            if (!inner.isEmpty() && depth < 3) o.add("fields", describe(inner, depth + 1));
            out.add(o);
        }
        return out;
    }

    private void export(CommandSender sender) {
        JsonArray all = new JsonArray();
        for (PacketKind kind : PacketKind.all()) {
            PacketTypeCommon type = kind.types().getFirst();
            JsonObject o = new JsonObject();
            o.addProperty("name", kind.name());
            o.addProperty("fullName", kind.fullName());
            o.addProperty("direction", type.getSide() == PacketSide.SERVER ? "send" : "receive");
            o.addProperty("exists", kind.exists());
            o.addProperty("readable", type.getWrapperClass() != null);
            if (Featured.of(kind) != null) o.addProperty("description", Featured.of(kind));
            o.add("fields", describe(PacketField.of(type.getWrapperClass()), 0));
            all.add(o);
        }
        Path file = plugin.getDataFolder().toPath().resolve("packets.json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(all));
            say(sender, "Wrote " + all.size() + " packets to " + file, NamedTextColor.GREEN);
        } catch (IOException e) {
            say(sender, "Could not write " + file + ": " + e.getMessage(), NamedTextColor.RED);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) return List.of("list", "fields", "export").stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        if (!args[0].equalsIgnoreCase("fields")) return List.of();
        String typed = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).toLowerCase();
        int done = typed.lastIndexOf(' ') + 1;
        return PacketKind.names().stream().filter(n -> n.startsWith(typed)).map(n -> n.substring(done)).limit(60).toList();
    }
}
