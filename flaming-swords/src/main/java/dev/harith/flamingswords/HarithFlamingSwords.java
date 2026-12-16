package dev.harith.flamingswords;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Identifier;

public final class HarithFlamingSwords implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricLoader.getInstance().getModContainer("harith_flaming_swords").ifPresent(container -> {
            boolean registered = ResourceLoader.registerBuiltinPack(
                Identifier.of("harith_flaming_swords", "flaming_swords"),
                container,
                PackActivationType.DEFAULT_ENABLED
            );
            if (!registered) {
                System.err.println("[Harith Flaming Swords] Could not register the built-in flame pack.");
            }
        });
    }
}
