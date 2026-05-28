package net.lunix.nixenderchest.fabric;

import net.fabricmc.api.ModInitializer;
import net.lunix.nixenderchest.NixEnderChestCommon;

public class NixEnderChestFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        NixEnderChestCommon.init();
    }
}
