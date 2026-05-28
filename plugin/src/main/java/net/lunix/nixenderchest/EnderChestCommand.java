package net.lunix.nixenderchest;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class EnderChestCommand implements CommandExecutor, TabCompleter {

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("nixenderchest.admin")) {
            sender.sendMessage("§cYou do not have permission.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            showStatus(sender);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "enable" -> setEnabled(sender, true);
            case "disable" -> setEnabled(sender, false);
            case "drain" -> handleDrain(sender, args);
            default -> showStatus(sender);
        }
        return true;
    }

    private void setEnabled(CommandSender sender, boolean state) {
        EnderChestManager.setEnabled(state);
        sender.sendMessage("nixEnderChest: " + (state
            ? "§aENABLED§r — ender chests open as " + EnderChestManager.EXPANDED_SIZE + " slots"
            : "§eDISABLED§r — ender chests open as " + EnderChestManager.VANILLA_SIZE + " slots; items in 28-54 hidden but preserved on disk"));
        if (!state) {
            sender.sendMessage("§7  Players currently with the 54-slot inventory open will see the change after closing.");
            sender.sendMessage("§7  Run §e/nec drain§7 to consolidate stored items, then check for overage before uninstalling.");
        }
    }

    private void handleDrain(CommandSender sender, String[] args) {
        Player target = null;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage("§cPlayer §e" + args[1] + "§c is not online. Offline drain is not supported.");
                sender.sendMessage("§7Have them log in, or use §e/nec drain§7 to see offline players with stored items.");
                return;
            }
        }

        List<Player> onlineTargets = target != null
            ? Collections.singletonList(target)
            : new ArrayList<>(Bukkit.getOnlinePlayers());

        List<String> drained = new ArrayList<>();
        List<String> overage = new ArrayList<>();
        List<String> alreadyClean = new ArrayList<>();
        List<String> skippedOpen = new ArrayList<>();

        for (Player p : onlineTargets) {
            if (EnderChestManager.isOpen(p.getUniqueId())) {
                skippedOpen.add(p.getName());
                continue;
            }
            ItemStack[] stored = EnderChestManager.loadStored(p.getUniqueId());
            if (!hasAny(stored)) {
                alreadyClean.add(p.getName());
                continue;
            }

            partialDrain(p, stored);
            EnderChestManager.saveStored(p.getUniqueId(), stored);

            int leftover = countNonEmpty(stored);
            if (leftover == 0) {
                drained.add(p.getName());
            } else {
                overage.add(p.getName() + " (" + leftover + ")");
            }
        }

        List<String> offlineWithData = target == null ? scanOfflineWithData() : Collections.emptyList();

        sender.sendMessage("§6--- nixEnderChest drain ---");
        sender.sendMessage("  Scanned §b" + onlineTargets.size() + "§r online" + (target == null ? "" : " (filter: " + target.getName() + ")"));
        sender.sendMessage("  §7Already clean: " + alreadyClean.size());
        sender.sendMessage("  §aFully drained into 1-27:§r " + drained.size() + (drained.isEmpty() ? "" : " — " + String.join(", ", drained)));
        if (!skippedOpen.isEmpty()) {
            sender.sendMessage("  §eSKIPPED — chest currently open:§r " + skippedOpen.size() + " — " + String.join(", ", skippedOpen));
        }
        if (overage.isEmpty() && offlineWithData.isEmpty()) {
            sender.sendMessage("§a  No overage. Safe to uninstall.");
        } else {
            if (!overage.isEmpty()) {
                sender.sendMessage("  §cOVERAGE — items still in slots 28-54:§r " + overage.size() + " — " + String.join(", ", overage));
                EnderChestManager.plugin().getLogger().warning("drain left overage for " + overage.size() + " player(s): " + String.join(", ", overage));
            }
            if (!offlineWithData.isEmpty()) {
                sender.sendMessage("  §eOffline with stored items (must log in to drain):§r " + offlineWithData.size() + " — " + String.join(", ", offlineWithData));
            }
            sender.sendMessage("§e  Resolve before uninstalling — items in upper slots become orphaned in plugin/data/ otherwise.");
        }
    }

    private static List<String> scanOfflineWithData() {
        File dir = EnderChestManager.dataDir();
        if (dir == null || !dir.isDirectory()) return Collections.emptyList();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".yml"));
        if (files == null) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (File f : files) {
            String name = f.getName();
            String uuidStr = name.substring(0, name.length() - 4);
            try {
                UUID id = UUID.fromString(uuidStr);
                OfflinePlayer op = Bukkit.getOfflinePlayer(id);
                if (op.isOnline()) continue;
                String display = op.getName() != null ? op.getName() : uuidStr;
                out.add(display);
            } catch (IllegalArgumentException ignored) {}
        }
        return out;
    }

    private static boolean hasAny(ItemStack[] items) {
        for (ItemStack s : items) {
            if (s != null && !s.getType().isAir()) return true;
        }
        return false;
    }

    private static int countNonEmpty(ItemStack[] items) {
        int n = 0;
        for (ItemStack s : items) {
            if (s != null && !s.getType().isAir()) n++;
        }
        return n;
    }

    /**
     * Try to merge each stored item into the player's real ender chest (slots 0-26).
     * Mutates the {@code stored} array in place: drained items become null, overage stays.
     */
    private static void partialDrain(Player player, ItemStack[] stored) {
        Inventory ender = player.getEnderChest();
        ItemStack[] real = ender.getContents();
        boolean anyChange = false;

        for (int i = 0; i < stored.length; i++) {
            ItemStack item = stored[i];
            if (item == null || item.getType().isAir()) continue;

            // first pass: merge into matching partial stacks
            for (int j = 0; j < EnderChestManager.VANILLA_SIZE && item.getAmount() > 0; j++) {
                ItemStack slot = real[j];
                if (slot == null || slot.getType().isAir()) continue;
                if (!slot.isSimilar(item)) continue;
                int max = slot.getMaxStackSize();
                int room = max - slot.getAmount();
                if (room <= 0) continue;
                int move = Math.min(room, item.getAmount());
                slot.setAmount(slot.getAmount() + move);
                item.setAmount(item.getAmount() - move);
                anyChange = true;
            }

            // second pass: empty slots
            for (int j = 0; j < EnderChestManager.VANILLA_SIZE && item.getAmount() > 0; j++) {
                if (real[j] == null || real[j].getType().isAir()) {
                    int max = item.getMaxStackSize();
                    if (item.getAmount() <= max) {
                        real[j] = item.clone();
                        item.setAmount(0);
                    } else {
                        ItemStack put = item.clone();
                        put.setAmount(max);
                        real[j] = put;
                        item.setAmount(item.getAmount() - max);
                    }
                    anyChange = true;
                }
            }

            stored[i] = (item.getAmount() > 0) ? item : null;
        }

        if (anyChange) {
            ender.setContents(real);
        }
    }

    private void showStatus(CommandSender sender) {
        sender.sendMessage("§6--- nixEnderChest ---");
        sender.sendMessage("  Mode: " + (EnderChestManager.isEnabled()
            ? "§aENABLED§r — ender chests open as §b" + EnderChestManager.EXPANDED_SIZE + " slots§r"
            : "§eDISABLED§r — ender chests open as §b" + EnderChestManager.VANILLA_SIZE + " slots§r §7(items in 28-54 hidden but preserved)"));
        sender.sendMessage("§7  Subcommands:");
        sender.sendMessage("    §e/nec enable§r           §7— open as 54-slot (default)");
        sender.sendMessage("    §e/nec disable§r          §7— open as 27-slot; safe wind-down before uninstall");
        sender.sendMessage("    §e/nec drain [player]§r   §7— move items from 28-54 down into 1-27 where they fit; report overage");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("nixenderchest.admin")) return Collections.emptyList();
        if (args.length == 1) return filter(List.of("status", "enable", "disable", "drain"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("drain")) {
            List<String> out = new ArrayList<>();
            Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
            return filter(out, args[1]);
        }
        return Collections.emptyList();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String p = prefix.toLowerCase();
        return options.stream().filter(s -> s.toLowerCase().startsWith(p)).toList();
    }
}
