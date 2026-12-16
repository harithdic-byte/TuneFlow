package dev.harith.arcreactor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Identifier;

public final class HarithArcReactor implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricLoader.getInstance().getModContainer("harith_arc_reactor").ifPresent(container -> {
            boolean registered = ResourceLoader.registerBuiltinPack(
                Identifier.of("harith_arc_reactor", "arc_reactor_assets"), container,
                PackActivationType.DEFAULT_ENABLED);
            if (!registered) System.err.println("[Harith Arc Reactor] Failed to register built-in assets pack.");
        });
    }
}
