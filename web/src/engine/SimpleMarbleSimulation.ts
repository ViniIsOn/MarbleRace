import {
  AspectRatioMode,
  RaceEventLog,
  RaceResultItem,
  RacerConfig,
  RaceSummary,
  SimpleThemeId,
} from '../types';
import { getCachedAvatarCanvasSync } from '../services/imageSearchService';
import { soundEngine } from '../services/soundEngine';

export interface SimpleThemeSpec {
  id: SimpleThemeId;
  title: string;
  subtitle: string;
  bg: string;
  wall: string;
  pin: string;
  decor: 'none' | 'clouds' | 'stars';
  cloudColor: string;
  trailMode: 'wavy' | 'streak' | 'comet';
  darkBg: boolean;
}

export const SIMPLE_THEMES: SimpleThemeSpec[] = [
  {
    id: 'pink_funnel',
    title: 'Rosa Pastel & Funis Vinho',
    subtitle: 'Funis inclinados vinho + rastros ondulados',
    bg: '#FFD6E6',
    wall: '#6B2737',
    pin: '#832F43',
    decor: 'none',
    cloudColor: '#FFFFFF',
    trailMode: 'wavy',
    darkBg: false,
  },
  {
    id: 'navy_plinko',
    title: 'Azul Marinho & Pinos Coral',
    subtitle: 'Matriz Plinko coral + nuvens brancas fofas',
    bg: '#2B3245',
    wall: '#F46A63',
    pin: '#FF766E',
    decor: 'clouds',
    cloudColor: '#F2F6FC',
    trailMode: 'streak',
    darkBg: true,
  },
  {
    id: 'sunny_orange',
    title: 'Céu Laranja & Blocos',
    subtitle: 'Blocos quadrados terracota + nuvens creme',
    bg: '#F3963F',
    wall: '#9C5430',
    pin: '#874524',
    decor: 'clouds',
    cloudColor: '#FDF1E0',
    trailMode: 'comet',
    darkBg: false,
  },
  {
    id: 'cosmic_zigzag',
    title: 'Cósmico Azul & Zig-Zag',
    subtitle: 'Fundo estrelado + diamantes + fitas onduladas',
    bg: '#0E1233',
    wall: '#3B4BCC',
    pin: '#5366F5',
    decor: 'stars',
    cloudColor: '#FFFFFF',
    trailMode: 'wavy',
    darkBg: true,
  },
  {
    id: 'mikan_neon',
    title: 'MIKAN Fábrica Neon',
    subtitle: 'Fundo escuro mecânico + laranja & ciano',
    bg: '#111522',
    wall: '#FF8C00',
    pin: '#00D4FF',
    decor: 'stars',
    cloudColor: '#FFFFFF',
    trailMode: 'wavy',
    darkBg: true,
  },
];

function createRng(seed: number): () => number {
  let s = seed >>> 0;
  return () => {
    s += 0x6d2b79f5;
    let t = Math.imul(s ^ (s >>> 15), 1 | s);
    t ^= t + Math.imul(t ^ (t >>> 7), 61 | t);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

interface WallSegment {
  x1: number;
  y1: number;
  x2: number;
  y2: number;
  thickness: number;
  bounciness: number;
}

interface RoundPin {
  x: number;
  y: number;
  r: number;
  bounciness: number;
  square?: boolean;
  diamond?: boolean;
  flash: number;
}

interface CrossSpinner {
  cx: number;
  cy: number;
  armLen: number;
  thickness: number;
  angle: number;
  angVel: number;
}

interface SimpleBall {
  racer: RacerConfig;
  x: number;
  y: number;
  vx: number;
  vy: number;
  r: number;
  spin: number;
  phase: number;
  trail: Array<{ x: number; y: number }>;
  place: number;
  finishTime: number;
  bestY: number;
  stallTime: number;
  stallStrikes: number;
}

export class SimpleMarbleSimulation {
  public aspect: AspectRatioMode;
  public themeId: SimpleThemeId;
  public theme: SimpleThemeSpec;
  public seed: number;
  public racers: RacerConfig[];
  public width: number;
  public height: number;
  public showHudLabels = false; // Clean Simple Marble Race look by default when toggled via 👁

  public running = false;
  public finished = false;
  public elapsed = 0;

  // Black Starting Ring state
  public readonly introDuration = 2.6;
  public ringOpened = false;
  public ringPopFlash = 0;
  private ringX = 360;
  private ringY = 225;
  private ringRadius = 128;

  // Track geometry in virtual 720-wide world coordinates
  private readonly worldW = 720;
  private readonly trackLeft = 36;
  private readonly trackRight = 684;
  private finishY = 5800;
  private cupBottomY = 6020;

  private rng: () => number;
  private walls: WallSegment[] = [];
  private pins: RoundPin[] = [];
  private spinners: CrossSpinner[] = [];
  private marbles: SimpleBall[] = [];
  private finishedCount = 0;
  private cameraY = 0;
  private lastCollisionSfxTime = 0;
  public events: RaceEventLog[] = [];

  constructor(opts: {
    aspect: AspectRatioMode;
    themeId?: SimpleThemeId;
    racers: RacerConfig[];
    seed?: number;
    showHudLabels?: boolean;
  }) {
    this.aspect = opts.aspect;
    this.themeId = opts.themeId || 'pink_funnel';
    this.theme = SIMPLE_THEMES.find((t) => t.id === this.themeId) || SIMPLE_THEMES[0];
    this.racers = opts.racers;
    this.seed = opts.seed ?? Math.floor(Math.random() * 99999999);
    this.showHudLabels = opts.showHudLabels ?? true;
    this.width = opts.aspect === '9:16' ? 720 : 1280;
    this.height = opts.aspect === '9:16' ? 1280 : 720;
    this.rng = createRng(this.seed);

    this.buildCourse();
    this.spawnInsideBlackRing();
  }

  private spawnInsideBlackRing(): void {
    const n = this.racers.length;
    this.ringRadius = n > 14 ? 148 : 128;
    const ballR = n > 16 ? 18 : n > 10 ? 20.5 : 23;

    this.marbles = this.racers.map((racer, i) => {
      const ang = (i * Math.PI * 2) / Math.max(1, n) + this.rng() * 0.35;
      const dist = 24 + (i % 3) * 28 + this.rng() * 14;
      const speed = 440 + this.rng() * 240;
      const vAng = ang + 1.25 + (this.rng() - 0.5) * 0.6;
      const bx = this.ringX + Math.cos(ang) * dist;
      const by = this.ringY + Math.sin(ang) * dist;
      return {
        racer,
        x: bx,
        y: by,
        vx: Math.cos(vAng) * speed,
        vy: Math.sin(vAng) * speed,
        r: ballR,
        spin: 0,
        phase: this.rng() * Math.PI * 2,
        trail: [{ x: bx, y: by }],
        place: 0,
        finishTime: 0,
        bestY: by,
        stallTime: 0,
        stallStrikes: 0,
      };
    });

    this.events.push({
      timeSec: 0,
      type: 'start',
      message: `Anel inicial com ${n} bolinhas em ${this.theme.title}`,
    });
  }

  private addWall(x1: number, y1: number, x2: number, y2: number, thickness = 18, bounciness = 0.52): void {
    this.walls.push({ x1, y1, x2, y2, thickness, bounciness });
  }

  private buildCourse(): void {
    const L = this.trackLeft;
    const R = this.trackRight;
    const CX = this.worldW * 0.5;
    let y = 450;

    // SECTION 1: Classic Angled Slide Ramps + First Crowding Funnel (Screenshot #4 style)
    this.addWall(L, y, CX + 95, y + 175, 19, 0.45);
    y += 235;
    this.addWall(R, y, CX - 95, y + 175, 19, 0.45);
    y += 250;

    // Symmetric funnel throat (96px wide so marbles jam and jostle!)
    this.addWall(L, y, CX - 48, y + 185, 20, 0.42);
    this.addWall(R, y, CX + 48, y + 185, 20, 0.42);
    this.pins.push({ x: CX, y: y + 255, r: 17, bounciness: 0.85, flash: 0 });
    y += 330;

    // SECTION 2: Coral / Plinko Staggered Peg Matrix (Screenshot #1 style)
    const rows = 6;
    for (let row = 0; row < rows; row++) {
      const even = row % 2 === 0;
      const cols = even ? 5 : 4;
      const span = 480;
      const step = span / (cols - 1);
      const startX = CX - span * 0.5;
      const py = y + row * 94;
      for (let c = 0; c < cols; c++) {
        this.pins.push({
          x: startX + c * step,
          y: py,
          r: 15.5,
          bounciness: 0.82,
          flash: 0,
        });
      }
    }
    y += rows * 94 + 65;

    // Funnel collecting out of Plinko
    this.addWall(L, y, CX - 50, y + 168, 19, 0.42);
    this.addWall(R, y, CX + 50, y + 168, 19, 0.42);
    y += 255;

    // SECTION 3: Twin Chutes + Spinning 4-Blade Cross Windmills
    this.addWall(CX, y, CX - 135, y + 125, 18, 0.52);
    this.addWall(CX, y, CX + 135, y + 125, 18, 0.52);
    this.addWall(CX, y + 125, CX, y + 480, 16, 0.5);

    this.spinners.push({
      cx: (L + CX) * 0.5,
      cy: y + 295,
      armLen: 88,
      thickness: 14,
      angle: 0.25,
      angVel: 2.35,
    });
    this.spinners.push({
      cx: (CX + R) * 0.5,
      cy: y + 295,
      armLen: 88,
      thickness: 14,
      angle: 0.95,
      angVel: -2.35,
    });
    y += 545;

    // SECTION 4: Sunny Bounce Blocks + Alternating Deflector Shelves (Screenshot #2 style)
    for (let row = 0; row < 4; row++) {
      const py = y + row * 116;
      const count = row % 2 === 0 ? 4 : 3;
      const span = count === 4 ? 430 : 300;
      const startX = CX - span * 0.5;
      const step = span / (count - 1);
      for (let c = 0; c < count; c++) {
        this.pins.push({
          x: startX + c * step,
          y: py,
          r: 23,
          bounciness: 0.78,
          square: true,
          flash: 0,
        });
      }
      if (row % 2 === 1) {
        this.addWall(L, py - 26, L + 96, py + 44, 16, 0.55);
        this.addWall(R, py - 26, R - 96, py + 44, 16, 0.55);
      }
    }
    y += 4 * 116 + 65;

    // SECTION 5: Cosmic Zig-Zag S-Curve + Diamond Bumpers + Giant Center Spinner (Screenshot #3 style)
    this.addWall(L, y, CX + 108, y + 165, 19, 0.45);
    this.pins.push({ x: R - 92, y: y + 195, r: 19, bounciness: 0.85, diamond: true, flash: 0 });
    y += 235;

    this.addWall(R, y, CX - 108, y + 165, 19, 0.45);
    this.pins.push({ x: L + 92, y: y + 195, r: 19, bounciness: 0.85, diamond: true, flash: 0 });
    y += 245;

    this.spinners.push({
      cx: CX,
      cy: y + 115,
      armLen: 122,
      thickness: 16,
      angle: 0.5,
      angVel: this.rng() > 0.5 ? 2.6 : -2.6,
    });
    this.addWall(L, y + 35, L + 125, y + 150, 18, 0.5);
    this.addWall(R, y + 35, R - 125, y + 150, 18, 0.5);
    y += 295;

    // SECTION 6: Final Dramatic Funnel + Narrow Finish Doorway Cup (Screenshot #4 bottom!)
    this.addWall(L, y, CX - 66, y + 190, 20, 0.4);
    this.addWall(R, y, CX + 66, y + 190, 20, 0.4);
    this.pins.push({ x: CX - 42, y: y + 245, r: 13, bounciness: 0.78, flash: 0 });
    this.pins.push({ x: CX + 42, y: y + 245, r: 13, bounciness: 0.78, flash: 0 });
    this.pins.push({ x: CX, y: y + 305, r: 13, bounciness: 0.78, flash: 0 });
    y += 375;

    // Narrow Finish Doorway Throat + Catcher Cup
    this.addWall(L, y, CX - 42, y + 145, 22, 0.35);
    this.addWall(R, y, CX + 42, y + 145, 22, 0.35);
    this.finishY = y + 155;
    this.cupBottomY = this.finishY + 235;

    // Catcher Cup walls below finish line
    this.addWall(CX - 42, y + 145, CX - 195, this.finishY + 55, 18, 0.3);
    this.addWall(CX + 42, y + 145, CX + 195, this.finishY + 55, 18, 0.3);
    this.addWall(CX - 195, this.finishY + 55, CX - 195, this.cupBottomY, 20, 0.3);
    this.addWall(CX + 195, this.finishY + 55, CX + 195, this.cupBottomY, 20, 0.3);
    this.addWall(CX - 195, this.cupBottomY, CX + 195, this.cupBottomY, 22, 0.25);

    // Outer corridor left & right walls from top to finish
    this.addWall(L, 40, L, y + 20, 20, 0.55);
    this.addWall(R, 40, R, y + 20, 20, 0.55);
  }

  public setAspect(aspect: AspectRatioMode): void {
    this.aspect = aspect;
    this.width = aspect === '9:16' ? 720 : 1280;
    this.height = aspect === '9:16' ? 1280 : 720;
  }

  public update(dtRaw: number): void {
    if (!this.running || this.finished) return;
    const dt = Math.min(0.04, Math.max(0.001, dtRaw));
    const subSteps = 4;
    const subDt = dt / subSteps;

    for (let s = 0; s < subSteps; s++) {
      this.stepPhysics(subDt);
    }

    // Record smooth trails
    for (const m of this.marbles) {
      const last = m.trail[m.trail.length - 1];
      if (!last || Math.hypot(m.x - last.x, m.y - last.y) > 4.5) {
        m.trail.push({ x: m.x, y: m.y });
        if (m.trail.length > 36) m.trail.shift();
      }
    }

    // Decay visual flashes
    for (const p of this.pins) {
      if (p.flash > 0) p.flash = Math.max(0, p.flash - dt * 4);
    }
    if (this.ringPopFlash > 0) {
      this.ringPopFlash = Math.max(0, this.ringPopFlash - dt * 2.2);
    }
  }

  private stepPhysics(dt: number): void {
    this.elapsed += dt;

    if (!this.ringOpened && this.elapsed >= this.introDuration) {
      this.ringOpened = true;
      this.ringPopFlash = 1.0;
      soundEngine.playCountdown(true);
      for (const m of this.marbles) {
        m.vy = Math.max(m.vy * 0.45, 90 + this.rng() * 140);
        m.vx *= 0.68;
      }
      this.events.push({
        timeSec: this.elapsed,
        type: 'stage',
        message: 'O anel inicial abriu! Corrida valendo!',
      });
    }

    for (const sp of this.spinners) {
      sp.angle += sp.angVel * dt;
    }

    const gravity = this.ringOpened ? 880 : 210;

    for (const m of this.marbles) {
      m.vy += gravity * dt;
      if (!this.ringOpened) {
        // Energetic swirl inside the Black Starting Ring!
        const dx = m.x - this.ringX;
        const dy = m.y - this.ringY;
        const d = Math.max(1, Math.hypot(dx, dy));
        m.vx += (-dy / d) * 320 * dt;
        m.vy += (dx / d) * 320 * dt;
        const sp = Math.hypot(m.vx, m.vy);
        if (sp < 420 && sp > 1) {
          m.vx *= 420 / sp;
          m.vy *= 420 / sp;
        }
      } else {
        m.vx *= 0.9992;
        m.vy = Math.min(m.vy, 1140);
      }

      m.x += m.vx * dt;
      m.y += m.vy * dt;
      m.spin += (m.vx / Math.max(12, m.r)) * dt;

      if (!this.ringOpened) {
        // Collide with inner wall of Black Starting Ring
        const dx = m.x - this.ringX;
        const dy = m.y - this.ringY;
        const dist = Math.hypot(dx, dy);
        const maxDist = this.ringRadius - 9 - m.r;
        if (dist > maxDist && dist > 0.001) {
          const nx = dx / dist;
          const ny = dy / dist;
          m.x = this.ringX + nx * maxDist;
          m.y = this.ringY + ny * maxDist;
          const vn = m.vx * nx + m.vy * ny;
          if (vn > 0) {
            m.vx -= 1.94 * vn * nx;
            m.vy -= 1.94 * vn * ny;
          }
        }
      } else {
        this.collideCourse(m);

        // Anti-stall escape so 24-marble funnel jams always clear naturally
        if (m.place === 0) {
          if (m.y > m.bestY + 18) {
            m.bestY = m.y;
            m.stallTime = 0;
            m.stallStrikes = 0;
          } else {
            m.stallTime += dt;
            if (m.stallTime > 1.35) {
              m.stallStrikes++;
              if (m.y > this.finishY - 420 || m.stallStrikes >= 3) {
                const targetX = 360 + (this.rng() - 0.5) * 44;
                m.x += (targetX - m.x) * 0.28;
                m.y += 26;
                m.vx = (targetX - m.x) * 1.8;
                m.vy = 240;
              } else {
                m.vx += (this.rng() > 0.5 ? 1 : -1) * 260;
                m.vy = -175;
              }
              m.stallTime = 0;
            }
          }

          if (m.y >= this.finishY) {
            this.finishedCount++;
            m.place = this.finishedCount;
            m.finishTime = this.elapsed;
            if (m.place === 1) {
              soundEngine.playVictory();
              this.events.push({
                timeSec: this.elapsed,
                type: 'winner',
                message: `🏆 ${m.racer.name} venceu em 1º lugar!`,
                racerName: m.racer.name,
                racerColor: m.racer.color,
              });
            } else {
              soundEngine.playBoost();
            }
          }
        } else {
          m.vx *= 0.985;
          m.vy *= 0.985;
        }
      }
    }

    // Pairwise marble-to-marble collisions (2 relaxation passes for dense funnel crowding!)
    for (let pass = 0; pass < 2; pass++) {
      for (let i = 0; i < this.marbles.length; i++) {
        const a = this.marbles[i];
        for (let j = i + 1; j < this.marbles.length; j++) {
          const b = this.marbles[j];
          const dx = b.x - a.x;
          const dy = b.y - a.y;
          const minD = a.r + b.r;
          const d2 = dx * dx + dy * dy;
          if (d2 >= minD * minD || d2 < 1e-6) continue;
          const d = Math.sqrt(d2);
          const nx = dx / d;
          const ny = dy / d;
          const overlap = (minD - d) * 0.52;
          a.x -= nx * overlap;
          a.y -= ny * overlap;
          b.x += nx * overlap;
          b.y += ny * overlap;

          const rvx = b.vx - a.vx;
          const rvy = b.vy - a.vy;
          const vn = rvx * nx + rvy * ny;
          if (vn < 0) {
            const rest = this.ringOpened ? 0.68 : 0.94;
            const imp = -(1 + rest) * vn * 0.5;
            a.vx -= imp * nx;
            a.vy -= imp * ny;
            b.vx += imp * nx;
            b.vy += imp * ny;
          }
        }
      }
    }

    if (this.finishedCount === this.marbles.length && this.marbles.length > 0) {
      const lastFinish = Math.max(...this.marbles.map((m) => m.finishTime));
      if (this.elapsed - lastFinish > 1.4) {
        this.finished = true;
        this.running = false;
      }
    }
  }

  private collideCourse(m: SimpleBall): void {
    for (const w of this.walls) {
      this.collideSegment(m, w.x1, w.y1, w.x2, w.y2, w.thickness * 0.5, w.bounciness, 0);
    }

    for (const p of this.pins) {
      const dx = m.x - p.x;
      const dy = m.y - p.y;
      const minD = m.r + p.r;
      const d2 = dx * dx + dy * dy;
      if (d2 < minD * minD && d2 > 1e-5) {
        const d = Math.sqrt(d2);
        const nx = dx / d;
        const ny = dy / d;
        m.x = p.x + nx * minD;
        m.y = p.y + ny * minD;
        const vn = m.vx * nx + m.vy * ny;
        if (vn < 0) {
          m.vx -= (1 + p.bounciness) * vn * nx;
          m.vy -= (1 + p.bounciness) * vn * ny;
          if (Math.abs(nx) < 0.14) {
            m.vx += (this.rng() > 0.5 ? 1 : -1) * 58;
          }
          p.flash = 1;
          if (this.elapsed - this.lastCollisionSfxTime > 0.055 && Math.abs(vn) > 120) {
            this.lastCollisionSfxTime = this.elapsed;
            soundEngine.playClack(Math.min(1, Math.abs(vn) / 600));
          }
        }
      }
    }

    for (const sp of this.spinners) {
      for (let b = 0; b < 2; b++) {
        const a = sp.angle + b * (Math.PI * 0.5);
        const c = Math.cos(a);
        const s = Math.sin(a);
        const x1 = sp.cx - c * sp.armLen;
        const y1 = sp.cy - s * sp.armLen;
        const x2 = sp.cx + c * sp.armLen;
        const y2 = sp.cy + s * sp.armLen;
        this.collideSegment(m, x1, y1, x2, y2, sp.thickness * 0.5, 0.65, sp.angVel);
      }
    }

    if (m.place === 0) {
      if (m.x - m.r < this.trackLeft + 10) {
        m.x = this.trackLeft + 10 + m.r;
        m.vx = Math.abs(m.vx) * 0.6;
      } else if (m.x + m.r > this.trackRight - 10) {
        m.x = this.trackRight - 10 - m.r;
        m.vx = -Math.abs(m.vx) * 0.6;
      }
    }
  }

  private collideSegment(
    m: SimpleBall,
    x1: number,
    y1: number,
    x2: number,
    y2: number,
    halfThick: number,
    bounce: number,
    angVel: number
  ): void {
    const abx = x2 - x1;
    const aby = y2 - y1;
    const ab2 = abx * abx + aby * aby;
    if (ab2 < 1e-4) return;
    let t = ((m.x - x1) * abx + (m.y - y1) * aby) / ab2;
    t = Math.max(0, Math.min(1, t));
    const cx = x1 + t * abx;
    const cy = y1 + t * aby;
    const dx = m.x - cx;
    const dy = m.y - cy;
    const minD = m.r + halfThick;
    const d2 = dx * dx + dy * dy;
    if (d2 >= minD * minD || d2 < 1e-6) return;

    const d = Math.sqrt(d2);
    const nx = dx / d;
    const ny = dy / d;
    m.x = cx + nx * minD;
    m.y = cy + ny * minD;

    let wallVx = 0;
    let wallVy = 0;
    if (angVel !== 0) {
      const mx = (x1 + x2) * 0.5;
      const my = (y1 + y2) * 0.5;
      wallVx = -angVel * (cy - my);
      wallVy = angVel * (cx - mx);
    }
    const rvx = m.vx - wallVx;
    const rvy = m.vy - wallVy;
    const vn = rvx * nx + rvy * ny;
    if (vn < 0) {
      m.vx -= (1 + bounce) * vn * nx;
      m.vy -= (1 + bounce) * vn * ny;
    }
  }

  public getLeader(): SimpleBall | null {
    const firstFinisher = this.marbles.find((m) => m.place === 1);
    if (firstFinisher) return firstFinisher;
    let best: SimpleBall | null = null;
    for (const m of this.marbles) {
      if (!best || m.y > best.y) best = m;
    }
    return best;
  }

  public buildSummary(): RaceSummary {
    const sorted = [...this.marbles].sort((a, b) => {
      if (a.place > 0 && b.place > 0) return a.place - b.place;
      if (a.place > 0) return -1;
      if (b.place > 0) return 1;
      return b.y - a.y;
    });
    const rankings: RaceResultItem[] = sorted.map((m, idx) => ({
      racer: m.racer,
      place: idx + 1,
      finishTimeSec: m.finishTime > 0 ? m.finishTime : this.elapsed,
    }));
    return {
      mode: 'simple',
      aspect: this.aspect,
      durationSec: this.elapsed,
      winner: rankings[0]?.racer || this.racers[0],
      rankings,
      participants: this.racers,
      events: this.events,
      seed: this.seed,
      themeLabel: this.theme.title,
    };
  }

  public render(ctx: CanvasRenderingContext2D): void {
    const W = this.width;
    const H = this.height;
    const th = this.theme;

    // 1. Clean Flat Solid Pastel/Navy/Orange/Cosmic Background
    ctx.fillStyle = th.bg;
    ctx.fillRect(0, 0, W, H);

    // Compute world-to-canvas scale & smooth camera tracking
    const scale = Math.min(W / this.worldW, (H / 1280) * 1.18);
    const viewWorldH = H / scale;

    let targetCamY = 0;
    if (this.ringOpened) {
      // Follow pack centroid weighted toward frontrunner so multiple marbles stay in frame!
      let sumY = 0;
      let count = 0;
      let leadY = 0;
      for (const m of this.marbles) {
        if (m.place === 0) {
          sumY += m.y;
          count++;
          if (m.y > leadY) leadY = m.y;
        }
      }
      const focusY = count > 0 ? leadY * 0.68 + (sumY / count) * 0.32 : this.finishY - 120;
      targetCamY = Math.max(0, Math.min(this.cupBottomY - viewWorldH + 120, focusY - viewWorldH * 0.42));
    }
    if (this.cameraY === 0 && !this.ringOpened) {
      this.cameraY = 0;
    } else {
      this.cameraY += (targetCamY - this.cameraY) * 0.12;
    }

    // 2. Parallax Clouds or 4-Point Cosmic Stars
    this.drawBackdropDecor(ctx, W, H, this.cameraY * scale * 0.35);

    ctx.save();
    ctx.translate((W - this.worldW * scale) * 0.5, -this.cameraY * scale);
    ctx.scale(scale, scale);

    const topVis = this.cameraY - 180;
    const botVis = this.cameraY + viewWorldH + 180;

    // 3. Checkerboard Finish Gate & Catcher Cup Highlight
    if (this.finishY >= topVis - 220 && this.finishY <= botVis + 220) {
      const sq = 13;
      const gateL = 360 - 42;
      const gateR = 360 + 42;
      for (let row = 0; row < 2; row++) {
        let idx = 0;
        for (let x = gateL; x < gateR; x += sq) {
          ctx.fillStyle = (idx + row) % 2 === 0 ? '#111111' : '#FFFFFF';
          ctx.fillRect(x, this.finishY - 13 + row * sq, Math.min(sq, gateR - x), sq);
          idx++;
        }
      }
      ctx.fillStyle = th.darkBg ? 'rgba(255,255,255,0.06)' : 'rgba(0,0,0,0.05)';
      ctx.beginPath();
      ctx.roundRect(360 - 188, this.finishY + 45, 376, this.cupBottomY - this.finishY - 52, 18);
      ctx.fill();
    }

    // 4. Flat-Vector Course Walls (Rounded Caps!)
    ctx.strokeStyle = th.wall;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    for (const w of this.walls) {
      if (Math.max(w.y1, w.y2) < topVis || Math.min(w.y1, w.y2) > botVis) continue;
      ctx.lineWidth = w.thickness;
      ctx.beginPath();
      ctx.moveTo(w.x1, w.y1);
      ctx.lineTo(w.x2, w.y2);
      ctx.stroke();
    }

    // 5. Spinning 4-Blade Cross Mills
    for (const sp of this.spinners) {
      if (sp.cy + sp.armLen < topVis || sp.cy - sp.armLen > botVis) continue;
      ctx.strokeStyle = th.wall;
      ctx.lineWidth = sp.thickness;
      for (let b = 0; b < 2; b++) {
        const a = sp.angle + b * (Math.PI * 0.5);
        const c = Math.cos(a);
        const s = Math.sin(a);
        ctx.beginPath();
        ctx.moveTo(sp.cx - c * sp.armLen, sp.cy - s * sp.armLen);
        ctx.lineTo(sp.cx + c * sp.armLen, sp.cy + s * sp.armLen);
        ctx.stroke();
      }
      ctx.fillStyle = '#141414';
      ctx.beginPath();
      ctx.arc(sp.cx, sp.cy, sp.thickness * 0.55, 0, Math.PI * 2);
      ctx.fill();
    }

    // 6. Plinko Pegs / Sunny Bounce Blocks / Cosmic Diamonds
    for (const p of this.pins) {
      if (p.y + p.r < topVis || p.y - p.r > botVis) continue;
      ctx.fillStyle = p.flash > 0.2 ? '#FFFFFF' : th.pin;
      if (p.square) {
        const sz = p.r * 1.75;
        ctx.beginPath();
        ctx.roundRect(p.x - sz * 0.5, p.y - sz * 0.5, sz, sz, 7);
        ctx.fill();
      } else if (p.diamond) {
        ctx.save();
        ctx.translate(p.x, p.y);
        ctx.rotate(Math.PI * 0.25);
        const sz = p.r * 1.55;
        ctx.beginPath();
        ctx.roundRect(-sz * 0.5, -sz * 0.5, sz, sz, 4);
        ctx.fill();
        ctx.restore();
      } else {
        ctx.beginPath();
        ctx.arc(p.x, p.y, p.r, 0, Math.PI * 2);
        ctx.fill();
      }
    }

    // 7. Iconic Black Starting Ring (or Pop Shockwave!)
    if (!this.ringOpened) {
      ctx.strokeStyle = '#111111';
      ctx.lineWidth = 18;
      ctx.beginPath();
      ctx.arc(this.ringX, this.ringY, this.ringRadius, 0, Math.PI * 2);
      ctx.stroke();
    } else if (this.ringPopFlash > 0) {
      ctx.save();
      ctx.globalAlpha = this.ringPopFlash * 0.65;
      ctx.strokeStyle = '#111111';
      ctx.lineWidth = 14 * this.ringPopFlash;
      ctx.beginPath();
      ctx.arc(this.ringX, this.ringY, this.ringRadius + (1 - this.ringPopFlash) * 58, 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }

    // 8. Signature Simple Marble Race Wavy / Streak / Comet Trails
    for (const m of this.marbles) {
      if (m.y < topVis - 220 || m.y > botVis + 220) continue;
      this.drawMarbleTrail(ctx, m);
    }

    // 9. Crisp 2D Marbles (with Character Portrait or Glossy Sphere + Optional Name Label)
    for (const m of this.marbles) {
      if (m.y < topVis - 80 || m.y > botVis + 80) continue;
      this.drawMarbleBody(ctx, m);
    }

    ctx.restore();

    // 10. Clean End-of-Race Podium Card (when finished & HUD labels enabled)
    if (this.finished && this.showHudLabels) {
      this.drawFinishPodium(ctx, W, H);
    }
  }

  private drawMarbleTrail(ctx: CanvasRenderingContext2D, m: SimpleBall): void {
    const pts = m.trail;
    if (pts.length < 3) return;
    ctx.save();
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';

    if (this.theme.trailMode === 'wavy') {
      // Signature sinusoidal wavy ribbon from Simple Marble Race!
      ctx.strokeStyle = m.racer.color;
      ctx.globalAlpha = 0.78;
      ctx.lineWidth = m.r * 0.92;
      ctx.beginPath();
      for (let i = 0; i < pts.length; i++) {
        const t = i / (pts.length - 1);
        let px = pts[i].x;
        let py = pts[i].y;
        if (i > 0 && i < pts.length - 1) {
          const dx = pts[i + 1].x - pts[i - 1].x;
          const dy = pts[i + 1].y - pts[i - 1].y;
          const len = Math.hypot(dx, dy);
          if (len > 1) {
            const nx = -dy / len;
            const ny = dx / len;
            const wave = Math.sin(this.elapsed * 16 + i * 0.78 + m.phase) * (1 - t) * (m.r * 0.42);
            px += nx * wave;
            py += ny * wave;
          }
        }
        if (i === 0) ctx.moveTo(px, py);
        else ctx.lineTo(px, py);
      }
      ctx.stroke();
    } else if (this.theme.trailMode === 'streak') {
      // Multi-line speed streaks (Navy + Coral Plinko style!)
      ctx.strokeStyle = m.racer.color;
      for (let lane = -1; lane <= 1; lane++) {
        ctx.globalAlpha = lane === 0 ? 0.72 : 0.42;
        ctx.lineWidth = lane === 0 ? m.r * 0.36 : m.r * 0.2;
        ctx.beginPath();
        for (let i = 0; i < pts.length; i++) {
          const off = lane * m.r * 0.48;
          if (i === 0) ctx.moveTo(pts[i].x + off, pts[i].y);
          else ctx.lineTo(pts[i].x + off, pts[i].y);
        }
        ctx.stroke();
      }
    } else {
      // Tapered Sunny Comet Tail
      for (let i = 1; i < pts.length; i++) {
        const t = i / pts.length;
        ctx.strokeStyle = m.racer.color;
        ctx.globalAlpha = t * 0.75;
        ctx.lineWidth = Math.max(2, m.r * 1.45 * t);
        ctx.beginPath();
        ctx.moveTo(pts[i - 1].x, pts[i - 1].y);
        ctx.lineTo(pts[i].x, pts[i].y);
        ctx.stroke();
      }
    }
    ctx.restore();
  }

  private drawMarbleBody(ctx: CanvasRenderingContext2D, m: SimpleBall): void {
    ctx.save();
    // Soft drop shadow
    ctx.fillStyle = 'rgba(0,0,0,0.22)';
    ctx.beginPath();
    ctx.arc(m.x + 2, m.y + 3, m.r, 0, Math.PI * 2);
    ctx.fill();

    // Base colored sphere
    ctx.fillStyle = m.racer.color;
    ctx.beginPath();
    ctx.arc(m.x, m.y, m.r, 0, Math.PI * 2);
    ctx.fill();

    // Character portrait inside circular clip (if uploaded / raffled!)
    const avatarCanvas = m.racer.imageUrl ? getCachedAvatarCanvasSync(m.racer.imageUrl) : null;
    if (avatarCanvas) {
      ctx.save();
      ctx.beginPath();
      ctx.arc(m.x, m.y, m.r - 2.2, 0, Math.PI * 2);
      ctx.clip();
      const zoom = Math.max(1, m.racer.cropZoom || 1);
      const drawSize = m.r * 2 * zoom;
      const ox = (m.racer.cropX || 0) * m.r * 0.5;
      const oy = (m.racer.cropY || 0) * m.r * 0.5;
      ctx.drawImage(avatarCanvas, m.x - drawSize * 0.5 + ox, m.y - drawSize * 0.5 + oy, drawSize, drawSize);
      ctx.restore();

      ctx.strokeStyle = m.racer.color;
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.arc(m.x, m.y, m.r - 1.2, 0, Math.PI * 2);
      ctx.stroke();
    } else {
      // Clean Simple Marble Race specular dot
      ctx.fillStyle = 'rgba(255,255,255,0.52)';
      ctx.beginPath();
      ctx.arc(m.x - m.r * 0.3, m.y - m.r * 0.3, m.r * 0.28, 0, Math.PI * 2);
      ctx.fill();
    }

    // Crisp dark outline
    ctx.strokeStyle = 'rgba(15,15,20,0.6)';
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    ctx.arc(m.x, m.y, m.r, 0, Math.PI * 2);
    ctx.stroke();

    // Optional floating name pill (hidden when Clean Eye Mode 👁 is active!)
    if (this.showHudLabels && this.ringOpened) {
      const label = m.place > 0 ? `#${m.place} ${m.racer.name}` : m.racer.name;
      ctx.font = '700 12px Inter, system-ui, sans-serif';
      const tw = ctx.measureText(label).width;
      const pw = tw + 12;
      const ph = 18;
      const px = m.x - pw * 0.5;
      const py = m.y - m.r - 23;
      ctx.fillStyle = 'rgba(15, 20, 32, 0.78)';
      ctx.beginPath();
      ctx.roundRect(px, py, pw, ph, 9);
      ctx.fill();
      ctx.fillStyle = m.place === 1 ? '#FFE600' : '#FFFFFF';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(label, m.x, py + ph * 0.5 + 0.5);
    }
    ctx.restore();
  }

  private drawBackdropDecor(ctx: CanvasRenderingContext2D, W: number, H: number, scrollPx: number): void {
    if (this.theme.decor === 'clouds') {
      ctx.save();
      ctx.fillStyle = this.theme.cloudColor;
      const period = H + 320;
      const seeds = [
        [0.18, 0.14, 1.0],
        [0.82, 0.28, 0.88],
        [0.24, 0.52, 0.92],
        [0.76, 0.72, 1.06],
        [0.45, 0.9, 0.82],
      ];
      for (const [fx, fy, sc] of seeds) {
        let cy = (fy * period - (scrollPx % period)) % period;
        if (cy < -120) cy += period;
        this.drawFluffyCloud(ctx, fx * W, cy, 44 * sc);
      }
      ctx.restore();
    } else if (this.theme.decor === 'stars') {
      ctx.save();
      ctx.fillStyle = '#FFFFFF';
      const period = H + 240;
      for (let i = 0; i < 28; i++) {
        const fx = ((i * 73 + 19) % 97) / 97;
        const fy = ((i * 41 + 11) % 89) / 89;
        let sy = (fy * period - (scrollPx % period)) % period;
        if (sy < -30) sy += period;
        const sx = fx * W;
        if (i % 5 === 0) {
          const r = 7;
          ctx.beginPath();
          ctx.moveTo(sx, sy - r);
          ctx.quadraticCurveTo(sx, sy, sx + r, sy);
          ctx.quadraticCurveTo(sx, sy, sx, sy + r);
          ctx.quadraticCurveTo(sx, sy, sx - r, sy);
          ctx.quadraticCurveTo(sx, sy, sx, sy - r);
          ctx.fill();
        } else {
          ctx.globalAlpha = 0.65;
          ctx.beginPath();
          ctx.arc(sx, sy, i % 2 === 0 ? 2.2 : 1.4, 0, Math.PI * 2);
          ctx.fill();
          ctx.globalAlpha = 1;
        }
      }
      ctx.restore();
    }
  }

  private drawFluffyCloud(ctx: CanvasRenderingContext2D, cx: number, cy: number, r: number): void {
    ctx.beginPath();
    ctx.arc(cx - r * 0.85, cy + r * 0.18, r * 0.62, 0, Math.PI * 2);
    ctx.arc(cx - r * 0.25, cy - r * 0.2, r * 0.82, 0, Math.PI * 2);
    ctx.arc(cx + r * 0.45, cy - r * 0.08, r * 0.72, 0, Math.PI * 2);
    ctx.arc(cx + r * 0.98, cy + r * 0.2, r * 0.54, 0, Math.PI * 2);
    ctx.fill();
    ctx.beginPath();
    ctx.roundRect(cx - r * 1.35, cy + r * 0.12, r * 2.75, r * 0.68, r * 0.34);
    ctx.fill();
  }

  private drawFinishPodium(ctx: CanvasRenderingContext2D, W: number, H: number): void {
    const sorted = [...this.marbles].sort((a, b) => a.place - b.place);
    const cardW = Math.min(W * 0.86, 420);
    const cardH = 215;
    const left = (W - cardW) * 0.5;
    const top = H * 0.14;

    ctx.save();
    ctx.fillStyle = 'rgba(13, 19, 33, 0.92)';
    ctx.strokeStyle = 'rgba(255,255,255,0.25)';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.roundRect(left, top, cardW, cardH, 22);
    ctx.fill();
    ctx.stroke();

    ctx.fillStyle = '#FFE600';
    ctx.font = '900 18px Inter, system-ui, sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('🏆 VENCEDOR DA CORRIDA', W * 0.5, top + 34);

    for (let i = 0; i < Math.min(3, sorted.length); i++) {
      const m = sorted[i];
      const ry = top + 72 + i * 44;
      const medal = i === 0 ? '🥇 1º' : i === 1 ? '🥈 2º' : '🥉 3º';
      ctx.fillStyle = i === 0 ? '#FFE600' : i === 1 ? '#E2E8F0' : '#F59E0B';
      ctx.font = '800 15px Inter, system-ui, sans-serif';
      ctx.textAlign = 'left';
      ctx.fillText(medal, left + 22, ry + 5);

      ctx.fillStyle = m.racer.color;
      ctx.beginPath();
      ctx.arc(left + 92, ry, 13, 0, Math.PI * 2);
      ctx.fill();

      ctx.fillStyle = '#FFFFFF';
      ctx.font = '700 15px Inter, system-ui, sans-serif';
      ctx.fillText(m.racer.name, left + 116, ry + 5);

      ctx.fillStyle = '#94A3B8';
      ctx.font = '600 13px Inter, system-ui, sans-serif';
      ctx.textAlign = 'right';
      ctx.fillText(`${m.finishTime.toFixed(1)}s`, left + cardW - 22, ry + 5);
    }
    ctx.restore();
  }
}
