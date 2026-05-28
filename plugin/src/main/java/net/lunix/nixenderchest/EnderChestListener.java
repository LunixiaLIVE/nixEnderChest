package net.lunix.nixenderchest;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public class EnderChestListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.ENDER_CHEST) return;

        Player player = event.getPlayer();

        if (player.isSneaking()) {
            ItemStack item = event.getItem();
            if (item != null && item.getType().isBlock() && !item.getType().isAir()) {
                return;
            }
        }

        Block above = block.getRelative(BlockFace.UP);
        if (above.getType().isOccluding()) {
            return;
        }

        if (!EnderChestManager.isEnabled()) {
            // Disabled mode: let vanilla open the real 27-slot ender chest. Stored upper-27 stays on disk.
            return;
        }

        event.setCancelled(true);
        EnderChestManager.openFor(player);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!EnderChestManager.isManaged(event.getInventory())) return;
        EnderChestManager.onClose(player, event.getInventory());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Inventory close fires before quit; this is a safety net for any leaked tracking entries
        Player player = event.getPlayer();
        if (EnderChestManager.isOpen(player.getUniqueId())) {
            player.closeInventory();
        }
    }
}
