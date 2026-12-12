package com.tuneflow.client.net;

import com.tuneflow.core.color.CoverGen;

import java.awt.image.BufferedImage;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Optional real album art. Downloads (http/https only, size-capped), decodes with ImageIO and reduces it to a
 * 32x32 pixel grid that the HUD renders as a pixel-art cover. Every failure (including a runtime without
 * java.desktop) just means "keep the generated cover".
 */
public final class CoverLoader {
    public static final int GRID = 32;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TuneFlow-Cover");
        t.setDaemon(true);
        return t;
    });

    private CoverLoader() {}

    public static void request(String url, Consumer<int[]> onReady) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        WORKER.execute(() -> {
            try {
                int[] px = load(url);
                if (px != null) onReady.accept(px);
            } catch (Throwable ignored) { /* keep the generated cover */ }
        });
    }

    static int[] load(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setConnectTimeout(3000);
            c.setReadTimeout(5000);
            c.setRequestProperty("User-Agent", "TuneFlow/0.2 Minecraft-Fabric");
            if (c.getResponseCode() != 200) return null;
            byte[] data;
            try (var in = c.getInputStream()) { data = in.readNBytes(3 * 1024 * 1024); }
            BufferedImage img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
            return CoverGen.downsample(argb, w, h, GRID);
        } finally {
            c.disconnect();
        }
    }
}
