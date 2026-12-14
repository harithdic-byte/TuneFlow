package com.tuneflow.core.sky3d;

import com.tuneflow.core.render3d.Emitter;

/** One sky look as real 3D geometry. Implementations are pure (no Minecraft types) and independent of each other. */
public interface SkyScene3D {
    /** The {@code SkyPreset} id this scene draws. */
    String id();

    /** Emits the geometry for this frame around the emitter origin (the anchor). Must keep the emitter stack balanced. */
    void build(Emitter e, SkyCtx c);
}
