package com.viniison.marblerace;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.List;
import java.util.Locale;

/**
 * Clean, full-bleed flat 2D vector renderer matching Simple Marble Race's iconic look:
 * pastel pink funnel maze, coral-on-navy Plinko, sunny orange sky blocks,
 * cosmic zig-zag wavy trails, and MIKAN mechanical dark checkerboard.
 */
public final class SimpleMarbleRenderer {
    private static final int[] BG_COLOR = {
        0xFFF6A6BA, // 0: Pastel Pink
        0xFF11264A, // 1: Midnight Navy
        0xFFFCA83A, // 2: Sunny Orange
        0xFF051B78, // 3: Cosmic Royal Blue
        0xFF090C14  // 4: MIKAN Dark
    };
    private static final int[] WALL_COLOR = {
        0xFF6E1D2A, // 0: Maroon
        0xFFF05A50, // 1: Coral Red
        0xFFD97822, // 2: Terracotta Orange
        0xFF1E64D8, // 3: Electric Royal
        0xFF38BDF8  // 4: Neon Cyan
    };
    private static final int[] PEG_COLOR = {
        0xFF6E1D2A,
        0xFFF05A50,
        0xFFBA5D12,
        0xFF2878F0,
        0xFFFACC15
    };
    private static final int[] CUP_FILL = {
        0xFFAD4E5E,
        0xFF233F70,
        0xFFE58C35,
        0xFF0E2EA8,
        0xFF142038
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float cameraY = 0f;

    public void resetCamera() {
        cameraY = 0f;
    }

    public void render(Canvas canvas, SimpleMarbleEngine engine, boolean exporting, boolean showNames) {
        if (canvas.getWidth() <= 0 || canvas.getHeight() <= 0) return;

        int t = engine.theme;
        canvas.drawColor(BG_COLOR[t]);

        float scale = Math.min(
            canvas.getWidth() / SimpleMarbleEngine.WORLD_W,
            canvas.getHeight() / 980f
        );
        float viewH = canvas.getHeight() / scale;

        float focusY = engine.cameraFocusY();
        float targetCam = Math.max(0f, Math.min(SimpleMarbleEngine.FINISH_Y + 460f - viewH, focusY - viewH * 0.44f));
        if (engine.elapsed < 0.05f) {
            cameraY = targetCam;
        } else {
            cameraY += (targetCam - cameraY) * (exporting ? 0.16f : 0.19f);
        }

        canvas.save();
        canvas.translate((canvas.getWidth() - SimpleMarbleEngine.WORLD_W * scale) * 0.5f, 0f);
        canvas.scale(scale, scale);
        canvas.translate(0f, -cameraY);

        float topY = cameraY - 220f;
        float botY = cameraY + viewH + 220f;

        // 1. Flat Vector Background Scenery (Clouds / Stars / Checkerboard)
        drawScenery(canvas, t, topY, botY);

        // 2. Finish Doorway Inner Fill (like Print 4's maroon cup at bottom!)
        if (botY >= 8860f) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setColor(CUP_FILL[t]);
            canvas.drawRect(445f, 8890f, 635f, SimpleMarbleEngine.FINISH_Y + 420f, paint);

            // Checkered finish strip inside cup throat
            for (int c = 0; c < 6; c++) {
                paint.setColor(c % 2 == 0 ? Color.WHITE : 0xFF111827);
                canvas.drawRect(455f + c * 28.3f, SimpleMarbleEngine.FINISH_Y - 12f,
                    455f + (c + 1) * 28.3f, SimpleMarbleEngine.FINISH_Y + 12f, paint);
            }
        }

        // 3. Solid Angled Ramps, Funnels & Walls
        for (SimpleMarbleEngine.Wall w : engine.walls) {
            float minY = Math.min(w.y1, w.y2) - 50f;
            float maxY = Math.max(w.y1, w.y2) + 50f;
            if (maxY < topY || minY > botY) continue;

            paint.reset();
            paint.setAntiAlias(true);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w.r * 2f);
            if (w.bouncy) {
                paint.setColor(t == 2 ? 0xFFBA5D12 : (t == 4 ? 0xFF39FF14 : 0xFFFFD166));
            } else if (t == 3 && w.x1 == SimpleMarbleEngine.CORRIDOR_L && w.x2 == SimpleMarbleEngine.CORRIDOR_L) {
                paint.setColor(0xFFF01E28); // Signature red left strip in Cosmic screenshot!
            } else {
                paint.setColor(WALL_COLOR[t]);
            }
            canvas.drawLine(w.x1, w.y1, w.x2, w.y2, paint);
        }

        // 4. Plinko Pegs, Diamonds & Bounce Blocks
        for (SimpleMarbleEngine.Peg p : engine.pegs) {
            if (p.y < topY || p.y > botY) continue;
            float r = p.r * (1f + p.flash * 0.22f);
            paint.reset();
            paint.setAntiAlias(true);

            if (p.kind == 1) {
                // Diamond bumper (Cosmic screenshot!)
                path.reset();
                path.moveTo(p.x, p.y - r * 1.35f);
                path.lineTo(p.x + r * 0.95f, p.y);
                path.lineTo(p.x, p.y + r * 1.35f);
                path.lineTo(p.x - r * 0.95f, p.y);
                path.close();
                paint.setColor(p.flash > 0f ? Color.WHITE : PEG_COLOR[t]);
                canvas.drawPath(path, paint);
            } else if (p.kind == 2) {
                // Flat bouncy block (Sunny orange screenshot!)
                paint.setColor(p.flash > 0f ? 0xFFFFF3B0 : PEG_COLOR[t]);
                canvas.drawRoundRect(p.x - r * 1.25f, p.y - r * 0.85f, p.x + r * 1.25f, p.y + r * 0.85f, 10f, 10f, paint);
            } else {
                paint.setColor(p.flash > 0f ? 0xFFFFE600 : PEG_COLOR[t]);
                canvas.drawCircle(p.x, p.y, r, paint);
            }
        }

        // 5. Rotating Cross Windmills & Paddles
        for (SimpleMarbleEngine.Spinner sp : engine.spinners) {
            if (sp.cy < topY - 140f || sp.cy > botY + 140f) continue;
            int arms = sp.blades == 4 ? 2 : 1;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(sp.thick * 2f);
            paint.setColor(t == 4 ? 0xFFFACC15 : WALL_COLOR[t]);
            for (int b = 0; b < arms; b++) {
                double ang = sp.angle + (b == 1 ? Math.PI * 0.5 : 0.0);
                float c = (float) Math.cos(ang) * sp.length;
                float s = (float) Math.sin(ang) * sp.length;
                canvas.drawLine(sp.cx - c, sp.cy - s, sp.cx + c, sp.cy + s, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(sp.cx, sp.cy, sp.thick * 0.65f, paint);
        }

        // 6. Iconic Black Starting Ring (Simple Marble Race signature!)
        float pop = engine.ringPopProgress();
        if (pop < 1f) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(44f * (1f - pop));
            int alpha = Math.max(0, Math.min(255, (int) (255f * (1f - pop))));
            paint.setColor((alpha << 24) | 0x0D1117);
            canvas.drawCircle(SimpleMarbleEngine.RING_CX, SimpleMarbleEngine.RING_CY,
                SimpleMarbleEngine.RING_R + pop * 65f, paint);
        }

        // 7. Marble Trails (Wavy Ribbon / Speed Streaks / Comet)
        for (SimpleMarbleEngine.Marble m : engine.marbles) {
            if (m.y < topY - 120f || m.y > botY + 120f) continue;
            drawTrail(canvas, m, engine.trailStyle);
        }

        // 8. Marbles with Character Portraits
        for (SimpleMarbleEngine.Marble m : engine.marbles) {
            if (m.y < topY - 80f || m.y > botY + 80f) continue;
            drawMarble(canvas, m, showNames);
        }

        // Clean vector countdown inside ring
        if (engine.running && engine.isRingClosed()) {
            int count = Math.max(1, (int) Math.ceil(SimpleMarbleEngine.INTRO_DURATION - engine.elapsed));
            paint.reset();
            paint.setAntiAlias(true);
            paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(128f);
            paint.setColor(0x55000000);
            canvas.drawText(String.valueOf(count), SimpleMarbleEngine.RING_CX + 4f, SimpleMarbleEngine.RING_CY + 46f, paint);
            paint.setColor(Color.WHITE);
            canvas.drawText(String.valueOf(count), SimpleMarbleEngine.RING_CX, SimpleMarbleEngine.RING_CY + 42f, paint);
        }

        canvas.restore();

        // 9. Clean End-of-Race Podium Overlay
        if (engine.finished >= engine.marbles.size() && !engine.marbles.isEmpty()) {
            canvas.save();
            canvas.scale(scale, scale);
            drawPodium(canvas, viewH, engine.ranked());
            canvas.restore();
        }
    }

    private void drawScenery(Canvas c, int t, float topY, float botY) {
        if (t == 4) {
            // MIKAN dark checkerboard
            paint.reset();
            paint.setColor(0xFF111726);
            float start = (float) Math.floor(topY / 68f) * 68f;
            for (float y = start; y < botY; y += 68f) {
                int row = (int) (y / 68f);
                for (int x = 0; x < 1080; x += 68) {
                    if (((x / 68) + row) % 2 == 0) {
                        c.drawRect(x, y, x + 68f, y + 68f, paint);
                    }
                }
            }
            return;
        }

        if (t == 3) {
            // Cosmic 4-point stars
            paint.reset();
            paint.setAntiAlias(true);
            paint.setColor(0x667CC4FA);
            paint.setStrokeWidth(3f);
            float start = (float) Math.floor(topY / 260f) * 260f;
            for (float y = start; y < botY; y += 260f) {
                int idx = Math.abs((int) (y / 260f));
                float sx = 140f + (idx * 317) % 800;
                float sy = y + 90f;
                c.drawLine(sx - 16f, sy, sx + 16f, sy, paint);
                c.drawLine(sx, sy - 16f, sx, sy + 16f, paint);
            }
            return;
        }

        // Cute Fluffy Flat White Clouds (Prints 1, 2, 4!)
        int cloudColor = (t == 2) ? 0xFFFFF5E4 : 0xF2FFFFFF;
        float start = (float) Math.floor(topY / 420f) * 420f;
        for (float y = start; y < botY; y += 420f) {
            int idx = Math.abs((int) (y / 420f));
            float cx1 = 165f + (idx * 271) % 740;
            float cy1 = y + 130f;
            drawFluffyCloud(c, cx1, cy1, 0.85f + (idx % 3) * 0.22f, cloudColor);
        }
    }

    private void drawFluffyCloud(Canvas c, float x, float y, float sc, int color) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(color);
        c.drawCircle(x, y, 52f * sc, paint);
        c.drawCircle(x - 46f * sc, y + 12f * sc, 38f * sc, paint);
        c.drawCircle(x + 48f * sc, y + 10f * sc, 41f * sc, paint);
        c.drawRoundRect(x - 78f * sc, y + 10f * sc, x + 80f * sc, y + 48f * sc, 20f * sc, 20f * sc, paint);
    }

    private void drawTrail(Canvas c, SimpleMarbleEngine.Marble m, int style) {
        if (m.trailCount < 3) return;

        if (style == SimpleMarbleEngine.TRAIL_STREAKS) {
            // Vertical/directional motion lines (Print 2!)
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStrokeWidth(3.5f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            int tail = (m.trailCursor - Math.min(6, m.trailCount) + SimpleMarbleEngine.TRAIL_LEN) % SimpleMarbleEngine.TRAIL_LEN;
            float tx = m.trailX[tail], ty = m.trailY[tail];
            for (int lane = -1; lane <= 1; lane++) {
                paint.setColor((m.racer.color & 0x00FFFFFF) | (lane == 0 ? 0xBB000000 : 0x77000000));
                float off = lane * m.r * 0.48f;
                c.drawLine(m.x + off, m.y, tx + off, ty, paint);
            }
            return;
        }

        if (style == SimpleMarbleEngine.TRAIL_WAVY) {
            // Signature Simple Marble Race Wavy Zig-Zag Ribbon Trail (Print 3!)
            path.reset();
            for (int i = 0; i < m.trailCount; i++) {
                int idx = (m.trailCursor - m.trailCount + i + SimpleMarbleEngine.TRAIL_LEN) % SimpleMarbleEngine.TRAIL_LEN;
                float px = m.trailX[idx], py = m.trailY[idx];
                float wave = (float) Math.sin(i * 1.55f) * 9f * ((float) i / m.trailCount);
                if (i == 0) path.moveTo(px + wave, py);
                else path.lineTo(px + wave, py);
            }
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(m.r * 0.68f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor((m.racer.color & 0x00FFFFFF) | 0x99000000);
            c.drawPath(path, paint);
            return;
        }

        // Smooth colorful comet trail
        for (int i = 0; i < m.trailCount; i++) {
            int idx = (m.trailCursor - m.trailCount + i + SimpleMarbleEngine.TRAIL_LEN) % SimpleMarbleEngine.TRAIL_LEN;
            float ratio = (i + 1f) / m.trailCount;
            int alpha = (int) (ratio * 140f);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setColor((m.racer.color & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(m.trailX[idx], m.trailY[idx], m.r * 0.78f * ratio, paint);
        }
    }

    private void drawMarble(Canvas c, SimpleMarbleEngine.Marble m, boolean showName) {
        float x = m.x, y = m.y, r = m.r;

        // Crisp dark outline + bright colored border (Simple Marble Race style!)
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0xFF111827);
        c.drawCircle(x, y, r + 4f, paint);
        paint.setColor(m.racer.color);
        c.drawCircle(x, y, r + 1.5f, paint);

        Bitmap avatar = m.racer.avatar;
        if (avatar != null && !avatar.isRecycled() && avatar.getWidth() > 0 && avatar.getHeight() > 0) {
            paint.setColor(0xFFF8FAFC);
            c.drawCircle(x, y, r - 2f, paint);
            BitmapShader sh = new BitmapShader(avatar, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix mat = new Matrix();
            float sc = Math.max((r * 2f) / avatar.getWidth(), (r * 2f) / avatar.getHeight());
            mat.setScale(sc, sc);
            mat.postTranslate(x - avatar.getWidth() * sc * 0.5f, y - avatar.getHeight() * sc * 0.5f);
            sh.setLocalMatrix(mat);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);
            paint.setShader(sh);
            c.drawCircle(x, y, r - 2f, paint);
            paint.setShader(null);
        } else {
            paint.setColor(m.racer.color);
            c.drawCircle(x, y, r - 2f, paint);
            paint.setColor(0xFF111827);
            paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(r * 0.95f);
            String ini = m.racer.name.isEmpty() ? "?" : m.racer.name.substring(0, Math.min(2, m.racer.name.length())).toUpperCase(Locale.ROOT);
            c.drawText(ini, x, y + r * 0.34f, paint);
        }

        // Subtle glossy highlight
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0x55FFFFFF);
        c.drawCircle(x - r * 0.28f, y - r * 0.28f, r * 0.28f, paint);

        if (showName && m.place == 0) {
            String nm = m.racer.name.length() > 11 ? m.racer.name.substring(0, 10) + "…" : m.racer.name;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            paint.setTextSize(Math.max(18f, r * 0.62f));
            paint.setTextAlign(Paint.Align.CENTER);
            float tw = paint.measureText(nm);
            paint.setColor(0xB8090D16);
            c.drawRoundRect(x - tw * 0.5f - 8f, y - r - 30f, x + tw * 0.5f + 8f, y - r - 6f, 8f, 8f, paint);
            paint.setColor(Color.WHITE);
            c.drawText(nm, x, y - r - 11f, paint);
        }
    }

    private void drawPodium(Canvas c, float viewH, List<SimpleMarbleEngine.Marble> ranked) {
        float cy = viewH * 0.45f;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0xE60B111E);
        c.drawRoundRect(90f, cy - 250f, 990f, cy + 250f, 34f, 34f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(6f);
        paint.setColor(0xFFFFD166);
        c.drawRoundRect(90f, cy - 250f, 990f, cy + 250f, 34f, 34f, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(0xFFFFD166);
        paint.setTextSize(54f);
        c.drawText("🏆 VENCEDOR DA CORRIDA!", 540f, cy - 165f, paint);

        SimpleMarbleEngine.Marble first = ranked.get(0);
        SimpleMarbleEngine.Marble hero = new SimpleMarbleEngine.Marble(first.racer, 74f);
        hero.x = 540f;
        hero.y = cy - 42f;
        hero.place = 1;
        drawMarble(c, hero, false);

        paint.setColor(Color.WHITE);
        paint.setTextSize(46f);
        c.drawText("1º  " + first.racer.name.toUpperCase(Locale.ROOT), 540f, cy + 88f, paint);

        if (ranked.size() >= 2) {
            StringBuilder sub = new StringBuilder("🥈 2º " + ranked.get(1).racer.name);
            if (ranked.size() >= 3) sub.append("     🥉 3º ").append(ranked.get(2).racer.name);
            paint.setColor(0xFFCBD5E1);
            paint.setTextSize(28f);
            c.drawText(sub.toString(), 540f, cy + 150f, paint);
        }

        paint.setColor(0xFF39FF14);
        paint.setTextSize(26f);
        c.drawText("COMENTE SE A SUA BOLINHA VENCEU!", 540f, cy + 208f, paint);
    }
}
