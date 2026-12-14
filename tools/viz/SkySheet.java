import com.tuneflow.core.render3d.*;
import com.tuneflow.core.sky.SkyPreset;
import com.tuneflow.core.sky3d.*;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/** Offline visual check of the 3D sky scenes: a perspective software projection of the real emitted quads (painter order). */
public class SkySheet {
    static final class Q { float[] p = new float[12]; int c; boolean glow; float d; }

    static List<Q> collect(SkyScene3D sc, SkyCtx c) {
        List<Q> out = new ArrayList<>();
        Emitter e = new Emitter((p, nx, ny, nz, argb, g) -> { Q q = new Q(); System.arraycopy(p, 0, q.p, 0, 12); q.c = argb; q.glow = g; out.add(q); });
        sc.build(e, c);
        return out;
    }

    static double render(Graphics2D g, List<Q> qs, int W, int H, float yawDeg, float pitchDeg, float fovDeg, boolean draw) {
        double yr = Math.toRadians(yawDeg), pr = Math.toRadians(pitchDeg);
        // camera basis (forward = SkyHole convention: yaw 0 looks along +Z)
        double fx = -Math.sin(yr) * Math.cos(pr), fy = Math.sin(pr), fz = Math.cos(yr) * Math.cos(pr);
        double rx = Math.cos(yr), rz = Math.sin(yr);                       // right
        double ux = -Math.sin(pr) * -Math.sin(yr) * -1, uy = Math.cos(pr), uz = 0;
        // up = right x forward
        double upx = (0 * fz - rz * fy), upy = (rz * fx - rx * fz), upz = (rx * fy - 0 * fx);
        double f = 0.5 * H / Math.tan(Math.toRadians(fovDeg) / 2);
        for (Q q : qs) { float dx = 0, dy = 0, dz = 0; for (int i = 0; i < 4; i++) { dx += q.p[i*3]; dy += q.p[i*3+1]; dz += q.p[i*3+2]; } q.d = (float) Math.sqrt(dx*dx+dy*dy+dz*dz) / 4; }
        List<Q> sorted = new ArrayList<>(qs);
        sorted.sort((a, b) -> Float.compare(b.d, a.d));
        double score = 0;
        for (Q q : sorted) {
            int[] xs = new int[4], ys = new int[4]; boolean ok = true; double wsum = 0;
            for (int i = 0; i < 4; i++) {
                double x = q.p[i*3], y = q.p[i*3+1], z = q.p[i*3+2];
                double zc = x*fx + y*fy + z*fz, xc = x*rx + z*rz, yc = x*upx + y*upy + z*upz;
                if (zc < 1) { ok = false; break; }
                xs[i] = (int) (W / 2 + xc / zc * f); ys[i] = (int) (H / 2 - yc / zc * f);
            }
            if (!ok) continue;
            int minx = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])), maxx = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
            int miny = Math.min(Math.min(ys[0], ys[1]), Math.min(ys[2], ys[3])), maxy = Math.max(Math.max(ys[0], ys[1]), Math.max(ys[2], ys[3]));
            if (maxx < 0 || minx > W || maxy < 0 || miny > H) continue;
            score += ((q.c >>> 24) / 255.0) * Math.min(4000, (maxx - minx + 1) * (maxy - miny + 1));
            if (draw) {
                int a = q.c >>> 24; if (a < 3) continue;
                g.setComposite(AlphaComposite.SrcOver);
                g.setColor(new Color((q.c >> 16) & 255, (q.c >> 8) & 255, q.c & 255, a));
                g.fillPolygon(xs, ys, 4);
            }
        }
        return score;
    }

    public static void main(String[] a) throws Exception {
        int cols = 5, W = 480, H = 270;
        List<SkyPreset> ps = SkyPreset.all();
        if (a.length > 1) { ps = new ArrayList<>(); for (int i = 1; i < a.length; i++) ps.add(SkyPreset.byId(a[i])); }
        int rows = (ps.size() + cols - 1) / cols;
        BufferedImage sheet = new BufferedImage(cols * W, rows * H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (int k = 0; k < ps.size(); k++) {
            SkyPreset p = ps.get(k);
            SkyCtx c = new SkyCtx();
            c.t = 7.3; c.top = 0xFF000000 | p.top; c.horizon = 0xFF000000 | p.horizon; c.l1 = 0xFF000000 | p.light1; c.l2 = 0xFF000000 | p.light2;
            c.quality = 2; c.R = 80; c.vis = 1; c.beat = 0.3f; c.starAmount = p.stars; c.auroraAmount = p.aurora; c.weather = p.weather.name(); c.camY = 1.6f;
            List<Q> qs = collect(SkyScenes.forPreset(p), c);
            BufferedImage tile = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D tg = tile.createGraphics();
            tg.setPaint(new GradientPaint(0, 0, new Color(0x070A16), 0, H, new Color(0x16223A)));
            tg.fillRect(0, 0, W, H);
            tg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float bestYaw = 0, bestPitch = 25; double best = -1;
            for (int yw = 0; yw < 360; yw += 20) for (float pt : new float[] { 10, 28, 45 }) { double s = render(tg, qs, W, H, yw, pt, 85, false); if (s > best) { best = s; bestYaw = yw; bestPitch = pt; } }
            render(tg, qs, W, H, bestYaw, bestPitch, 85, true);
            tg.setColor(Color.WHITE); tg.setFont(new Font("SansSerif", Font.BOLD, 14)); tg.drawString(p.id + "  (" + qs.size() + " quads)", 8, 18);
            g.drawImage(tile, (k % cols) * W, (k / cols) * H, null);
        }
        javax.imageio.ImageIO.write(sheet, "png", new java.io.File(a[0]));
        System.out.println("wrote " + a[0]);
    }
}
