package de.bierrang.plugin;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public class BierSkyDrop extends JavaPlugin {

    private static BierSkyDrop instance;
    private DropManager dropManager;

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();

        try {
            dropManager = new DropManager(this);
            dropManager.load();

            PluginCommand command = getCommand("skydrop");

            if (command == null) {
                getLogger().severe("Der Befehl skydrop ist nicht in plugin.yml registriert.");
                getServer().getPluginManager().disablePlugin(this);
                return;
            }

            command.setExecutor(new SkyCommand(this));

            getServer().getPluginManager().registerEvents(
                    new DropListener(this),
                    this
            );

            getLogger().info("BierSkyDrop erfolgreich geladen.");

        } catch (Exception e) {
            getLogger().severe("BierSkyDrop konnte nicht gestartet werden: " + e.getMessage());
            e.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (dropManager != null) {
            dropManager.save();
        }

        getLogger().info("BierSkyDrop wurde beendet.");
        instance = null;
    }

    public static BierSkyDrop getInstance() {
        return instance;
    }

    public DropManager getDropManager() {
        return dropManager;
    }
}
