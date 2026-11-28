package com.viniison.marblerace;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.Locale;

/**
 * Renders the MIKAN-style Elimination Marble Race (dark checkerboard, yellow arms,
 * conveyor belts, left DROPOUTS chute and right CLASSIFICADOS chute) in 9:16 or 16:9.
 */
public final class MikanEliminationRenderer {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public void render(Canvas canvas, MikanEliminationEngine engine) {
        if (canvas.getWidth() <= 0 || canvas.getHeight() <= 0) return;

        // Fill outer canvas with signature dark checkerboard
        canvas.drawColor(0xFF080B11);
        paint.reset();
        paint.setColor(0xFF0F141F);
        int sq = Math.max(24, canvas.getWidth() / 18);
        for (int y = 0; y < canvas.getHeight(); y += sq) {
            for (int x = 0; x < canvas.getWidth(); x += sq) {
                if (((x / sq) + (y / sq)) % 2 == 0) {
                    canvas.drawRect(x, y, x + sq, y + sq, paint);
                }
            }
        }

        // Fit 1080 x 1520 virtual arena cleanly into either 9:16 or 16:9
        float sx = canvas.getWidth() / MikanEliminationEngine.WORLD_W;
        float sy = canvas.getHeight() / MikanEliminationEngine.WORLD_H;
        float scale = Math.min(sx, sy);
        float ox = (canvas.getWidth() - MikanEliminationEngine.WORLD_W * scale) * 0.5f;
        float oy = (canvas.getHeight() - MikanEliminationEngine.WORLD_H * scale) * 0.5f;

        canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(scale, scale);

        float w = MikanEliminationEngine.WORLD_W;
        float side = MikanEliminationEngine.SIDE_W;
        float top = MikanEliminationEngine.TOP_Y;
        float gate = MikanEliminationEngine.GATE_Y;

        // Left Chute: DROPOUTS
        drawBox(canvas, 10f, top, side - 8f, gate, 0xFF0E1726, 0xFF2563EB, 5f);
        canvas.save();
        canvas.translate(42f, (top + gate) * 0.5f);
        canvas.rotate(-90f);
        drawText(canvas, "DROPOUTS", 0f, 0f, 32f, 0x6660A5FA, true);
        canvas.restore();

        for (int i = 0; i < engine.dropouts.size(); i++) {
            MikanEliminationEngine.Marble d = engine.dropouts.get(i);
            float dy = gate - 36f - i * 54f;
            if (dy > top + 28f) drawMarble(canvas, d.racer, (10f + side - 8f) * 0.5f, dy, 23f, false);
        }

        // Right Chute: CLASSIFICADOS
        drawBox(canvas, w - side + 8f, top, w - 10f, gate, 0xFF0E1726, 0xFFFACC15, 5f);
        canvas.save();
        canvas.translate(w - 32f, (top + gate) * 0.5f);
        canvas.rotate(90f);
        drawText(canvas, "CLASSIFICADOS", 0f, 0f, 30f, 0x66FACC15, true);
        canvas.restore();

        for (int i = 0; i < engine.qualified.size(); i++) {
            MikanEliminationEngine.Marble q = engine.qualified.get(i);
            float qy = gate - 36f - i * 54f;
            if (qy > top + 28f) drawMarble(canvas, q.racer, w - (side * 0.5f), qy, 23f, false);
        }

        // Arena Border & Gate
        drawBox(canvas, side, top, w - side, gate, 0x33080C14, 0xFF38BDF8, 6f);
        boolean open = engine.qualified.size() < engine.quota;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(open ? 0x3839FF14 : 0x55FF3B5C);
        canvas.drawRect(side + 4f, gate - 38f, w - side - 4f, gate - 2f, paint);
        drawText(
            canvas,
            open ? ("ZONA SEGURA (" + engine.qualified.size() + "/" + engine.quota + ")") : "VAGAS ENCERRADAS!",
            w * 0.5f, gate - 12f, 22f, open ? 0xFF39FF14 : 0xFFFF3B5C, true
        );

        // Conveyor Belts
        for (MikanEliminationEngine.Belt b : engine.belts) {
            float hw = b.w * 0.5f, hh = b.h * 0.5f;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setColor(0xFFCBD5E1);
            canvas.drawRoundRect(b.x - hw, b.y - hh, b.x + hw, b.y + hh, hh, hh, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5f);
            paint.setColor(0xFF334155);
            canvas.drawRoundRect(b.x - hw, b.y - hh, b.x + hw, b.y + hh, hh, hh, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF64748B);
            canvas.drawCircle(b.x - hw + hh, b.y, hh - 4f, paint);
            canvas.drawCircle(b.x + hw - hh, b.y, hh - 4f, paint);
        }

        // Pads / Piano Bumpers
        for (MikanEliminationEngine.Pad pad : engine.pads) {
            float r = pad.r * (1f + pad.flash * 0.2f);
            if (pad.piano) {
                paint.reset();
                paint.setAntiAlias(true);
                paint.setColor(pad.flash > 0f ? 0xFFFFE600 : 0xFFF8FAFC);
                canvas.drawRoundRect(pad.x - r * 1.1f, pad.y - r * 0.75f, pad.x + r * 1.1f, pad.y + r * 0.75f, 6f, 6f, paint);
                paint.setColor(0xFF0F172A);
                for (int k = -1; k <= 1; k++) {
                    float kx = pad.x + k * (r * 0.55f);
                    canvas.drawRect(kx - 3f, pad.y - r * 0.75f, kx + 3f, pad.y + r * 0.15f, paint);
                }
            } else {
                paint.reset();
                paint.setAntiAlias(true);
                paint.setColor(0xFF0B0F19);
                canvas.drawCircle(pad.x, pad.y, r, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6f);
                paint.setColor(pad.flash > 0f ? 0xFFFFE600 : 0xFF00E5FF);
                canvas.drawCircle(pad.x, pad.y, r, paint);
            }
        }

        // Yellow Rotating Arms
        for (MikanEliminationEngine.Arm arm : engine.arms) {
            float c = (float) Math.cos(arm.angle);
            float s = (float) Math.sin(arm.angle);
            float ax = arm.cx - c * arm.length, ay = arm.cy - s * arm.length;
            float bx = arm.cx + c * arm.length, by = arm.cy + s * arm.length;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFF0F172A);
            paint.setStrokeWidth(arm.thickness * 2f + 6f);
            canvas.drawLine(ax, ay, bx, by, paint);
            paint.setColor(arm.color);
            paint.setStrokeWidth(arm.thickness * 2f);
            canvas.drawLine(ax, ay, bx, by, paint);
            paint.setColor(0xFF1E293B);
            canvas.drawCircle(arm.cx, arm.cy, arm.thickness + 3f, paint);
        }

        // Trails & Active Marbles
        for (MikanEliminationEngine.Marble m : engine.marbles) {
            if (m.eliminated || m.qualified) continue;
            for (int i = 0; i < m.trailCount; i++) {
                int idx = (m.trailIdx - m.trailCount + i + m.trailX.length) % m.trailX.length;
                float t = (i + 1f) / m.trailCount;
                int alpha = (int) (t * 135f);
                paint.reset();
                paint.setAntiAlias(true);
                paint.setColor((m.racer.color & 0x00FFFFFF) | (alpha << 24));
                canvas.drawCircle(m.trailX[idx], m.trailY[idx], m.r * 0.72f * t, paint);
            }
        }
        for (MikanEliminationEngine.Marble m : engine.marbles) {
            if (m.eliminated || m.qualified) continue;
            drawMarble(canvas, m.racer, m.x, m.y, m.r, true);
        }

        // Top Header HUD
        paint.reset();
        paint.setColor(0xE6080C16);
        canvas.drawRect(0f, 0f, w, top - 12f, paint);
        int alive = engine.marbles.size() - engine.dropouts.size();
        String head = alive <= 2 ? "GRANDE FINAL 1v1 • MIKAN" : ("FASE " + engine.stage + " • ELIMINATION MARBLE RACE");
        drawText(canvas, head, w * 0.5f, 58f, 34f, 0xFFFACC15, true);
        drawText(
            canvas,
            String.format(Locale.US, "Vivos: %d/%d  •  Eliminados: %d  •  %.1fs",
                alive, engine.marbles.size(), engine.dropouts.size(), engine.elapsed),
            w * 0.5f, 106f, 22f, 0xFFCBD5E1, true
        );

        // Countdown
        if (engine.elapsed < 2.2f) {
            int sec = Math.max(1, 3 - (int) (engine.elapsed * 1.35f));
            drawBox(canvas, 280f, 610f, w - 280f, 860f, 0xDD080C16, 0xFFFFE600, 5f);
            drawText(canvas, String.valueOf(sec), w * 0.5f, 745f, 120f, 0xFFFFE600, true);
            drawText(canvas, "ESCOLHA SUA BOLINHA!", w * 0.5f, 825f, 28f, Color.WHITE, true);
        } else if (engine.bannerTimer > 0f && !engine.banner.isEmpty() && !engine.finished) {
            drawBox(canvas, 140f, 210f, w - 140f, 286f, 0xEE080C16, 0xFFFF3B5C, 4f);
            drawText(canvas, engine.banner, w * 0.5f, 258f, 28f, 0xFFFFE600, true);
        }

        // Champion Overlay
        if (engine.finished && engine.champion != null) {
            paint.reset();
            paint.setColor(0xCC060910);
            canvas.drawRect(0f, 0f, w, MikanEliminationEngine.WORLD_H, paint);
            drawText(canvas, "GRANDE CAMPEÃO!", w * 0.5f, 560f, 56f, 0xFFFFE600, true);
            drawMarble(canvas, engine.champion.racer, w * 0.5f, 725f, 92f, false);
            drawText(canvas, engine.champion.racer.name.toUpperCase(Locale.ROOT), w * 0.5f, 880f, 48f, Color.WHITE, true);
            drawText(canvas, "COMENTE QUEM VOCÊ ESCOLHEU!", w * 0.5f, 950f, 27f, 0xFF39FF14, true);
        }

        canvas.restore();
    }

    private void drawBox(Canvas c, float l, float t, float r, float b, int fill, int stroke, float sw) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(fill);
        c.drawRect(l, t, r, b, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(sw);
        paint.setColor(stroke);
        c.drawRect(l, t, r, b, paint);
    }

    private void drawText(Canvas c, String s, float x, float y, float size, int color, boolean center) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        if (center) paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, x, y, paint);
    }

    private void drawMarble(Canvas c, RaceEngine.Racer racer, float x, float y, float r, boolean showName) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(racer.color);
        c.drawCircle(x, y, r + 3f, paint);

        Bitmap avatar = racer.avatar;
        if (avatar != null && !avatar.isRecycled() && avatar.getWidth() > 0 && avatar.getHeight() > 0) {
            BitmapShader shader = new BitmapShader(avatar, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            float sc = Math.max((r * 2f) / avatar.getWidth(), (r * 2f) / avatar.getHeight());
            m.setScale(sc, sc);
            m.postTranslate(x - avatar.getWidth() * sc * 0.5f, y - avatar.getHeight() * sc * 0.5f);
            shader.setLocalMatrix(m);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setShader(shader);
            c.drawCircle(x, y, r - 2f, paint);
            paint.setShader(null);
        } else {
            paint.setColor(0xFF0F172A);
            c.drawCircle(x, y, r - 3f, paint);
            String ini = racer.name.isEmpty() ? "?" : racer.name.substring(0, Math.min(2, racer.name.length())).toUpperCase(Locale.ROOT);
            drawText(c, ini, x, y + r * 0.34f, r * 0.85f, racer.color, true);
        }

        if (showName) {
            String nm = racer.name.length() > 11 ? racer.name.substring(0, 10) + "…" : racer.name;
            drawText(c, nm, x, y - r - 10f, Math.max(16f, r * 0.55f), Color.WHITE, true);
        }
    }
}
