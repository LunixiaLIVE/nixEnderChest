package net.lunix.nixenderchest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.platform.Platform;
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

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public class NixEnderChestCommon {

    public static final String MOD_ID = "nixenderchest";
    public static final Logger LOGGER = LoggerFactory.getLogger("nixEnderChest");

    public static final int VANILLA_SIZE = 27;
    public static final int EXPANDED_SIZE = 54;

    public static volatile boolean enabled = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static void init() {
        LifecycleEvent.SERVER_STARTED.register(server -> loadConfig());

        CommandRegistrationEvent.EVENT.register((dispatcher, buildContext, environment) ->
            registerCommands(dispatcher)
        );
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("nixenderchest")
            .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
            .executes(ctx -> showStatus(ctx.getSource()))
            .then(Commands.literal("status").executes(ctx -> showStatus(ctx.getSource())))
            .then(Commands.literal("enable").executes(ctx -> setEnabled(ctx.getSource(), true)))
            .then(Commands.literal("disable").executes(ctx -> setEnabled(ctx.getSource(), false)))
            .then(Commands.literal("drain")
                .executes(ctx -> drain(ctx.getSource(), null))
                .then(Commands.argument("player", EntityArgument.players())
                    .executes(ctx -> drain(ctx.getSource(), EntityArgument.getPlayers(ctx, "player")))));

        var rootNode = dispatcher.register(root);
        dispatcher.register(
            Commands.literal("nec")
                .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .redirect(rootNode)
        );
    }

    private static int showStatus(CommandSourceStack src) {
        src.sendSystemMessage(Component.literal(ChatFormatting.GOLD + "--- nixEnderChest ---"));
        src.sendSystemMessage(Component.literal(
            "  Mode: " + (enabled
                ? ChatFormatting.GREEN + "ENABLED" + ChatFormatting.RESET + " — ender chests open as " + ChatFormatting.AQUA + EXPANDED_SIZE + " slots"
                : ChatFormatting.YELLOW + "DISABLED" + ChatFormatting.RESET + " — ender chests open as " + ChatFormatting.AQUA + VANILLA_SIZE + " slots" + ChatFormatting.GRAY + " (items in 28-54 hidden but preserved)")
        ));
        src.sendSystemMessage(Component.literal(ChatFormatting.GRAY + "  Subcommands:"));
        src.sendSystemMessage(Component.literal(ChatFormatting.YELLOW + "    /nec enable" + ChatFormatting.GRAY + "          — open as 54-slot (default)"));
        src.sendSystemMessage(Component.literal(ChatFormatting.YELLOW + "    /nec disable" + ChatFormatting.GRAY + "         — open as 27-slot; safe wind-down before uninstall"));
        src.sendSystemMessage(Component.literal(ChatFormatting.YELLOW + "    /nec drain [player]" + ChatFormatting.GRAY + "  — move items from 28-54 down into 1-27 where they fit; report overage"));
        return 1;
    }

    private static int setEnabled(CommandSourceStack src, boolean state) {
        enabled = state;
        saveConfig();
        src.sendSystemMessage(Component.literal(
            "nixEnderChest: " + (state
                ? ChatFormatting.GREEN + "ENABLED" + ChatFormatting.RESET + " (ender chests open as " + EXPANDED_SIZE + " slots)"
                : ChatFormatting.YELLOW + "DISABLED" + ChatFormatting.RESET + " (ender chests open as " + VANILLA_SIZE + " slots; items in 28-54 hidden but preserved)")
        ));
        if (!state) {
            src.sendSystemMessage(Component.literal(ChatFormatting.GRAY + "  Players with open ender chests will see the change on their next open."));
            src.sendSystemMessage(Component.literal(ChatFormatting.GRAY + "  Run " + ChatFormatting.YELLOW + "/nec drain" + ChatFormatting.GRAY + " to consolidate items, then check for overage before uninstalling."));
        }
        return 1;
    }

    private static int drain(CommandSourceStack src, Collection<ServerPlayer> filter) {
        var server = src.getServer();
        if (server == null) return 0;
        Collection<ServerPlayer> targets = filter != null ? filter : server.getPlayerList().getPlayers();

        List<String> moved = new ArrayList<>();
        List<String> overage = new ArrayList<>();
        List<String> alreadyClean = new ArrayList<>();

        for (ServerPlayer player : targets) {
            PlayerEnderChestContainer container = player.getEnderChestInventory();
            if (container == null) continue;

            int hadBefore = countUpper(container);
            if (hadBefore == 0) {
                alreadyClean.add(player.getName().getString());
                continue;
            }

            partialDrain(container);

            int leftover = countUpper(container);
            if (leftover == 0) {
                moved.add(player.getName().getString());
            } else {
                overage.add(player.getName().getString() + " (" + leftover + ")");
            }
        }

        src.sendSystemMessage(Component.literal(ChatFormatting.GOLD + "--- nixEnderChest drain ---"));
        src.sendSystemMessage(Component.literal("  Scanned " + ChatFormatting.AQUA + targets.size() + ChatFormatting.RESET + " online player(s)."));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.GRAY + "Already clean: " + alreadyClean.size()));
        src.sendSystemMessage(Component.literal("  " + ChatFormatting.GREEN + "Fully drained into 1-27: " + moved.size() + ChatFormatting.RESET + (moved.isEmpty() ? "" : " — " + String.join(", ", moved))));
        if (overage.isEmpty()) {
            src.sendSystemMessage(Component.literal(ChatFormatting.GREEN + "  No overage. Safe to uninstall."));
        } else {
            src.sendSystemMessage(Component.literal(ChatFormatting.RED + "  OVERAGE — items still in slots 28-54: " + overage.size() + ChatFormatting.RESET + " — " + String.join(", ", overage)));
            src.sendSystemMessage(Component.literal(ChatFormatting.YELLOW + "  Resolve manually before uninstalling — vanilla silently drops anything past slot 27."));
            LOGGER.warn("[nixEnderChest] drain left overage for {} player(s): {}", overage.size(), String.join(", ", overage));
        }
        return 1;
    }

    private static int countUpper(PlayerEnderChestContainer container) {
        int n = 0;
        for (int i = VANILLA_SIZE; i < container.getContainerSize(); i++) {
            if (!container.getItem(i).isEmpty()) n++;
        }
        return n;
    }

    /**
     * Attempt to merge every non-empty stack in slots 28-54 into slots 1-27 (stack-merge first,
     * then empty slots). Stacks that don't fit are left in place.
     */
    private static void partialDrain(PlayerEnderChestContainer container) {
        boolean changed = false;
        for (int upper = VANILLA_SIZE; upper < container.getContainerSize(); upper++) {
            ItemStack item = container.getItem(upper);
            if (item.isEmpty()) continue;

            // first pass: merge into matching partial stacks in 0-26
            for (int lower = 0; lower < VANILLA_SIZE && !item.isEmpty(); lower++) {
                ItemStack slot = container.getItem(lower);
                if (slot.isEmpty()) continue;
                if (!ItemStack.isSameItemSameComponents(slot, item)) continue;
                int max = Math.min(slot.getMaxStackSize(), item.getMaxStackSize());
                int room = max - slot.getCount();
                if (room <= 0) continue;
                int move = Math.min(room, item.getCount());
                slot.grow(move);
                item.shrink(move);
                changed = true;
            }

            // second pass: place into empty slots in 0-26
            for (int lower = 0; lower < VANILLA_SIZE && !item.isEmpty(); lower++) {
                ItemStack slot = container.getItem(lower);
                if (!slot.isEmpty()) continue;
                int max = item.getMaxStackSize();
                if (item.getCount() <= max) {
                    container.setItem(lower, item.copy());
                    container.setItem(upper, ItemStack.EMPTY);
                    item = ItemStack.EMPTY;
                } else {
                    container.setItem(lower, item.copyWithCount(max));
                    item.shrink(max);
                }
                changed = true;
            }

            if (item.isEmpty()) {
                container.setItem(upper, ItemStack.EMPTY);
            }
        }
        if (changed) container.setChanged();
    }

    private static Path configPath() {
        return Platform.getConfigFolder().resolve("nixenderchest.json");
    }

    public static void loadConfig() {
        Path path = configPath();
        if (!Files.exists(path)) {
            saveConfig();
            return;
        }
        try (Reader r = Files.newBufferedReader(path)) {
            JsonObject obj = GSON.fromJson(r, JsonObject.class);
            if (obj != null && obj.has("enabled")) {
                enabled = obj.get("enabled").getAsBoolean();
            }
        } catch (Exception e) {
            LOGGER.warn("[nixEnderChest] Failed to load config: {}", e.getMessage());
        }
    }

    public static void saveConfig() {
        try {
            Path path = configPath();
            Files.createDirectories(path.getParent());
            try (Writer w = Files.newBufferedWriter(path)) {
                JsonObject obj = new JsonObject();
                obj.addProperty("enabled", enabled);
                GSON.toJson(obj, w);
            }
        } catch (Exception e) {
            LOGGER.warn("[nixEnderChest] Failed to save config: {}", e.getMessage());
        }
    }
}
