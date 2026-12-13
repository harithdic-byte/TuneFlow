package com.tuneflow.client.render3d;

import com.tuneflow.core.render3d.Sink;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;

import java.util.Arrays;

/** Collects quads from the pure model code (solid + glow) and writes them, double-sided, into a vertex consumer. */
final class QuadBatch implements Sink {
    static final class Buf {
        float[] v = new float[12 * 128];
        float[] n = new float[3 * 128];
        int[] c = new int[128];
        int count;

        void add(float[] p, float nx, float ny, float nz, int argb) {
            if (count == c.length) { v = Arrays.copyOf(v, v.length * 2); n = Arrays.copyOf(n, n.length * 2); c = Arrays.copyOf(c, c.length * 2); }
            System.arraycopy(p, 0, v, count * 12, 12);
            n[count * 3] = nx; n[count * 3 + 1] = ny; n[count * 3 + 2] = nz;
            c[count] = argb; count++;
        }

        void write(MatrixStack.Entry entry, VertexConsumer vc, int light) {
            for (int q = 0; q < count; q++) {
                int o = q * 12;
                float nx = n[q * 3], ny = n[q * 3 + 1], nz = n[q * 3 + 2];
                for (int i = 0; i < 4; i++) vertex(vc, entry, v[o + i * 3], v[o + i * 3 + 1], v[o + i * 3 + 2], c[q], light, nx, ny, nz);
                for (int k = 0; k < 4; k++) { // back face: reversed winding + normal, so culling can never hide a quad
                    int i = (4 - k) & 3;
                    vertex(vc, entry, v[o + i * 3], v[o + i * 3 + 1], v[o + i * 3 + 2], c[q], light, -nx, -ny, -nz);
                }
            }
        }
    }

    final Buf solid = new Buf(), glow = new Buf();
    int light = 0xF000F0;

    @Override
    public void quad(float[] p, float nx, float ny, float nz, int argb, boolean g) {
        (g ? glow : solid).add(p, nx, ny, nz, argb);
    }

    private static void vertex(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z, int argb, int light, float nx, float ny, float nz) {
        vc.vertex(e, x, y, z).color(argb).texture(0.5f, 0.5f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
    }
}
