package com.tuneflow.client.hud;

import com.tuneflow.core.color.Argb;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import com.tuneflow.core.text.BidiText;

import java.util.HashMap;
import java.util.Map;

/**
 * 2D drawing helpers built ONLY on DrawContext.fill / fillGradient / drawText / matrices / scissor
 * (the calls confirmed present in the 1.21.11 jars). Rounded shapes are drawn as stacked row fills.
 */
public final class Ui {
    private Ui() {}

    public static final int TEXT_H = 9;

    public static TextRenderer font() { return MinecraftClient.getInstance().textRenderer; }

    private static final Map<String, OrderedText> RTL = new HashMap<>();

    /** Arabic / Hebrew text, shaped and reordered by us (vanilla only does this when the game language is RTL). */
    private static OrderedText rtl(String s) {
        OrderedText o = RTL.get(s);
        if (o == null) {
            if (RTL.size() > 300) RTL.clear();
            o = Text.literal(BidiText.visual(s)).asOrderedText();
            RTL.put(s, o);
        }
        return o;
    }

    public static int textWidth(String s) {
        if (s == null || s.isEmpty()) return 0;
        return BidiText.needs(s) ? font().getWidth(rtl(s)) : font().getWidth(s);
    }

    public static void text(DrawContext c, String s, int x, int y, int color, boolean shadow) {
        if (s == null || s.isEmpty() || Argb.a(color) < 5) return; // alpha < 4 would render opaque in vanilla
        if (BidiText.needs(s)) c.drawText(font(), rtl(s), x, y, color, shadow);
        else c.drawText(font(), s, x, y, color, shadow);
    }

    public static void textRight(DrawContext c, String s, int right, int y, int color, boolean shadow) {
        text(c, s, right - textWidth(s), y, color, shadow);
    }

    public static void textCentered(DrawContext c, String s, int cx, int y, int color, boolean shadow) {
        text(c, s, cx - textWidth(s) / 2, y, color, shadow);
    }

    private static final Map<String, String> FIT = new HashMap<>();

    /** Ellipsises text to fit maxW pixels (cached). */
    public static String fit(String s, int maxW) {
        if (s == null || s.isEmpty() || textWidth(s) <= maxW) return s == null ? "" : s;
        String ck = maxW + "|" + s;
        String hit = FIT.get(ck);
        if (hit != null) return hit;
        int ell = textWidth("...");
        int end = s.length();
        while (end > 0 && textWidth(s.substring(0, end)) + ell > maxW) end--;
        String out = s.substring(0, Math.max(0, end)).stripTrailing() + "...";
        if (FIT.size() > 300) FIT.clear();
        FIT.put(ck, out);
        return out;
    }

    // ------------------------------------------------------------------ shapes

    private static int inset(int r, int row) {
        double dy = r - row - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
    }

    public static void roundRect(DrawContext c, int x, int y, int w, int h, int r, int color) {
        if (Argb.a(color) == 0 || w <= 0 || h <= 0) return;
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) { c.fill(x, y, x + w, y + h, color); return; }
        c.fill(x, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int in = inset(r, i);
            c.fill(x + in, y + i, x + w - in, y + i + 1, color);
            c.fill(x + in, y + h - 1 - i, x + w - in, y + h - i, color);
        }
    }

    /** 1px outline following the rounded corners (drawn separately so translucent fills never double-blend). */
    public static void roundBorder(DrawContext c, int x, int y, int w, int h, int r, int color) {
        if (Argb.a(color) == 0 || w <= 2 || h <= 2) return;
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) {
            c.fill(x, y, x + w, y + 1, color);
            c.fill(x, y + h - 1, x + w, y + h, color);
            c.fill(x, y + 1, x + 1, y + h - 1, color);
            c.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
            return;
        }
        int prev = inset(r, 0);
        c.fill(x + prev, y, x + w - prev, y + 1, color);
        c.fill(x + prev, y + h - 1, x + w - prev, y + h, color);
        for (int i = 1; i < r; i++) {
            int in = inset(r, i);
            int span = Math.max(1, prev - in);
            c.fill(x + in, y + i, x + in + span, y + i + 1, color);
            c.fill(x + w - in - span, y + i, x + w - in, y + i + 1, color);
            c.fill(x + in, y + h - 1 - i, x + in + span, y + h - i, color);
            c.fill(x + w - in - span, y + h - 1 - i, x + w - in, y + h - i, color);
            prev = in;
        }
        c.fill(x, y + r, x + 1, y + h - r, color);
        c.fill(x + w - 1, y + r, x + w, y + h - r, color);
    }

    /** Soft halo: three expanding translucent layers drawn behind a panel. */
    public static void glow(DrawContext c, int x, int y, int w, int h, int r, int color, float strength) {
        if (strength <= 0.01f) return;
        for (int k = 3; k >= 1; k--) {
            int a = Math.round(255 * strength * 0.085f / k);
            if (a < 2) continue;
            roundRect(c, x - k * 2, y - k * 2, w + k * 4, h + k * 4, r + k * 2, Argb.withAlpha(color, a));
        }
    }

    public static void vGradient(DrawContext c, int x1, int y1, int x2, int y2, int top, int bottom) {
        if (x2 <= x1 || y2 <= y1) return;
        c.fillGradient(x1, y1, x2, y2, top, bottom);
    }
}
