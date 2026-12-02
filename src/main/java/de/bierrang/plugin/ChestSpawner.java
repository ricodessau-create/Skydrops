package de.bierrang.plugin;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

public class ChestSpawner {

    private final BierSkyDrop plugin;
    private final Random random = new Random();

    public ChestSpawner(BierSkyDrop plugin) {
        this.plugin = plugin;
    }

    public boolean spawnChest(Location targetLoc, List<ItemStack> loot, Consumer<Boolean> completion) {
        if (targetLoc == null || targetLoc.getWorld() == null || loot == null || loot.isEmpty()) {
            plugin.getLogger().warning("SkyDrop abgebrochen: Ungültiges Ziel oder leerer Loot.");
            return false;
        }

        World world = targetLoc.getWorld();
        int chunkX = targetLoc.getBlockX() >> 4;
        int chunkZ = targetLoc.getBlockZ() >> 4;

        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            world.getChunkAt(chunkX, chunkZ).load();
        }

        Location safeLocation = findSafeLocation(targetLoc);

        if (safeLocation == null) {
            plugin.getLogger().warning("SkyDrop abgebrochen: Keine sichere Kistenposition gefunden.");
            return false;
        }

        List<ItemStack> lootCopy = cloneItems(loot);

        if (lootCopy.isEmpty()) {
            return false;
        }

        try {
            Location startLoc = safeLocation.clone().add(0, 25, 0);

            ArmorStand stand = (ArmorStand) world.spawnEntity(startLoc, EntityType.ARMOR_STAND);
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setCanPickupItems(false);
            stand.setInvulnerable(true);
            stand.setMarker(false);
            stand.setSilent(true);
            stand.setPersistent(false);

            if (stand.getEquipment() == null) {
                stand.remove();
                return false;
            }

            stand.getEquipment().setHelmet(new ItemStack(Material.CHEST));

            new FallAnimation(stand, safeLocation, lootCopy, completion).runTaskTimer(plugin, 0L, 1L);

            plugin.getLogger().info("SkyDrop-Animation gestartet.");
            return true;

        } catch (Exception e) {
            plugin.getLogger().severe("SkyDrop konnte nicht gestartet werden: " + e.getMessage());
            return false;
        }
    }

    private Location findSafeLocation(Location target) {
        World world = target.getWorld();

        if (world == null) {
            return null;
        }

        int x = target.getBlockX();
        int z = target.getBlockZ();
        int startY = Math.max(world.getMinHeight() + 1, target.getBlockY());

        for (int y = startY; y < world.getMaxHeight() - 1 && y <= startY + 32; y++) {
            Block floor = world.getBlockAt(x, y - 1, z);
            Block candidate = world.getBlockAt(x, y, z);
            Block above = world.getBlockAt(x, y + 1, z);

            if (!floor.getType().isSolid() || floor.isLiquid()) {
                continue;
            }

            if (!candidate.isPassable() || candidate.isLiquid()) {
                continue;
            }

            if (!above.isPassable() || above.isLiquid()) {
                continue;
            }

            return new Location(world, x + 0.5, y, z + 0.5);
        }

        return null;
    }

    private List<ItemStack> cloneItems(List<ItemStack> items) {
        List<ItemStack> copy = new ArrayList<>();

        for (ItemStack item : items) {
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                copy.add(item.clone());
            }
        }

        return copy;
    }

    private class FallAnimation extends BukkitRunnable {

        private final ArmorStand stand;
        private final Location targetLoc;
        private final List<ItemStack> loot;
        private final Consumer<Boolean> completion;
        private final double startX;
        private final double startZ;
        private final double targetY;

        private double currentY;
        private int ticks;
        private boolean finished;

        private FallAnimation(
                ArmorStand stand,
                Location targetLoc,
                List<ItemStack> loot,
                Consumer<Boolean> completion
        ) {
            this.stand = stand;
            this.targetLoc = targetLoc.clone();
            this.loot = cloneItems(loot);
            this.completion = completion;
            this.startX = stand.getLocation().getX();
            this.startZ = stand.getLocation().getZ();
            this.currentY = stand.getLocation().getY();
            this.targetY = targetLoc.getY();
        }

        @Override
        public void run() {
            if (finished) {
                cancel();
                return;
            }

            if (!stand.isValid() || stand.isDead() || targetLoc.getWorld() == null) {
                finish(false);
                return;
            }

            if (!targetLoc.getWorld().isChunkLoaded(
                    targetLoc.getBlockX() >> 4,
                    targetLoc.getBlockZ() >> 4
            )) {
                finish(false);
                return;
            }

            ticks++;
            currentY -= 0.15;

            double shakeX = Math.sin(ticks * 0.35) * 0.12;
            double shakeZ = Math.cos(ticks * 0.35) * 0.12;

            Location newLoc = new Location(
                    targetLoc.getWorld(),
                    startX + shakeX,
                    Math.max(currentY, targetY),
                    startZ + shakeZ
            );

            stand.teleport(newLoc);
            stand.setRotation((ticks * 5) % 360, 0);

            Location particleLoc = stand.getLocation();

            particleLoc.getWorld().spawnParticle(
                    Particle.SMOKE,
                    particleLoc.clone().add(0, -0.5, 0),
                    2,
                    0.1,
                    0.1,
                    0.1,
                    0.01
            );

            if (ticks % 10 == 0) {
                particleLoc.getWorld().spawnParticle(
                        Particle.END_ROD,
                        particleLoc.clone().add(0, 0.5, 0),
                        1,
                        0.2,
                        0.2,
                        0.2,
                        0
                );
            }

            if (currentY <= targetY) {
                finish(placeChest());
            }
        }

        private boolean placeChest() {
            stand.remove();

            Location safeLocation = findSafeLocation(targetLoc);

            if (safeLocation == null) {
                return safeDrop(null);
            }

            Block block = safeLocation.getBlock();

            try {
                block.setType(Material.CHEST, false);

                if (!(block.getState() instanceof Chest chest)) {
                    return safeDrop(block);
                }

                Inventory inventory = chest.getBlockInventory();
                inventory.clear();

                int index = 0;

                for (ItemStack item : loot) {
                    if (item == null || item.getType() == Material.AIR) {
                        continue;
                    }

                    if (index >= inventory.getSize()) {
                        return safeDrop(block);
                    }

                    inventory.setItem(index++, item.clone());
                }

                if (!chest.update(true, false)) {
                    return safeDrop(block);
                }

                if (!(block.getState() instanceof Chest placedChest)) {
                    return safeDrop(block);
                }

                if (!containsExpectedLoot(placedChest.getBlockInventory())) {
                    return safeDrop(block);
                }

                World world = block.getWorld();

                world.playSound(block.getLocation(), Sound.BLOCK_WOOD_PLACE, 2, 0.8f);
                world.spawnParticle(
                        Particle.CLOUD,
                        block.getLocation().add(0.5, 0.5, 0.5),
                        20,
                        0.3,
                        0.2,
                        0.3,
                        0.05
                );
                world.spawnParticle(
                        Particle.EXPLOSION,
                        block.getLocation().add(0.5, 0.5, 0.5),
                        1
                );

                plugin.getLogger().info("SkyDrop-Kiste erfolgreich platziert.");
                return true;

            } catch (Exception e) {
                plugin.getLogger().severe("Fehler beim Platzieren der Kiste: " + e.getMessage());
                return safeDrop(block);
            }
        }

        private boolean containsExpectedLoot(Inventory inventory) {
            int expected = 0;
            int actual = 0;

            for (ItemStack item : loot) {
                if (item != null && item.getType() != Material.AIR) {
                    expected += item.getAmount();
                }
            }

            for (ItemStack item : inventory.getContents()) {
                if (item != null && item.getType() != Material.AIR) {
                    actual += item.getAmount();
                }
            }

            return expected > 0 && actual == expected;
        }

        private boolean safeDrop(Block block) {
            if (block != null && block.getType() == Material.CHEST) {
                try {
                    if (block.getState() instanceof Chest chest) {
                        chest.getBlockInventory().clear();
                    }

                    block.setType(Material.AIR, false);

                    if (block.getType() != Material.AIR) {
                        plugin.getLogger().severe("Kiste konnte nicht entfernt werden. Loot wird nicht zusätzlich ausgegeben.");
                        return false;
                    }

                } catch (Exception e) {
                    plugin.getLogger().severe("Kiste konnte nicht sicher entfernt werden: " + e.getMessage());
                    return false;
                }
            }

            World world = targetLoc.getWorld();

            if (world == null) {
                return false;
            }

            List<Item> spawnedItems = new ArrayList<>();

            try {
                for (ItemStack item : loot) {
                    if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                        spawnedItems.add(
                                world.dropItemNaturally(
                                        targetLoc.clone().add(0.5, 1, 0.5),
                                        item.clone()
                                )
                        );
                    }
                }

                plugin.getLogger().warning("SkyDrop-Loot wurde als Boden-Drop ausgegeben.");
                return true;

            } catch (Exception e) {
                for (Item spawned : spawnedItems) {
                    if (spawned.isValid()) {
                        spawned.remove();
                    }
                }

                plugin.getLogger().severe("Loot-Ausgabe fehlgeschlagen: " + e.getMessage());
                return false;
            }
        }

        private void finish(boolean successful) {
            if (finished) {
                return;
            }

            finished = true;
            cancel();

            if (stand.isValid()) {
                stand.remove();
            }

            if (completion != null) {
                completion.accept(successful);
            }
        }
    }
}
