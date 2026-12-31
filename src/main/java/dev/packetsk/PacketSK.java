package dev.packetsk;

import ch.njol.skript.Skript;
import ch.njol.skript.util.Version;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.util.PEVersion;
import dev.packetsk.skript.Dispatcher;
import dev.packetsk.skript.PacketModule;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

public class PacketSK extends JavaPlugin {
    private Dispatcher dispatcher;

    @Override
    public void onEnable() {
        if (!Skript.isAcceptRegistrations()) {
            getLogger().severe("Skript has already finished loading. Restart the server instead of using a plugin manager.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (Skript.getVersion().isSmallerThan(new Version(2, 15))) {
            getLogger().severe("PacketSK needs Skript 2.15 or newer, but this is " + Skript.getVersion());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (PacketEvents.getAPI().getVersion().isOlderThan(new PEVersion(2, 12, 1))) {
            getLogger().severe("PacketSK needs PacketEvents 2.12.1 or newer, but this is " + PacketEvents.getAPI().getVersion());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        dispatcher = new Dispatcher();
        Skript.instance().registerAddon(PacketSK.class, "PacketSK").loadModules(new PacketModule(dispatcher));
        dispatcher.start();
        PacketsCommand command = new PacketsCommand(this);
        Objects.requireNonNull(getCommand("packetsk")).setExecutor(command);
        Objects.requireNonNull(getCommand("packetsk")).setTabCompleter(command);
    }

    @Override
    public void onDisable() {
        if (dispatcher != null) dispatcher.stop();
    }

}
