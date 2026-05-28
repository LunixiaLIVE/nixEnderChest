package net.lunix.nixenderchest;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Forwards Container ops to a backing 54-slot PlayerEnderChestContainer but reports only 27 slots
 * to the consumer. Used when the mod is disabled so vanilla ChestMenu.threeRows can open over an
 * already-expanded container without tripping checkContainerSize. Items in backing slots 27-53 are
 * untouched and persist on disk.
 */
public class VanillaSizeView implements Container {

    private final Container backing;

    public VanillaSizeView(Container backing) {
        this.backing = backing;
    }

    @Override
    public int getContainerSize() {
        return NixEnderChestCommon.VANILLA_SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < NixEnderChestCommon.VANILLA_SIZE; i++) {
            if (!backing.getItem(i).isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return backing.getItem(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        return backing.removeItem(slot, amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return backing.removeItemNoUpdate(slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        backing.setItem(slot, stack);
    }

    @Override
    public void setChanged() {
        backing.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return backing.stillValid(player);
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < NixEnderChestCommon.VANILLA_SIZE; i++) {
            backing.setItem(i, ItemStack.EMPTY);
        }
    }

    @Override
    public int getMaxStackSize() {
        return backing.getMaxStackSize();
    }
}
