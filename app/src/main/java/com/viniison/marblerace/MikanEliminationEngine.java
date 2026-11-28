package com.viniison.marblerace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Deterministic multi-stage MIKAN-style Elimination Marble Race engine.
 * Features rotating yellow linkage arms, conveyor belts, bounce blocks,
 * a left DROPOUTS column and a right QUALIFIED column.
 */
public final class MikanEliminationEngine {
    public static final float WORLD_W = 1080f;
    public static final float WORLD_H = 1520f;
    public static final float SIDE_W = 118f;
    public static final float TOP_Y = 150f;
    public static final float GATE_Y = 1390f;

    public static final class Arm {
        public final float cx, cy, length, angVel, thickness;
        public float angle;
        public final int color;
        Arm(float cx, float cy, float length, float angle, float angVel, float thickness, int color) {
            this.cx = cx;
            this.cy = cy;
            this.length = length;
            this.angle = angle;
            this.angVel = angVel;
            this.thickness = thickness;
            this.color = color;
        }
    }

    public static final class Belt {
        public final float x, y, w, h, speed;
        Belt(float x, float y, float w, float h, float speed) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.speed = speed;
        }
    }

    public static final class Pad {
        public final float x, y, r;
        public final boolean piano;
        public float flash = 0f;
        Pad(float x, float y, float r, boolean piano) {
            this.x = x;
            this.y = y;
            this.r = r;
            this.piano = piano;
        }
    }

    public static final class Marble {
        public final RaceEngine.Racer racer;
        public float x, y, vx, vy, r;
        public boolean qualified = false;
        public boolean eliminated = false;
        public int place = 0;
        public int eliminatedStage = 0;
        public float stallTime = 0f;
        public float lastY = 0f;
        public final float[] trailX = new float[16];
        public final float[] trailY = new float[16];
        public int trailCount = 0, trailIdx = 0;

        Marble(RaceEngine.Racer racer, float r) {
            this.racer = racer;
            this.r = r;
        }

        void markTrail() {
            trailX[trailIdx] = x;
            trailY[trailIdx] = y;
            trailIdx = (trailIdx + 1) % trailX.length;
            if (trailCount < trailX.length) trailCount++;
        }
    }

    public final long seed;
    public final ArrayList<Marble> marbles = new ArrayList<>();
    public final ArrayList<Marble> dropouts = new ArrayList<>();
    public final ArrayList<Marble> qualified = new ArrayList<>();
    public final ArrayList<Arm> arms = new ArrayList<>();
    public final ArrayList<Belt> belts = new ArrayList<>();
    public final ArrayList<Pad> pads = new ArrayList<>();
    public final ArrayList<String> eventTimeline = new ArrayList<>();

    public int stage = 1;
    public int quota = 1;
    public float elapsed = 0f;
    public float stageTime = 0f;
    public float transitionTimer = 0f;
    public String banner = "";
    public float bannerTimer = 0f;
    public boolean finished = false;
    public Marble champion = null;

    private final Random rng;

    public MikanEliminationEngine(List<RaceEngine.Racer> racers, long seed) {
        this.seed = seed;
        this.rng = new Random(seed ^ 0x5DEECE66DL);
        float radius = Math.max(22f, Math.min(34f, 250f / (float) Math.sqrt(Math.max(2, racers.size()))));
        for (RaceEngine.Racer r : racers) {
            marbles.add(new Marble(r, radius));
        }
        reset();
    }

    public void reset() {
        rng.setSeed(seed ^ 0x5DEECE66DL);
        dropouts.clear();
        qualified.clear();
        eventTimeline.clear();
        stage = 1;
        elapsed = 0f;
        stageTime = 0f;
        transitionTimer = 0f;
        banner = "";
        bannerTimer = 0f;
        finished = false;
        champion = null;
        for (Marble m : marbles) {
            m.qualified = false;
            m.eliminated = false;
            m.place = 0;
            m.eliminatedStage = 0;
            m.trailCount = 0;
            m.trailIdx = 0;
        }
        setupStage(1);
    }

    private void setupStage(int st) {
        arms.clear();
        belts.clear();
        pads.clear();
        qualified.clear();
        stageTime = 0f;
        transitionTimer = 0f;

        ArrayList<Marble> alive = new ArrayList<>();
        for (Marble m : marbles) if (!m.eliminated) alive.add(m);
        int elimCount = alive.size() > 9 ? 2 : 1;
        quota = Math.max(1, alive.size() - elimCount);

        float left = SIDE_W;
        float right = WORLD_W - SIDE_W;
        float arenaW = right - left;

        int cols = Math.min(6, Math.max(2, alive.size()));
        for (int i = 0; i < alive.size(); i++) {
            Marble m = alive.get(i);
            m.qualified = false;
            int col = i % cols;
            int row = i / cols;
            float spacing = Math.min(96f, (arenaW - 140f) / Math.max(1, cols - 1));
            m.x = (left + right) * 0.5f + (col - (cols - 1) * 0.5f) * spacing + (rng.nextFloat() - 0.5f) * 16f;
            m.y = TOP_Y + 54f + row * (m.r * 2.2f);
            m.vx = (rng.nextFloat() - 0.5f) * 260f;
            m.vy = 55f + rng.nextFloat() * 90f;
            m.stallTime = 0f;
            m.lastY = m.y;
            m.trailCount = 0;
            m.markTrail();
        }

        int rows = 4;
        for (int r = 0; r < rows; r++) {
            float y = TOP_Y + 230f + r * 245f;
            int pattern = (st + r) % 3;
            if (pattern == 0) {
                for (int i = 0; i < 3; i++) {
                    float cx = left + arenaW * (i + 0.5f) / 3f;
                    float dir = ((i + st + r) % 2 == 0) ? 1f : -1f;
                    arms.add(new Arm(
                        cx, y, arenaW / 7.1f, rng.nextFloat() * 6.28f,
                        dir * (2.0f + rng.nextFloat() * 1.3f), 13f, 0xFFFACC15
                    ));
                }
            } else if (pattern == 1) {
                float bw = arenaW * 0.36f;
                float dir = (st % 2 == 0) ? 1f : -1f;
                belts.add(new Belt(left + bw * 0.5f + 22f, y, bw, 34f, dir * 235f));
                belts.add(new Belt(right - bw * 0.5f - 22f, y, bw, 34f, -dir * 235f));
                arms.add(new Arm((left + right) * 0.5f, y, 68f, 0f, dir * 3.1f, 12f, 0xFF38BDF8));
            } else {
                for (int i = 0; i < 5; i++) {
                    float px = left + 76f + (arenaW - 152f) * i / 4f;
                    pads.add(new Pad(px, y + (i % 2 == 0 ? -14f : 14f), 25f, (i + r) % 2 == 0));
                }
            }
        }
    }

    public void advance(float dt) {
        if (finished || marbles.size() < 2) return;
        dt = Math.max(0f, Math.min(0.04f, dt));
        elapsed += dt;
        if (bannerTimer > 0f) bannerTimer = Math.max(0f, bannerTimer - dt);

        if (elapsed < 2.2f) return; // Opening countdown

        int subSteps = 2;
        float subDt = dt / subSteps;
        for (int s = 0; s < subSteps; s++) {
            stepPhysics(subDt);
            if (finished) break;
        }
    }

    private void stepPhysics(float dt) {
        for (Arm arm : arms) arm.angle += arm.angVel * dt;
        for (Pad pad : pads) if (pad.flash > 0f) pad.flash = Math.max(0f, pad.flash - dt * 2.5f);

        if (transitionTimer > 0f) {
            transitionTimer -= dt;
            if (transitionTimer <= 0f) {
                ArrayList<Marble> remaining = new ArrayList<>();
                for (Marble m : marbles) if (!m.eliminated) remaining.add(m);
                if (remaining.size() <= 1) {
                    Marble win = remaining.isEmpty() ? marbles.get(0) : remaining.get(0);
                    win.place = 1;
                    champion = win;
                    finished = true;
                    banner = "CAMPEÃO: " + win.racer.name.toUpperCase();
                    bannerTimer = 5f;
                } else {
                    stage++;
                    setupStage(stage);
                }
            }
            return;
        }

        stageTime += dt;
        float left = SIDE_W;
        float right = WORLD_W - SIDE_W;

        ArrayList<Marble> active = new ArrayList<>();
        for (Marble m : marbles) if (!m.eliminated && !m.qualified) active.add(m);

        for (Marble m : active) {
            m.vy += 680f * dt;
            m.vx *= 0.998f;
            m.x += m.vx * dt;
            m.y += m.vy * dt;

            if (m.x < left + m.r) {
                m.x = left + m.r;
                m.vx = Math.abs(m.vx) * 0.82f + 32f;
            } else if (m.x > right - m.r) {
                m.x = right - m.r;
                m.vx = -Math.abs(m.vx) * 0.82f - 32f;
            }
            if (m.y < TOP_Y + m.r) {
                m.y = TOP_Y + m.r;
                m.vy = Math.abs(m.vy) * 0.6f;
            }

            for (Arm arm : arms) collideArm(m, arm);
            for (Belt belt : belts) {
                if (Math.abs(m.x - belt.x) <= belt.w * 0.5f + m.r * 0.7f &&
                    Math.abs(m.y - belt.y) <= belt.h * 0.5f + m.r) {
                    if (m.y < belt.y) {
                        m.y = belt.y - belt.h * 0.5f - m.r;
                        if (m.vy > 0) m.vy *= -0.28f;
                    }
                    m.vx += (belt.speed - m.vx) * Math.min(1f, dt * 8.5f);
                }
            }
            for (Pad pad : pads) {
                float dx = m.x - pad.x, dy = m.y - pad.y;
                float rad = m.r + pad.r;
                float d2 = dx * dx + dy * dy;
                if (d2 < rad * rad) {
                    float d = (float) Math.sqrt(Math.max(0.001f, d2));
                    float nx = dx / d, ny = dy / d;
                    m.x = pad.x + nx * rad;
                    m.y = pad.y + ny * rad;
                    float boost = pad.piano ? 460f : 390f;
                    m.vx = nx * boost + (Math.abs(nx) < 0.14f ? (rng.nextBoolean() ? 155f : -155f) : 0f);
                    m.vy = ny * boost;
                    pad.flash = 1f;
                }
            }

            if (Math.abs(m.y - m.lastY) > 26f) {
                m.lastY = m.y;
                m.stallTime = 0f;
            } else {
                m.stallTime += dt;
                if (m.stallTime > 1.75f) {
                    m.vy += 320f;
                    m.vx += (rng.nextBoolean() ? 1f : -1f) * 250f;
                    m.stallTime = 0f;
                }
            }

            m.markTrail();

            if (m.y >= GATE_Y - m.r && qualified.size() < quota) {
                m.qualified = true;
                qualified.add(m);
            }
        }

        // Marble-to-marble collisions
        for (int i = 0; i < active.size(); i++) {
            Marble a = active.get(i);
            if (a.qualified) continue;
            for (int j = i + 1; j < active.size(); j++) {
                Marble b = active.get(j);
                if (b.qualified) continue;
                float dx = b.x - a.x, dy = b.y - a.y;
                float minDist = a.r + b.r;
                float d2 = dx * dx + dy * dy;
                if (d2 >= minDist * minDist || d2 < 0.0001f) continue;
                float d = (float) Math.sqrt(d2);
                float nx = dx / d, ny = dy / d;
                float overlap = (minDist - d) * 0.5f;
                a.x -= nx * overlap;
                a.y -= ny * overlap;
                b.x += nx * overlap;
                b.y += ny * overlap;
                float vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
                if (vn < 0f) {
                    float imp = -0.92f * vn;
                    a.vx -= imp * nx;
                    a.vy -= imp * ny;
                    b.vx += imp * nx;
                    b.vy += imp * ny;
                }
            }
        }

        if (qualified.size() >= quota || (stageTime > 16.5f && !active.isEmpty())) {
            ArrayList<Marble> behind = new ArrayList<>();
            int aliveTotal = 0;
            for (Marble m : marbles) {
                if (!m.eliminated) {
                    aliveTotal++;
                    if (!m.qualified) behind.add(m);
                }
            }
            Collections.sort(behind, new Comparator<Marble>() {
                @Override public int compare(Marble o1, Marble o2) {
                    return Float.compare(o1.y, o2.y);
                }
            });
            int toElim = Math.max(1, aliveTotal - quota);
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < behind.size(); i++) {
                Marble m = behind.get(i);
                if (i < toElim) {
                    m.eliminated = true;
                    m.eliminatedStage = stage;
                    m.place = marbles.size() - dropouts.size();
                    dropouts.add(m);
                    int sec = Math.max(1, Math.round(elapsed));
                    eventTimeline.add(String.format("%02d:%02d Fase %d — Eliminado", sec / 60, sec % 60, stage));
                    if (names.length() > 0) names.append(", ");
                    names.append(m.racer.name);
                } else {
                    m.qualified = true;
                    qualified.add(m);
                }
            }
            banner = "ELIMINADO: " + names;
            bannerTimer = 1.3f;
            transitionTimer = 1.15f;
        }
    }

    private void collideArm(Marble m, Arm arm) {
        float c = (float) Math.cos(arm.angle);
        float s = (float) Math.sin(arm.angle);
        float ax = arm.cx - c * arm.length, ay = arm.cy - s * arm.length;
        float bx = arm.cx + c * arm.length, by = arm.cy + s * arm.length;
        float abx = bx - ax, aby = by - ay;
        float apx = m.x - ax, apy = m.y - ay;
        float ab2 = Math.max(1f, abx * abx + aby * aby);
        float t = Math.max(0f, Math.min(1f, (apx * abx + apy * aby) / ab2));
        float cx = ax + abx * t, cy = ay + aby * t;
        float dx = m.x - cx, dy = m.y - cy;
        float minDist = m.r + arm.thickness;
        float d2 = dx * dx + dy * dy;
        if (d2 >= minDist * minDist || d2 < 0.0001f) return;
        float d = (float) Math.sqrt(d2);
        float nx = dx / d, ny = dy / d;
        float overlap = minDist - d;
        m.x += nx * overlap;
        m.y += ny * overlap;

        float rx = cx - arm.cx, ry = cy - arm.cy;
        float armVx = -arm.angVel * ry, armVy = arm.angVel * rx;
        float vn = (m.vx - armVx) * nx + (m.vy - armVy) * ny;
        if (vn < 0f) {
            m.vx -= 1.65f * vn * nx;
            m.vy -= 1.65f * vn * ny;
        }
    }
}
