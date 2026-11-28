import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  CircleDot,
  Dices,
  Download,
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
} from './types';
import { CHARACTER_CATALOG, NEON_PALETTE } from './data/characterCatalog';
import { MikanSimulation } from './engine/MikanSimulation';
import {
  getCorsSafeAvatarCanvas,
  resolveCharacterPortrait,
} from './services/imageSearchService';
import { soundEngine } from './services/soundEngine';
import { CharacterEditorModal } from './components/CharacterEditorModal';
import { RaffleAndImportModal } from './components/RaffleAndImportModal';
import { PostingKitModal } from './components/PostingKitModal';

const STORAGE_KEY = 'marblelab_mikan_racers_v2';

const INITIAL_NAMES = [
  'Goku',
  'Sonic',
  'Mario',
  'Bob Esponja',
  'Shrek',
  'Homem-Aranha',
  'Naruto',
  'Pikachu',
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
    id: 'elimination',
    title: 'Elimination Marble Race',
    subtitle: 'Fases mecânicas + Coluna DROPOUTS igual ao MIKAN',
    badge: 'MIKAN #1',
  },
  {
    id: 'core',
    title: 'Core Destruction (Crane)',
    subtitle: '2 Núcleos gigantes + Guindaste de armas',
    badge: 'BATALHA',
  },
  {
    id: 'worms',
    title: 'Worm Race + Proliferation',
    subtitle: 'Minhocas em esteiras industriais + Multiplicadores',
    badge: 'ESTEIRAS',
  },
  {
    id: 'classic',
    title: 'Mega Pista Clássica Neon',
    subtitle: 'Corrida longa com rastros brilhantes até o pódio',
    badge: 'CLÁSSICA',
  },
];

export function App() {
  const [racers, setRacers] = useState<RacerConfig[]>(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) {
        const parsed = JSON.parse(saved);
        if (Array.isArray(parsed) && parsed.length >= 2) return parsed;
      }
    } catch {
      // ignore
    }
    return createDefaultRacers();
  });

  const [mode, setMode] = useState<GameMode>('elimination');
  const [aspect, setAspect] = useState<AspectRatioMode>('9:16');
  const [speed, setSpeed] = useState<number>(1);
  const [isRunning, setIsRunning] = useState<boolean>(false);
  const [isRecording, setIsRecording] = useState<boolean>(false);
  const [sfxOn, setSfxOn] = useState<boolean>(true);
  const [musicLabel, setMusicLabel] = useState<string>('');

  const [editingRacer, setEditingRacer] = useState<RacerConfig | null>(null);
  const [raffleModalTab, setRaffleModalTab] = useState<'raffle' | 'bulk_names' | null>(null);
  const [showPostingKit, setShowPostingKit] = useState<boolean>(false);
  const [lastSummary, setLastSummary] = useState<RaceSummary | null>(null);
  const [recordedVideoUrl, setRecordedVideoUrl] = useState<string | null>(null);
  const [recordedVideoExt, setRecordedVideoExt] = useState<string>('webm');

  const canvasRef = useRef<HTMLCanvasElement>(null);
  const simRef = useRef<MikanSimulation | null>(null);
  const speedRef = useRef<number>(1);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const musicInputRef = useRef<HTMLInputElement>(null);

  speedRef.current = speed;

  // Save racers to localStorage & warm up CORS-safe avatar cache
  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(racers));
    } catch {
      // Quota exceeded if huge dataURLs, ignore safely
    }
    racers.forEach((r) => {
      if (r.imageUrl) void getCorsSafeAvatarCanvas(r.imageUrl);
    });
  }, [racers]);

  // Auto-resolve portraits on very first load if default racers don't have photos yet
  useEffect(() => {
    const missing = racers.filter((r) => !r.imageUrl);
    if (missing.length === 0) return;

    let cancelled = false;
    void (async () => {
      const updated = [...racers];
      let changed = false;
      await Promise.all(
        updated.map(async (r, idx) => {
          if (r.imageUrl) return;
          const preset = CHARACTER_CATALOG.find(
            (c) => c.name.toLowerCase() === r.name.toLowerCase()
          );
          if (!preset) return;
          const url = await resolveCharacterPortrait(preset);
          if (url && !cancelled) {
            updated[idx] = { ...r, imageUrl: url };
            changed = true;
          }
        })
      );
      if (changed && !cancelled) {
        setRacers(updated);
      }
    })();

    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const stopRecordingIfActive = useCallback(() => {
    const rec = recorderRef.current;
    if (rec && rec.state !== 'inactive') {
      rec.stop();
    }
    setIsRecording(false);
  }, []);

  const rebuildSimulation = useCallback(
    (newSeed?: number) => {
      stopRecordingIfActive();
      soundEngine.pauseMusic();
      setIsRunning(false);

      const sim = new MikanSimulation({
        racers,
        mode,
        aspect,
        seed: newSeed ?? Math.floor(Math.random() * 0x7fffffff),
        onFinish: (summary) => {
          setIsRunning(false);
          soundEngine.pauseMusic();
          setLastSummary(summary);
          // Stop video recorder cleanly after a short 1.3s podium hold!
          if (recorderRef.current && recorderRef.current.state !== 'inactive') {
            window.setTimeout(() => {
              stopRecordingIfActive();
              setShowPostingKit(true);
            }, 1300);
          } else {
            window.setTimeout(() => {
              setShowPostingKit(true);
            }, 1100);
          }
        },
      });
      simRef.current = sim;
    },
    [racers, mode, aspect, stopRecordingIfActive]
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

      const sim = simRef.current;
      const canvas = canvasRef.current;
      if (sim && canvas) {
        if (canvas.width !== sim.width || canvas.height !== sim.height) {
          canvas.width = sim.width;
          canvas.height = sim.height;
        }
        if (sim.running) {
          const mult = speedRef.current;
          const steps = mult >= 2 ? 2 : 1;
          const stepDt = (dt * mult) / steps;
          for (let i = 0; i < steps; i++) sim.step(stepDt);
        }
        const ctx = canvas.getContext('2d');
        if (ctx) sim.render(ctx);
      }

      rafId = requestAnimationFrame(frame);
    };

    rafId = requestAnimationFrame(frame);
    return () => cancelAnimationFrame(rafId);
  }, []);

  const handleTogglePlay = () => {
    soundEngine.unlock();
    const sim = simRef.current;
    if (!sim) return;

    if (sim.finished) {
      rebuildSimulation();
      window.setTimeout(() => {
        if (simRef.current) {
          simRef.current.running = true;
          setIsRunning(true);
          soundEngine.playMusic();
        }
      }, 30);
      return;
    }

    sim.running = !sim.running;
    setIsRunning(sim.running);
    if (sim.running) soundEngine.playMusic();
    else soundEngine.pauseMusic();
  };

  const handleRecordAndRun = () => {
    soundEngine.unlock();
    const canvas = canvasRef.current;
    if (!canvas || typeof canvas.captureStream !== 'function') {
      alert('Seu navegador não suporta gravação direta de Canvas.');
      return;
    }

    // Fresh race for clean full recording
    rebuildSimulation();

    window.setTimeout(() => {
      const sim = simRef.current;
      if (!sim || !canvasRef.current) return;

      try {
        const videoStream = canvasRef.current.captureStream(30);
        const audioTrack = soundEngine.getRecordingAudioTrack();
        if (audioTrack) {
          videoStream.addTrack(audioTrack);
        }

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

        sim.running = true;
        setIsRunning(true);
        soundEngine.playMusic();
      } catch (err) {
        console.error(err);
        alert('Não foi possível iniciar a gravação neste navegador.');
      }
    }, 60);
  };

  const handleAddRacer = () => {
    if (racers.length >= 20) {
      alert('Limite máximo de 20 bolinhas atingido!');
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
    setRacers((prev) => prev.map((r) => (r.id === updated.id ? updated : r)));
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
      {/* Top Studio Header */}
      <header className="sticky top-0 z-30 bg-[#0B0F18]/95 backdrop-blur-md border-b border-slate-800/90 px-4 py-2.5">
        <div className="max-w-7xl mx-auto flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <img
              src="/icon.svg"
              alt="MarbleLab Laranja + Chave de Fenda"
              className="w-10 h-10 rounded-xl border border-amber-400/40 shadow-lg shadow-amber-500/20"
            />
            <div>
              <div className="flex items-center gap-2">
                <h1 className="font-black text-base sm:text-lg tracking-wider text-white uppercase">
                  MARBLELAB <span className="text-amber-400">MIKAN STUDIO</span>
                </h1>
                <span className="hidden sm:inline-block px-2 py-0.5 rounded-md bg-lime-400/15 text-lime-300 border border-lime-400/30 text-[10px] font-black uppercase">
                  v2.0 • YouTube & Kwai
                </span>
              </div>
              <p className="text-[11px] text-slate-400 hidden sm:block">
                Corridas de Bolinhas Físicas • Sorteador de Personagens • Busca de Fotos • Kit Viral
              </p>
            </div>
          </div>

          {/* Quick Top Actions */}
          <div className="flex items-center gap-2">
            {/* Aspect Ratio Toggle */}
            <div className="flex bg-[#131B2A] p-1 rounded-xl border border-slate-800">
              <button
                type="button"
                onClick={() => setAspect('9:16')}
                className={`px-2.5 py-1.5 rounded-lg text-xs font-black flex items-center gap-1 transition ${
                  aspect === '9:16'
                    ? 'bg-amber-400 text-slate-950'
                    : 'text-slate-400 hover:text-white'
                }`}
                title="Vertical 9:16 para Shorts e Kwai"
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
                title="Horizontal 16:9 estilo MIKAN YouTube"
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

      {/* Main Workspace */}
      <main className="flex-1 max-w-7xl w-full mx-auto p-3 sm:p-5 grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* LEFT / CENTER: LIVE ARENA CANVAS */}
        <section className="lg:col-span-7 flex flex-col items-center bg-[#0D121D] border border-slate-800/90 rounded-2xl p-3 sm:p-4 shadow-2xl">
          {/* Canvas Viewport */}
          <div className="relative w-full flex items-center justify-center bg-[#06080D] rounded-xl overflow-hidden border border-slate-800/80 py-2">
            {isRecording && (
              <div className="absolute top-3 left-3 z-20 flex items-center gap-2 px-3 py-1 rounded-full bg-red-600/90 text-white font-black text-xs animate-pulse shadow-lg">
                <span className="w-2.5 h-2.5 rounded-full bg-white" /> GRAVANDO VÍDEO...
              </div>
            )}

            <canvas
              ref={canvasRef}
              className={
                aspect === '9:16'
                  ? 'h-[62vh] sm:h-[68vh] max-h-[700px] w-auto aspect-[9/16] rounded-lg shadow-2xl'
                  : 'w-full max-h-[62vh] aspect-[16/9] rounded-lg shadow-2xl'
              }
            />
          </div>

          {/* Playback & Recording Bar */}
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
                  <Play className="w-4 h-4 fill-current" /> INICIAR CORRIDA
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
              title="Inicia do zero gravando o vídeo + áudio pronto para baixar"
            >
              <Video className="w-4 h-4" />
              {isRecording ? 'PARAR GRAVAÇÃO' : 'GRAVAR VÍDEO'}
            </button>

            <button
              type="button"
              onClick={() => rebuildSimulation()}
              className="py-3 px-3.5 rounded-xl bg-[#151E2E] hover:bg-slate-800 text-slate-200 font-bold text-xs sm:text-sm border border-slate-700 flex items-center gap-1.5"
              title="Gerar novo mapa e nova semente aleatória"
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

          {/* Audio & Recorded Video Download Strip */}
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
                  {musicLabel ? `♫ ${musicLabel}` : 'Subir Música de Fundo'}
                </span>
              </button>
            </div>

            {recordedVideoUrl && (
              <a
                href={recordedVideoUrl}
                download={`MarbleRace_MIKAN_${aspect.replace(':', 'x')}.${recordedVideoExt}`}
                className="px-3 py-1.5 rounded-lg bg-lime-400/20 border border-lime-400/40 text-xs font-black text-lime-300 flex items-center gap-1.5"
              >
                <Download className="w-3.5 h-3.5" /> Baixar Último Vídeo
              </a>
            )}
          </div>
        </section>

        {/* RIGHT PANEL: MODES + CHARACTER ROSTER + POSTING KIT */}
        <section className="lg:col-span-5 space-y-4">
          {/* 1. MIKAN Game Mode Picker */}
          <div className="bg-[#0D121D] border border-slate-800/90 rounded-2xl p-4 space-y-3">
            <div className="flex items-center justify-between">
              <h2 className="font-black text-xs sm:text-sm uppercase tracking-wider text-slate-300">
                1. Modo de Jogo (Estilo Canal MIKAN)
              </h2>
              <span className="text-[11px] font-bold text-amber-400">Física Real 2D</span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
              {MODE_OPTIONS.map((m) => {
                const selected = mode === m.id;
                return (
                  <button
                    key={m.id}
                    type="button"
                    onClick={() => setMode(m.id)}
                    className={`p-3 rounded-xl border text-left transition ${
                      selected
                        ? 'bg-amber-400/15 border-amber-400 shadow-lg shadow-amber-400/10'
                        : 'bg-[#121A29] border-slate-800 hover:border-slate-600'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-1 mb-1">
                      <span className="text-[10px] font-black px-1.5 py-0.5 rounded bg-slate-900 text-amber-300">
                        {m.badge}
                      </span>
                      {selected && (
                        <span className="w-2 h-2 rounded-full bg-lime-400 shadow shadow-lime-400" />
                      )}
                    </div>
                    <div className="font-extrabold text-xs sm:text-sm text-white leading-snug">
                      {m.title}
                    </div>
                    <div className="text-[11px] text-slate-400 leading-tight mt-0.5">
                      {m.subtitle}
                    </div>
                  </button>
                );
              })}
            </div>
          </div>

          {/* 2. Character Roster & Raffle / Upload Controls */}
          <div className="bg-[#0D121D] border border-slate-800/90 rounded-2xl p-4 space-y-3.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="font-black text-xs sm:text-sm uppercase tracking-wider text-white">
                  2. Personagens & Fotos ({racers.length})
                </h2>
                <p className="text-[11px] text-slate-400">
                  Toque em qualquer bolinha para pesquisar foto online, subir imagem ou mudar nome
                </p>
              </div>
            </div>

            {/* Creator Action Buttons */}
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

            {/* Character Cards Grid */}
            <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-3 xl:grid-cols-4 gap-2.5 max-h-[340px] overflow-y-auto pr-1">
              {racers.map((racer) => (
                <button
                  key={racer.id}
                  type="button"
                  onClick={() => setEditingRacer(racer)}
                  className="group bg-[#131C2C] hover:bg-[#19253A] border border-slate-800 hover:border-amber-400/70 rounded-xl p-2.5 flex flex-col items-center text-center transition"
                >
                  <div
                    className="relative w-14 h-14 rounded-full overflow-hidden flex items-center justify-center border-[3px] mb-1.5 shadow-md"
                    style={{
                      borderColor: racer.color,
                      boxShadow: `0 0 14px ${racer.color}55`,
                      backgroundColor: '#0B0F18',
                    }}
                  >
                    {racer.imageUrl ? (
                      <img
                        src={racer.imageUrl}
                        alt={racer.name}
                        className="w-full h-full object-cover"
                        style={{
                          transform: `scale(${racer.cropZoom || 1}) translate(${(racer.cropX || 0) * 25}%, ${(racer.cropY || 0) * 25}%)`,
                        }}
                      />
                    ) : (
                      <span className="text-base font-black text-white">
                        {racer.name.slice(0, 2).toUpperCase()}
                      </span>
                    )}
                    <div className="absolute inset-x-2 top-0.5 h-3 rounded-full bg-gradient-to-b from-white/40 to-transparent pointer-events-none" />
                  </div>

                  <span className="text-xs font-extrabold text-white truncate w-full">
                    {racer.name}
                  </span>
                  <span className="mt-0.5 inline-flex items-center gap-1 text-[10px] font-bold text-amber-300/90 group-hover:text-amber-300">
                    <Search className="w-2.5 h-2.5" /> Foto / Nome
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

            <p className="text-xs text-slate-300 leading-relaxed">
              Ao final da corrida (ou a qualquer momento), gere automaticamente{' '}
              <strong className="text-white">títulos virais sem spoiler</strong>,{' '}
              <strong className="text-white">descrição com capítulos</strong>,{' '}
              <strong className="text-white">comentário fixado</strong>,{' '}
              <strong className="text-white">legenda + hashtags Kwai</strong> e{' '}
              <strong className="text-white">Capa PNG HD (9:16 e 16:9)</strong>!
            </p>

            <button
              type="button"
              onClick={() => setShowPostingKit(true)}
              className="w-full py-3 rounded-xl bg-gradient-to-r from-amber-400 via-orange-400 to-rose-500 hover:brightness-105 text-slate-950 font-black text-xs sm:text-sm uppercase tracking-wide flex items-center justify-center gap-2 shadow-lg"
            >
              <Rocket className="w-4 h-4" /> ABRIR KIT DE POSTAGEM YOUTUBE & KWAI
            </button>
          </div>
        </section>
      </main>

      {/* Modals */}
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
