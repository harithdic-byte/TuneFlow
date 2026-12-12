package com.tuneflow.mixin;

import com.tuneflow.core.sky.SkyTint;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Blends the fog/horizon colour towards the music accent (see SkyModel / SkyTint).
 *
 * Target = FogRenderer#getFogColor(Camera, float, ClientWorld, int, float) -> Vector4f.
 * Written with INTERMEDIARY names (class_758 / method_62185), verified against real 1.21.11 jars, so it works
 * in a normal launcher (Battly, Prism, vanilla...) without needing a Yarn refmap. `require = 0` and the
 * config's defaultRequire=0 mean that if the target ever fails to resolve (e.g. in a Yarn dev environment,
 * or a different Minecraft build) the mixin is skipped and the mod keeps working without the fog tint.
 */
@Mixin(targets = "net.minecraft.class_758", remap = false)
public abstract class FogTintMixin {

    @Inject(method = "method_62185", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void tuneflow$tintFog(CallbackInfoReturnable<Vector4f> cir) {
        try {
            Vector4f v = cir.getReturnValue();
            if (v == null || SkyTint.mix <= 0.001f) return;
            float[] rgb = { v.x, v.y, v.z };
            SkyTint.apply(rgb);
            cir.setReturnValue(new Vector4f(rgb[0], rgb[1], rgb[2], v.w));
        } catch (Throwable ignored) {
            // never let a cosmetic tint break rendering
        }
    }
}
