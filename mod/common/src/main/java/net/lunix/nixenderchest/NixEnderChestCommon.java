package net.lunix.nixenderchest;

import com.mojang.brigadier.CommandDispatcher;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class NixEnderChestCommon {

    public static final String MOD_ID = "nixenderchest";
    public static final Logger LOGGER = LoggerFactory.getLogger("nixEnderChest");

    public static final int VANILLA_SIZE = 27;
    public static final int EXPANDED_SIZE = 54;

    public static void init() {
        CommandRegistrationEvent.EVENT.register((dispatcher, buildContext, environment) ->
            registerCommands(dispatcher)
        );
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("nixenderchest")
            .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
            .executes(ctx -> showHelp(ctx.getSource()))
            .then(Commands.literal("drain")
                .executes(ctx -> drainAll(ctx.getSource(), false))
                .then(Commands.literal("apply")
                    .executes(ctx -> drainAll(ctx.getSource(), true)))
                .then(Commands.argument("player", EntityArgument.players())
                    .executes(ctx -> drainTargets(ctx.getSource(), EntityArgument.getPlayers(ctx, "player"), false))
                    .then(Commands.literal("apply")
                        .executes(ctx -> drainTargets(ctx.getSource(), EntityArgument.getPlayers(ctx, "player"), true)))));

        var rootNode = dispatcher.register(root);
        dispatcher.register(
            Commands.literal("nec")
                .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .redirect(rootNode)
        );
    }

    private static int showHelp(CommandSourceStack src) {
        src.sendSystemMessage(Component.literal(ChatFormatting.GOLD + "--- nixEnderChest ---"));
        src.sendSystemMessage(Component.literal("  Ender chests are " + ChatFormatting.AQUA + EXPANDED_SIZE + " slots" + ChatFormatting.RESET + " (double-chest size)."));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.YELLOW + "/nec drain" + ChatFormatting.RESET + "                    — report which online players have items in slots 28-54"));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.YELLOW + "/nec drain apply" + ChatFormatting.RESET + "              — consolidate items into slots 1-27; skip + report any that won't fit"));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.YELLOW + "/nec drain <player>" + ChatFormatting.RESET + "           — dryrun for one player"));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.YELLOW + "/nec drain <player> apply" + ChatFormatting.RESET + "     — apply to one player"));
        src.sendSystemMessage(Component.literal(ChatFormatting.GRAY + "  Run before removing the mod — vanilla silently drops items in slots 28-54."));
        return 1;
    }

    private static int drainAll(CommandSourceStack src, boolean apply) {
        var server = src.getServer();
        if (server == null) return 0;
        return drainTargets(src, server.getPlayerList().getPlayers(), apply);
    }

    private static int drainTargets(CommandSourceStack src, Collection<ServerPlayer> players, boolean apply) {
        List<String> wouldFit = new ArrayList<>();
        List<String> wouldNotFit = new ArrayList<>();
        List<String> empty = new ArrayList<>();
        int applied = 0;
        int skipped = 0;

        for (ServerPlayer player : players) {
            PlayerEnderChestContainer container = player.getEnderChestInventory();
            if (container == null) continue;
            if (!hasExcess(container)) {
                empty.add(player.getName().getString());
                continue;
            }
            if (canConsolidate(container)) {
                wouldFit.add(player.getName().getString());
                if (apply) {
                    if (consolidate(container)) applied++;
                    else skipped++;
                }
            } else {
                wouldNotFit.add(player.getName().getString());
                skipped++;
            }
        }

        src.sendSystemMessage(Component.literal(ChatFormatting.GOLD + "--- nixEnderChest drain " + (apply ? "(APPLIED)" : "(dryrun)") + " ---"));
        src.sendSystemMessage(Component.literal("  Scanned " + ChatFormatting.AQUA + players.size() + ChatFormatting.RESET + " online player(s)."));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.GRAY + "Empty (slots 28-54 clear): " + empty.size()));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.GREEN + "Will fit into vanilla 27 slots: " + wouldFit.size() + ChatFormatting.RESET + (wouldFit.isEmpty() ? "" : " — " + String.join(", ", wouldFit))));
        if (!wouldNotFit.isEmpty()) {
            src.sendSystemMessage(Component.literal("  " + ChatFormatting.RED + "TOO FULL — will lose items if mod removed: " + wouldNotFit.size() + ChatFormatting.RESET + " — " + String.join(", ", wouldNotFit)));
        }
        if (apply) {
            src.sendSystemMessage(Component.literal("  Applied: " + ChatFormatting.GREEN + applied + ChatFormatting.RESET + ", skipped: " + ChatFormatting.RED + skipped));
            if (!wouldNotFit.isEmpty()) {
                src.sendSystemMessage(Component.literal(ChatFormatting.YELLOW + "  Skipped players still have items in slots 28-54. They must be handled manually before removing the mod."));
                LOGGER.warn("[nixEnderChest] drain apply skipped {} player(s) with overflowing ender chests: {}", wouldNotFit.size(), String.join(", ", wouldNotFit));
            }
        }
        return 1;
    }

    private static boolean hasExcess(PlayerEnderChestContainer container) {
        for (int i = VANILLA_SIZE; i < container.getContainerSize(); i++) {
            if (!container.getItem(i).isEmpty()) return true;
        }
        return false;
    }

    private static boolean canConsolidate(PlayerEnderChestContainer container) {
        List<ItemStack> working = copyLower(container);
        for (ItemStack item : copyUpper(container)) {
            ItemStack remaining = tryInsert(working, item);
            if (!remaining.isEmpty()) return false;
        }
        return true;
    }

    private static boolean consolidate(PlayerEnderChestContainer container) {
        List<ItemStack> working = copyLower(container);
        for (ItemStack item : copyUpper(container)) {
            ItemStack remaining = tryInsert(working, item);
            if (!remaining.isEmpty()) return false;
        }
        for (int i = 0; i < VANILLA_SIZE; i++) {
            container.setItem(i, working.get(i));
        }
        for (int i = VANILLA_SIZE; i < container.getContainerSize(); i++) {
            container.setItem(i, ItemStack.EMPTY);
        }
        container.setChanged();
        return true;
    }

    private static List<ItemStack> copyLower(PlayerEnderChestContainer container) {
        List<ItemStack> out = new ArrayList<>(VANILLA_SIZE);
        for (int i = 0; i < VANILLA_SIZE; i++) {
            out.add(container.getItem(i).copy());
        }
        return out;
    }

    private static List<ItemStack> copyUpper(PlayerEnderChestContainer container) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = VANILLA_SIZE; i < container.getContainerSize(); i++) {
            ItemStack s = container.getItem(i);
            if (!s.isEmpty()) out.add(s.copy());
        }
        return out;
    }

    private static ItemStack tryInsert(List<ItemStack> working, ItemStack item) {
        ItemStack remaining = item.copy();
        for (int i = 0; i < working.size() && !remaining.isEmpty(); i++) {
            ItemStack slot = working.get(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, remaining)) {
                int max = Math.min(slot.getMaxStackSize(), remaining.getMaxStackSize());
                int room = max - slot.getCount();
                if (room > 0) {
                    int move = Math.min(room, remaining.getCount());
                    slot.grow(move);
                    remaining.shrink(move);
                }
            }
        }
        for (int i = 0; i < working.size() && !remaining.isEmpty(); i++) {
            ItemStack slot = working.get(i);
            if (slot.isEmpty()) {
                int max = remaining.getMaxStackSize();
                if (remaining.getCount() <= max) {
                    working.set(i, remaining.copy());
                    remaining.setCount(0);
                } else {
                    working.set(i, remaining.copyWithCount(max));
                    remaining.shrink(max);
                }
            }
        }
        return remaining;
    }
}
