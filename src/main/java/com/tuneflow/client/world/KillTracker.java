package com.tuneflow.client.world;

import com.tuneflow.client.fx.KillListener;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Detects kills the local player really caused: remembers entities the player hit in the last few seconds
 * and reports one the moment it dies (health 0 / dead flag) or vanishes nearby.
 * Honest limit: kills by other players, arrows or TNT that never involved a melee hit by you are not detected.
 */
public final class KillTracker {
    private KillTracker() {}

    private static final class Tracked {
        double x, y, z; float h; boolean player; long lastHitTick;
    }

    private static final Map<Integer, Tracked> TRACKED = new LinkedHashMap<>();
    private static long tick;
    private static final int MEMORY_TICKS = 20 * 8;

    public static void register() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            try {
                if (entity instanceof LivingEntity && !(entity instanceof ArmorStandEntity) && entity != player) {
                    Tracked t = TRACKED.computeIfAbsent(entity.getId(), k -> new Tracked());
                    snapshot(t, entity);
                    t.lastHitTick = tick;
                    if (TRACKED.size() > 48) { var it = TRACKED.keySet().iterator(); it.next(); it.remove(); }
                }
            } catch (RuntimeException ignored) { }
            return ActionResult.PASS;
        });
    }

    private static void snapshot(Tracked t, Entity e) {
        t.x = e.getX(); t.y = e.getY(); t.z = e.getZ(); t.h = e.getHeight(); t.player = e instanceof PlayerEntity;
    }

    public static void tick(MinecraftClient mc, KillListener out) {
        tick++;
        if (mc.world == null || mc.player == null) { TRACKED.clear(); return; }
        Iterator<Map.Entry<Integer, Tracked>> it = TRACKED.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            Tracked t = en.getValue();
            if (tick - t.lastHitTick > MEMORY_TICKS) { it.remove(); continue; }
            Entity e = mc.world.getEntityById(en.getKey());
            boolean dead;
            if (e == null || e.isRemoved()) {
                dead = mc.player.squaredDistanceTo(t.x, t.y, t.z) < 48 * 48; // gone while close = killed (not unloaded far away)
            } else {
                snapshot(t, e);
                dead = e instanceof LivingEntity le && (le.isDead() || le.getHealth() <= 0f);
            }
            if (dead) {
                it.remove();
                try { out.onKill(en.getKey(), t.x, t.y, t.z, t.h, t.player); } catch (RuntimeException ignored) { }
            }
        }
    }
}
