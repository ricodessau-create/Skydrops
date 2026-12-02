package de.bierrang.plugin;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public class SkyCommand implements CommandExecutor {

    private final BierSkyDrop plugin;

    public SkyCommand(BierSkyDrop plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Dieser Befehl kann nur von einem Spieler ausgeführt werden.");
            return true;
        }

        if (args.length > 0) {
            if (args.length == 1 && args[0].equalsIgnoreCase("setup")) {
                if (!player.hasPermission("skydrop.admin")) {
                    player.sendMessage(ChatColor.RED + "Keine Rechte.");
                    return true;
                }

                openSetupGUI(player);
                return true;
            }

            player.sendMessage(ChatColor.RED + "Verwendung: /skydrop oder /skydrop setup");
            return true;
        }

        int maxDrops = getWeeklyDrops(player);

        if (maxDrops <= 0) {
            player.sendMessage(ChatColor.RED + "Du hast keine Berechtigung für SkyDrops.");
            return true;
        }

        DropManager manager = plugin.getDropManager();
        manager.checkWeeklyReset(player.getUniqueId(), maxDrops);

        if (!manager.hasDrops(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Du hast deine wöchentlichen SkyDrops bereits verbraucht.");
            return true;
        }

        List<ItemStack> loot = manager.generateLoot(player.getUniqueId());

        if (loot.isEmpty()) {
            player.sendMessage(ChatColor.RED + "Es konnte kein Loot generiert werden.");
            return true;
        }

        if (!manager.reserveRareItems(player.getUniqueId(), loot)) {
            player.sendMessage(ChatColor.RED + "Ein seltenes Item ist bereits für dich reserviert.");
            return true;
        }

        if (!manager.useDrop(player.getUniqueId())) {
            manager.completeDrop(player.getUniqueId(), loot, false);
            player.sendMessage(ChatColor.RED + "Dein SkyDrop konnte nicht reserviert werden.");
            return true;
        }

        World world = player.getWorld();
        Location playerLocation = player.getLocation();

        double offsetX = (Math.random() - 0.5) * 10;
        double offsetZ = (Math.random() - 0.5) * 10;

        int x = (int) Math.floor(playerLocation.getX() + offsetX);
        int z = (int) Math.floor(playerLocation.getZ() + offsetZ);

        int chunkX = x >> 4;
        int chunkZ = z >> 4;

        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            world.getChunkAt(chunkX, chunkZ).load();
        }

        int y = world.getHighestBlockYAt(x, z);
        Location dropLocation = new Location(world, x + 0.5, y + 1, z + 0.5);

        ChestSpawner spawner = new ChestSpawner(plugin);

        boolean started = spawner.spawnChest(
                dropLocation,
                loot,
                successful -> {
                    manager.completeDrop(player.getUniqueId(), loot, successful);

                    if (successful) {
                        player.sendMessage(ChatColor.GREEN + "Dein SkyDrop wurde erfolgreich ausgeliefert!");
                    } else {
                        manager.refundDrop(player.getUniqueId());
                        player.sendMessage(ChatColor.RED + "Dein SkyDrop ist fehlgeschlagen. Der Drop wurde zurückerstattet.");
                    }
                }
        );

        if (!started) {
            manager.completeDrop(player.getUniqueId(), loot, false);
            manager.refundDrop(player.getUniqueId());
            player.sendMessage(ChatColor.RED + "Der SkyDrop konnte nicht gestartet werden. Dein Drop wurde zurückerstattet.");
            return true;
        }

        int remaining = manager.getDrops(player.getUniqueId());

        player.sendMessage(
                ChatColor.GREEN + "SkyDrop gestartet! Noch übrig: " + remaining
        );

        return true;
    }

    private int getWeeklyDrops(Player player) {
        for (int i = 9; i >= 1; i--) {
            if (player.hasPermission("skydrop.use." + i)) {
                return i;
            }
        }

        return 0;
    }

    private void openSetupGUI(Player player) {
        List<ItemStack> pool = plugin.getDropManager().getPool();

        if (pool.size() > 54) {
            player.sendMessage(ChatColor.RED + "Der Loot-Pool enthält mehr als 54 Einträge.");
            player.sendMessage(ChatColor.YELLOW + "Die Setup-GUI wurde zum Schutz deiner Items nicht geöffnet.");
            return;
        }

        SkyDropSetupHolder holder = new SkyDropSetupHolder();

        Inventory inventory = Bukkit.createInventory(
                holder,
                54,
                "§cSkyDrop Pool (Items reinlegen)"
        );

        holder.setInventory(inventory);

        for (ItemStack item : pool) {
            inventory.addItem(item.clone());
        }

        player.openInventory(inventory);
    }
}
