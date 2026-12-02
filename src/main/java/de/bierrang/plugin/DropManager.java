package de.bierrang.plugin;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class DropManager {

    private final BierSkyDrop plugin;
    private final File dataFile;
    private final FileConfiguration dataConfig;

    private final List<ItemStack> itemPool = new ArrayList<>();
    private final Map<UUID, Integer> weeklyDrops = new HashMap<>();
    private final Map<UUID, String> storedWeek = new HashMap<>();
    private final Map<UUID, Set<Material>> receivedRareItems = new HashMap<>();
    private final Map<UUID, Set<Material>> pendingRareItems = new HashMap<>();

    private final Random random = new Random();

    public DropManager(BierSkyDrop plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data.yml");

        if (!plugin.getDataFolder().exists()
                && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().severe("Plugin-Datenordner konnte nicht erstellt werden.");
        }

        if (!dataFile.exists()) {
            try {
                if (!dataFile.createNewFile()) {
                    plugin.getLogger().warning("Datendatei konnte nicht erstellt werden.");
                }
            } catch (IOException e) {
                plugin.getLogger().severe("Datendatei konnte nicht erstellt werden: " + e.getMessage());
            }
        }

        this.dataConfig = YamlConfiguration.loadConfiguration(dataFile);
    }

    public void load() {
        itemPool.clear();
        weeklyDrops.clear();
        storedWeek.clear();
        receivedRareItems.clear();
        pendingRareItems.clear();

        List<?> list = dataConfig.getList("pool");

        if (list != null) {
            for (Object object : list) {
                try {
                    ItemStack item = null;

                    if (object instanceof ItemStack stack) {
                        item = stack.clone();
                    } else if (object instanceof ConfigurationSection section) {
                        item = ItemStack.deserialize(section.getValues(true));
                    } else if (object instanceof Map<?, ?> map) {
                        Map<String, Object> values = new HashMap<>();

                        for (Map.Entry<?, ?> entry : map.entrySet()) {
                            if (entry.getKey() instanceof String key) {
                                values.put(key, entry.getValue());
                            }
                        }

                        item = ItemStack.deserialize(values);
                    }

                    if (item != null
                            && item.getType() != Material.AIR
                            && item.getAmount() > 0) {
                        itemPool.add(item);
                    }
                } catch (Exception e) {
                    plugin.getLogger().severe("Pool-Item konnte nicht geladen werden: " + e.getMessage());
                }
            }
        }

        ConfigurationSection players = dataConfig.getConfigurationSection("players");

        if (players == null) {
            return;
        }

        String currentWeek = getCurrentWeekKey();

        for (String key : players.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                String base = "players." + key;

                int drops = Math.max(0, dataConfig.getInt(base + ".drops", 0));
                String week = dataConfig.getString(base + ".week");

                if (week == null) {
                    int legacyWeek = dataConfig.getInt(base + ".week", -1);
                    week = legacyWeek == LocalDate.now().get(WeekFields.ISO.weekOfWeekBasedYear())
                            ? currentWeek
                            : "legacy-" + legacyWeek;
                }

                weeklyDrops.put(uuid, drops);
                storedWeek.put(uuid, week);

                Set<Material> rares = new HashSet<>();

                for (String materialName : dataConfig.getStringList(base + ".rareItems")) {
                    try {
                        rares.add(Material.valueOf(materialName));
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("Ungültiges Rare-Item in data.yml: " + materialName);
                    }
                }

                receivedRareItems.put(uuid, rares);

            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Ungültige Spieler-UUID in data.yml: " + key);
            }
        }
    }

    public synchronized void save() {
        dataConfig.set("pool", getPool());

        Set<UUID> allPlayers = new HashSet<>();
        allPlayers.addAll(weeklyDrops.keySet());
        allPlayers.addAll(storedWeek.keySet());
        allPlayers.addAll(receivedRareItems.keySet());

        dataConfig.set("players", null);

        for (UUID uuid : allPlayers) {
            String base = "players." + uuid;

            dataConfig.set(base + ".drops", weeklyDrops.getOrDefault(uuid, 0));
            dataConfig.set(base + ".week", storedWeek.getOrDefault(uuid, getCurrentWeekKey()));

            Set<Material> rares = receivedRareItems.getOrDefault(uuid, Collections.emptySet());
            List<String> rareNames = new ArrayList<>();

            for (Material material : rares) {
                rareNames.add(material.name());
            }

            dataConfig.set(base + ".rareItems", rareNames);
        }

        try {
            dataConfig.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Datendatei konnte nicht gespeichert werden: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private String getCurrentWeekKey() {
        LocalDate now = LocalDate.now();
        WeekFields fields = WeekFields.ISO;

        int year = now.get(fields.weekBasedYear());
        int week = now.get(fields.weekOfWeekBasedYear());

        return String.format("%04d-W%02d", year, week);
    }

    public synchronized void checkWeeklyReset(UUID uuid, int maxDrops) {
        if (maxDrops <= 0) {
            return;
        }

        String currentWeek = getCurrentWeekKey();
        String savedWeek = storedWeek.get(uuid);

        if (!currentWeek.equals(savedWeek)) {
            weeklyDrops.put(uuid, maxDrops);
            storedWeek.put(uuid, currentWeek);
            receivedRareItems.put(uuid, new HashSet<>());
            pendingRareItems.remove(uuid);
            save();
        } else {
            weeklyDrops.putIfAbsent(uuid, maxDrops);
        }
    }

    public synchronized boolean hasReceivedRareItem(UUID uuid, Material material) {
        return receivedRareItems.getOrDefault(uuid, Collections.emptySet()).contains(material);
    }

    public synchronized boolean hasPendingRareItem(UUID uuid, Material material) {
        return pendingRareItems.getOrDefault(uuid, Collections.emptySet()).contains(material);
    }

    public synchronized boolean reserveRareItems(UUID uuid, List<ItemStack> loot) {
        boolean containsBeacon = loot.stream()
                .filter(item -> item != null && item.getType() != Material.AIR)
                .anyMatch(item -> item.getType() == Material.BEACON);

        if (!containsBeacon) {
            return true;
        }

        if (hasReceivedRareItem(uuid, Material.BEACON)
                || hasPendingRareItem(uuid, Material.BEACON)) {
            return false;
        }

        pendingRareItems.computeIfAbsent(uuid, key -> new HashSet<>())
                .add(Material.BEACON);

        return true;
    }

    public synchronized void completeDrop(UUID uuid, List<ItemStack> loot, boolean successful) {
        boolean containsBeacon = loot.stream()
                .filter(item -> item != null && item.getType() != Material.AIR)
                .anyMatch(item -> item.getType() == Material.BEACON);

        if (!containsBeacon) {
            return;
        }

        Set<Material> pending = pendingRareItems.get(uuid);

        if (pending != null) {
            pending.remove(Material.BEACON);

            if (pending.isEmpty()) {
                pendingRareItems.remove(uuid);
            }
        }

        if (successful) {
            receivedRareItems.computeIfAbsent(uuid, key -> new HashSet<>())
                    .add(Material.BEACON);
            save();
        }
    }

    public synchronized int getDrops(UUID uuid) {
        return weeklyDrops.getOrDefault(uuid, 0);
    }

    public synchronized boolean hasDrops(UUID uuid) {
        return getDrops(uuid) > 0;
    }

    public synchronized boolean useDrop(UUID uuid) {
        int current = weeklyDrops.getOrDefault(uuid, 0);

        if (current <= 0) {
            return false;
        }

        weeklyDrops.put(uuid, current - 1);
        save();

        return true;
    }

    public synchronized void refundDrop(UUID uuid) {
        weeklyDrops.merge(uuid, 1, Integer::sum);
        save();
    }

    public synchronized List<ItemStack> getPool() {
        List<ItemStack> copy = new ArrayList<>();

        for (ItemStack item : itemPool) {
            if (item != null && item.getType() != Material.AIR) {
                copy.add(item.clone());
            }
        }

        return copy;
    }

    public synchronized void replacePool(List<ItemStack> newPool) {
        itemPool.clear();

        for (ItemStack item : newPool) {
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                ItemStack copy = item.clone();
                copy.setAmount(1);
                itemPool.add(copy);
            }
        }

        save();
    }

    public synchronized List<ItemStack> generateLoot(UUID playerUUID) {
        if (itemPool.isEmpty()) {
            return new ArrayList<>();
        }

        List<ItemStack> possibleRewards = new ArrayList<>();

        for (ItemStack item : itemPool) {
            if (item == null || item.getType() == Material.AIR) {
                continue;
            }

            if (item.getType() == Material.BEACON
                    && (hasReceivedRareItem(playerUUID, Material.BEACON)
                    || hasPendingRareItem(playerUUID, Material.BEACON))) {
                continue;
            }

            possibleRewards.add(item);
        }

        Collections.shuffle(possibleRewards, random);

        List<ItemStack> loot = new ArrayList<>();
        boolean headUsed = false;
        boolean beaconUsed = false;

        for (ItemStack poolItem : possibleRewards) {
            if (loot.size() >= 5) {
                break;
            }

            Material material = poolItem.getType();

            if (material == Material.PLAYER_HEAD && headUsed) {
                continue;
            }

            if (material == Material.BEACON && beaconUsed) {
                continue;
            }

            ItemStack reward = poolItem.clone();

            if (material == Material.PLAYER_HEAD || material == Material.BEACON) {
                reward.setAmount(1);

                if (material == Material.PLAYER_HEAD) {
                    headUsed = true;
                } else {
                    beaconUsed = true;
                }
            } else {
                int maximum = Math.min(5, Math.max(1, material.getMaxStackSize()));
                reward.setAmount(random.nextInt(maximum) + 1);
            }

            loot.add(reward);
        }

        return loot;
    }
}
