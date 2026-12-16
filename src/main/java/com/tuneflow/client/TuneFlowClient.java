package com.tuneflow.client;

import com.tuneflow.client.gui.SettingsScreen;
import com.tuneflow.client.fx.WorldFx;
import com.tuneflow.client.net.SpotifyService;
import com.tuneflow.client.world.KillTracker;
import com.tuneflow.core.fx.KillEffect;
import com.mojang.brigadier.arguments.StringArgumentType;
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

        HudElementRegistry.addLast(Identifier.of("tuneflow", "music_hud"), (context, tickCounter) -> {
            WorldFx.tickProgress = tickCounter.getTickProgress(false);
            TuneFlowRuntime.renderHud(context);
        });
        KillTracker.register();
        com.tuneflow.client.render3d.World3D.register();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new SettingsScreen());
            }
            while (peekKey.wasPressed()) {
                TuneFlowRuntime.LIVE.poke();
            }
            KillTracker.tick(client, WorldFx.INSTANCE);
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
                .then(ClientCommandManager.literal("diag").executes(ctx -> {
                    for (String line : com.tuneflow.client.net.BridgeApi.diagnostics()) ctx.getSource().sendFeedback(Text.literal("TuneFlow: " + line));
                    return 1;
                }))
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
                })
                .then(ClientCommandManager.literal("anchor").executes(ctx -> {
                    com.tuneflow.client.render3d.LyricsWorld3D.reanchor();
                    ctx.getSource().sendFeedback(Text.literal("TuneFlow lyrics: re-anchored in front of you (matters for 'World fixed')"));
                    return 1;
                }))
                .then(ClientCommandManager.literal("font").then(ClientCommandManager.argument("id", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
                    String id = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "id").trim();
                    var L = TuneFlowRuntime.lyrics;
                    if (!com.tuneflow.core.lyrics.LyricsText.validFontId(id)) {
                        ctx.getSource().sendFeedback(Text.literal("TuneFlow: not a font id. Use namespace:name of a font defined by a resource pack (assets/<ns>/font/<name>.json)"));
                        return 0;
                    }
                    L.fontCustom = id; L.fontCurrent = com.tuneflow.core.lyrics.LyricsConfig.FontFamily.CUSTOM; L.fontSecondary = com.tuneflow.core.lyrics.LyricsConfig.FontFamily.CUSTOM;
                    com.tuneflow.client.render3d.LyricsGlyphs.clear();
                    TuneFlowRuntime.markLyricsDirty();
                    ctx.getSource().sendFeedback(Text.literal("TuneFlow lyrics font: " + id + " (falls back to the default font if the pack is not loaded)"));
                    return 1;
                })))
                .then(ClientCommandManager.literal("hud").executes(ctx -> {
                    boolean on = TuneFlowRuntime.toggleLyricsManual();
                    ctx.getSource().sendFeedback(Text.literal("TuneFlow lyrics HUD manual show: " + (on ? "on" : "off") + " (used when 'Auto show' is off)"));
                    return 1;
                })))
                .then(ClientCommandManager.literal("peek").executes(ctx -> {
                    TuneFlowRuntime.LIVE.poke();
                    return 1;
                }))
                .then(ClientCommandManager.literal("next").executes(ctx -> {
                    TuneFlowRuntime.control("next");
                    return 1;
                }))
                .then(ClientCommandManager.literal("previous").executes(ctx -> {
                    TuneFlowRuntime.control("previous");
                    return 1;
                }))
                .then(ClientCommandManager.literal("playpause").executes(ctx -> {
                    TuneFlowRuntime.control("play_pause");
                    return 1;
                }))
                .then(ClientCommandManager.literal("killfx")
                    .then(ClientCommandManager.literal("play").executes(ctx -> {
                        WorldFx.INSTANCE.schedulePreview(0.1);
                        return 1;
                    }))
                    .then(ClientCommandManager.argument("effect", StringArgumentType.word()).executes(ctx -> {
                        String id = StringArgumentType.getString(ctx, "effect");
                        TuneFlowRuntime.settings.killFxId = id.equals("random") ? "random" : KillEffect.byId(id).id;
                        TuneFlowRuntime.markDirty();
                        ctx.getSource().sendFeedback(Text.literal("TuneFlow kill effect: " + TuneFlowRuntime.settings.killFxId));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("spotify")
                    .then(ClientCommandManager.literal("login").executes(ctx -> {
                        SpotifyService.startLogin();
                        ctx.getSource().sendFeedback(Text.literal("TuneFlow Spotify: " + SpotifyService.message()));
                        return 1;
                    }))
                    .then(ClientCommandManager.literal("logout").executes(ctx -> {
                        SpotifyService.logout();
                        ctx.getSource().sendFeedback(Text.literal("TuneFlow Spotify: logged out"));
                        return 1;
                    }))
                    .then(ClientCommandManager.literal("diag").executes(ctx -> {
                        for (String line : com.tuneflow.client.net.BridgeApi.diagnostics()) ctx.getSource().sendFeedback(Text.literal("TuneFlow: " + line));
                        return 1;
                    }))
                    .then(ClientCommandManager.literal("status").executes(ctx -> {
                        ctx.getSource().sendFeedback(Text.literal("TuneFlow Spotify: " + SpotifyService.status() + " " + SpotifyService.message()));
                        return 1;
                    }))
                    .then(ClientCommandManager.literal("clientid").then(ClientCommandManager.argument("id", StringArgumentType.word()).executes(ctx -> {
                        TuneFlowRuntime.settings.spotifyClientId = StringArgumentType.getString(ctx, "id").trim();
                        TuneFlowRuntime.markDirty();
                        ctx.getSource().sendFeedback(Text.literal("TuneFlow Spotify: Client ID saved. Redirect URI to register: " + SpotifyService.REDIRECT));
                        return 1;
                    }))))
                .then(ClientCommandManager.literal("reset").executes(ctx -> {
                    TuneFlowRuntime.settings.resetToDefaults();
                    TuneFlowRuntime.markDirty();
                    ctx.getSource().sendFeedback(Text.literal("TuneFlow settings reset."));
                    return 1;
                }))
        ));
    }
}
