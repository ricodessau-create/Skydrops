package de.bierrang.plugin;

import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class DropListener implements Listener {

    private final BierSkyDrop plugin;

    public DropListener(BierSkyDrop plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        Inventory inventory = event.getView().getTopInventory();

        if (!(inventory.getHolder() instanceof SkyDropSetupHolder)) {
            return;
        }

        if (!event.getPlayer().hasPermission("skydrop.admin")) {
            event.getPlayer().sendMessage("§cKeine Berechtigung zum Speichern des SkyDrop-Pools.");
            return;
        }

        List<ItemStack> newPool = new ArrayList<>();

        for (ItemStack item : inventory.getContents()) {
            if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) {
                continue;
            }

            ItemStack clone = item.clone();
            clone.setAmount(1);
            newPool.add(clone);
        }

        try {
            plugin.getDropManager().replacePool(newPool);

            event.getPlayer().sendMessage(
                    "§aSkyDrop Pool gespeichert! (" + newPool.size() + " Items)"
            );

            plugin.getLogger().info(
                    "SkyDrop-Pool wurde von " + event.getPlayer().getName()
                            + " aktualisiert. Einträge: " + newPool.size()
            );

        } catch (Exception e) {
            event.getPlayer().sendMessage("§cFehler beim Speichern des SkyDrop-Pools.");
            plugin.getLogger().severe("SkyDrop-Pool konnte nicht gespeichert werden: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
