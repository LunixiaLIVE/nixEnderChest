package net.lunix.nixenderchest.mixin;

import net.minecraft.world.inventory.PlayerEnderChestContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PlayerEnderChestContainer.class)
public class PlayerEnderChestContainerMixin {

    @ModifyArg(
        method = "<init>()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/SimpleContainer;<init>(I)V")
    )
    private static int nec$expandSize(int original) {
        return 54;
    }
}
