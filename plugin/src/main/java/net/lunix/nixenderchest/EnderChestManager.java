package net.lunix.nixenderchest;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class EnderChestManager {

    public static final int VANILLA_SIZE = 27;
    public static final int EXPANDED_SIZE = 54;

    private static JavaPlugin plugin;
    private static File dataDir;
    private static File configFile;
    private static volatile boolean enabled = true;
    private static final Map<UUID, Inventory> open = new HashMap<>();

    public static void init(JavaPlugin p) {
        plugin = p;
        dataDir = new File(plugin.getDataFolder(), "data");
        configFile = new File(plugin.getDataFolder(), "config.yml");
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            plugin.getLogger().warning("Could not create data directory: " + dataDir.getAbsolutePath());
        }
        loadConfig();
    }

    public static JavaPlugin plugin() {
        return plugin;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean state) {
        enabled = state;
        saveConfig();
    }

    private static void loadConfig() {
        if (!configFile.exists()) {
            saveConfig();
            return;
        }
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
            enabled = cfg.getBoolean("enabled", true);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to load config: " + e.getMessage());
        }
    }

    private static void saveConfig() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("enabled", enabled);
        try {
            cfg.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save config: " + e.getMessage());
        }
    }

    public static void openFor(Player player) {
        Inventory existing = open.get(player.getUniqueId());
        if (existing != null) {
            player.openInventory(existing);
            return;
        }

        Inventory inv = Bukkit.createInventory(new Holder(player.getUniqueId()), EXPANDED_SIZE,
            net.kyori.adventure.text.Component.text("Ender Chest"));

        ItemStack[] real = player.getEnderChest().getContents();
        for (int i = 0; i < VANILLA_SIZE && i < real.length; i++) {
            if (real[i] != null) inv.setItem(i, real[i]);
        }

        ItemStack[] stored = loadStored(player.getUniqueId());
        for (int i = 0; i < VANILLA_SIZE; i++) {
            if (stored[i] != null) inv.setItem(VANILLA_SIZE + i, stored[i]);
        }

        open.put(player.getUniqueId(), inv);
        player.openInventory(inv);
    }

    public static boolean isManaged(Inventory inv) {
        return inv.getHolder() instanceof Holder;
    }

    public static void onClose(Player player, Inventory inv) {
        if (!isManaged(inv)) return;
        Inventory tracked = open.remove(player.getUniqueId());
        if (tracked != inv) return;
        persist(player, inv);
    }

    public static void flushAllOpen() {
        for (Map.Entry<UUID, Inventory> e : new HashMap<>(open).entrySet()) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(e.getKey());
            if (op.isOnline()) {
                Player p = op.getPlayer();
                if (p != null) {
                    p.closeInventory();
                    persist(p, e.getValue());
                }
            }
        }
        open.clear();
    }

    private static void persist(Player player, Inventory inv) {
        ItemStack[] realOut = new ItemStack[VANILLA_SIZE];
        for (int i = 0; i < VANILLA_SIZE; i++) {
            realOut[i] = inv.getItem(i);
        }
        player.getEnderChest().setContents(realOut);

        ItemStack[] stored = new ItemStack[VANILLA_SIZE];
        for (int i = 0; i < VANILLA_SIZE; i++) {
            stored[i] = inv.getItem(VANILLA_SIZE + i);
        }
        saveStored(player.getUniqueId(), stored);
    }

    public static ItemStack[] loadStored(UUID id) {
        ItemStack[] out = new ItemStack[VANILLA_SIZE];
        File f = new File(dataDir, id + ".yml");
        if (!f.exists()) return out;
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
            List<?> list = cfg.getList("items");
            if (list == null) return out;
            for (int i = 0; i < VANILLA_SIZE && i < list.size(); i++) {
                Object o = list.get(i);
                if (o instanceof ItemStack stack) out[i] = stack;
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to load stored ender chest for " + id + ": " + e.getMessage());
        }
        return out;
    }

    public static void saveStored(UUID id, ItemStack[] items) {
        File f = new File(dataDir, id + ".yml");
        boolean anyNonNull = false;
        List<ItemStack> list = new ArrayList<>(VANILLA_SIZE);
        for (int i = 0; i < VANILLA_SIZE; i++) {
            ItemStack s = (i < items.length) ? items[i] : null;
            list.add(s);
            if (s != null && !s.getType().isAir()) anyNonNull = true;
        }
        if (!anyNonNull) {
            if (f.exists() && !f.delete()) {
                plugin.getLogger().warning("Failed to delete empty storage file: " + f.getAbsolutePath());
            }
            return;
        }
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("items", list);
        try {
            cfg.save(f);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save stored ender chest for " + id + ": " + e.getMessage());
        }
    }

    public static File dataDir() {
        return dataDir;
    }

    public static boolean isOpen(UUID id) {
        return open.containsKey(id);
    }

    public static final class Holder implements InventoryHolder {
        private final UUID owner;
        Holder(UUID owner) { this.owner = owner; }
        public UUID owner() { return owner; }
        @Override public Inventory getInventory() { return null; }
    }
}
