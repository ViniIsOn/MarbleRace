import {
  AspectRatioMode,
  ClassicTheme,
  GameMode,
  RaceEventLog,
  RaceResultItem,
  RacerConfig,
  RaceSummary,
} from '../types';
import { getCachedAvatarCanvasSync } from '../services/imageSearchService';
import { soundEngine } from '../services/soundEngine';

function createRng(seed: number): () => number {
  let s = seed >>> 0;
  return () => {
    s += 0x6d2b79f5;
    let t = Math.imul(s ^ (s >>> 15), 1 | s);
    t ^= t + Math.imul(t ^ (t >>> 7), 61 | t);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

interface Particle {
  x: number;
  y: number;
  vx: number;
  vy: number;
  color: string;
  size: number;
  life: number;
  maxLife: number;
}

interface RotatingArm {
  cx: number;
  cy: number;
  length: number;
  angle: number;
  angVel: number;
  thickness: number;
  color: string;
}

interface ConveyorBelt {
  x: number;
  y: number;
  w: number;
  h: number;
  angle: number;
  speed: number; // positive = right, negative = left
}

interface PinBumper {
  x: number;
  y: number;
  r: number;
  kind: 'ring' | 'spring' | 'spinner' | 'piano';
  color: string;
  hitFlash: number;
}

interface ProliferationGate {
  x: number;
  y: number;
  w: number;
  kind: 'grow' | 'turbo' | 'trap';
  label: string;
  triggeredBy: Set<string>;
}

interface SimMarble {
  racer: RacerConfig;
  x: number;
  y: number;
  vx: number;
  vy: number;
  r: number;
  trail: Array<{ x: number; y: number }>;
  segments: Array<{ x: number; y: number }>; // for Worm Race
  targetSegments: number;
  qualified: boolean;
  eliminated: boolean;
  place: number;
  eliminatedStage: number;
  finishTime: number;
  stallTimer: number;
  lastProgress: number;
  calloutText: string;
  calloutTimer: number;
  boostTimer: number;
}

interface CoreBullet {
  x: number;
  y: number;
  vx: number;
  vy: number;
  r: number;
  team: 0 | 1;
  racer: RacerConfig;
  giant?: boolean;
  saw?: boolean;
  life: number;
}

type CraneWeapon = 'LASER' | 'CHUVA x18' | 'SERRA' | 'BOMBA' | 'ESCUDO' | 'GIGANTE';

const CRANE_WEAPONS: Array<{ name: CraneWeapon; color: string }> = [
  { name: 'LASER', color: '#FF3B5C' },
  { name: 'CHUVA x18', color: '#00E5FF' },
  { name: 'SERRA', color: '#FFE600' },
  { name: 'BOMBA', color: '#FF6B00' },
  { name: 'ESCUDO', color: '#39FF14' },
  { name: 'GIGANTE', color: '#B84DFF' },
];

export class MikanSimulation {
  public mode: GameMode;
  public aspect: AspectRatioMode;
  public classicTheme: ClassicTheme;
  public seed: number;
  public racers: RacerConfig[];
  public width: number;
  public height: number;

  public running = false;
  public finished = false;
  public elapsed = 0;
  public countdown = 3.0;
  private lastCountdownInt = 4;

  public events: RaceEventLog[] = [];
  public bannerText = '';
  public bannerColor = '#FFE600';
  public bannerTimer = 0;

  private rng: () => number;
  private marbles: SimMarble[] = [];
  private dropouts: SimMarble[] = [];
  private stageQualified: SimMarble[] = [];
  private particles: Particle[] = [];

  // Elimination state
  public stageNumber = 1;
  public stageQuota = 1;
  private stageTimer = 0;
  private stageTransitionTimer = 0;
  private arms: RotatingArm[] = [];
  private belts: ConveyorBelt[] = [];
  private bumpers: PinBumper[] = [];
  private gates: ProliferationGate[] = [];

  // Camera for scrolling modes (Worms & Classic)
  private cameraY = 0;
  private worldFinishY = 8200;
  private lastLeaderId = '';
  private nextWormCheckpointY = 2000;

  // Core Destruction state
  private coreHp: [number, number] = [1000, 1000];
  private coreMaxHp = 1000;
  private coreArmor: [number, number] = [300, 300];
  private coreShieldTimer: [number, number] = [0, 0];
  private coreLaserTimer: [number, number] = [0, 0];
  private coreFlash: [number, number] = [0, 0];
  private coreBullets: CoreBullet[] = [];
  private coreSpawnAccum = 0;
  private selectorBall = { x: 0, y: 0, vx: 0, vy: 0 };
  private craneState: 'idle' | 'dropping' | 'grabbing' | 'delivering' = 'idle';
  private craneX = 0;
  private craneY = 0;
  private craneTargetTeam: 0 | 1 = 0;
  private craneWeapon: { name: CraneWeapon; color: string } | null = null;
  private beltOffset = 0;

  private onFinishCallback?: (summary: RaceSummary) => void;

  constructor(options: {
    racers: RacerConfig[];
    mode: GameMode;
    aspect: AspectRatioMode;
    classicTheme?: ClassicTheme;
    seed?: number;
    onFinish?: (summary: RaceSummary) => void;
  }) {
    this.racers = options.racers.length >= 2 ? options.racers : [
      { id: '1', name: 'Mario', category: 'jogos', color: '#FF2E2E', cropZoom: 1, cropX: 0, cropY: 0 },
      { id: '2', name: 'Sonic', category: 'jogos', color: '#00E5FF', cropZoom: 1, cropX: 0, cropY: 0 },
    ];
    this.mode = options.mode;
    this.aspect = options.aspect;
    this.classicTheme = options.classicTheme || 'mikan_dark';
    this.seed = options.seed ?? Math.floor(Math.random() * 0x7fffffff);
    this.onFinishCallback = options.onFinish;

    this.width = this.aspect === '9:16' ? 1080 : 1920;
    this.height = this.aspect === '9:16' ? 1920 : 1080;
    this.rng = createRng(this.seed);

    this.reset();
  }

  public reset(): void {
    this.rng = createRng(this.seed);
    this.running = false;
    this.finished = false;
    this.elapsed = 0;
    this.countdown = 2.6;
    this.lastCountdownInt = 4;
    this.events = [];
    this.particles = [];
    this.dropouts = [];
    this.stageQualified = [];
    this.bannerText = '';
    this.bannerTimer = 0;
    this.cameraY = 0;
    this.lastLeaderId = '';

    const ballRadius =
      this.mode === 'elimination'
        ? this.aspect === '9:16'
          ? Math.max(22, Math.min(34, 290 / Math.sqrt(this.racers.length)))
          : Math.max(20, Math.min(31, 260 / Math.sqrt(this.racers.length)))
        : this.mode === 'worms'
        ? 28
        : 34;

    this.marbles = this.racers.map((racer) => ({
      racer,
      x: this.width * 0.5,
      y: 140,
      vx: 0,
      vy: 0,
      r: ballRadius,
      trail: [],
      segments: [],
      targetSegments: 10,
      qualified: false,
      eliminated: false,
      place: 0,
      eliminatedStage: 0,
      finishTime: -1,
      stallTimer: 0,
      lastProgress: 0,
      calloutText: '',
      calloutTimer: 0,
      boostTimer: 0,
    }));

    if (this.mode === 'elimination') {
      this.stageNumber = 1;
      this.setupEliminationStage(1);
    } else if (this.mode === 'core') {
      this.setupCoreDestruction();
    } else if (this.mode === 'worms') {
      this.setupWormRace();
    } else {
      this.setupClassicCourse();
    }
  }

  private logEvent(
    type: RaceEventLog['type'],
    message: string,
    racer?: RacerConfig
  ): void {
    this.events.push({
      timeSec: Math.max(0, Math.round(this.elapsed)),
      type,
      message,
      racerName: racer?.name,
      racerColor: racer?.color,
    });
  }

  private showBanner(text: string, color = '#FFE600', duration = 1.6): void {
    this.bannerText = text;
    this.bannerColor = color;
    this.bannerTimer = duration;
  }

  private spawnBurst(x: number, y: number, color: string, count = 22): void {
    for (let i = 0; i < count; i++) {
      const ang = this.rng() * Math.PI * 2;
      const spd = 80 + this.rng() * 420;
      this.particles.push({
        x,
        y,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd - 60,
        color,
        size: 4 + this.rng() * 7,
        life: 0.55 + this.rng() * 0.55,
        maxLife: 1.1,
      });
    }
  }

  // =========================================================================
  // MODE 1: MIKAN ELIMINATION MARBLE RACE SETUP
  // =========================================================================
  private getElimBounds() {
    const sideW = this.aspect === '9:16' ? 116 : 168;
    const topHud = this.aspect === '9:16' ? 150 : 108;
    const bottomGate = this.height - (this.aspect === '9:16' ? 130 : 88);
    return {
      left: sideW,
      right: this.width - sideW,
      top: topHud,
      bottom: bottomGate,
      sideW,
    };
  }

  private setupEliminationStage(stage: number): void {
    this.arms = [];
    this.belts = [];
    this.bumpers = [];
    this.stageQualified = [];
    this.stageTimer = 0;
    this.stageTransitionTimer = 0;

    const b = this.getElimBounds();
    const arenaW = b.right - b.left;
    const arenaH = b.bottom - b.top;

    const active = this.marbles.filter((m) => !m.eliminated);
    const elimCount = active.length > 10 ? 2 : 1;
    this.stageQuota = Math.max(1, active.length - elimCount);

    // Position active marbles at top starting funnel
    active.forEach((m, idx) => {
      m.qualified = false;
      const cols = Math.min(6, active.length);
      const col = idx % cols;
      const row = Math.floor(idx / cols);
      const spacing = Math.min(92, (arenaW - 140) / Math.max(1, cols - 1 || 1));
      m.x = (b.left + b.right) * 0.5 + (col - (cols - 1) * 0.5) * spacing + (this.rng() - 0.5) * 14;
      m.y = b.top + 56 + row * (m.r * 2.15);
      m.vx = (this.rng() - 0.5) * 260;
      m.vy = 40 + this.rng() * 90;
      m.trail = [];
      m.stallTimer = 0;
      m.lastProgress = m.y;
    });

    // Build MIKAN-style yellow rotating arms + conveyor belts + piano/pinball bumpers
    const rows = this.aspect === '9:16' ? 5 : 3;
    for (let r = 0; r < rows; r++) {
      const y = b.top + 210 + (r * (arenaH - 330)) / Math.max(1, rows - 1);
      const kindRoll = (stage + r) % 3;

      if (kindRoll === 0) {
        // Yellow articulated rotating levers across the row
        const armCount = this.aspect === '9:16' ? 3 : 5;
        for (let i = 0; i < armCount; i++) {
          const cx = b.left + (arenaW * (i + 0.5)) / armCount;
          const dir = (i + stage + r) % 2 === 0 ? 1 : -1;
          this.arms.push({
            cx,
            cy: y + (this.rng() - 0.5) * 24,
            length: (arenaW / armCount) * 0.42,
            angle: this.rng() * Math.PI * 2,
            angVel: dir * (1.9 + this.rng() * 1.4),
            thickness: 14,
            color: '#FACC15',
          });
        }
      } else if (kindRoll === 1) {
        // Industrial conveyor belts pushing marbles toward openings
        const beltCount = 2;
        for (let i = 0; i < beltCount; i++) {
          const bw = arenaW * 0.36;
          const bx = i === 0 ? b.left + bw * 0.5 + 24 : b.right - bw * 0.5 - 24;
          const dir = (i + stage) % 2 === 0 ? 1 : -1;
          this.belts.push({
            x: bx,
            y,
            w: bw,
            h: 34,
            angle: dir * 0.08,
            speed: dir * (220 + this.rng() * 90),
          });
        }
        // Center spinner between belts
        this.arms.push({
          cx: (b.left + b.right) * 0.5,
          cy: y,
          length: 72,
          angle: 0,
          angVel: (stage % 2 === 0 ? 1 : -1) * 3.1,
          thickness: 13,
          color: '#38BDF8',
        });
      } else {
        // Pinball & Keyboard bounce row (like MIKAN 3M Special)
        const count = this.aspect === '9:16' ? 5 : 8;
        for (let i = 0; i < count; i++) {
          const px = b.left + 72 + ((arenaW - 144) * i) / Math.max(1, count - 1);
          const isPiano = (i + r) % 2 === 0;
          this.bumpers.push({
            x: px + (r % 2 === 0 ? 14 : -14),
            y: y + (i % 2 === 0 ? -16 : 16),
            r: isPiano ? 26 : 22,
            kind: isPiano ? 'piano' : i % 3 === 0 ? 'spring' : 'ring',
            color: isPiano ? '#F8FAFC' : '#00E5FF',
            hitFlash: 0,
          });
        }
      }
    }
  }

  // =========================================================================
  // MODE 2: CORE DESTRUCTION — CRANE GAME SETUP
  // =========================================================================
  private setupCoreDestruction(): void {
    this.coreHp = [1000, 1000];
    this.coreMaxHp = 1000;
    this.coreArmor = [320, 320];
    this.coreShieldTimer = [0, 0];
    this.coreLaserTimer = [0, 0];
    this.coreFlash = [0, 0];
    this.coreBullets = [];
    this.coreSpawnAccum = 0;
    this.craneState = 'idle';
    this.craneX = this.width * 0.5;
    this.craneY = this.aspect === '9:16' ? 250 : 160;
    this.craneWeapon = null;
    this.beltOffset = 0;

    this.selectorBall = {
      x: this.width * 0.5 + (this.rng() - 0.5) * 40,
      y: this.height * 0.44,
      vx: (this.rng() > 0.5 ? 1 : -1) * 190,
      vy: -160,
    };
  }

  // =========================================================================
  // MODE 3: WORM RACE (CONVEYORS + PROLIFERATION + ELIMINATION)
  // =========================================================================
  private setupWormRace(): void {
    this.worldFinishY = 7600;
    this.nextWormCheckpointY = 1900;
    this.belts = [];
    this.bumpers = [];
    this.gates = [];
    this.arms = [];

    const margin = this.aspect === '9:16' ? 90 : 210;
    const laneW = this.width - margin * 2;

    this.marbles.forEach((m, idx) => {
      const cols = Math.min(6, this.marbles.length);
      const col = idx % cols;
      const row = Math.floor(idx / cols);
      m.x = margin + 80 + ((laneW - 160) * col) / Math.max(1, cols - 1 || 1);
      m.y = 160 + row * 70;
      m.vx = (this.rng() - 0.5) * 140;
      m.vy = 180 + this.rng() * 60;
      m.targetSegments = 9;
      m.segments = Array.from({ length: 9 }, (_, s) => ({
        x: m.x,
        y: m.y - s * 18,
      }));
    });

    // Populate giant MIKAN gray conveyor belts + white pinball rings + proliferation gates
    for (let y = 520; y < this.worldFinishY - 350; y += 390) {
      const rowIdx = Math.floor(y / 390);
      const dir = rowIdx % 2 === 0 ? 1 : -1;
      const bw = laneW * 0.62;
      const bx = dir > 0 ? margin + bw * 0.5 + 20 : this.width - margin - bw * 0.5 - 20;
      this.belts.push({
        x: bx,
        y,
        w: bw,
        h: 58,
        angle: dir * 0.05,
        speed: dir * (250 + this.rng() * 110),
      });

      // White glowing pinball rings (just like MIKAN Worm Race thumbnail!)
      for (let p = 0; p < 4; p++) {
        const px = margin + 95 + ((laneW - 190) * p) / 3 + (this.rng() - 0.5) * 40;
        this.bumpers.push({
          x: px,
          y: y + 185,
          r: 25,
          kind: p % 2 === 0 ? 'ring' : 'spring',
          color: '#FFFFFF',
          hitFlash: 0,
        });
      }

      if (rowIdx % 2 === 1) {
        const isGrow = this.rng() > 0.32;
        const gx = margin + 150 + this.rng() * (laneW - 300);
        this.gates.push({
          x: gx,
          y: y + 290,
          w: 230,
          kind: isGrow ? 'grow' : 'turbo',
          label: isGrow ? '+4 CORPO & FORÇA' : '⚡ TURBO ×1.6',
          triggeredBy: new Set(),
        });
      }
    }
  }

  // =========================================================================
  // MODE 4: CLASSIC MEGA OBSTACLE COURSE
  // =========================================================================
  private setupClassicCourse(): void {
    this.worldFinishY = 9200;
    this.arms = [];
    this.belts = [];
    this.bumpers = [];
    this.gates = [];

    const corridorHalf = this.aspect === '9:16' ? 410 : 580;
    const center = this.width * 0.5;

    this.marbles.forEach((m, idx) => {
      const cols = Math.min(6, this.marbles.length);
      const col = idx % cols;
      const row = Math.floor(idx / cols);
      m.x = center + (col - (cols - 1) * 0.5) * 110;
      m.y = 150 + row * 85;
      m.vx = (this.rng() - 0.5) * 220;
      m.vy = 190 + this.rng() * 90;
      m.trail = [];
    });

    for (let y = 520; y < this.worldFinishY - 350; y += 260) {
      const idx = Math.floor(y / 260);
      const trackCenter = this.getClassicCenterX(y);
      if (idx % 3 === 0) {
        for (let s = -1; s <= 1; s += 2) {
          this.arms.push({
            cx: trackCenter + s * (corridorHalf * 0.46),
            cy: y,
            length: 112,
            angle: this.rng() * 6.28,
            angVel: s * (2.3 + this.rng() * 1.1),
            thickness: 14,
            color: '#FACC15',
          });
        }
      } else if (idx % 3 === 1) {
        for (let i = 0; i < 4; i++) {
          const ox = trackCenter + (i - 1.5) * (corridorHalf * 0.46);
          this.bumpers.push({
            x: ox,
            y: y + (i % 2) * 35,
            r: 28,
            kind: i % 2 === 0 ? 'spring' : 'ring',
            color: i % 2 === 0 ? '#00E5FF' : '#FF3B5C',
            hitFlash: 0,
          });
        }
      } else {
        const side = this.rng() > 0.5 ? 1 : -1;
        this.gates.push({
          x: trackCenter + side * (corridorHalf * 0.35),
          y,
          w: 240,
          kind: this.rng() > 0.28 ? 'turbo' : 'trap',
          label: this.rng() > 0.28 ? '🚀 ULTRA BOOST' : '⚠️ FREIO',
          triggeredBy: new Set(),
        });
      }
    }
  }

  private getClassicCenterX(y: number): number {
    const amp = this.aspect === '9:16' ? 95 : 210;
    return this.width * 0.5 + Math.sin(y * 0.0016) * amp + Math.cos(y * 0.0042) * (amp * 0.3);
  }

  // =========================================================================
  // STEP SIMULATION
  // =========================================================================
  public step(dt: number): void {
    if (!this.running || this.finished) return;
    const clampedDt = Math.min(0.035, Math.max(0.001, dt));

    // Update particles & banners
    if (this.bannerTimer > 0) this.bannerTimer = Math.max(0, this.bannerTimer - clampedDt);
    for (let i = this.particles.length - 1; i >= 0; i--) {
      const p = this.particles[i];
      p.life -= clampedDt;
      p.x += p.vx * clampedDt;
      p.y += p.vy * clampedDt;
      p.vy += 420 * clampedDt;
      if (p.life <= 0) this.particles.splice(i, 1);
    }

    // Countdown 3, 2, 1, GO!
    if (this.countdown > 0) {
      this.countdown -= clampedDt;
      const ceil = Math.ceil(this.countdown);
      if (ceil < this.lastCountdownInt && ceil >= 1) {
        this.lastCountdownInt = ceil;
        soundEngine.playCountdown(false);
      }
      if (this.countdown <= 0) {
        soundEngine.playCountdown(true);
        this.logEvent('start', 'Largada autorizada! Começa a disputa!');
        this.showBanner('GO! 🔥', '#39FF14', 1.0);
      }
      return;
    }

    this.elapsed += clampedDt;

    // Sub-step physics for crisp rigid-body response
    const subSteps = 3;
    const subDt = clampedDt / subSteps;
    for (let s = 0; s < subSteps; s++) {
      if (this.mode === 'elimination') this.stepElimination(subDt);
      else if (this.mode === 'core') this.stepCoreDestruction(subDt);
      else if (this.mode === 'worms') this.stepWorms(subDt);
      else this.stepClassic(subDt);
    }
  }

  private collideCircleArm(m: SimMarble, arm: RotatingArm): void {
    const c = Math.cos(arm.angle);
    const s = Math.sin(arm.angle);
    const ax = arm.cx - c * arm.length;
    const ay = arm.cy - s * arm.length;
    const bx = arm.cx + c * arm.length;
    const by = arm.cy + s * arm.length;

    const abx = bx - ax;
    const aby = by - ay;
    const apx = m.x - ax;
    const apy = m.y - ay;
    const abLen2 = abx * abx + aby * aby;
    const t = Math.max(0, Math.min(1, (apx * abx + apy * aby) / Math.max(1, abLen2)));
    const closestX = ax + abx * t;
    const closestY = ay + aby * t;

    const dx = m.x - closestX;
    const dy = m.y - closestY;
    const minDist = m.r + arm.thickness;
    const d2 = dx * dx + dy * dy;
    if (d2 >= minDist * minDist || d2 < 0.0001) return;

    const d = Math.sqrt(d2);
    const nx = dx / d;
    const ny = dy / d;
    const overlap = minDist - d;
    m.x += nx * overlap;
    m.y += ny * overlap;

    // Velocity of arm point due to rotation
    const rx = closestX - arm.cx;
    const ry = closestY - arm.cy;
    const armVx = -arm.angVel * ry;
    const armVy = arm.angVel * rx;

    const relVx = m.vx - armVx;
    const relVy = m.vy - armVy;
    const vn = relVx * nx + relVy * ny;
    if (vn < 0) {
      const bounce = 1.68;
      m.vx -= bounce * vn * nx;
      m.vy -= bounce * vn * ny;
      soundEngine.playClack(0.45);
    }
  }

  private applyBeltAndBumpers(m: SimMarble, dt: number): void {
    for (const belt of this.belts) {
      if (
        Math.abs(m.x - belt.x) <= belt.w * 0.5 + m.r * 0.7 &&
        Math.abs(m.y - belt.y) <= belt.h * 0.5 + m.r
      ) {
        if (m.y < belt.y) {
          m.y = belt.y - belt.h * 0.5 - m.r;
          if (m.vy > 0) m.vy *= -0.28;
        }
        m.vx += (belt.speed - m.vx) * Math.min(1, dt * 8.5);
      }
    }

    for (const p of this.bumpers) {
      if (p.hitFlash > 0) p.hitFlash = Math.max(0, p.hitFlash - dt * 2.5);
      const dx = m.x - p.x;
      const dy = m.y - p.y;
      const rad = m.r + p.r;
      const d2 = dx * dx + dy * dy;
      if (d2 >= rad * rad) continue;
      const d = Math.sqrt(Math.max(0.001, d2));
      const nx = dx / d;
      const ny = dy / d;
      m.x = p.x + nx * rad;
      m.y = p.y + ny * rad;

      const boost = p.kind === 'spring' ? 540 : p.kind === 'piano' ? 460 : 370;
      m.vx = nx * boost + (Math.abs(nx) < 0.15 ? (this.rng() > 0.5 ? 160 : -160) : 0);
      m.vy = ny * boost;
      p.hitFlash = 1;
      if (p.kind === 'spring') {
        m.calloutText = 'MOLA!';
        m.calloutTimer = 0.7;
        soundEngine.playBoost();
      } else {
        soundEngine.playClack(0.6);
      }
    }
  }

  private collideMarblePairs(list: SimMarble[]): void {
    for (let i = 0; i < list.length; i++) {
      const a = list[i];
      for (let j = i + 1; j < list.length; j++) {
        const b = list[j];
        const dx = b.x - a.x;
        const dy = b.y - a.y;
        const minDist = a.r + b.r;
        const d2 = dx * dx + dy * dy;
        if (d2 >= minDist * minDist || d2 < 0.0001) continue;
        const d = Math.sqrt(d2);
        const nx = dx / d;
        const ny = dy / d;
        const overlap = (minDist - d) * 0.5;
        a.x -= nx * overlap;
        a.y -= ny * overlap;
        b.x += nx * overlap;
        b.y += ny * overlap;

        const rvx = b.vx - a.vx;
        const rvy = b.vy - a.vy;
        const vn = rvx * nx + rvy * ny;
        if (vn < 0) {
          const imp = -0.92 * vn;
          a.vx -= imp * nx;
          a.vy -= imp * ny;
          b.vx += imp * nx;
          b.vy += imp * ny;
          if (Math.abs(vn) > 120) soundEngine.playClack(Math.min(1, Math.abs(vn) / 600));
        }
      }
    }
  }

  // =========================================================================
  // STEP: ELIMINATION MARBLE RACE
  // =========================================================================
  private stepElimination(dt: number): void {
    for (const arm of this.arms) {
      arm.angle += arm.angVel * dt;
    }

    if (this.stageTransitionTimer > 0) {
      this.stageTransitionTimer -= dt;
      if (this.stageTransitionTimer <= 0) {
        const remaining = this.marbles.filter((m) => !m.eliminated);
        if (remaining.length <= 1) {
          this.completeEliminationWinner(remaining[0]);
        } else {
          this.stageNumber++;
          this.setupEliminationStage(this.stageNumber);
        }
      }
      return;
    }

    this.stageTimer += dt;
    const b = this.getElimBounds();
    const active = this.marbles.filter((m) => !m.eliminated && !m.qualified);

    for (const m of active) {
      if (m.calloutTimer > 0) m.calloutTimer -= dt;
      m.vy += 690 * dt;
      m.vx *= 0.998;
      m.x += m.vx * dt;
      m.y += m.vy * dt;

      // Arena walls
      if (m.x < b.left + m.r) {
        m.x = b.left + m.r;
        m.vx = Math.abs(m.vx) * 0.82 + 35;
      } else if (m.x > b.right - m.r) {
        m.x = b.right - m.r;
        m.vx = -Math.abs(m.vx) * 0.82 - 35;
      }
      if (m.y < b.top + m.r) {
        m.y = b.top + m.r;
        m.vy = Math.abs(m.vy) * 0.6;
      }

      for (const arm of this.arms) this.collideCircleArm(m, arm);
      this.applyBeltAndBumpers(m, dt);

      // Anti-stall recovery
      if (Math.abs(m.y - m.lastProgress) > 28) {
        m.lastProgress = m.y;
        m.stallTimer = 0;
      } else {
        m.stallTimer += dt;
        if (m.stallTimer > 1.8) {
          m.vy += 320;
          m.vx += (this.rng() > 0.5 ? 1 : -1) * 260;
          m.stallTimer = 0;
        }
      }

      // Trail
      if (m.trail.length === 0 || Math.hypot(m.x - m.trail[m.trail.length - 1].x, m.y - m.trail[m.trail.length - 1].y) > 9) {
        m.trail.push({ x: m.x, y: m.y });
        if (m.trail.length > 18) m.trail.shift();
      }

      // Safe gate reached!
      if (m.y >= b.bottom - m.r && this.stageQualified.length < this.stageQuota) {
        m.qualified = true;
        this.stageQualified.push(m);
        soundEngine.playBoost();
        this.spawnBurst(m.x, b.bottom, m.racer.color, 12);
      }
    }

    this.collideMarblePairs(active);

    // Check if stage quota reached OR timeout reached (20s safety cap per stage)
    if (this.stageQualified.length >= this.stageQuota || (this.stageTimer > 20 && active.length > 0)) {
      // Sort remaining active marbles by Y ascending (furthest from bottom eliminated!)
      const leftBehind = this.marbles
        .filter((m) => !m.eliminated && !m.qualified)
        .sort((a, b) => a.y - b.y);

      const totalAlive = this.marbles.filter((m) => !m.eliminated).length;
      const neededToElim = Math.max(1, totalAlive - this.stageQuota);
      const toEliminate = leftBehind.slice(0, neededToElim);

      // Qualify any remaining above quota if timeout happened
      for (const extra of leftBehind.slice(neededToElim)) {
        extra.qualified = true;
        this.stageQualified.push(extra);
      }

      const names: string[] = [];
      for (const victim of toEliminate) {
        victim.eliminated = true;
        victim.eliminatedStage = this.stageNumber;
        victim.place = this.marbles.length - this.dropouts.length;
        this.dropouts.push(victim);
        names.push(victim.racer.name);
        this.spawnBurst(victim.x, victim.y, '#FF2E2E', 28);
        this.logEvent(
          'elimination',
          `Fase ${this.stageNumber}: ${victim.racer.name} foi eliminado (#${victim.place})`,
          victim.racer
        );
      }

      soundEngine.playElimination();
      if (names.length > 0) {
        this.showBanner(`❌ ELIMINADO: ${names.join(', ')}`, '#FF3B5C', 1.5);
      }
      this.stageTransitionTimer = 1.45;
    }
  }

  private completeEliminationWinner(champ?: SimMarble): void {
    const winnerMarble = champ || this.marbles.find((m) => !m.eliminated) || this.marbles[0];
    winnerMarble.place = 1;
    winnerMarble.finishTime = this.elapsed;
    this.finished = true;
    this.running = false;
    soundEngine.playVictory();
    this.spawnBurst(this.width * 0.5, this.height * 0.42, winnerMarble.racer.color, 65);
    this.showBanner(`🏆 CAMPEÃO: ${winnerMarble.racer.name.toUpperCase()}!`, '#FFE600', 5);
    this.logEvent('winner', `GRANDE CAMPEÃO: ${winnerMarble.racer.name}!`, winnerMarble.racer);
    this.emitSummary();
  }

  // =========================================================================
  // STEP: CORE DESTRUCTION — CRANE GAME
  // =========================================================================
  private getCoreCenters() {
    if (this.aspect === '9:16') {
      return {
        left: { x: 255, y: 820, r: 155 },
        right: { x: this.width - 255, y: 820, r: 155 },
        beltY: 1660,
      };
    }
    return {
      left: { x: 430, y: 510, r: 185 },
      right: { x: this.width - 430, y: 510, r: 185 },
      beltY: 945,
    };
  }

  private stepCoreDestruction(dt: number): void {
    const c = this.getCoreCenters();
    this.beltOffset = (this.beltOffset + dt * 130) % 180;

    for (let t = 0; t < 2; t++) {
      this.coreShieldTimer[t] = Math.max(0, this.coreShieldTimer[t] - dt);
      this.coreLaserTimer[t] = Math.max(0, this.coreLaserTimer[t] - dt);
      this.coreFlash[t] = Math.max(0, this.coreFlash[t] - dt * 3);

      if (this.coreLaserTimer[t] > 0) {
        const enemy = t === 0 ? 1 : 0;
        const dmg = (this.coreShieldTimer[enemy] > 0 ? 22 : 95) * dt;
        this.damageCore(enemy as 0 | 1, dmg);
      }
    }

    // Spawn streams of marbles from side neon gear turrets
    this.coreSpawnAccum += dt;
    if (this.coreSpawnAccum >= 0.22 && this.coreBullets.length < 150) {
      this.coreSpawnAccum = 0;
      const half = Math.max(1, Math.ceil(this.racers.length / 2));
      const leftTeam = this.racers.slice(0, half);
      const rightTeam = this.racers.length > 1 ? this.racers.slice(half) : [this.racers[1] || this.racers[0]];
      const r0 = leftTeam[Math.floor(this.rng() * leftTeam.length)];
      const r1 = rightTeam[Math.floor(this.rng() * rightTeam.length)] || this.racers[this.racers.length - 1];

      const turretY0 = c.left.y - 210 + (this.rng() - 0.5) * 340;
      const turretY1 = c.right.y - 210 + (this.rng() - 0.5) * 340;
      this.coreBullets.push({
        x: 68,
        y: turretY0,
        vx: 380 + this.rng() * 210,
        vy: -140 + (this.rng() - 0.5) * 200,
        r: 15,
        team: 0,
        racer: r0,
        life: 11,
      });
      this.coreBullets.push({
        x: this.width - 68,
        y: turretY1,
        vx: -(380 + this.rng() * 210),
        vy: -140 + (this.rng() - 0.5) * 200,
        r: 15,
        team: 1,
        racer: r1,
        life: 11,
      });
    }

    // Selector mini-box + Swinging Claw Crane
    const boxW = 150;
    const boxH = 150;
    const boxX = this.width * 0.5;
    const boxY = c.left.y + 30;
    this.selectorBall.vy += 320 * dt;
    this.selectorBall.x += this.selectorBall.vx * dt;
    this.selectorBall.y += this.selectorBall.vy * dt;
    if (this.selectorBall.x < boxX - boxW * 0.45) {
      this.selectorBall.x = boxX - boxW * 0.45;
      this.selectorBall.vx = Math.abs(this.selectorBall.vx);
    } else if (this.selectorBall.x > boxX + boxW * 0.45) {
      this.selectorBall.x = boxX + boxW * 0.45;
      this.selectorBall.vx = -Math.abs(this.selectorBall.vx);
    }
    if (this.selectorBall.y < boxY - boxH * 0.45) {
      this.selectorBall.y = boxY - boxH * 0.45;
      this.selectorBall.vy = Math.abs(this.selectorBall.vy);
    } else if (this.selectorBall.y > boxY + boxH * 0.45) {
      this.selectorBall.y = boxY + boxH * 0.45;
      this.selectorBall.vy = -(250 + this.rng() * 90);
      if (this.craneState === 'idle') {
        this.craneTargetTeam = this.selectorBall.x < boxX ? 0 : 1;
        this.craneState = 'dropping';
      }
    }

    // Crane state machine
    const restY = this.aspect === '9:16' ? 235 : 145;
    if (this.craneState === 'idle') {
      this.craneX = this.width * 0.5 + Math.sin(this.elapsed * 2.2) * 85;
      this.craneY += (restY - this.craneY) * Math.min(1, dt * 6);
    } else if (this.craneState === 'dropping') {
      this.craneY += 540 * dt;
      if (this.craneY >= c.beltY - 28) {
        this.craneWeapon = CRANE_WEAPONS[Math.floor(this.rng() * CRANE_WEAPONS.length)];
        this.craneState = 'grabbing';
        soundEngine.playBoost();
      }
    } else if (this.craneState === 'grabbing') {
      this.craneY -= 560 * dt;
      if (this.craneY <= restY + 30) {
        this.craneState = 'delivering';
      }
    } else if (this.craneState === 'delivering') {
      const targetX = this.craneTargetTeam === 0 ? c.left.x : c.right.x;
      this.craneX += (targetX - this.craneX) * Math.min(1, dt * 6.5);
      if (Math.abs(this.craneX - targetX) < 24) {
        this.triggerCraneWeapon(this.craneTargetTeam, this.craneWeapon || CRANE_WEAPONS[0]);
        this.craneWeapon = null;
        this.craneState = 'idle';
      }
    }

    // Update bullets
    for (let i = this.coreBullets.length - 1; i >= 0; i--) {
      const b = this.coreBullets[i];
      b.life -= dt;
      b.vy += 310 * dt;
      b.x += b.vx * dt;
      b.y += b.vy * dt;

      if (b.x < 40 + b.r) {
        b.x = 40 + b.r;
        b.vx = Math.abs(b.vx) * 0.92;
      } else if (b.x > this.width - 40 - b.r) {
        b.x = this.width - 40 - b.r;
        b.vx = -Math.abs(b.vx) * 0.92;
      }
      if (b.y < 110 + b.r) {
        b.y = 110 + b.r;
        b.vy = Math.abs(b.vy) * 0.85;
      }
      // Bottom green curved tree deflectors bounce balls back up toward cores!
      if (b.y > c.beltY - 65 - b.r) {
        b.y = c.beltY - 65 - b.r;
        b.vy = -(380 + this.rng() * 180);
        b.vx += (b.team === 0 ? 1 : -1) * 140;
      }

      // Check hit against enemy core
      const enemy: 0 | 1 = b.team === 0 ? 1 : 0;
      const target = enemy === 0 ? c.left : c.right;
      const dx = b.x - target.x;
      const dy = b.y - target.y;
      const dist = Math.hypot(dx, dy);
      const hitRadius = target.r + b.r + (this.coreShieldTimer[enemy] > 0 ? 28 : 0);

      if (dist < hitRadius) {
        if (this.coreShieldTimer[enemy] > 0 && !b.giant) {
          // Reflect off shield!
          const nx = dx / Math.max(1, dist);
          const ny = dy / Math.max(1, dist);
          b.vx = nx * 520;
          b.vy = ny * 520;
          soundEngine.playClack(0.5);
        } else {
          const dmg = b.giant ? 95 : b.saw ? 55 : 14;
          this.damageCore(enemy, dmg);
          this.spawnBurst(b.x, b.y, b.team === 0 ? '#FF3B5C' : '#00E5FF', b.giant ? 24 : 7);
          soundEngine.playClack(b.giant ? 1 : 0.4);
          this.coreBullets.splice(i, 1);
          continue;
        }
      }

      if (b.life <= 0) this.coreBullets.splice(i, 1);
    }

    // Time cap 65s if neither core reaches 0
    if (this.coreHp[0] <= 0 || this.coreHp[1] <= 0 || this.elapsed >= 65) {
      const winTeam: 0 | 1 = this.coreHp[0] >= this.coreHp[1] ? 0 : 1;
      const winnerRacer =
        winTeam === 0
          ? this.racers[0]
          : this.racers[Math.min(this.racers.length - 1, Math.ceil(this.racers.length / 2))];
      this.finished = true;
      this.running = false;
      soundEngine.playVictory();
      const destroyed = winTeam === 0 ? c.right : c.left;
      this.spawnBurst(destroyed.x, destroyed.y, '#FFE600', 80);
      this.showBanner(`💥 NÚCLEO DESTRUÍDO! VITÓRIA DE ${winnerRacer.name.toUpperCase()}!`, '#FFE600', 5);
      this.logEvent('winner', `Vitória no Core Destruction: ${winnerRacer.name}!`, winnerRacer);

      this.marbles.forEach((m, idx) => {
        m.place = m.racer.id === winnerRacer.id ? 1 : idx + 2;
      });
      this.emitSummary(winnerRacer);
    }
  }

  private damageCore(team: 0 | 1, amount: number): void {
    this.coreFlash[team] = 1;
    if (this.coreArmor[team] > 0) {
      this.coreArmor[team] = Math.max(0, this.coreArmor[team] - amount);
    } else {
      this.coreHp[team] = Math.max(0, this.coreHp[team] - amount);
    }
  }

  private triggerCraneWeapon(team: 0 | 1, weapon: { name: CraneWeapon; color: string }): void {
    const c = this.getCoreCenters();
    const origin = team === 0 ? c.left : c.right;
    const enemy = team === 0 ? c.right : c.left;
    const leader = team === 0 ? this.racers[0] : this.racers[Math.min(this.racers.length - 1, Math.ceil(this.racers.length / 2))];

    this.showBanner(`🦾 ${leader.name}: ${weapon.name}!`, weapon.color, 1.4);
    this.logEvent('weapon', `${leader.name} ativou ${weapon.name} pelo guindaste!`, leader);

    if (weapon.name === 'ESCUDO') {
      this.coreShieldTimer[team] = 5.5;
    } else if (weapon.name === 'LASER') {
      this.coreLaserTimer[team] = 2.2;
    } else if (weapon.name === 'BOMBA') {
      this.damageCore(team === 0 ? 1 : 0, 125);
      this.spawnBurst(enemy.x, enemy.y, '#FF6B00', 42);
      soundEngine.playElimination();
    } else if (weapon.name === 'GIGANTE' || weapon.name === 'SERRA') {
      this.coreBullets.push({
        x: origin.x + (team === 0 ? 130 : -130),
        y: origin.y - 40,
        vx: (team === 0 ? 1 : -1) * 520,
        vy: -150,
        r: weapon.name === 'GIGANTE' ? 42 : 32,
        team,
        racer: leader,
        giant: weapon.name === 'GIGANTE',
        saw: weapon.name === 'SERRA',
        life: 8,
      });
    } else if (weapon.name === 'CHUVA x18') {
      for (let k = 0; k < 18; k++) {
        this.coreBullets.push({
          x: origin.x + (this.rng() - 0.5) * 120,
          y: origin.y - 140,
          vx: (team === 0 ? 1 : -1) * (340 + this.rng() * 260),
          vy: -240 + this.rng() * 180,
          r: 15,
          team,
          racer: leader,
          life: 9,
        });
      }
    }
  }

  // =========================================================================
  // STEP: WORM RACE (CONVEYORS + PROLIFERATION + ELIMINATION)
  // =========================================================================
  private stepWorms(dt: number): void {
    const margin = this.aspect === '9:16' ? 90 : 210;
    const alive = this.marbles.filter((m) => !m.eliminated && m.place === 0);

    for (const m of alive) {
      if (m.calloutTimer > 0) m.calloutTimer -= dt;
      if (m.boostTimer > 0) m.boostTimer -= dt;

      const baseVy = 290 + (m.boostTimer > 0 ? 220 : 0) + (m.targetSegments - 9) * 9;
      m.vy += (baseVy - m.vy) * Math.min(1, dt * 3.5);
      m.vx += Math.sin(this.elapsed * 4.2 + m.racer.name.length) * 180 * dt;
      m.vx *= 0.985;

      m.x += m.vx * dt;
      m.y += m.vy * dt;

      if (m.x < margin + m.r) {
        m.x = margin + m.r;
        m.vx = Math.abs(m.vx) * 0.8 + 40;
      } else if (m.x > this.width - margin - m.r) {
        m.x = this.width - margin - m.r;
        m.vx = -Math.abs(m.vx) * 0.8 - 40;
      }

      this.applyBeltAndBumpers(m, dt);

      for (const gate of this.gates) {
        if (
          !gate.triggeredBy.has(m.racer.id) &&
          Math.abs(m.y - gate.y) < 34 &&
          Math.abs(m.x - gate.x) < gate.w * 0.5 + m.r
        ) {
          gate.triggeredBy.add(m.racer.id);
          if (gate.kind === 'grow') {
            m.targetSegments = Math.min(24, m.targetSegments + 4);
            m.calloutText = '+4 PROLIFERAÇÃO!';
            m.calloutTimer = 1.0;
            soundEngine.playBoost();
          } else {
            m.boostTimer = 2.0;
            m.calloutText = '⚡ TURBO!';
            m.calloutTimer = 1.0;
            soundEngine.playBoost();
          }
        }
      }

      // Update worm body segments following head
      if (m.segments.length === 0) m.segments.push({ x: m.x, y: m.y });
      m.segments[0] = { x: m.x, y: m.y };
      while (m.segments.length < m.targetSegments) {
        const tail = m.segments[m.segments.length - 1];
        m.segments.push({ x: tail.x, y: tail.y });
      }
      const segSpacing = m.r * 0.78;
      for (let i = 1; i < m.segments.length; i++) {
        const prev = m.segments[i - 1];
        const cur = m.segments[i];
        const dx = cur.x - prev.x;
        const dy = cur.y - prev.y;
        const d = Math.hypot(dx, dy) || 0.001;
        if (d > segSpacing) {
          cur.x = prev.x + (dx / d) * segSpacing;
          cur.y = prev.y + (dy / d) * segSpacing;
        }
      }

      if (m.y >= this.worldFinishY) {
        m.y = this.worldFinishY;
        m.place = 1;
        m.finishTime = this.elapsed;
        this.finishScrollingRace(m);
        return;
      }
    }

    this.collideMarblePairs(alive);

    // Camera tracks leader
    const sorted = [...alive].sort((a, b) => b.y - a.y);
    if (sorted.length > 0) {
      const leader = sorted[0];
      const desiredCam = Math.max(0, leader.y - this.height * 0.55);
      this.cameraY += (desiredCam - this.cameraY) * Math.min(1, dt * 7);

      // Elimination checkpoint! When leader passes checkpoint, last worm is eliminated if >2 alive
      if (leader.y >= this.nextWormCheckpointY && alive.length > 2) {
        const lastWorm = sorted[sorted.length - 1];
        lastWorm.eliminated = true;
        lastWorm.place = alive.length;
        this.dropouts.push(lastWorm);
        soundEngine.playElimination();
        this.spawnBurst(lastWorm.x, lastWorm.y, '#FF3B5C', 28);
        this.showBanner(`🐛 ${lastWorm.racer.name} ELIMINADO NO CHECKPOINT!`, '#FF3B5C', 1.4);
        this.logEvent('elimination', `Checkpoint Worm Race: ${lastWorm.racer.name} eliminado!`, lastWorm.racer);
        this.nextWormCheckpointY += 1850;
      }
    }
  }

  // =========================================================================
  // STEP: CLASSIC MEGA COURSE
  // =========================================================================
  private stepClassic(dt: number): void {
    for (const arm of this.arms) arm.angle += arm.angVel * dt;
    const corridorHalf = this.aspect === '9:16' ? 410 : 580;
    const active = this.marbles.filter((m) => m.place === 0);

    for (const m of active) {
      if (m.calloutTimer > 0) m.calloutTimer -= dt;
      if (m.boostTimer > 0) m.boostTimer -= dt;

      m.vy = Math.min(m.boostTimer > 0 ? 740 : 510, m.vy + 310 * dt);
      m.vx *= 0.994;
      m.x += m.vx * dt;
      m.y += m.vy * dt;

      const cx = this.getClassicCenterX(m.y);
      const minX = cx - corridorHalf + m.r;
      const maxX = cx + corridorHalf - m.r;
      if (m.x < minX) {
        m.x = minX;
        m.vx = Math.abs(m.vx) * 0.8 + 45;
      } else if (m.x > maxX) {
        m.x = maxX;
        m.vx = -Math.abs(m.vx) * 0.8 - 45;
      }

      for (const arm of this.arms) {
        if (Math.abs(arm.cy - m.y) < 180) this.collideCircleArm(m, arm);
      }
      this.applyBeltAndBumpers(m, dt);

      for (const gate of this.gates) {
        if (
          !gate.triggeredBy.has(m.racer.id) &&
          Math.abs(m.y - gate.y) < 36 &&
          Math.abs(m.x - gate.x) < gate.w * 0.5 + m.r
        ) {
          gate.triggeredBy.add(m.racer.id);
          if (gate.kind === 'turbo') {
            m.boostTimer = 1.6;
            m.vy += 260;
            m.calloutText = '🚀 ULTRA BOOST!';
            m.calloutTimer = 0.9;
            soundEngine.playBoost();
          } else {
            m.vy = Math.max(160, m.vy * 0.48);
            m.calloutText = '⚠️ ARMADILHA!';
            m.calloutTimer = 0.9;
          }
        }
      }

      if (Math.abs(m.y - m.lastProgress) > 36) {
        m.lastProgress = m.y;
        m.stallTimer = 0;
      } else {
        m.stallTimer += dt;
        if (m.stallTimer > 1.7) {
          m.y += 95;
          m.vy = 390;
          m.vx = (this.rng() > 0.5 ? 1 : -1) * 260;
          m.stallTimer = 0;
        }
      }

      if (m.trail.length === 0 || Math.hypot(m.x - m.trail[m.trail.length - 1].x, m.y - m.trail[m.trail.length - 1].y) > 10) {
        m.trail.push({ x: m.x, y: m.y });
        if (m.trail.length > 22) m.trail.shift();
      }

      if (m.y >= this.worldFinishY) {
        m.y = this.worldFinishY;
        const finishedCount = this.marbles.filter((x) => x.place > 0).length;
        m.place = finishedCount + 1;
        m.finishTime = this.elapsed;
        if (m.place === 1) {
          this.finishScrollingRace(m);
          return;
        }
      }
    }

    this.collideMarblePairs(active);

    const sorted = [...this.marbles].sort((a, b) => b.y - a.y);
    if (sorted.length > 0) {
      const leader = sorted[0];
      if (leader.racer.id !== this.lastLeaderId && this.elapsed > 3) {
        this.lastLeaderId = leader.racer.id;
        if (this.events.filter((e) => e.type === 'lead').length < 6) {
          this.logEvent('lead', `${leader.racer.name} assumiu a liderança!`, leader.racer);
        }
      }
      const desiredCam = Math.max(0, leader.y - this.height * 0.52);
      this.cameraY += (desiredCam - this.cameraY) * Math.min(1, dt * 7.5);
    }
  }

  private finishScrollingRace(winnerMarble: SimMarble): void {
    // Assign remaining places by Y descending
    const rest = this.marbles
      .filter((m) => m !== winnerMarble)
      .sort((a, b) => {
        if (a.eliminated !== b.eliminated) return a.eliminated ? 1 : -1;
        return b.y - a.y;
      });
    rest.forEach((m, idx) => {
      m.place = idx + 2;
    });

    this.finished = true;
    this.running = false;
    soundEngine.playVictory();
    this.spawnBurst(winnerMarble.x, winnerMarble.y - this.cameraY, winnerMarble.racer.color, 75);
    this.showBanner(`🏆 VITÓRIA DE ${winnerMarble.racer.name.toUpperCase()}!`, '#FFE600', 5);
    this.logEvent('winner', `Vencedor da corrida: ${winnerMarble.racer.name}!`, winnerMarble.racer);
    this.emitSummary(winnerMarble.racer);
  }

  private emitSummary(explicitWinner?: RacerConfig): void {
    if (!this.onFinishCallback) return;
    const sorted = [...this.marbles].sort((a, b) => (a.place || 999) - (b.place || 999));
    const winner = explicitWinner || sorted[0]?.racer || this.racers[0];
    const rankings: RaceResultItem[] = sorted.map((m, idx) => ({
      racer: m.racer,
      place: m.place || idx + 1,
      eliminatedStage: m.eliminatedStage || undefined,
      finishTimeSec: m.finishTime > 0 ? m.finishTime : undefined,
    }));

    this.onFinishCallback({
      mode: this.mode,
      aspect: this.aspect,
      durationSec: Math.max(1, Math.round(this.elapsed)),
      winner,
      rankings,
      participants: [...this.racers],
      events: [...this.events],
      seed: this.seed,
    });
  }

  // =========================================================================
  // RENDERING (AUTHENTIC MIKAN DARK CHECKERBOARD + NEON + MECHANICAL PARTS)
  // =========================================================================
  public render(ctx: CanvasRenderingContext2D): void {
    ctx.save();
    this.drawBackground(ctx);

    if (this.mode === 'elimination') {
      this.renderElimination(ctx);
    } else if (this.mode === 'core') {
      this.renderCoreDestruction(ctx);
    } else if (this.mode === 'worms') {
      this.renderWorms(ctx);
    } else {
      this.renderClassic(ctx);
    }

    // Particles
    for (const p of this.particles) {
      ctx.globalAlpha = Math.max(0, p.life / p.maxLife);
      ctx.fillStyle = p.color;
      ctx.beginPath();
      ctx.arc(p.x, p.y, p.size, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.globalAlpha = 1;

    this.renderOverlays(ctx);
    ctx.restore();
  }

  private drawBackground(ctx: CanvasRenderingContext2D): void {
    if (this.mode === 'classic' && this.classicTheme === 'sky_circuit') {
      const g = ctx.createLinearGradient(0, 0, 0, this.height);
      g.addColorStop(0, '#0B192C');
      g.addColorStop(1, '#1E3E62');
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, this.width, this.height);
      return;
    }

    // Signature MIKAN dark checkerboard background
    ctx.fillStyle = '#080B11';
    ctx.fillRect(0, 0, this.width, this.height);

    const tile = 60;
    const offsetY = this.mode === 'worms' || this.mode === 'classic' ? -(this.cameraY % (tile * 2)) : 0;
    ctx.fillStyle = '#0E131D';
    for (let y = offsetY - tile * 2; y < this.height + tile; y += tile) {
      const row = Math.floor((y - offsetY) / tile);
      for (let x = 0; x < this.width; x += tile) {
        const col = Math.floor(x / tile);
        if ((row + col) % 2 === 0) {
          ctx.fillRect(x, y, tile, tile);
        }
      }
    }
  }

  private drawMarbleAvatar(
    ctx: CanvasRenderingContext2D,
    racer: RacerConfig,
    x: number,
    y: number,
    r: number,
    drawLabel = true
  ): void {
    // Outer neon halo
    ctx.save();
    ctx.shadowColor = racer.color;
    ctx.shadowBlur = 16;
    ctx.fillStyle = racer.color;
    ctx.beginPath();
    ctx.arc(x, y, r + 3, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    // Inner clipped character image or stylized bold monogram
    ctx.save();
    ctx.beginPath();
    ctx.arc(x, y, r - 2, 0, Math.PI * 2);
    ctx.clip();

    const avatarCanvas = getCachedAvatarCanvasSync(racer.imageUrl);
    if (avatarCanvas) {
      const zoom = Math.max(1, racer.cropZoom || 1);
      const size = r * 2 * zoom;
      const ox = (racer.cropX || 0) * r * 0.6;
      const oy = (racer.cropY || 0) * r * 0.6;
      ctx.drawImage(avatarCanvas, x - size * 0.5 + ox, y - size * 0.5 + oy, size, size);
    } else {
      const grad = ctx.createRadialGradient(x - r * 0.3, y - r * 0.3, r * 0.1, x, y, r);
      grad.addColorStop(0, '#FFFFFF');
      grad.addColorStop(0.35, racer.color);
      grad.addColorStop(1, '#090D16');
      ctx.fillStyle = grad;
      ctx.fillRect(x - r, y - r, r * 2, r * 2);

      ctx.fillStyle = '#090D16';
      ctx.font = `900 ${Math.round(r * 0.85)}px Inter, system-ui, sans-serif`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      const initials = racer.name.slice(0, 2).toUpperCase();
      ctx.fillText(initials, x, y + 1);
    }

    // Glossy glass highlight (MIKAN marble shine!)
    const shine = ctx.createLinearGradient(x, y - r, x, y);
    shine.addColorStop(0, 'rgba(255,255,255,0.52)');
    shine.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = shine;
    ctx.beginPath();
    ctx.ellipse(x, y - r * 0.42, r * 0.62, r * 0.34, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    if (drawLabel) {
      const shortName = racer.name.length > 12 ? racer.name.slice(0, 11) + '…' : racer.name;
      ctx.font = `800 ${Math.max(15, Math.round(r * 0.54))}px Inter, system-ui, sans-serif`;
      const tw = ctx.measureText(shortName).width;
      ctx.fillStyle = 'rgba(7, 10, 18, 0.82)';
      ctx.beginPath();
      ctx.roundRect(x - tw * 0.5 - 8, y - r - 28, tw + 16, 22, 6);
      ctx.fill();
      ctx.fillStyle = '#F8FAFC';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(shortName, x, y - r - 17);
    }
  }

  private drawConveyor(ctx: CanvasRenderingContext2D, belt: ConveyorBelt): void {
    ctx.save();
    ctx.translate(belt.x, belt.y);
    ctx.rotate(belt.angle);

    const hw = belt.w * 0.5;
    const hh = belt.h * 0.5;

    // Metallic belt body
    ctx.fillStyle = '#CBD5E1';
    ctx.strokeStyle = '#334155';
    ctx.lineWidth = 6;
    ctx.beginPath();
    ctx.roundRect(-hw, -hh, belt.w, belt.h, hh);
    ctx.fill();
    ctx.stroke();

    // Animated chevrons showing belt direction
    const step = 36;
    const shift = ((this.elapsed * belt.speed) % step + step) % step;
    ctx.strokeStyle = '#64748B';
    ctx.lineWidth = 3;
    for (let x = -hw + hh + shift; x < hw - hh; x += step) {
      const dir = belt.speed >= 0 ? 1 : -1;
      ctx.beginPath();
      ctx.moveTo(x - 6 * dir, -hh + 7);
      ctx.lineTo(x + 5 * dir, 0);
      ctx.lineTo(x - 6 * dir, hh - 7);
      ctx.stroke();
    }

    // Spoked wheels at both ends (just like MIKAN Worm Race & Elimination!)
    for (const endX of [-hw + hh, hw - hh]) {
      ctx.save();
      ctx.translate(endX, 0);
      ctx.rotate((this.elapsed * belt.speed) / Math.max(12, hh));
      ctx.fillStyle = '#94A3B8';
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.arc(0, 0, hh - 3, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();
      for (let k = 0; k < 4; k++) {
        ctx.rotate(Math.PI / 4);
        ctx.beginPath();
        ctx.moveTo(-(hh - 5), 0);
        ctx.lineTo(hh - 5, 0);
        ctx.stroke();
      }
      ctx.restore();
    }

    ctx.restore();
  }

  private drawRotatingArm(ctx: CanvasRenderingContext2D, arm: RotatingArm): void {
    const c = Math.cos(arm.angle);
    const s = Math.sin(arm.angle);
    const ax = arm.cx - c * arm.length;
    const ay = arm.cy - s * arm.length;
    const bx = arm.cx + c * arm.length;
    const by = arm.cy + s * arm.length;

    // Yellow mechanical linkage bar (MIKAN signature!)
    ctx.save();
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = arm.thickness * 2 + 6;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(ax, ay);
    ctx.lineTo(bx, by);
    ctx.stroke();

    ctx.strokeStyle = arm.color;
    ctx.lineWidth = arm.thickness * 2;
    ctx.beginPath();
    ctx.moveTo(ax, ay);
    ctx.lineTo(bx, by);
    ctx.stroke();

    // Pivot and end bolt circles
    for (const [px, py, rad] of [
      [arm.cx, arm.cy, arm.thickness + 4],
      [ax, ay, arm.thickness * 0.85],
      [bx, by, arm.thickness * 0.85],
    ]) {
      ctx.fillStyle = '#1E293B';
      ctx.strokeStyle = arm.color;
      ctx.lineWidth = 4;
      ctx.beginPath();
      ctx.arc(px, py, rad, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();
    }
    ctx.restore();
  }

  private drawBumper(ctx: CanvasRenderingContext2D, p: PinBumper): void {
    const scale = 1 + p.hitFlash * 0.22;
    const r = p.r * scale;

    if (p.kind === 'piano') {
      // MIKAN keyboard bounce pad
      ctx.fillStyle = p.hitFlash > 0 ? '#FFE600' : '#F8FAFC';
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 4;
      ctx.beginPath();
      ctx.roundRect(p.x - r * 1.15, p.y - r * 0.8, r * 2.3, r * 1.6, 6);
      ctx.fill();
      ctx.stroke();
      // Piano black keys
      ctx.fillStyle = '#0F172A';
      for (let k = -1; k <= 1; k++) {
        ctx.fillRect(p.x + k * (r * 0.6) - 3, p.y - r * 0.8, 6, r * 0.9);
      }
      return;
    }

    ctx.save();
    ctx.shadowColor = p.kind === 'spring' ? '#00E5FF' : '#FFFFFF';
    ctx.shadowBlur = p.hitFlash > 0 ? 22 : 10;
    ctx.fillStyle = '#0B0F19';
    ctx.strokeStyle = p.hitFlash > 0 ? '#FFE600' : p.kind === 'spring' ? '#00E5FF' : '#FFFFFF';
    ctx.lineWidth = 7;
    ctx.beginPath();
    ctx.arc(p.x, p.y, r, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
    ctx.restore();
  }

  private drawTrail(ctx: CanvasRenderingContext2D, m: SimMarble, offsetY = 0): void {
    if (m.trail.length < 2) return;
    for (let i = 1; i < m.trail.length; i++) {
      const t = i / m.trail.length;
      ctx.strokeStyle = m.racer.color;
      ctx.globalAlpha = t * 0.55;
      ctx.lineWidth = m.r * 1.35 * t;
      ctx.lineCap = 'round';
      ctx.beginPath();
      ctx.moveTo(m.trail[i - 1].x, m.trail[i - 1].y - offsetY);
      ctx.lineTo(m.trail[i].x, m.trail[i].y - offsetY);
      ctx.stroke();
    }
    ctx.globalAlpha = 1;
  }

  // =========================================================================
  // RENDER MODE 1: ELIMINATION MARBLE RACE (WITH DROPOUTS & SAFE COLUMNS!)
  // =========================================================================
  private renderElimination(ctx: CanvasRenderingContext2D): void {
    const b = this.getElimBounds();

    // Left Column: DROPOUTS (Just like MIKAN thumbnail!)
    ctx.fillStyle = '#0E1726';
    ctx.strokeStyle = '#2563EB';
    ctx.lineWidth = 5;
    ctx.fillRect(10, b.top, b.sideW - 18, b.bottom - b.top);
    ctx.strokeRect(10, b.top, b.sideW - 18, b.bottom - b.top);

    ctx.save();
    ctx.translate(32, (b.top + b.bottom) * 0.5);
    ctx.rotate(-Math.PI / 2);
    ctx.fillStyle = 'rgba(96, 165, 250, 0.35)';
    ctx.font = '900 32px Inter, system-ui, sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('DROPOUTS', 0, 0);
    ctx.restore();

    this.dropouts.forEach((d, idx) => {
      const r = Math.min(26, (b.sideW - 38) * 0.45);
      const dx = 10 + (b.sideW - 18) * 0.5;
      const dy = b.bottom - 36 - idx * (r * 2.25);
      if (dy > b.top + 25) {
        this.drawMarbleAvatar(ctx, d.racer, dx, dy, r, false);
      }
    });

    // Right Column: QUALIFIED / SAFE
    ctx.fillStyle = '#0E1726';
    ctx.strokeStyle = '#FACC15';
    ctx.lineWidth = 5;
    ctx.fillRect(b.right + 8, b.top, b.sideW - 18, b.bottom - b.top);
    ctx.strokeRect(b.right + 8, b.top, b.sideW - 18, b.bottom - b.top);

    ctx.save();
    ctx.translate(this.width - 26, (b.top + b.bottom) * 0.5);
    ctx.rotate(Math.PI / 2);
    ctx.fillStyle = 'rgba(250, 204, 21, 0.35)';
    ctx.font = '900 30px Inter, system-ui, sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('CLASSIFICADOS', 0, 0);
    ctx.restore();

    this.stageQualified.forEach((q, idx) => {
      const r = Math.min(26, (b.sideW - 38) * 0.45);
      const qx = b.right + 8 + (b.sideW - 18) * 0.5;
      const qy = b.bottom - 36 - idx * (r * 2.25);
      if (qy > b.top + 25) {
        this.drawMarbleAvatar(ctx, q.racer, qx, qy, r, false);
      }
    });

    // Arena frame & bottom SAFE ZONE laser/gate
    ctx.strokeStyle = '#38BDF8';
    ctx.lineWidth = 6;
    ctx.strokeRect(b.left, b.top, b.right - b.left, b.bottom - b.top);

    const gateOpen = this.stageQualified.length < this.stageQuota;
    ctx.fillStyle = gateOpen ? 'rgba(57, 255, 20, 0.22)' : 'rgba(255, 59, 92, 0.35)';
    ctx.fillRect(b.left + 4, b.bottom - 36, b.right - b.left - 8, 36);
    ctx.fillStyle = gateOpen ? '#39FF14' : '#FF3B5C';
    ctx.font = '900 22px Inter, system-ui, sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText(
      gateOpen
        ? `▼ ZONA DE CLASSIFICAÇÃO (${this.stageQualified.length}/${this.stageQuota} VAGAS) ▼`
        : '⛔ VAGAS ENCERRADAS — ÚLTIMO ELIMINADO! ⛔',
      (b.left + b.right) * 0.5,
      b.bottom - 12
    );

    // Obstacles
    for (const belt of this.belts) this.drawConveyor(ctx, belt);
    for (const p of this.bumpers) this.drawBumper(ctx, p);
    for (const arm of this.arms) this.drawRotatingArm(ctx, arm);

    // Active Marbles
    const active = this.marbles.filter((m) => !m.eliminated && !m.qualified);
    for (const m of active) this.drawTrail(ctx, m);
    for (const m of active) this.drawMarbleAvatar(ctx, m.racer, m.x, m.y, m.r, true);

    // Top HUD
    ctx.fillStyle = 'rgba(8, 12, 22, 0.92)';
    ctx.fillRect(0, 0, this.width, b.top - 12);
    ctx.fillStyle = '#FACC15';
    ctx.font = '900 34px Inter, system-ui, sans-serif';
    ctx.textAlign = 'center';
    const aliveCount = this.marbles.filter((m) => !m.eliminated).length;
    const title = aliveCount <= 2 ? '🔥 GRANDE FINAL 1v1 🔥' : `FASE ${this.stageNumber} • ELIMINATION MARBLE RACE`;
    ctx.fillText(title, this.width * 0.5, b.top * 0.42);

    ctx.fillStyle = '#94A3B8';
    ctx.font = '700 22px Inter, system-ui, sans-serif';
    ctx.fillText(
      `Vivos: ${aliveCount}/${this.racers.length}   •   Eliminados: ${this.dropouts.length}   •   Tempo: ${this.elapsed.toFixed(1)}s`,
      this.width * 0.5,
      b.top * 0.74
    );
  }

  // =========================================================================
  // RENDER MODE 2: CORE DESTRUCTION — CRANE GAME
  // =========================================================================
  private renderCoreDestruction(ctx: CanvasRenderingContext2D): void {
    const c = this.getCoreCenters();
    const leader0 = this.racers[0];
    const leader1 = this.racers[Math.min(this.racers.length - 1, Math.ceil(this.racers.length / 2))];

    // Lasers if active
    for (let t = 0; t < 2; t++) {
      if (this.coreLaserTimer[t] > 0) {
        const from = t === 0 ? c.left : c.right;
        const to = t === 0 ? c.right : c.left;
        ctx.save();
        ctx.strokeStyle = t === 0 ? '#FF3B5C' : '#00E5FF';
        ctx.shadowColor = ctx.strokeStyle;
        ctx.shadowBlur = 28;
        ctx.lineWidth = 26 + Math.sin(this.elapsed * 40) * 6;
        ctx.beginPath();
        ctx.moveTo(from.x, from.y);
        ctx.lineTo(to.x, to.y);
        ctx.stroke();
        ctx.strokeStyle = '#FFFFFF';
        ctx.lineWidth = 8;
        ctx.stroke();
        ctx.restore();
      }
    }

    // Two Giant Concentric Cores (Red vs Cyan — just like MIKAN's Core Destruction!)
    const cores = [
      { pos: c.left, color: '#FF2A4B', dark: '#5C0B1B', team: 0 as const, leader: leader0 },
      { pos: c.right, color: '#00E5FF', dark: '#084C61', team: 1 as const, leader: leader1 },
    ];

    for (const core of cores) {
      const { pos, color, dark, team, leader } = core;
      // Concentric rings
      for (let ring = 5; ring >= 1; ring--) {
        const rad = (pos.r * ring) / 5;
        ctx.fillStyle = ring % 2 === 0 ? dark : color;
        ctx.globalAlpha = this.coreFlash[team] > 0 ? 0.95 : 0.32 + (6 - ring) * 0.1;
        ctx.beginPath();
        ctx.arc(pos.x, pos.y, rad, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.globalAlpha = 1;

      // Armor arcs
      if (this.coreArmor[team] > 0) {
        const ratio = this.coreArmor[team] / 320;
        ctx.strokeStyle = '#FFE600';
        ctx.lineWidth = 10;
        for (let seg = 0; seg < 4; seg++) {
          const base = this.elapsed * (team === 0 ? 1.4 : -1.4) + (seg * Math.PI) / 2;
          ctx.beginPath();
          ctx.arc(pos.x, pos.y, pos.r + 12, base, base + 0.95 * ratio);
          ctx.stroke();
        }
      }

      // Shield bubble
      if (this.coreShieldTimer[team] > 0) {
        ctx.strokeStyle = '#39FF14';
        ctx.lineWidth = 7;
        ctx.beginPath();
        ctx.arc(pos.x, pos.y, pos.r + 28, 0, Math.PI * 2);
        ctx.stroke();
      }

      // Character portrait at center of Core + HP readout
      this.drawMarbleAvatar(ctx, leader, pos.x, pos.y - 10, 52, false);
      ctx.fillStyle = '#FFFFFF';
      ctx.font = '900 28px Inter, system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(`${Math.ceil(this.coreHp[team])} HP`, pos.x, pos.y + 72);
    }

    // Side Neon Gear Turrets (like MIKAN's side neon circles!)
    const gearColors = ['#B84DFF', '#39FF14', '#00E5FF', '#FFB800'];
    for (let side = 0; side < 2; side++) {
      const gx = side === 0 ? 48 : this.width - 48;
      for (let g = 0; g < 4; g++) {
        const gy = c.left.y - 210 + g * 140;
        ctx.strokeStyle = gearColors[g];
        ctx.lineWidth = 6;
        ctx.beginPath();
        ctx.arc(gx, gy, 30, 0, Math.PI * 2);
        ctx.stroke();
      }
    }

    // Bottom green curved tree deflectors + Power-Up Conveyor
    ctx.strokeStyle = '#39FF14';
    ctx.lineWidth = 7;
    const treeCount = this.aspect === '9:16' ? 4 : 6;
    for (let i = 0; i < treeCount; i++) {
      const tx = 170 + ((this.width - 340) * i) / (treeCount - 1);
      ctx.beginPath();
      ctx.moveTo(tx, c.beltY - 12);
      ctx.lineTo(tx, c.beltY - 62);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(tx - 26, c.beltY - 62, 26, -0.9, 0);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(tx + 26, c.beltY - 62, 26, Math.PI, Math.PI + 0.9);
      ctx.stroke();
    }

    // Power-up capsules belt
    ctx.fillStyle = '#0F172A';
    ctx.strokeStyle = '#38BDF8';
    ctx.lineWidth = 4;
    ctx.fillRect(80, c.beltY, this.width - 160, 56);
    ctx.strokeRect(80, c.beltY, this.width - 160, 56);
    for (let x = 110 - this.beltOffset; x < this.width - 110; x += 180) {
      if (x < 95) continue;
      const wIdx = Math.abs(Math.floor((x + this.beltOffset) / 180)) % CRANE_WEAPONS.length;
      const w = CRANE_WEAPONS[wIdx];
      ctx.fillStyle = w.color;
      ctx.beginPath();
      ctx.roundRect(x, c.beltY + 10, 128, 36, 18);
      ctx.fill();
      ctx.fillStyle = '#090D16';
      ctx.font = '900 16px Inter, system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(w.name, x + 64, c.beltY + 33);
    }

    // Center Selector Chamber
    const boxX = this.width * 0.5;
    const boxY = c.left.y + 30;
    ctx.fillStyle = 'rgba(15, 23, 42, 0.85)';
    ctx.strokeStyle = '#94A3B8';
    ctx.lineWidth = 4;
    ctx.fillRect(boxX - 75, boxY - 75, 150, 150);
    ctx.strokeRect(boxX - 75, boxY - 75, 150, 150);
    ctx.fillStyle = '#FF2A4B';
    ctx.fillRect(boxX - 73, boxY + 61, 73, 12);
    ctx.fillStyle = '#00E5FF';
    ctx.fillRect(boxX, boxY + 61, 73, 12);
    ctx.fillStyle = '#FFE600';
    ctx.beginPath();
    ctx.arc(this.selectorBall.x, this.selectorBall.y, 13, 0, Math.PI * 2);
    ctx.fill();

    // Swinging Claw / Scythe Crane
    ctx.strokeStyle = '#CBD5E1';
    ctx.lineWidth = 7;
    ctx.beginPath();
    ctx.moveTo(this.width * 0.5, 95);
    ctx.lineTo(this.craneX, this.craneY);
    ctx.stroke();

    ctx.fillStyle = '#E2E8F0';
    ctx.beginPath();
    ctx.arc(this.craneX, this.craneY + 16, 32, 0.2, Math.PI - 0.2);
    ctx.stroke();
    if (this.craneWeapon) {
      ctx.fillStyle = this.craneWeapon.color;
      ctx.beginPath();
      ctx.arc(this.craneX, this.craneY + 24, 20, 0, Math.PI * 2);
      ctx.fill();
    }

    // Projectiles
    for (const b of this.coreBullets) {
      this.drawMarbleAvatar(ctx, b.racer, b.x, b.y, b.r, false);
    }

    // Top HUD
    ctx.fillStyle = 'rgba(8, 12, 22, 0.92)';
    ctx.fillRect(0, 0, this.width, 100);
    ctx.fillStyle = '#FF3B5C';
    ctx.font = '900 28px Inter, system-ui, sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText(`${leader0.name} (${Math.ceil(this.coreHp[0])} HP)`, 36, 58);

    ctx.fillStyle = '#00E5FF';
    ctx.textAlign = 'right';
    ctx.fillText(`${leader1.name} (${Math.ceil(this.coreHp[1])} HP)`, this.width - 36, 58);

    ctx.fillStyle = '#FFE600';
    ctx.textAlign = 'center';
    ctx.fillText(`⏱ ${Math.max(0, 65 - this.elapsed).toFixed(0)}s`, this.width * 0.5, 58);
  }

  // =========================================================================
  // RENDER MODE 3: WORM RACE
  // =========================================================================
  private renderWorms(ctx: CanvasRenderingContext2D): void {
    const margin = this.aspect === '9:16' ? 90 : 210;

    ctx.save();
    ctx.translate(0, -this.cameraY);

    // Side rails
    ctx.strokeStyle = '#334155';
    ctx.lineWidth = 10;
    ctx.beginPath();
    ctx.moveTo(margin, 0);
    ctx.lineTo(margin, this.worldFinishY + 300);
    ctx.moveTo(this.width - margin, 0);
    ctx.lineTo(this.width - margin, this.worldFinishY + 300);
    ctx.stroke();

    for (const belt of this.belts) {
      if (Math.abs(belt.y - this.cameraY - this.height * 0.5) < this.height) {
        this.drawConveyor(ctx, belt);
      }
    }
    for (const p of this.bumpers) {
      if (Math.abs(p.y - this.cameraY - this.height * 0.5) < this.height) {
        this.drawBumper(ctx, p);
      }
    }
    for (const g of this.gates) {
      if (Math.abs(g.y - this.cameraY - this.height * 0.5) < this.height) {
        ctx.fillStyle = g.kind === 'grow' ? 'rgba(57, 255, 20, 0.25)' : 'rgba(0, 229, 255, 0.25)';
        ctx.strokeStyle = g.kind === 'grow' ? '#39FF14' : '#00E5FF';
        ctx.lineWidth = 4;
        ctx.beginPath();
        ctx.roundRect(g.x - g.w * 0.5, g.y - 24, g.w, 48, 12);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#FFFFFF';
        ctx.font = '900 20px Inter, system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(g.label, g.x, g.y + 7);
      }
    }

    // Finish line
    this.drawFinishBanner(ctx, margin, this.width - margin, this.worldFinishY);

    // Draw Worms (tail to head!)
    const alive = this.marbles.filter((m) => !m.eliminated);
    for (const m of alive) {
      for (let i = m.segments.length - 1; i >= 1; i--) {
        const seg = m.segments[i];
        const segR = m.r * (0.92 - (i / m.segments.length) * 0.25);
        ctx.fillStyle = i % 2 === 0 ? m.racer.color : '#0F172A';
        ctx.strokeStyle = m.racer.color;
        ctx.lineWidth = 4;
        ctx.beginPath();
        ctx.arc(seg.x, seg.y, segR, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
      }
      this.drawMarbleAvatar(ctx, m.racer, m.x, m.y, m.r + 3, true);
      if (m.calloutTimer > 0) {
        ctx.fillStyle = '#FFE600';
        ctx.font = '900 22px Inter, system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(m.calloutText, m.x, m.y - m.r - 42);
      }
    }

    ctx.restore();
    this.renderScrollingLeaderboard(ctx, 'ELIMINATION + PROLIFERATION: WORM RACE');
  }

  // =========================================================================
  // RENDER MODE 4: CLASSIC MEGA COURSE
  // =========================================================================
  private renderClassic(ctx: CanvasRenderingContext2D): void {
    const corridorHalf = this.aspect === '9:16' ? 410 : 580;

    ctx.save();
    ctx.translate(0, -this.cameraY);

    // Glowing neon corridor walls
    const topY = Math.max(0, this.cameraY - 120);
    const botY = Math.min(this.worldFinishY + 300, this.cameraY + this.height + 120);
    for (const side of [-1, 1]) {
      ctx.strokeStyle = '#00E5FF';
      ctx.lineWidth = 9;
      ctx.beginPath();
      for (let y = topY; y <= botY; y += 30) {
        const x = this.getClassicCenterX(y) + side * corridorHalf;
        if (y === topY) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      }
      ctx.stroke();
    }

    for (const g of this.gates) {
      if (g.y >= topY && g.y <= botY) {
        ctx.fillStyle = g.kind === 'turbo' ? 'rgba(57, 255, 20, 0.25)' : 'rgba(255, 59, 92, 0.25)';
        ctx.strokeStyle = g.kind === 'turbo' ? '#39FF14' : '#FF3B5C';
        ctx.lineWidth = 4;
        ctx.beginPath();
        ctx.roundRect(g.x - g.w * 0.5, g.y - 24, g.w, 48, 12);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#FFFFFF';
        ctx.font = '900 20px Inter, system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(g.label, g.x, g.y + 7);
      }
    }

    for (const p of this.bumpers) {
      if (p.y >= topY && p.y <= botY) this.drawBumper(ctx, p);
    }
    for (const arm of this.arms) {
      if (arm.cy >= topY - 120 && arm.cy <= botY + 120) this.drawRotatingArm(ctx, arm);
    }

    const finCx = this.getClassicCenterX(this.worldFinishY);
    this.drawFinishBanner(ctx, finCx - corridorHalf, finCx + corridorHalf, this.worldFinishY);

    for (const m of this.marbles) this.drawTrail(ctx, m);
    for (const m of this.marbles) {
      this.drawMarbleAvatar(ctx, m.racer, m.x, m.y, m.r, true);
      if (m.calloutTimer > 0) {
        ctx.fillStyle = '#FFE600';
        ctx.font = '900 22px Inter, system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText(m.calloutText, m.x, m.y - m.r - 42);
      }
    }

    ctx.restore();
    this.renderScrollingLeaderboard(ctx, 'MIKAN NEON MEGA COURSE');
  }

  private drawFinishBanner(ctx: CanvasRenderingContext2D, x1: number, x2: number, y: number): void {
    const sq = 32;
    for (let x = x1; x < x2; x += sq) {
      const idx = Math.floor((x - x1) / sq);
      ctx.fillStyle = idx % 2 === 0 ? '#FFFFFF' : '#090D16';
      ctx.fillRect(x, y - 20, Math.min(sq, x2 - x), 20);
      ctx.fillStyle = idx % 2 === 1 ? '#FFFFFF' : '#090D16';
      ctx.fillRect(x, y, Math.min(sq, x2 - x), 20);
    }
    ctx.fillStyle = '#FFE600';
    ctx.font = '900 40px Inter, system-ui, sans-serif';
    ctx.textAlign = 'center';
    ctx.fillText('🏁 LINHA DE CHEGADA 🏁', (x1 + x2) * 0.5, y - 38);
  }

  private renderScrollingLeaderboard(ctx: CanvasRenderingContext2D, title: string): void {
    ctx.fillStyle = 'rgba(8, 12, 22, 0.9)';
    ctx.fillRect(0, 0, this.width, 96);
    ctx.fillStyle = '#FACC15';
    ctx.font = '900 28px Inter, system-ui, sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText(title, 32, 42);

    const sorted = [...this.marbles]
      .filter((m) => !m.eliminated)
      .sort((a, b) => b.y - a.y)
      .slice(0, 4);
    const leaderText = sorted.map((m, idx) => `${idx + 1}º ${m.racer.name}`).join('   •   ');
    ctx.fillStyle = '#E2E8F0';
    ctx.font = '700 20px Inter, system-ui, sans-serif';
    ctx.fillText(leaderText, 32, 76);

    const pct = Math.min(100, Math.round(((sorted[0]?.y || 0) / this.worldFinishY) * 100));
    ctx.fillStyle = '#00E5FF';
    ctx.textAlign = 'right';
    ctx.font = '900 26px Inter, system-ui, sans-serif';
    ctx.fillText(`${pct}%`, this.width - 32, 58);
  }

  private renderOverlays(ctx: CanvasRenderingContext2D): void {
    // Opening Countdown
    if (this.countdown > 0 && this.running) {
      ctx.fillStyle = 'rgba(5, 8, 15, 0.58)';
      ctx.fillRect(0, 0, this.width, this.height);

      const num = Math.max(1, Math.ceil(this.countdown));
      ctx.fillStyle = '#FFE600';
      ctx.font = '900 160px Inter, system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(String(num), this.width * 0.5, this.height * 0.46);

      ctx.fillStyle = '#FFFFFF';
      ctx.font = '800 34px Inter, system-ui, sans-serif';
      ctx.fillText('ESCOLHA SEU PERSONAGEM!', this.width * 0.5, this.height * 0.58);
      return;
    }

    // Event Banner
    if (this.bannerTimer > 0 && this.bannerText) {
      ctx.save();
      ctx.fillStyle = 'rgba(8, 12, 22, 0.9)';
      ctx.strokeStyle = this.bannerColor;
      ctx.lineWidth = 4;
      const bw = Math.min(this.width - 80, 820);
      const bx = (this.width - bw) * 0.5;
      const by = this.height * 0.16;
      ctx.beginPath();
      ctx.roundRect(bx, by, bw, 74, 18);
      ctx.fill();
      ctx.stroke();

      ctx.fillStyle = this.bannerColor;
      ctx.font = '900 30px Inter, system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(this.bannerText, this.width * 0.5, by + 38);
      ctx.restore();
    }

    // Winner Podium Overlay when finished
    if (this.finished) {
      ctx.fillStyle = 'rgba(6, 9, 16, 0.78)';
      ctx.fillRect(0, 0, this.width, this.height);

      const sorted = [...this.marbles].sort((a, b) => (a.place || 99) - (b.place || 99));
      const champ = sorted[0]?.racer || this.racers[0];
      const cy = this.height * 0.45;

      ctx.fillStyle = '#FFE600';
      ctx.font = '900 54px Inter, system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('🏆 GRANDE CAMPEÃO 🏆', this.width * 0.5, cy - 175);

      this.drawMarbleAvatar(ctx, champ, this.width * 0.5, cy - 30, 96, false);

      ctx.fillStyle = '#FFFFFF';
      ctx.font = '900 48px Inter, system-ui, sans-serif';
      ctx.fillText(champ.name.toUpperCase(), this.width * 0.5, cy + 120);

      if (sorted.length >= 2) {
        const podiumStr = sorted
          .slice(0, 3)
          .map((m, idx) => `${idx === 0 ? '🥇' : idx === 1 ? '🥈' : '🥉'} ${m.racer.name}`)
          .join('    ');
        ctx.fillStyle = '#CBD5E1';
        ctx.font = '700 26px Inter, system-ui, sans-serif';
        ctx.fillText(podiumStr, this.width * 0.5, cy + 178);
      }

      ctx.fillStyle = '#39FF14';
      ctx.font = '800 26px Inter, system-ui, sans-serif';
      ctx.fillText('COMENTE SE O SEU ESCOLHIDO VENCEU! 👇', this.width * 0.5, cy + 238);
    }
  }
}
