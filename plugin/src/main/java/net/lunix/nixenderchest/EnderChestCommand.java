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
        if (args.length == 0) {
            showHelp(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("drain")) {
            handleDrain(sender, args);
            return true;
        }
        showHelp(sender);
        return true;
    }

    private void handleDrain(CommandSender sender, String[] args) {
        boolean apply = false;
        Player target = null;

        if (args.length >= 2) {
            if (args[1].equalsIgnoreCase("apply")) {
                apply = true;
            } else {
                target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer §e" + args[1] + "§c is not online. Offline drain is not supported in v1.0.0.");
                    sender.sendMessage("§7Have them log in, or use §e/nec drain§7 to see offline players with stored items.");
                    return;
                }
                if (args.length >= 3 && args[2].equalsIgnoreCase("apply")) {
                    apply = true;
                }
            }
        }

        List<Player> onlineTargets = target != null
            ? Collections.singletonList(target)
            : new ArrayList<>(Bukkit.getOnlinePlayers());

        List<String> wouldFit = new ArrayList<>();
        List<String> wouldNotFit = new ArrayList<>();
        List<String> empty = new ArrayList<>();
        List<String> open = new ArrayList<>();
        int applied = 0;
        int skipped = 0;

        for (Player p : onlineTargets) {
            if (EnderChestManager.isOpen(p.getUniqueId())) {
                open.add(p.getName());
                continue;
            }
            ItemStack[] stored = EnderChestManager.loadStored(p.getUniqueId());
            if (!hasAny(stored)) {
                empty.add(p.getName());
                continue;
            }
            if (canConsolidate(p.getEnderChest().getContents(), stored)) {
                wouldFit.add(p.getName());
                if (apply) {
                    if (consolidate(p, stored)) applied++;
                    else skipped++;
                }
            } else {
                wouldNotFit.add(p.getName());
                skipped++;
            }
        }

        List<String> offlineWithData = target == null ? scanOfflineWithData() : Collections.emptyList();

        sender.sendMessage("§6--- nixEnderChest drain " + (apply ? "(APPLIED)" : "(dryrun)") + " ---");
        sender.sendMessage("  Scanned §b" + onlineTargets.size() + "§r online" + (target == null ? "" : " (filter: " + target.getName() + ")"));
        sender.sendMessage("  §7Empty (no stored items in slots 28-54): " + empty.size());
        sender.sendMessage("  §aWill fit into vanilla 27 slots:§r " + wouldFit.size() + (wouldFit.isEmpty() ? "" : " — " + String.join(", ", wouldFit)));
        if (!open.isEmpty()) {
            sender.sendMessage("  §eSKIPPED — chest currently open:§r " + open.size() + " — " + String.join(", ", open));
        }
        if (!wouldNotFit.isEmpty()) {
            sender.sendMessage("  §cTOO FULL — will lose items if plugin removed:§r " + wouldNotFit.size() + " — " + String.join(", ", wouldNotFit));
        }
        if (!offlineWithData.isEmpty()) {
            sender.sendMessage("  §eOffline with stored items (must log in to drain):§r " + offlineWithData.size() + " — " + String.join(", ", offlineWithData));
        }
        if (apply) {
            sender.sendMessage("  Applied: §a" + applied + "§r, skipped: §c" + skipped);
            if (!wouldNotFit.isEmpty()) {
                sender.sendMessage("§e  Skipped players still have items in slots 28-54. Resolve manually before removing the plugin.");
                EnderChestManager.plugin().getLogger().warning("drain apply skipped " + wouldNotFit.size() + " player(s) with overflowing ender chests: " + String.join(", ", wouldNotFit));
            }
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

    private static boolean canConsolidate(ItemStack[] real, ItemStack[] stored) {
        ItemStack[] working = copyOrEmpty(real, EnderChestManager.VANILLA_SIZE);
        for (ItemStack item : stored) {
            if (item == null || item.getType().isAir()) continue;
            ItemStack remaining = tryInsert(working, item.clone());
            if (remaining != null && remaining.getAmount() > 0) return false;
        }
        return true;
    }

    private static boolean consolidate(Player player, ItemStack[] stored) {
        Inventory ender = player.getEnderChest();
        ItemStack[] working = copyOrEmpty(ender.getContents(), EnderChestManager.VANILLA_SIZE);
        for (ItemStack item : stored) {
            if (item == null || item.getType().isAir()) continue;
            ItemStack remaining = tryInsert(working, item.clone());
            if (remaining != null && remaining.getAmount() > 0) return false;
        }
        ender.setContents(working);
        EnderChestManager.saveStored(player.getUniqueId(), new ItemStack[EnderChestManager.VANILLA_SIZE]);
        return true;
    }

    private static ItemStack[] copyOrEmpty(ItemStack[] src, int size) {
        ItemStack[] out = new ItemStack[size];
        for (int i = 0; i < size; i++) {
            out[i] = (i < src.length && src[i] != null && !src[i].getType().isAir()) ? src[i].clone() : null;
        }
        return out;
    }

    private static ItemStack tryInsert(ItemStack[] working, ItemStack item) {
        ItemStack remaining = item;
        for (int i = 0; i < working.length && remaining.getAmount() > 0; i++) {
            ItemStack slot = working[i];
            if (slot != null && slot.isSimilar(remaining)) {
                int max = slot.getMaxStackSize();
                int room = max - slot.getAmount();
                if (room > 0) {
                    int move = Math.min(room, remaining.getAmount());
                    slot.setAmount(slot.getAmount() + move);
                    remaining.setAmount(remaining.getAmount() - move);
                }
            }
        }
        for (int i = 0; i < working.length && remaining.getAmount() > 0; i++) {
            if (working[i] == null) {
                int max = remaining.getMaxStackSize();
                if (remaining.getAmount() <= max) {
                    working[i] = remaining.clone();
                    remaining.setAmount(0);
                } else {
                    ItemStack put = remaining.clone();
                    put.setAmount(max);
                    working[i] = put;
                    remaining.setAmount(remaining.getAmount() - max);
                }
            }
        }
        return remaining;
    }

    private void showHelp(CommandSender sender) {
        sender.sendMessage("§6--- nixEnderChest ---");
        sender.sendMessage("  Ender chests are §b" + EnderChestManager.EXPANDED_SIZE + " slots§r (double-chest size).");
        sender.sendMessage("  §e/nec drain§r                    — report which online players have items in slots 28-54");
        sender.sendMessage("  §e/nec drain apply§r              — consolidate items into slots 1-27; skip + report any that won't fit");
        sender.sendMessage("  §e/nec drain <player>§r           — dryrun for one player (must be online)");
        sender.sendMessage("  §e/nec drain <player> apply§r     — apply to one player");
        sender.sendMessage("§7  Run before removing the plugin — stored slot-28-54 items would be orphaned otherwise.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("nixenderchest.admin")) return Collections.emptyList();
        if (args.length == 1) return filter(List.of("drain"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("drain")) {
            List<String> out = new ArrayList<>();
            out.add("apply");
            Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
            return filter(out, args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("drain") && !args[1].equalsIgnoreCase("apply")) {
            return filter(List.of("apply"), args[2]);
        }
        return Collections.emptyList();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String p = prefix.toLowerCase();
        return options.stream().filter(s -> s.toLowerCase().startsWith(p)).toList();
    }
}
