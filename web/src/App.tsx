import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  Dices,
  Download,
  Eye,
  EyeOff,
  Maximize2,
  Minimize2,
  Monitor,
  Music,
  Pause,
  Play,
  Plus,
  Rocket,
  RotateCcw,
  Search,
  Smartphone,
  Trophy,
  Users,
  Video,
  Volume2,
  VolumeX,
} from 'lucide-react';
import {
  AspectRatioMode,
  GameMode,
  RacerConfig,
  RaceSummary,
  SimpleThemeId,
} from './types';
import { CHARACTER_CATALOG, NEON_PALETTE } from './data/characterCatalog';
import { MikanSimulation } from './engine/MikanSimulation';
import {
  SIMPLE_THEMES,
  SimpleMarbleSimulation,
} from './engine/SimpleMarbleSimulation';
import {
  getCorsSafeAvatarCanvas,
  resolveCharacterPortrait,
} from './services/imageSearchService';
import { soundEngine } from './services/soundEngine';
import { CharacterEditorModal } from './components/CharacterEditorModal';
import { RaffleAndImportModal } from './components/RaffleAndImportModal';
import { PostingKitModal } from './components/PostingKitModal';

const STORAGE_KEY = 'marblelab_simple_mikan_racers_v7_portraits';
const LEGACY_KEYS = [
  'marblelab_simple_mikan_racers_v6_google',
  'marblelab_simple_mikan_racers_v5_accurate',
  'marblelab_simple_mikan_racers_v4',
];

const INITIAL_NAMES = [
  'Goku',
  'Sonic',
  'Mario',
  'Bob Esponja',
  'Shrek',
  'Homem-Aranha',
  'Naruto',
  'Pikachu',
  'Mickey Mouse',
  'Batman',
  'Luffy',
  'Relâmpago McQueen',
];

function createDefaultRacers(): RacerConfig[] {
  return INITIAL_NAMES.map((nm, idx) => {
    const preset = CHARACTER_CATALOG.find((c) => c.name.toLowerCase() === nm.toLowerCase());
    return {
      id: `init_${idx}`,
      name: nm,
      category: preset?.category || 'desenhos',
      franchise: preset?.franchise,
      color: preset?.color || NEON_PALETTE[idx % NEON_PALETTE.length],
      cropZoom: 1,
      cropX: 0,
      cropY: 0,
    };
  });
}

const MODE_OPTIONS: Array<{ id: GameMode; title: string; subtitle: string; badge: string }> = [
  {
    id: 'simple',
    title: 'Simple Marble Race',
    subtitle: 'Anel preto inicial + funis + Plinko + rastros ondulados',
    badge: 'ORIGINAL 2D',
  },
  {
    id: 'elimination',
    title: 'Elimination MIKAN',
    subtitle: 'Fases mecânicas + Coluna DROPOUTS',
    badge: 'MIKAN',
  },
  {
    id: 'core',
    title: 'Core Destruction (Crane)',
    subtitle: '2 Núcleos gigantes + Guindaste de armas',
    badge: 'BATALHA',
  },
  {
    id: 'worms',
    title: 'Worm Race + Esteiras',
    subtitle: 'Minhocas em esteiras + Multiplicadores',
    badge: 'MINHOCAS',
  },
];

type ActiveSimulation =
  | { kind: 'simple'; instance: SimpleMarbleSimulation }
  | { kind: 'mikan'; instance: MikanSimulation };

export function App() {
  const [racers, setRacers] = useState<RacerConfig[]>(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) {
        const parsed = JSON.parse(saved);
        if (Array.isArray(parsed) && parsed.length >= 2) return parsed;
      }
      // Migrate names/custom gallery uploads while refreshing all auto-URLs from Google Images!
      for (const legacyKey of LEGACY_KEYS) {
        const legacy = localStorage.getItem(legacyKey);
        if (legacy) {
          const parsed = JSON.parse(legacy);
          if (Array.isArray(parsed) && parsed.length >= 2) {
            return parsed.map((r: RacerConfig) => ({
              ...r,
              imageUrl: r.imageUrl?.startsWith('data:') ? r.imageUrl : undefined,
            }));
          }
        }
      }
    } catch {
      // ignore
    }
    return createDefaultRacers();
  });

  const [mode, setMode] = useState<GameMode>('simple');
  const [simpleTheme, setSimpleTheme] = useState<SimpleThemeId>('pink_funnel');
  const [aspect, setAspect] = useState<AspectRatioMode>('9:16');
  const [speed, setSpeed] = useState<number>(1);
  const [isRunning, setIsRunning] = useState<boolean>(false);
  const [isRecording, setIsRecording] = useState<boolean>(false);
  const [cleanHud, setCleanHud] = useState<boolean>(false); // 👁 Eye toggle (hides labels/HUD)
  const [fullScreenStage, setFullScreenStage] = useState<boolean>(false);
  const [sfxOn, setSfxOn] = useState<boolean>(true);
  const [musicLabel, setMusicLabel] = useState<string>('');
  const [photoStatus, setPhotoStatus] = useState<string>('');

  const [editingRacer, setEditingRacer] = useState<RacerConfig | null>(null);
  const [raffleModalTab, setRaffleModalTab] = useState<'raffle' | 'bulk_names' | null>(null);
  const [showPostingKit, setShowPostingKit] = useState<boolean>(false);
  const [lastSummary, setLastSummary] = useState<RaceSummary | null>(null);
  const [recordedVideoUrl, setRecordedVideoUrl] = useState<string | null>(null);
  const [recordedVideoExt, setRecordedVideoExt] = useState<string>('webm');

  const canvasRef = useRef<HTMLCanvasElement>(null);
  const simRef = useRef<ActiveSimulation | null>(null);
  const speedRef = useRef<number>(1);
  const cleanHudRef = useRef<boolean>(false);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const musicInputRef = useRef<HTMLInputElement>(null);

  speedRef.current = speed;
  cleanHudRef.current = cleanHud;

  useEffect(() => {
    if (simRef.current?.kind === 'simple') {
      simRef.current.instance.showHudLabels = !cleanHud;
    }
  }, [cleanHud]);

  // Save racers, pre-cache CORS-safe avatars & sync portrait fields onto active simulation in place
  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(racers));
    } catch {
      // ignore storage quota
    }
    racers.forEach((r) => {
      if (r.imageUrl) void getCorsSafeAvatarCanvas(r.imageUrl);
    });
    const active = simRef.current;
    if (active) {
      for (const simRacer of active.instance.racers) {
        const latest = racers.find((r) => r.id === simRacer.id);
        if (latest) {
          simRacer.imageUrl = latest.imageUrl;
          simRacer.cropZoom = latest.cropZoom;
          simRacer.cropX = latest.cropX;
          simRacer.cropY = latest.cropY;
        }
      }
    }
  }, [racers]);

  const fetchMissingPhotos = useCallback(async (targetList: RacerConfig[], forceAll = false) => {
    const targets = targetList.filter((r) => forceAll || !r.imageUrl);
    if (targets.length === 0) return;

    let done = 0;
    let foundCount = 0;
    setPhotoStatus(`Baixando fotos (0/${targets.length})...`);

    await Promise.all(
      targets.map(async (r) => {
        if (r.name.toLowerCase().startsWith('personagem ')) {
          done++;
          return;
        }
        const preset = CHARACTER_CATALOG.find(
          (c) => c.name.toLowerCase() === r.name.toLowerCase()
        );
        const url = await resolveCharacterPortrait(preset || r.name);
        done++;
        if (url) {
          foundCount++;
          setRacers((prev) =>
            prev.map((item) => (item.id === r.id ? { ...item, imageUrl: url } : item))
          );
        }
        setPhotoStatus(`Baixando fotos (${done}/${targets.length})...`);
      })
    );

    setPhotoStatus(
      foundCount > 0 ? `✓ ${foundCount} fotos aplicadas!` : 'Toque em Editar para escolher foto'
    );
    window.setTimeout(() => setPhotoStatus(''), 4000);
  }, []);

  // Auto-resolve portraits on first load
  useEffect(() => {
    void fetchMissingPhotos(racers, false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const stopRecordingIfActive = useCallback(() => {
    const rec = recorderRef.current;
    if (rec && rec.state !== 'inactive') {
      rec.stop();
    }
    setIsRecording(false);
  }, []);

  const handleRaceFinished = useCallback(
    (summary: RaceSummary) => {
      setIsRunning(false);
      soundEngine.pauseMusic();
      setLastSummary(summary);
      if (recorderRef.current && recorderRef.current.state !== 'inactive') {
        window.setTimeout(() => {
          stopRecordingIfActive();
          if (!cleanHudRef.current) setShowPostingKit(true);
        }, 1300);
      } else if (!cleanHudRef.current) {
        window.setTimeout(() => {
          setShowPostingKit(true);
        }, 1100);
      }
    },
    [stopRecordingIfActive]
  );

  const rosterStructureKey = racers.map((r) => `${r.id}:${r.name}:${r.color}`).join('|');
  const racersRef = useRef<RacerConfig[]>(racers);
  racersRef.current = racers;

  const rebuildSimulation = useCallback(
    (newSeed?: number) => {
      stopRecordingIfActive();
      soundEngine.pauseMusic();
      setIsRunning(false);

      const currentRacers = racersRef.current.map((r) => ({ ...r }));
      const seed = newSeed ?? Math.floor(Math.random() * 0x7fffffff);
      if (mode === 'simple') {
        const simple = new SimpleMarbleSimulation({
          racers: currentRacers,
          aspect,
          themeId: simpleTheme,
          seed,
          showHudLabels: !cleanHudRef.current,
        });
        simRef.current = { kind: 'simple', instance: simple };
      } else {
        const mikan = new MikanSimulation({
          racers: currentRacers,
          mode,
          aspect,
          seed,
          onFinish: handleRaceFinished,
        });
        simRef.current = { kind: 'mikan', instance: mikan };
      }
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [rosterStructureKey, mode, simpleTheme, aspect, stopRecordingIfActive, handleRaceFinished]
  );

  useEffect(() => {
    rebuildSimulation();
  }, [rebuildSimulation]);

  // Main 60 FPS Render & Physics Loop
  useEffect(() => {
    let rafId = 0;
    let lastTime = performance.now();

    const frame = (now: number) => {
      const dt = Math.min(0.05, Math.max(0, (now - lastTime) / 1000));
      lastTime = now;

      const active = simRef.current;
      const canvas = canvasRef.current;
      if (active && canvas) {
        const inst = active.instance;
        if (canvas.width !== inst.width || canvas.height !== inst.height) {
          canvas.width = inst.width;
          canvas.height = inst.height;
        }
        if (inst.running) {
          const mult = speedRef.current;
          const steps = mult >= 2 ? 2 : 1;
          const stepDt = (dt * mult) / steps;
          if (active.kind === 'simple') {
            const wasFinished = active.instance.finished;
            for (let i = 0; i < steps; i++) active.instance.update(stepDt);
            if (!wasFinished && active.instance.finished) {
              handleRaceFinished(active.instance.buildSummary());
            }
          } else {
            for (let i = 0; i < steps; i++) active.instance.step(stepDt);
          }
        }
        const ctx = canvas.getContext('2d');
        if (ctx) inst.render(ctx);
      }

      rafId = requestAnimationFrame(frame);
    };

    rafId = requestAnimationFrame(frame);
    return () => cancelAnimationFrame(rafId);
  }, [handleRaceFinished]);

  const handleTogglePlay = () => {
    soundEngine.unlock();
    const active = simRef.current;
    if (!active) return;

    if (active.instance.finished) {
      rebuildSimulation();
      window.setTimeout(() => {
        if (simRef.current) {
          simRef.current.instance.running = true;
          setIsRunning(true);
          soundEngine.playMusic();
        }
      }, 30);
      return;
    }

    active.instance.running = !active.instance.running;
    setIsRunning(active.instance.running);
    if (active.instance.running) soundEngine.playMusic();
    else soundEngine.pauseMusic();
  };

  const handleRecordAndRun = () => {
    soundEngine.unlock();
    const canvas = canvasRef.current;
    if (!canvas || typeof canvas.captureStream !== 'function') {
      alert('Seu navegador não suporta gravação direta de Canvas.');
      return;
    }

    rebuildSimulation();

    window.setTimeout(() => {
      const active = simRef.current;
      if (!active || !canvasRef.current) return;

      try {
        const videoStream = canvasRef.current.captureStream(30);
        const audioTrack = soundEngine.getRecordingAudioTrack();
        if (audioTrack) videoStream.addTrack(audioTrack);

        const mimeCandidates = [
          'video/mp4;codecs=avc1.42E01E,mp4a.40.2',
          'video/mp4',
          'video/webm;codecs=vp9,opus',
          'video/webm;codecs=vp8,opus',
          'video/webm',
        ];
        const chosenMime =
          mimeCandidates.find((m) => MediaRecorder.isTypeSupported(m)) || '';

        chunksRef.current = [];
        const recorder = chosenMime
          ? new MediaRecorder(videoStream, {
              mimeType: chosenMime,
              videoBitsPerSecond: 6_500_000,
            })
          : new MediaRecorder(videoStream);

        recorder.ondataavailable = (ev) => {
          if (ev.data && ev.data.size > 0) chunksRef.current.push(ev.data);
        };
        recorder.onstop = () => {
          const isMp4 = (recorder.mimeType || chosenMime).includes('mp4');
          const blob = new Blob(chunksRef.current, {
            type: isMp4 ? 'video/mp4' : 'video/webm',
          });
          if (recordedVideoUrl) URL.revokeObjectURL(recordedVideoUrl);
          const url = URL.createObjectURL(blob);
          setRecordedVideoUrl(url);
          setRecordedVideoExt(isMp4 ? 'mp4' : 'webm');
          setIsRecording(false);
        };

        recorder.start(250);
        recorderRef.current = recorder;
        setIsRecording(true);

        active.instance.running = true;
        setIsRunning(true);
        soundEngine.playMusic();
      } catch (err) {
        console.error(err);
        alert('Não foi possível iniciar a gravação neste navegador.');
      }
    }, 60);
  };

  const handleAddRacer = () => {
    if (racers.length >= 24) {
      alert('Limite máximo de 24 bolinhas simultâneas atingido!');
      return;
    }
    const newRacer: RacerConfig = {
      id: `custom_${Date.now()}`,
      name: `Personagem ${racers.length + 1}`,
      category: 'personalizado',
      color: NEON_PALETTE[racers.length % NEON_PALETTE.length],
      cropZoom: 1,
      cropX: 0,
      cropY: 0,
    };
    setRacers((prev) => [...prev, newRacer]);
    setEditingRacer(newRacer);
  };

  const handleSaveRacer = (updated: RacerConfig) => {
    const prevRacer = racers.find((r) => r.id === updated.id);
    const renamedWithOldAutoImg =
      prevRacer &&
      prevRacer.name.trim().toLowerCase() !== updated.name.trim().toLowerCase() &&
      prevRacer.imageUrl === updated.imageUrl &&
      !updated.imageUrl?.startsWith('data:');

    const normalized: RacerConfig = renamedWithOldAutoImg
      ? { ...updated, imageUrl: undefined }
      : updated;

    setRacers((prev) => prev.map((r) => (r.id === normalized.id ? normalized : r)));
    if (!normalized.imageUrl) {
      void fetchMissingPhotos([normalized], false);
    }
  };

  const handleDeleteRacer = (id: string) => {
    if (racers.length <= 2) return;
    setRacers((prev) => prev.filter((r) => r.id !== id));
  };

  const handleMusicUpload = (file?: File | null) => {
    if (!file) return;
    soundEngine.setMusicFile(file);
    setMusicLabel(soundEngine.musicName);
  };

  return (
    <div className="min-h-screen bg-[#07090E] text-slate-100 flex flex-col">
      {/* Top Studio Header (hidden in 100% Full-Screen Mode!) */}
      {!fullScreenStage && (
        <header className="sticky top-0 z-30 bg-[#0B0F18]/95 backdrop-blur-md border-b border-slate-800/90 px-4 py-2.5">
          <div className="max-w-7xl mx-auto flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <img
                src="/icon.svg"
                alt="Ícone Laranja + Chave de Fenda"
                className="w-10 h-10 rounded-xl border border-amber-400/40 shadow-lg shadow-amber-500/20"
              />
              <div>
                <div className="flex items-center gap-2">
                  <h1 className="font-black text-base sm:text-lg tracking-wider text-white uppercase">
                    SIMPLE <span className="text-pink-400">MARBLE RACE</span>{' '}
                    <span className="text-amber-400">& MIKAN</span>
                  </h1>
                  <span className="hidden sm:inline-block px-2 py-0.5 rounded-md bg-lime-400/15 text-lime-300 border border-lime-400/30 text-[10px] font-black uppercase">
                    v3.4 • Retratos Oficiais 🎯
                  </span>
                </div>
                <p className="text-[11px] text-slate-400 hidden sm:block">
                  Anel Preto Inicial • Funis & Plinko Coloridos • Até 24 Personagens • Kit YouTube & Kwai
                </p>
              </div>
            </div>

            <div className="flex items-center gap-2">
              <div className="flex bg-[#131B2A] p-1 rounded-xl border border-slate-800">
                <button
                  type="button"
                  onClick={() => setAspect('9:16')}
                  className={`px-2.5 py-1.5 rounded-lg text-xs font-black flex items-center gap-1 transition ${
                    aspect === '9:16'
                      ? 'bg-amber-400 text-slate-950'
                      : 'text-slate-400 hover:text-white'
                  }`}
                >
                  <Smartphone className="w-3.5 h-3.5" /> 9:16
                </button>
                <button
                  type="button"
                  onClick={() => setAspect('16:9')}
                  className={`px-2.5 py-1.5 rounded-lg text-xs font-black flex items-center gap-1 transition ${
                    aspect === '16:9'
                      ? 'bg-amber-400 text-slate-950'
                      : 'text-slate-400 hover:text-white'
                  }`}
                >
                  <Monitor className="w-3.5 h-3.5" /> 16:9
                </button>
              </div>

              <button
                type="button"
                onClick={() => setRaffleModalTab('raffle')}
                className="px-3 py-2 rounded-xl bg-amber-400 hover:bg-amber-300 text-slate-950 font-black text-xs flex items-center gap-1.5 shadow-lg shadow-amber-400/15 transition"
              >
                <Dices className="w-4 h-4" />
                <span>SORTEAR</span>
              </button>

              <button
                type="button"
                onClick={() => setShowPostingKit(true)}
                className="px-3 py-2 rounded-xl bg-gradient-to-r from-rose-500 to-orange-500 hover:brightness-110 text-white font-black text-xs flex items-center gap-1.5 shadow-lg shadow-rose-500/20 transition"
              >
                <Rocket className="w-4 h-4" />
                <span className="hidden sm:inline">KIT YOUTUBE & KWAI</span>
                <span className="sm:hidden">KIT</span>
              </button>
            </div>
          </div>
        </header>
      )}

      {/* Main Workspace */}
      <main
        className={
          fullScreenStage
            ? 'fixed inset-0 z-40 bg-black flex items-center justify-center'
            : 'flex-1 max-w-7xl w-full mx-auto p-3 sm:p-5 grid grid-cols-1 lg:grid-cols-12 gap-5 items-start'
        }
      >
        {/* LIVE SIMPLE MARBLE RACE STAGE */}
        <section
          className={
            fullScreenStage
              ? 'relative w-full h-full flex items-center justify-center bg-black'
              : 'lg:col-span-7 flex flex-col items-center bg-[#0D121D] border border-slate-800/90 rounded-2xl p-3 sm:p-4 shadow-2xl'
          }
        >
          <div
            className={
              fullScreenStage
                ? 'relative w-full h-full flex items-center justify-center overflow-hidden'
                : 'relative w-full flex items-center justify-center bg-[#06080D] rounded-xl overflow-hidden border border-slate-800/80 py-2'
            }
          >
            {isRecording && !cleanHud && (
              <div className="absolute top-3 left-3 z-20 flex items-center gap-2 px-3 py-1 rounded-full bg-red-600/90 text-white font-black text-xs animate-pulse shadow-lg">
                <span className="w-2.5 h-2.5 rounded-full bg-white" /> GRAVANDO...
              </div>
            )}

            {/* Subtle Top-Left Controls when in Full-Screen Stage */}
            {fullScreenStage && !cleanHud && (
              <div className="absolute top-3 left-3 z-20 flex items-center gap-2">
                <button
                  type="button"
                  onClick={handleTogglePlay}
                  className="px-3.5 py-2 rounded-full bg-slate-950/75 hover:bg-slate-900 text-white border border-white/20 font-black text-xs flex items-center gap-1.5 backdrop-blur-md"
                >
                  {isRunning ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
                  {isRunning ? 'PAUSAR' : 'JOGAR'}
                </button>
                <button
                  type="button"
                  onClick={() => setFullScreenStage(false)}
                  className="px-3 py-2 rounded-full bg-slate-950/75 hover:bg-slate-900 text-slate-200 border border-white/20 font-bold text-xs flex items-center gap-1 backdrop-blur-md"
                >
                  <Minimize2 className="w-3.5 h-3.5" /> MENU
                </button>
              </div>
            )}

            <canvas
              ref={canvasRef}
              onClick={() => {
                if (!isRunning) handleTogglePlay();
              }}
              className={
                fullScreenStage
                  ? aspect === '9:16'
                    ? 'h-full w-auto max-w-full aspect-[9/16] cursor-pointer'
                    : 'w-full h-auto max-h-full aspect-[16/9] cursor-pointer'
                  : aspect === '9:16'
                    ? 'h-[64vh] sm:h-[70vh] max-h-[720px] w-auto aspect-[9/16] rounded-lg shadow-2xl cursor-pointer'
                    : 'w-full max-h-[62vh] aspect-[16/9] rounded-lg shadow-2xl cursor-pointer'
              }
            />

            {/* Signature Simple Marble Race Bottom-Right Eye Toggle (👁) + Fullscreen Toggle */}
            <div className="absolute bottom-3 right-3 z-20 flex items-center gap-2">
              {!cleanHud && !fullScreenStage && (
                <button
                  type="button"
                  onClick={() => setFullScreenStage(true)}
                  className="w-9 h-9 rounded-full bg-slate-950/65 hover:bg-slate-900/90 text-white border border-white/25 flex items-center justify-center backdrop-blur-sm transition"
                  title="Expandir Pista em Tela Cheia"
                >
                  <Maximize2 className="w-4 h-4" />
                </button>
              )}
              <button
                type="button"
                onClick={() => setCleanHud((v) => !v)}
                className={`w-9 h-9 rounded-full border flex items-center justify-center backdrop-blur-sm transition ${
                  cleanHud
                    ? 'bg-slate-950/35 text-white/60 border-white/15 hover:opacity-100'
                    : 'bg-slate-950/70 text-white border-white/30 hover:bg-slate-900'
                }`}
                title="Modo Limpo igual ao Simple Marble Race (oculta textos e nomes)"
              >
                {cleanHud ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
              </button>
            </div>
          </div>

          {/* Playback & Recording Bar (hidden in Full-Screen Stage) */}
          {!fullScreenStage && (
            <>
              <div className="w-full mt-3.5 flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={handleTogglePlay}
                  className={`flex-1 min-w-[140px] py-3 px-4 rounded-xl font-black text-sm flex items-center justify-center gap-2 transition shadow-lg ${
                    isRunning
                      ? 'bg-amber-400 text-slate-950'
                      : 'bg-lime-400 hover:bg-lime-300 text-slate-950 shadow-lime-400/20'
                  }`}
                >
                  {isRunning ? (
                    <>
                      <Pause className="w-4 h-4 fill-current" /> PAUSAR
                    </>
                  ) : (
                    <>
                      <Play className="w-4 h-4 fill-current" /> JOGAR AGORA
                    </>
                  )}
                </button>

                <button
                  type="button"
                  onClick={isRecording ? stopRecordingIfActive : handleRecordAndRun}
                  className={`py-3 px-4 rounded-xl font-black text-xs sm:text-sm flex items-center justify-center gap-2 border transition ${
                    isRecording
                      ? 'bg-red-600 text-white border-red-400'
                      : 'bg-[#172133] hover:bg-[#1E2B42] text-rose-300 border-rose-500/40'
                  }`}
                >
                  <Video className="w-4 h-4" />
                  {isRecording ? 'PARAR' : 'GRAVAR VÍDEO'}
                </button>

                <button
                  type="button"
                  onClick={() => rebuildSimulation()}
                  className="py-3 px-3.5 rounded-xl bg-[#151E2E] hover:bg-slate-800 text-slate-200 font-bold text-xs sm:text-sm border border-slate-700 flex items-center gap-1.5"
                >
                  <RotateCcw className="w-4 h-4" /> NOVA PISTA
                </button>

                <button
                  type="button"
                  onClick={() => setSpeed((s) => (s === 1 ? 1.5 : s === 1.5 ? 2 : 1))}
                  className="py-3 px-3.5 rounded-xl bg-[#151E2E] hover:bg-slate-800 text-cyan-300 font-black text-xs sm:text-sm border border-slate-700"
                >
                  {speed}×
                </button>
              </div>

              <div className="w-full mt-2.5 flex flex-wrap items-center justify-between gap-2 pt-2.5 border-t border-slate-800/80">
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      const next = !sfxOn;
                      setSfxOn(next);
                      soundEngine.setSfxEnabled(next);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-[#141D2D] border border-slate-700 text-xs font-bold text-slate-200 flex items-center gap-1.5"
                  >
                    {sfxOn ? (
                      <Volume2 className="w-3.5 h-3.5 text-lime-400" />
                    ) : (
                      <VolumeX className="w-3.5 h-3.5 text-slate-500" />
                    )}
                    Sons {sfxOn ? 'ON' : 'OFF'}
                  </button>

                  <input
                    ref={musicInputRef}
                    type="file"
                    accept="audio/*"
                    className="hidden"
                    onChange={(e) => handleMusicUpload(e.target.files?.[0])}
                  />
                  <button
                    type="button"
                    onClick={() => musicInputRef.current?.click()}
                    className="px-3 py-1.5 rounded-lg bg-amber-400/15 hover:bg-amber-400/25 border border-amber-400/30 text-xs font-bold text-amber-300 flex items-center gap-1.5 max-w-[210px] truncate"
                  >
                    <Music className="w-3.5 h-3.5 shrink-0" />
                    <span className="truncate">
                      {musicLabel ? `♫ ${musicLabel}` : 'Subir Música'}
                    </span>
                  </button>
                </div>

                {recordedVideoUrl && (
                  <a
                    href={recordedVideoUrl}
                    download={`SimpleMarbleRace_${aspect.replace(':', 'x')}.${recordedVideoExt}`}
                    className="px-3 py-1.5 rounded-lg bg-lime-400/20 border border-lime-400/40 text-xs font-black text-lime-300 flex items-center gap-1.5"
                  >
                    <Download className="w-3.5 h-3.5" /> Baixar Vídeo
                  </a>
                )}
              </div>
            </>
          )}
        </section>

        {/* RIGHT PANEL: SIMPLE MARBLE RACE THEMES + MODES + 24 CHARACTERS + POSTING KIT */}
        {!fullScreenStage && (
          <section className="lg:col-span-5 space-y-4">
            {/* 1. Simple Marble Race Visual Themes + Extra Modes */}
            <div className="bg-[#0D121D] border border-slate-800/90 rounded-2xl p-4 space-y-3">
              <div className="flex items-center justify-between">
                <h2 className="font-black text-xs sm:text-sm uppercase tracking-wider text-slate-200">
                  1. Estilo de Pista & Modo
                </h2>
                <span className="text-[11px] font-bold text-pink-400">Simple Marble Race</span>
              </div>

              <div className="grid grid-cols-2 gap-2">
                {MODE_OPTIONS.map((m) => {
                  const selected = mode === m.id;
                  return (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => setMode(m.id)}
                      className={`p-2.5 rounded-xl border text-left transition ${
                        selected
                          ? 'bg-pink-500/15 border-pink-400 shadow-lg shadow-pink-500/10'
                          : 'bg-[#121A29] border-slate-800 hover:border-slate-600'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-1 mb-0.5">
                        <span className="text-[9px] font-black px-1.5 py-0.5 rounded bg-slate-900 text-amber-300">
                          {m.badge}
                        </span>
                        {selected && <span className="w-2 h-2 rounded-full bg-lime-400" />}
                      </div>
                      <div className="font-extrabold text-xs text-white leading-snug">
                        {m.title}
                      </div>
                      <div className="text-[10px] text-slate-400 leading-tight mt-0.5">
                        {m.subtitle}
                      </div>
                    </button>
                  );
                })}
              </div>

              {/* 5 Iconic Simple Marble Race Color Themes! */}
              {mode === 'simple' && (
                <div className="pt-2 border-t border-slate-800/80 space-y-2">
                  <label className="block text-[11px] font-black uppercase tracking-wider text-slate-300">
                    Cores da Pista (Igual ao Simple Marble Race):
                  </label>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                    {SIMPLE_THEMES.map((th) => {
                      const active = simpleTheme === th.id;
                      return (
                        <button
                          key={th.id}
                          type="button"
                          onClick={() => setSimpleTheme(th.id)}
                          className={`flex items-center gap-2.5 p-2 rounded-xl border text-left transition ${
                            active
                              ? 'border-white bg-white/10 shadow-md'
                              : 'border-slate-800 bg-[#121A29] hover:border-slate-600'
                          }`}
                        >
                          <div
                            className="w-8 h-8 rounded-lg shrink-0 flex items-center justify-center border border-white/20"
                            style={{ backgroundColor: th.bg }}
                          >
                            <div
                              className="w-4 h-4 rounded-full"
                              style={{ backgroundColor: th.wall }}
                            />
                          </div>
                          <div className="min-w-0">
                            <div className="text-xs font-extrabold text-white truncate">
                              {th.title}
                            </div>
                            <div className="text-[10px] text-slate-400 truncate">
                              {th.subtitle}
                            </div>
                          </div>
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>

            {/* 2. Character Roster & Raffle / Upload Controls */}
            <div className="bg-[#0D121D] border border-slate-800/90 rounded-2xl p-4 space-y-3.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="font-black text-xs sm:text-sm uppercase tracking-wider text-white">
                    2. Bolinhas & Personagens ({racers.length}/24)
                  </h2>
                  <p className="text-[11px] text-slate-400">
                    {photoStatus || 'Toque em qualquer bolinha para pesquisar foto, subir imagem ou mudar cor/nome'}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => void fetchMissingPhotos(racers, true)}
                  className="px-2.5 py-1 rounded-lg bg-emerald-500/15 hover:bg-emerald-500/25 border border-emerald-400/40 text-[11px] font-black text-emerald-300 transition"
                >
                  ⚡ Recarregar Fotos
                </button>
              </div>

              <div className="grid grid-cols-3 gap-2">
                <button
                  type="button"
                  onClick={() => setRaffleModalTab('raffle')}
                  className="py-2.5 px-2 rounded-xl bg-amber-400 hover:bg-amber-300 text-slate-950 font-black text-xs flex flex-col sm:flex-row items-center justify-center gap-1 transition"
                >
                  <Dices className="w-4 h-4" />
                  <span>Sortear</span>
                </button>

                <button
                  type="button"
                  onClick={() => setRaffleModalTab('bulk_names')}
                  className="py-2.5 px-2 rounded-xl bg-[#162133] hover:bg-slate-800 text-lime-300 border border-lime-400/30 font-black text-xs flex flex-col sm:flex-row items-center justify-center gap-1 transition"
                >
                  <Users className="w-4 h-4" />
                  <span>Subir Nomes</span>
                </button>

                <button
                  type="button"
                  onClick={handleAddRacer}
                  className="py-2.5 px-2 rounded-xl bg-[#162133] hover:bg-slate-800 text-cyan-300 border border-cyan-400/30 font-black text-xs flex flex-col sm:flex-row items-center justify-center gap-1 transition"
                >
                  <Plus className="w-4 h-4" />
                  <span>+ Bolinha</span>
                </button>
              </div>

              <div className="grid grid-cols-3 sm:grid-cols-4 gap-2 max-h-[300px] overflow-y-auto pr-1">
                {racers.map((racer) => (
                  <button
                    key={racer.id}
                    type="button"
                    onClick={() => setEditingRacer(racer)}
                    className="group bg-[#131C2C] hover:bg-[#19253A] border border-slate-800 hover:border-amber-400/70 rounded-xl p-2 flex flex-col items-center text-center transition"
                  >
                    <div
                      className="relative w-12 h-12 rounded-full overflow-hidden flex items-center justify-center border-[3px] mb-1 shadow-md"
                      style={{
                        borderColor: racer.color,
                        backgroundColor: racer.imageUrl ? '#F8FAFC' : racer.color,
                      }}
                    >
                      {racer.imageUrl ? (
                        <img
                          src={racer.imageUrl}
                          alt={racer.name}
                          className="w-full h-full object-contain object-top"
                          style={{
                            transform: `scale(${racer.cropZoom || 1}) translate(${(racer.cropX || 0) * 25}%, ${(racer.cropY || 0) * 25}%)`,
                          }}
                        />
                      ) : (
                        <span className="text-sm font-black text-slate-950">
                          {racer.name.slice(0, 2).toUpperCase()}
                        </span>
                      )}
                    </div>

                    <span className="text-[11px] font-extrabold text-white truncate w-full">
                      {racer.name}
                    </span>
                    <span className="inline-flex items-center gap-0.5 text-[9px] font-bold text-amber-300/90">
                      <Search className="w-2.5 h-2.5" /> Editar
                    </span>
                  </button>
                ))}
              </div>
            </div>

            {/* 3. Post-Race Creator Kit Card */}
            <div className="bg-gradient-to-br from-[#161D31] via-[#1B162C] to-[#111928] border border-amber-400/30 rounded-2xl p-4 space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <Rocket className="w-5 h-5 text-amber-400" />
                  <h2 className="font-black text-xs sm:text-sm uppercase tracking-wider text-white">
                    3. Kit de Postagem (YouTube & Kwai)
                  </h2>
                </div>
                {lastSummary && (
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-lime-400/20 text-lime-300 text-[11px] font-bold">
                    <Trophy className="w-3 h-3" /> {lastSummary.winner.name} venceu!
                  </span>
                )}
              </div>

              <button
                type="button"
                onClick={() => setShowPostingKit(true)}
                className="w-full py-3 rounded-xl bg-gradient-to-r from-amber-400 via-orange-400 to-rose-500 hover:brightness-105 text-slate-950 font-black text-xs sm:text-sm uppercase tracking-wide flex items-center justify-center gap-2 shadow-lg"
              >
                <Rocket className="w-4 h-4" /> ABRIR KIT DE POSTAGEM YOUTUBE & KWAI
              </button>
            </div>
          </section>
        )}
      </main>

      {editingRacer && (
        <CharacterEditorModal
          racer={editingRacer}
          canDelete={racers.length > 2}
          onSave={handleSaveRacer}
          onDelete={handleDeleteRacer}
          onClose={() => setEditingRacer(null)}
        />
      )}

      {raffleModalTab && (
        <RaffleAndImportModal
          initialTab={raffleModalTab}
          onApplyRoster={(newRacers) => {
            setRacers(newRacers);
            setLastSummary(null);
          }}
          onClose={() => setRaffleModalTab(null)}
        />
      )}

      {showPostingKit && (
        <PostingKitModal
          racers={racers}
          mode={mode}
          aspect={aspect}
          summary={lastSummary}
          recordedVideoUrl={recordedVideoUrl}
          recordedVideoExt={recordedVideoExt}
          onClose={() => setShowPostingKit(false)}
        />
      )}
    </div>
  );
}

export default App;
