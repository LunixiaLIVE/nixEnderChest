package net.lunix.nixenderchest.mixin;

import net.lunix.nixenderchest.NixEnderChestCommon;
import net.lunix.nixenderchest.VanillaSizeView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnderChestBlock.class)
public abstract class EnderChestBlockMixin {

    @Unique
    private static final Component nec$TITLE = Component.translatable("container.enderchest");

    @Inject(
        method = "useWithoutItem",
        at = @At("HEAD"),
        cancellable = true
    )
    private void nec$openSixRows(BlockState state, Level level, BlockPos pos, Player player,
                                 BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof EnderChestBlockEntity enderChestBE)) {
            return;
        }
        BlockPos abovePos = pos.above();
        if (level.getBlockState(abovePos).isRedstoneConductor(level, abovePos)) {
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }
        PlayerEnderChestContainer container = player.getEnderChestInventory();
        if (container == null) {
            return;
        }
        if (level.isClientSide()) {
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }
        container.setActiveChest(enderChestBE);
        if (NixEnderChestCommon.enabled) {
            player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> ChestMenu.sixRows(id, inv, container),
                nec$TITLE
            ));
        } else {
            VanillaSizeView view = new VanillaSizeView(container);
            player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> ChestMenu.threeRows(id, inv, view),
                nec$TITLE
            ));
        }
        player.awardStat(Stats.OPEN_ENDERCHEST);
        if (level instanceof ServerLevel serverLevel) {
            PiglinAi.angerNearbyPiglins(serverLevel, player, true);
        }
        cir.setReturnValue(InteractionResult.SUCCESS);
    }
}
