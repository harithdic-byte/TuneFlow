package com.tuneflow.core.render3d;

import com.tuneflow.core.cosmetic.Cosmetics;
import com.tuneflow.core.settings.TuneFlowSettings;

/**
 * Places the equipped cosmetics on a player. Body frame: origin = feet, +Z = body forward, +X = the player's left.
 * The caller sets up the emitter transform (world position + body yaw), this class does the per-slot offsets.
 */
public final class CosmeticRig {
    private CosmeticRig() {}

    /** Head, face, back and shoulder items. headYaw/headPitch are relative to the body, in degrees. */
    public static void emitWorn(Emitter e, TuneFlowSettings s, float headYaw, float headPitch, double t,
                                boolean showHeadAndBack) {
        if (!s.cosmetics) return;
        if (showHeadAndBack) {
            // head items rotate with the head around the neck pivot
            e.push().translate(0, 1.5f, 0).rotY(-headYaw).rotX(headPitch).translate(0, -1.5f, 0);
            item(e, s, Cosmetics.byId(s.cosHead), t);
            item(e, s, Cosmetics.byId(s.cosFace), t);
            e.pop();
            item(e, s, Cosmetics.byId(s.cosBack), t);
        }
        item(e, s, Cosmetics.byId(s.cosShoulder), t);
    }

    private static void item(Emitter e, TuneFlowSettings s, Cosmetics.Item it, double t) {
        if (it == null) return;
        float bob = it.anim == Cosmetics.Anim.BOB ? (float) Math.sin(t * 2.4) * 0.04f : 0f;
        e.push().translate(-it.right, it.up * 1f + bob, it.forward);
        if (it.slot == Cosmetics.Slot.HEAD || it.slot == Cosmetics.Slot.FACE) e.translate(0, 0, 0);
        CosmeticModels.build(e, it, s.cosTint, s.cosColor, s.cosSize, t);
        e.pop();
    }

    /** The pet at the current transform (caller places it in world space and turns it towards the player). */
    public static void emitPet(Emitter e, TuneFlowSettings s, double t) {
        if (!s.cosmetics) return;
        Cosmetics.Item pet = Cosmetics.byId(s.cosPet);
        if (pet == null) return;
        CosmeticModels.build(e, pet, s.cosTint, s.cosColor, s.cosSize, t);
    }

    /** A simple blocky mannequin (head, body, arms, legs), used by the menu preview. */
    public static void emitMannequin(Emitter e) {
        int skin = 0xFFC8A07A, shirt = 0xFF3C7DC8, pants = 0xFF2B3A5A;
        e.box(0, 1.5f, 0, 0.5f, 0.5f, 0.5f, skin, false);
        e.box(-0.12f, 1.52f, 0.26f, 0.07f, 0.07f, 0.02f, 0xFF111111, false);
        e.box(0.12f, 1.52f, 0.26f, 0.07f, 0.07f, 0.02f, 0xFF111111, false);
        e.box(0, 1.0f, 0, 0.5f, 0.75f, 0.25f, shirt, false);
        e.box(-0.37f, 1.0f, 0, 0.25f, 0.75f, 0.25f, shirt, false);
        e.box(0.37f, 1.0f, 0, 0.25f, 0.75f, 0.25f, shirt, false);
        e.box(-0.125f, 0.375f, 0, 0.25f, 0.75f, 0.25f, pants, false);
        e.box(0.125f, 0.375f, 0, 0.25f, 0.75f, 0.25f, pants, false);
    }
}
