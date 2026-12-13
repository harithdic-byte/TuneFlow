package com.tuneflow.client.gui;

import com.tuneflow.core.fx.KillEffect;
import com.tuneflow.core.render3d.CosmeticRig;
import com.tuneflow.core.render3d.Emitter;
import com.tuneflow.core.render3d.KillModels;
import com.tuneflow.core.render3d.SoftRaster;
import com.tuneflow.core.settings.TuneFlowSettings;
import net.minecraft.client.gui.DrawContext;

/**
 * Menu-side 3D viewer. It builds the same 3D models the world renderer uses and rasterises them with an orbit camera
 * the user can drag (yaw + pitch). Pure DrawContext fills, so it works inside any screen on any GL/Vulkan backend.
 */
final class Preview3D {
    private final SoftRaster raster = new SoftRaster();
    float yaw = 25f, pitch = 12f;
    private double idle = 0;
    boolean dragging;

    void dragBy(double dx, double dy) {
        yaw += (float) dx * 1.1f;
        pitch = Math.max(-35f, Math.min(60f, pitch - (float) dy * 0.8f));
        idle = 0;
    }

    void tick(float dt) {
        idle += dt;
        if (!dragging && idle > 1.5) yaw += dt * 22f;     // slow auto-spin until the user touches it again
    }

    private void flush(DrawContext c, int x, int y, int w, int h, float scale, float midY, float a) {
        raster.render((x0, yy, x1, argb) -> c.fill(x0, yy, x1, yy + 1, argb), yaw, pitch, scale, x + w / 2f, y + h / 2f, midY, x, y, x + w, y + h);
    }

    void drawCosmetics(DrawContext c, int x, int y, int w, int h, TuneFlowSettings s, double t, float a) {
        raster.clear();
        Emitter e = new Emitter(raster);
        e.alpha(a);
        CosmeticRig.emitMannequin(e);
        CosmeticRig.emitWorn(e, s, 0f, 0f, t, true);
        if (s.cosmetics && !s.cosPet.isEmpty()) {
            e.push().translate(1.35f, 0.75f + (float) Math.sin(t * 2.0) * 0.1f, 0.25f).rotY(-25f);
            CosmeticRig.emitPet(e, s, t);
            e.pop();
        }
        // floor disc so the rotation reads as 3D
        e.box(0, -0.03f, 0, 3.4f, 0.04f, 3.4f, 0xFF28323C, false);
        flush(c, x, y, w, h, (h - 14) / 2.35f, 1.05f, a);
    }

    void drawKill(DrawContext c, int x, int y, int w, int h, KillEffect fx, double age, TuneFlowSettings s, float a) {
        raster.clear();
        Emitter e = new Emitter(raster);
        e.alpha(a);
        float p = (float) (age / fx.seconds);
        boolean gone = p > 0.3f && (fx == KillEffect.SHATTER || fx == KillEffect.VOID || fx == KillEffect.SHADOWS);
        if (!gone) CosmeticRig.emitMannequin(e);
        e.box(0, -0.03f, 0, 4.6f, 0.04f, 4.6f, 0xFF28323C, false);
        int color = s.killFxCustomColor ? s.killFxColor : fx.defaultColor;
        // faceYaw follows the viewer so flat effects (claws, hand) always face the preview camera
        KillModels.build(e, fx, age, color, s.killFxStrength, 1234 + fx.ordinal(), 1.9f, -yaw);
        flush(c, x, y, w, h, h / 4.1f, 1.5f, a);
    }
}
