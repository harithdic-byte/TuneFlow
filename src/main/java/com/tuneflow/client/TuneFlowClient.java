package com.tuneflow.client;

import com.tuneflow.client.gui.SettingsScreen;
import com.tuneflow.client.net.BridgeApi;
import com.tuneflow.core.settings.TuneFlowSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Entry point. Keeps every 0.1 entry: K opens the menu, /tuneflow, /tuneflow hud, /tuneflow lyrics. */
public final class TuneFlowClient implements ClientModInitializer {
    private static KeyBinding openKey;
    private static KeyBinding peekKey;

    @Override
    public void onInitializeClient() {
        TuneFlowRuntime.init(FabricLoader.getInstance().getConfigDir());

        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("tuneflow", "controls"));
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.tuneflow.open_menu", InputUtil.Type.KEYSYM, 75, category));
        peekKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.tuneflow.peek_hud", InputUtil.Type.KEYSYM, -1, category));

        HudElementRegistry.addLast(Identifier.of("tuneflow", "music_hud"), (context, tickCounter) -> TuneFlowRuntime.renderHud(context));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new SettingsScreen());
            }
            while (peekKey.wasPressed()) {
                TuneFlowRuntime.LIVE.poke();
            }
            TuneFlowRuntime.autosave();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> TuneFlowRuntime.saveNow());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
            ClientCommandManager.literal("tuneflow")
                .executes(ctx -> {
                    MinecraftClient mc = MinecraftClient.getInstance();
                    mc.execute(() -> mc.setScreen(new SettingsScreen()));
                    return 1;
                })
                .then(ClientCommandManager.literal("hud").executes(ctx -> {
                    TuneFlowSettings s = TuneFlowRuntime.settings;
                    s.hudMode = s.hudMode == TuneFlowSettings.HudMode.OFF ? TuneFlowSettings.HudMode.AUTO : TuneFlowSettings.HudMode.OFF;
                    TuneFlowRuntime.markDirty();
                    ctx.getSource().sendFeedback(Text.literal("TuneFlow HUD: " + s.hudMode));
                    return 1;
                }))
                .then(ClientCommandManager.literal("lyrics").executes(ctx -> {
                    TuneFlowSettings s = TuneFlowRuntime.settings;
                    s.skyLyrics = !s.skyLyrics;
                    TuneFlowRuntime.markDirty();
                    ctx.getSource().sendFeedback(Text.literal("TuneFlow sky lyrics: " + (s.skyLyrics ? "on" : "off")));
                    return 1;
                }))
                .then(ClientCommandManager.literal("peek").executes(ctx -> {
                    TuneFlowRuntime.LIVE.poke();
                    return 1;
                }))
                .then(ClientCommandManager.literal("next").executes(ctx -> {
                    BridgeApi.control("next");
                    return 1;
                }))
                .then(ClientCommandManager.literal("previous").executes(ctx -> {
                    BridgeApi.control("previous");
                    return 1;
                }))
                .then(ClientCommandManager.literal("playpause").executes(ctx -> {
                    BridgeApi.control("play_pause");
                    return 1;
                }))
                .then(ClientCommandManager.literal("reset").executes(ctx -> {
                    TuneFlowRuntime.settings.resetToDefaults();
                    TuneFlowRuntime.markDirty();
                    ctx.getSource().sendFeedback(Text.literal("TuneFlow settings reset."));
                    return 1;
                }))
        ));
    }
}
