package net.lunix.nixenderchest;

import org.bukkit.plugin.java.JavaPlugin;

public class NixEnderChestPaper extends JavaPlugin {

    @Override
    public void onEnable() {
        EnderChestManager.init(this);
        getServer().getPluginManager().registerEvents(new EnderChestListener(), this);
        var cmd = getCommand("nixenderchest");
        if (cmd != null) {
            var handler = new EnderChestCommand();
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }
    }

    @Override
    public void onDisable() {
        EnderChestManager.flushAllOpen();
    }
}
