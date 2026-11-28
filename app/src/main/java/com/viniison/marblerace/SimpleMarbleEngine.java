package com.viniison.marblerace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Authentic 2D rigid-body marble race physics inspired by Simple Marble Race:
 * - Starts inside a closed black ring where marbles bounce before release
 * - Multi-section course with angled slide ramps, narrow funnels, Plinko pin grids,
 *   bouncy step blocks, diamond bumpers, rotating cross-mills, and a finish chimney.
 * - Deterministic fixed-step simulation so preview and MP4 export match 100%.
 */
public final class SimpleMarbleEngine {
    public static final float WORLD_W = 1080f;
    public static final float CORRIDOR_L = 46f;
    public static final float CORRIDOR_R = 1034f;
    public static final float RING_CX = 540f;
    public static final float RING_CY = 470f;
    public static final float RING_R = 265f;
    public static final float INTRO_DURATION = 2.7f;
    public static final float FINISH_Y = 8940f;
    public static final int TRAIL_LEN = 26;

    public static final String[] THEME_NAMES = {
        "ROSA FUNIL (CLÁSSICO)",
        "AZUL PINOS PLINKO",
        "CÉU LARANJA & BLOCOS",
        "CÓSMICO ZIG-ZAG",
        "MIKAN FÁBRICA NEON"
    };

    public static final String[] THEME_DETAILS = {
        "Fundo rosa pastel + funis vinho + rastros ondulados",
        "Fundo marinho + pinos coral Plinko + nuvens fofas",
        "Céu laranja + blocos elásticos + nuvens creme",
        "Fundo estrelado + zig-zag azul + diamantes",
        "Fundo escuro mecânico + neon ciano e laranja"
    };

    public static final int[] VIBRANT_PALETTE = {
        0xFFFF4D5A, // Coral Red
        0xFF00E5FF, // Electric Cyan
        0xFFFFE600, // Sunny Yellow
        0xFF28E06A, // Mint Green
        0xFFB84DFF, // Neon Purple
        0xFFFF8C00, // Vivid Orange
        0xFF3B82F6, // Royal Blue
        0xFFFF4DA6, // Hot Pink
        0xFFA3E635, // Lime
        0xFF14B8A6, // Turquoise
        0xFFFBBF24, // Gold
        0xFFFFFFFF  // Pure White
    };

    public static final int TRAIL_WAVY = 0, TRAIL_STREAKS = 1, TRAIL_COMET = 2;

    public static final class Wall {
        public final float x1, y1, x2, y2, r;
        public final boolean bouncy;
        Wall(float x1, float y1, float x2, float y2, float r, boolean bouncy) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
            this.r = r;
            this.bouncy = bouncy;
        }
    }

    public static final class Peg {
        public final float x, y, r;
        public final int kind; // 0 round pin, 1 diamond, 2 bouncy block
        public float flash = 0f;
        Peg(float x, float y, float r, int kind) {
            this.x = x;
            this.y = y;
            this.r = r;
            this.kind = kind;
        }
    }

    public static final class Spinner {
        public final float cx, cy, length, angVel, thick;
        public final int blades; // 2 = bar, 4 = cross windmill
        public float angle;
        Spinner(float cx, float cy, float length, float angle, float angVel, float thick, int blades) {
            this.cx = cx;
            this.cy = cy;
            this.length = length;
            this.angle = angle;
            this.angVel = angVel;
            this.thick = thick;
            this.blades = blades;
        }
    }

    public static final class Marble {
        public final RaceEngine.Racer racer;
        public float x, y, vx, vy, r, rotation;
        public int place = 0;
        public float finishTime = -1f;
        public float bestY = 0f;
        public float stallTime = 0f;
        public int stallStrikes = 0;
        public final float[] trailX = new float[TRAIL_LEN];
        public final float[] trailY = new float[TRAIL_LEN];
        public int trailCount = 0, trailCursor = 0;

        Marble(RaceEngine.Racer racer, float r) {
            this.racer = racer;
            this.r = r;
        }

        void pushTrail() {
            if (trailCount > 0) {
                int prev = (trailCursor - 1 + TRAIL_LEN) % TRAIL_LEN;
                float dx = x - trailX[prev], dy = y - trailY[prev];
                if (dx * dx + dy * dy < 36f) return;
            }
            trailX[trailCursor] = x;
            trailY[trailCursor] = y;
            trailCursor = (trailCursor + 1) % TRAIL_LEN;
            if (trailCount < TRAIL_LEN) trailCount++;
        }
    }

    public final int theme;
    public final long seed;
    public final ArrayList<RaceEngine.Racer> racers = new ArrayList<>();
    public final ArrayList<Marble> marbles = new ArrayList<>();
    public final ArrayList<Wall> walls = new ArrayList<>();
    public final ArrayList<Peg> pegs = new ArrayList<>();
    public final ArrayList<Spinner> spinners = new ArrayList<>();

    public boolean running = false;
    public float elapsed = 0f;
    public int finished = 0;
    public int trailStyle = TRAIL_WAVY;

    private final Random rng;

    public SimpleMarbleEngine(List<RaceEngine.Racer> entries, int theme) {
        this(entries, theme, RaceEngine.newRoundSeed());
    }

    public SimpleMarbleEngine(List<RaceEngine.Racer> entries, int theme, long seed) {
        this.theme = Math.max(0, Math.min(THEME_NAMES.length - 1, theme));
        this.seed = seed;
        this.racers.addAll(entries);
        this.rng = new Random(seed ^ (0x9E3779B97F4A7C15L + this.theme * 1031L));
        this.trailStyle = (this.theme == 1) ? TRAIL_STREAKS : (this.theme == 2 ? TRAIL_COMET : TRAIL_WAVY);
        buildCourse();
        reset();
    }

    public boolean isRingClosed() {
        return elapsed < INTRO_DURATION;
    }

    public float ringPopProgress() {
        if (elapsed < INTRO_DURATION) return 0f;
        return Math.min(1f, (elapsed - INTRO_DURATION) / 0.45f);
    }

    private void addWall(float x1, float y1, float x2, float y2, float r, boolean bouncy) {
        walls.add(new Wall(x1, y1, x2, y2, r, bouncy));
    }

    private void buildCourse() {
        walls.clear();
        pegs.clear();
        spinners.clear();

        Random gen = new Random(seed ^ (48271L + theme * 997L));
        boolean flip = gen.nextBoolean();

        // Outer side rails all the way down
        addWall(CORRIDOR_L, 760f, CORRIDOR_L, FINISH_Y + 420f, 18f, false);
        addWall(CORRIDOR_R, 760f, CORRIDOR_R, FINISH_Y + 420f, 18f, false);

        // SECTION 1 (880..2020): Classic Simple Marble Race Angled Ramps (Print 4!)
        if (!flip) {
            addWall(CORRIDOR_L, 880f, 760f, 1170f, 18f, false);
            addWall(CORRIDOR_R, 1250f, 320f, 1540f, 18f, false);
            addWall(CORRIDOR_L, 1630f, 740f, 1920f, 18f, false);
            spinners.add(new Spinner(885f, 1960f, 92f, gen.nextFloat() * 3f, -2.6f, 13f, 4));
        } else {
            addWall(CORRIDOR_R, 880f, 320f, 1170f, 18f, false);
            addWall(CORRIDOR_L, 1250f, 760f, 1540f, 18f, false);
            addWall(CORRIDOR_R, 1630f, 340f, 1920f, 18f, false);
            spinners.add(new Spinner(195f, 1960f, 92f, gen.nextFloat() * 3f, 2.6f, 13f, 4));
        }

        // SECTION 2 (2150..3420): Dense Coral/Plinko Pin Grid + Side Kickers (Print 1!)
        for (int row = 0; row < 7; row++) {
            float py = 2180f + row * 145f;
            int cols = (row % 2 == 0) ? 6 : 5;
            float span = 740f;
            float startX = 540f - span * 0.5f + (row % 2 == 1 ? 74f : 0f);
            for (int c = 0; c < cols; c++) {
                float px = startX + c * (span / 5f) + (gen.nextFloat() - 0.5f) * 12f;
                pegs.add(new Peg(px, py, 21f, 0));
            }
            if (row % 2 == 1) {
                addWall(CORRIDOR_L, py - 45f, CORRIDOR_L + 105f, py + 45f, 15f, false);
                addWall(CORRIDOR_R, py - 45f, CORRIDOR_R - 105f, py + 45f, 15f, false);
            }
        }
        // Big Funnel Bottleneck #1 (wide 230px throat & steep slope)
        addWall(CORRIDOR_L, 3200f, 425f, 3490f, 18f, false);
        addWall(CORRIDOR_R, 3200f, 655f, 3490f, 18f, false);

        // SECTION 3 (3620..4760): Twin Split Chutes + Rotating Cross Windmills
        pegs.add(new Peg(540f, 3620f, 26f, 1));
        addWall(540f, 3670f, 540f, 4260f, 15f, false);
        spinners.add(new Spinner(295f, 3900f, 108f, 0.4f, 2.6f, 13f, 4));
        spinners.add(new Spinner(785f, 4060f, 108f, 1.1f, -2.6f, 13f, 4));
        addWall(CORRIDOR_L, 4100f, 215f, 4250f, 15f, false);
        addWall(CORRIDOR_R, 3800f, 865f, 3950f, 15f, false);
        // Merge funnel
        addWall(CORRIDOR_L, 4440f, 425f, 4730f, 18f, false);
        addWall(CORRIDOR_R, 4440f, 655f, 4730f, 18f, false);

        // SECTION 4 (4880..6050): Sunny Step Blocks & Sloped Bounce Pads (Print 2!)
        for (int i = 0; i < 6; i++) {
            float by = 4920f + i * 175f;
            float side = (i % 2 == 0) ? -1f : 1f;
            float bx = 540f + side * (155f + gen.nextInt(85));
            // Always slope downward toward the center so marbles never trap on top!
            if (side < 0) {
                addWall(bx - 85f, by - 34f, bx + 85f, by + 42f, 20f, true);
            } else {
                addWall(bx - 85f, by + 42f, bx + 85f, by - 34f, 20f, true);
            }
            pegs.add(new Peg(540f - side * 185f, by + 75f, 26f, 2));
        }

        // SECTION 5 (6200..7460): Cosmic Zig-Zag Bank-Shots + Diamonds (Print 3!)
        for (int k = 0; k < 4; k++) {
            float zy = 6220f + k * 290f;
            if (k % 2 == 0) {
                addWall(CORRIDOR_L, zy, 690f, zy + 190f, 17f, false);
                pegs.add(new Peg(835f, zy + 150f, 27f, 1));
            } else {
                addWall(CORRIDOR_R, zy, 390f, zy + 190f, 17f, false);
                pegs.add(new Peg(245f, zy + 150f, 27f, 1));
            }
        }

        // SECTION 6 (7620..8880): Final Crowd Funnel + Spinner + Narrow Finish Chimney (Print 4!)
        addWall(CORRIDOR_L, 7620f, 410f, 7900f, 18f, false);
        addWall(CORRIDOR_R, 7620f, 670f, 7900f, 18f, false);
        spinners.add(new Spinner(540f, 8060f, 125f, 0.2f, (flip ? 1f : -1f) * 2.9f, 14f, 2));

        for (int c = 0; c < 5; c++) {
            pegs.add(new Peg(220f + c * 160f, 8280f + (c % 2) * 55f, 22f, 0));
        }

        // Steep Final Funnel into the Finish Doorway (445..635)
        addWall(CORRIDOR_L, 8460f, 445f, 8890f, 20f, false);
        addWall(CORRIDOR_R, 8460f, 635f, 8890f, 20f, false);

        // Finish Cup Vertical Walls & Floor
        addWall(445f, 8890f, 445f, FINISH_Y + 420f, 18f, false);
        addWall(635f, 8890f, 635f, FINISH_Y + 420f, 18f, false);
        addWall(445f, FINISH_Y + 420f, 635f, FINISH_Y + 420f, 18f, false);
    }

    public void reset() {
        rng.setSeed(seed ^ (0x9E3779B97F4A7C15L + theme * 1031L));
        marbles.clear();
        elapsed = 0f;
        finished = 0;
        running = false;

        int n = racers.size();
        float radius = n <= 8 ? 33f : (n <= 14 ? 28f : 24f);

        for (int i = 0; i < n; i++) {
            Marble m = new Marble(racers.get(i), radius);
            double ang = (i * 2.0 * Math.PI) / Math.max(1, n) + rng.nextFloat() * 0.35f;
            float dist = (i % 3) * (radius * 1.65f) + 34f;
            dist = Math.min(RING_R - radius - 26f, dist);
            m.x = RING_CX + (float) Math.cos(ang) * dist;
            m.y = RING_CY + (float) Math.sin(ang) * dist;
            m.vx = (rng.nextFloat() - 0.5f) * 560f;
            m.vy = -220f + (rng.nextFloat() - 0.5f) * 440f;
            m.bestY = m.y;
            m.pushTrail();
            marbles.add(m);
        }
        for (Peg p : pegs) p.flash = 0f;
    }

    public void toggle() {
        running = !running;
    }

    public void advance(float dt) {
        if (!running || marbles.isEmpty() || finished >= marbles.size()) return;
        dt = Math.max(0f, Math.min(0.04f, dt));
        boolean wasClosed = isRingClosed();
        elapsed += dt;
        boolean nowClosed = isRingClosed();

        // Kick marbles downward slightly when ring pops open
        if (wasClosed && !nowClosed) {
            for (Marble m : marbles) {
                m.vy = Math.max(m.vy, 140f + rng.nextFloat() * 120f);
            }
        }

        for (Peg p : pegs) {
            if (p.flash > 0f) p.flash = Math.max(0f, p.flash - dt * 3f);
        }

        int subSteps = 4;
        float subDt = dt / subSteps;
        for (int s = 0; s < subSteps; s++) {
            stepSub(subDt, nowClosed);
        }

        for (Marble m : marbles) {
            m.pushTrail();
        }

        if (finished >= marbles.size()) {
            running = false;
        }
    }

    private void stepSub(float dt, boolean ringClosed) {
        for (Spinner sp : spinners) {
            sp.angle += sp.angVel * dt;
        }

        for (int i = 0; i < marbles.size(); i++) {
            Marble m = marbles.get(i);
            if (m.place > 0 && m.y > FINISH_Y + 280f) continue;

            m.vy += (ringClosed ? 760f : 920f) * dt;
            m.vx *= 0.9992f;
            m.vy = Math.min(980f, m.vy);
            m.x += m.vx * dt;
            m.y += m.vy * dt;
            m.rotation += (m.vx * dt) / Math.max(18f, m.r);

            if (ringClosed) {
                // Bounce energetically inside the closed Black Starting Ring!
                float dx = m.x - RING_CX;
                float dy = m.y - RING_CY;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float maxR = RING_R - 22f - m.r;
                if (dist > maxR && dist > 0.001f) {
                    float nx = dx / dist, ny = dy / dist;
                    m.x = RING_CX + nx * maxR;
                    m.y = RING_CY + ny * maxR;
                    float vn = m.vx * nx + m.vy * ny;
                    if (vn > 0f) {
                        m.vx -= 1.92f * vn * nx;
                        m.vy -= 1.92f * vn * ny;
                        // Slight swirl keeps all balls dancing like Simple Marble Race's icon
                        m.vx += -ny * 55f;
                        m.vy += nx * 55f;
                    }
                }
                continue;
            }

            // Corridor safety clamp
            if (m.x < CORRIDOR_L + 18f + m.r) {
                m.x = CORRIDOR_L + 18f + m.r;
                m.vx = Math.abs(m.vx) * 0.72f + 18f;
            } else if (m.x > CORRIDOR_R - 18f - m.r) {
                m.x = CORRIDOR_R - 18f - m.r;
                m.vx = -Math.abs(m.vx) * 0.72f - 18f;
            }

            // Collide with Walls (angled ramps, funnels, blocks, finish cup)
            for (Wall w : walls) {
                float minY = Math.min(w.y1, w.y2) - w.r - m.r - 12f;
                float maxY = Math.max(w.y1, w.y2) + w.r + m.r + 12f;
                if (m.y < minY || m.y > maxY) continue;
                collideWall(m, w);
            }

            // Collide with Pegs / Diamonds / Bounce Blocks
            for (Peg p : pegs) {
                if (Math.abs(m.y - p.y) > p.r + m.r + 10f) continue;
                float dx = m.x - p.x, dy = m.y - p.y;
                float minDist = m.r + p.r;
                float d2 = dx * dx + dy * dy;
                if (d2 >= minDist * minDist) continue;
                float d = (float) Math.sqrt(Math.max(0.0001f, d2));
                float nx = dx / d, ny = dy / d;
                if (Math.abs(nx) < 0.05f) {
                    nx = ((i + (int) p.y) % 2 == 0) ? 0.18f : -0.18f;
                }
                m.x = p.x + nx * minDist;
                m.y = p.y + ny * minDist;
                float vn = m.vx * nx + m.vy * ny;
                if (vn < 0f) {
                    float bounce = p.kind == 2 ? 1.84f : (p.kind == 1 ? 1.78f : 1.68f);
                    m.vx -= bounce * vn * nx;
                    m.vy -= bounce * vn * ny;
                    if (Math.abs(nx) < 0.22f) {
                        m.vx += (rng.nextBoolean() ? 1f : -1f) * 85f;
                    }
                }
                p.flash = 1f;
            }

            // Collide with Rotating Spinners / Windmills
            for (Spinner sp : spinners) {
                if (Math.abs(m.y - sp.cy) > sp.length + m.r + 24f) continue;
                int armsCount = sp.blades == 4 ? 2 : 1;
                for (int b = 0; b < armsCount; b++) {
                    float ang = sp.angle + (b == 1 ? (float) (Math.PI * 0.5) : 0f);
                    collideSpinnerBlade(m, sp, ang);
                }
            }

            // Anti-jam escape if a marble stalls
            if (m.place == 0) {
                if (m.y > m.bestY + 28f) {
                    m.bestY = m.y;
                    m.stallTime = 0f;
                    m.stallStrikes = 0;
                } else {
                    m.stallTime += dt;
                    if (m.stallTime > 1.35f) {
                        m.stallStrikes++;
                        if (m.y > 8400f || m.stallStrikes >= 3) {
                            // Clean slip toward corridor opening so no marble ever stays wedged
                            float targetX = 540f + (rng.nextFloat() - 0.5f) * 80f;
                            m.x += (targetX - m.x) * 0.28f;
                            m.y += 36f;
                            m.vx = (targetX - m.x) * 1.8f;
                            m.vy = 280f;
                        } else {
                            float dir = rng.nextBoolean() ? 1f : -1f;
                            if (m.x < 180f) dir = 1f;
                            else if (m.x > 900f) dir = -1f;
                            m.vx += dir * 270f;
                            m.vy = -190f;
                        }
                        m.stallTime = 0f;
                    }
                }

                if (m.y >= FINISH_Y) {
                    m.place = ++finished;
                    m.finishTime = elapsed;
                }
            }
        }

        // Pairwise marble-to-marble collisions (2 relaxation passes for dense funnels!)
        int n = marbles.size();
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                Marble a = marbles.get(i);
                for (int j = i + 1; j < n; j++) {
                    Marble b = marbles.get(j);
                    float dy = b.y - a.y;
                    float minDist = a.r + b.r;
                    if (Math.abs(dy) >= minDist) continue;
                    float dx = b.x - a.x;
                    float d2 = dx * dx + dy * dy;
                    if (d2 >= minDist * minDist || d2 < 0.0001f) continue;
                    float d = (float) Math.sqrt(d2);
                    float nx = dx / d, ny = dy / d;
                    float overlap = (minDist - d) * 0.5f;
                    a.x -= nx * overlap;
                    a.y -= ny * overlap;
                    b.x += nx * overlap;
                    b.y += ny * overlap;

                    if (pass == 0) {
                        float vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
                        if (vn < 0f) {
                            float imp = -0.84f * vn;
                            a.vx -= imp * nx;
                            a.vy -= imp * ny;
                            b.vx += imp * nx;
                            b.vy += imp * ny;
                        }
                    }
                }
            }
        }
    }

    private void collideWall(Marble m, Wall w) {
        float abx = w.x2 - w.x1, aby = w.y2 - w.y1;
        float apx = m.x - w.x1, apy = m.y - w.y1;
        float ab2 = abx * abx + aby * aby;
        float t = ab2 > 0.001f ? Math.max(0f, Math.min(1f, (apx * abx + apy * aby) / ab2)) : 0f;
        float cx = w.x1 + abx * t, cy = w.y1 + aby * t;
        float dx = m.x - cx, dy = m.y - cy;
        float minDist = m.r + w.r;
        float d2 = dx * dx + dy * dy;
        if (d2 >= minDist * minDist || d2 < 0.0001f) return;

        float d = (float) Math.sqrt(d2);
        float nx = dx / d, ny = dy / d;
        m.x += nx * (minDist - d);
        m.y += ny * (minDist - d);

        float vn = m.vx * nx + m.vy * ny;
        if (vn < 0f) {
            float bounce = w.bouncy ? 1.82f : 1.54f;
            m.vx -= bounce * vn * nx;
            m.vy -= bounce * vn * ny;
        }
    }

    private void collideSpinnerBlade(Marble m, Spinner sp, float ang) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
        float ax = sp.cx - c * sp.length, ay = sp.cy - s * sp.length;
        float bx = sp.cx + c * sp.length, by = sp.cy + s * sp.length;
        float abx = bx - ax, aby = by - ay;
        float apx = m.x - ax, apy = m.y - ay;
        float ab2 = Math.max(1f, abx * abx + aby * aby);
        float t = Math.max(0f, Math.min(1f, (apx * abx + apy * aby) / ab2));
        float cx = ax + abx * t, cy = ay + aby * t;
        float dx = m.x - cx, dy = m.y - cy;
        float minDist = m.r + sp.thick;
        float d2 = dx * dx + dy * dy;
        if (d2 >= minDist * minDist || d2 < 0.0001f) return;

        float d = (float) Math.sqrt(d2);
        float nx = dx / d, ny = dy / d;
        m.x += nx * (minDist - d);
        m.y += ny * (minDist - d);

        float rx = cx - sp.cx, ry = cy - sp.cy;
        float armVx = -sp.angVel * ry, armVy = sp.angVel * rx;
        float vn = (m.vx - armVx) * nx + (m.vy - armVy) * ny;
        if (vn < 0f) {
            m.vx -= 1.65f * vn * nx;
            m.vy -= 1.65f * vn * ny;
        }
    }

    public float cameraFocusY() {
        if (isRingClosed()) return RING_CY;
        float lead = 0f;
        boolean anyRacing = false;
        for (Marble m : marbles) {
            if (m.place == 0) {
                anyRacing = true;
                if (m.y > lead) lead = m.y;
            }
        }
        return anyRacing ? lead : FINISH_Y;
    }

    public Marble winner() {
        for (Marble m : marbles) {
            if (m.place == 1) return m;
        }
        return null;
    }

    public List<Marble> ranked() {
        ArrayList<Marble> copy = new ArrayList<>(marbles);
        Collections.sort(copy, new Comparator<Marble>() {
            @Override public int compare(Marble a, Marble b) {
                if (a.place > 0 && b.place > 0) return Integer.compare(a.place, b.place);
                if (a.place > 0) return -1;
                if (b.place > 0) return 1;
                return Float.compare(b.y, a.y);
            }
        });
        return copy;
    }
}
