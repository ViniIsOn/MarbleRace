import React, { useRef, useState } from 'react';
import { Dices, FileUp, Flame, Loader2, Sparkles, Users, X } from 'lucide-react';
import { CharacterCategory, RacerConfig } from '../types';
import {
  CATEGORY_LABELS,
  CHARACTER_CATALOG,
  NEON_PALETTE,
  raffleCharacters,
  VIRAL_THEME_PRESETS,
} from '../data/characterCatalog';
import { resolveCharacterPortrait } from '../services/imageSearchService';

interface Props {
  initialTab?: 'raffle' | 'bulk_names';
  onApplyRoster: (racers: RacerConfig[], label?: string) => void;
  onClose: () => void;
}

export const RaffleAndImportModal: React.FC<Props> = ({
  initialTab = 'raffle',
  onApplyRoster,
  onClose,
}) => {
  const [tab, setTab] = useState<'raffle' | 'bulk_names'>(initialTab);
  const [category, setCategory] = useState<CharacterCategory | 'todos'>('todos');
  const [count, setCount] = useState<number>(12);
  const [autoPhotos, setAutoPhotos] = useState<boolean>(true);
  const [loading, setLoading] = useState<boolean>(false);
  const [progressText, setProgressText] = useState<string>('');
  const [bulkText, setBulkText] = useState<string>(
    'Goku\nSonic\nBob Esponja\nMario\nShrek\nHomem-Aranha\nNaruto\nPikachu'
  );
  const txtInputRef = useRef<HTMLInputElement>(null);

  const handleRaffle = async () => {
    setLoading(true);
    setProgressText('Sorteando personagens...');
    const picked = raffleCharacters(category, count);

    const configs: RacerConfig[] = picked.map((p, idx) => ({
      id: `r_${Date.now()}_${idx}`,
      name: p.name,
      category: p.category,
      franchise: p.franchise,
      color: p.color,
      cropZoom: 1,
      cropX: 0,
      cropY: 0,
    }));

    if (autoPhotos) {
      let done = 0;
      await Promise.all(
        picked.map(async (preset, idx) => {
          const url = await resolveCharacterPortrait(preset);
          done++;
          setProgressText(`Buscando fotos dos personagens (${done}/${picked.length})...`);
          if (url) configs[idx].imageUrl = url;
        })
      );
    }

    setLoading(false);
    onApplyRoster(configs, CATEGORY_LABELS[category].label);
    onClose();
  };

  const handleViralPreset = async (names: string[], title: string) => {
    setLoading(true);
    setProgressText(`Montando duelo "${title}"...`);
    const configs: RacerConfig[] = names.map((nm, idx) => {
      const found = CHARACTER_CATALOG.find((c) => c.name.toLowerCase() === nm.toLowerCase());
      return {
        id: `v_${Date.now()}_${idx}`,
        name: found?.name || nm,
        category: found?.category || 'personalizado',
        franchise: found?.franchise,
        color: NEON_PALETTE[idx % NEON_PALETTE.length],
        cropZoom: 1,
        cropX: 0,
        cropY: 0,
      };
    });

    if (autoPhotos) {
      let done = 0;
      await Promise.all(
        configs.map(async (cfg, idx) => {
          const preset = CHARACTER_CATALOG.find(
            (c) => c.name.toLowerCase() === cfg.name.toLowerCase()
          );
          const url = await resolveCharacterPortrait(preset || cfg.name);
          done++;
          setProgressText(`Carregando fotos (${done}/${configs.length})...`);
          if (url) configs[idx].imageUrl = url;
        })
      );
    }

    setLoading(false);
    onApplyRoster(configs, title);
    onClose();
  };

  const handleTxtFile = async (file?: File | null) => {
    if (!file) return;
    const content = await file.text();
    setBulkText(content);
  };

  const handleImportBulkNames = async () => {
    const rawNames = bulkText
      .split(/[\n,;]+/)
      .map((s) => s.trim())
      .filter(Boolean)
      .slice(0, 24);

    if (rawNames.length < 2) {
      alert('Digite pelo menos 2 nomes (um por linha ou separados por vírgula)!');
      return;
    }

    setLoading(true);
    const configs: RacerConfig[] = rawNames.map((nm, idx) => {
      const preset = CHARACTER_CATALOG.find((c) => c.name.toLowerCase() === nm.toLowerCase());
      return {
        id: `b_${Date.now()}_${idx}`,
        name: nm.slice(0, 26),
        category: preset?.category || 'personalizado',
        color: NEON_PALETTE[idx % NEON_PALETTE.length],
        cropZoom: 1,
        cropX: 0,
        cropY: 0,
      };
    });

    if (autoPhotos) {
      let done = 0;
      await Promise.all(
        configs.map(async (cfg, idx) => {
          const preset = CHARACTER_CATALOG.find(
            (c) => c.name.toLowerCase() === cfg.name.toLowerCase()
          );
          const url = await resolveCharacterPortrait(preset || cfg.name);
          done++;
          setProgressText(`Procurando imagens para "${cfg.name}" (${done}/${configs.length})...`);
          if (url) configs[idx].imageUrl = url;
        })
      );
    }

    setLoading(false);
    onApplyRoster(configs, 'Lista Personalizada');
    onClose();
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 backdrop-blur-sm p-3 overflow-y-auto">
      <div className="bg-[#0E1420] border border-slate-700/80 rounded-2xl w-full max-w-2xl shadow-2xl overflow-hidden my-auto">
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-4 bg-[#131B2B] border-b border-slate-800">
          <div className="flex items-center gap-2.5">
            <Dices className="w-6 h-6 text-amber-400" />
            <div>
              <h3 className="font-black text-base text-white uppercase tracking-wide">
                Sorteador de Personagens & Subir Nomes
              </h3>
              <p className="text-xs text-slate-400">
                Desenhos, Jogos, Filmes, Animes ou sua própria lista com fotos automáticas
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            disabled={loading}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Mode Switch */}
        <div className="p-5 space-y-5 max-h-[82vh] overflow-y-auto">
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setTab('raffle')}
              className={`py-2.5 px-3 rounded-xl font-black text-xs sm:text-sm flex items-center justify-center gap-2 border transition ${
                tab === 'raffle'
                  ? 'bg-amber-400 text-slate-950 border-amber-400'
                  : 'bg-[#141D2D] text-slate-300 border-slate-700 hover:bg-slate-800'
              }`}
            >
              <Dices className="w-4 h-4" /> Sortear Personagens
            </button>
            <button
              type="button"
              onClick={() => setTab('bulk_names')}
              className={`py-2.5 px-3 rounded-xl font-black text-xs sm:text-sm flex items-center justify-center gap-2 border transition ${
                tab === 'bulk_names'
                  ? 'bg-lime-400 text-slate-950 border-lime-400'
                  : 'bg-[#141D2D] text-slate-300 border-slate-700 hover:bg-slate-800'
              }`}
            >
              <Users className="w-4 h-4" /> Subir Lista de Nomes
            </button>
          </div>

          {tab === 'raffle' ? (
            <div className="space-y-5">
              {/* Category Grid */}
              <div>
                <label className="block text-xs font-bold uppercase tracking-wider text-slate-400 mb-2">
                  1. Escolha o Universo / Categoria do Sorteio
                </label>
                <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
                  {(['todos', 'desenhos', 'jogos', 'filmes', 'animes', 'herois'] as const).map(
                    (cat) => {
                      const info = CATEGORY_LABELS[cat];
                      const active = category === cat;
                      return (
                        <button
                          key={cat}
                          type="button"
                          onClick={() => setCategory(cat)}
                          className={`p-3 rounded-xl border text-left transition ${
                            active
                              ? 'bg-amber-400/15 border-amber-400 text-white shadow-lg shadow-amber-500/10'
                              : 'bg-[#131C2B] border-slate-800 text-slate-300 hover:border-slate-600'
                          }`}
                        >
                          <div className="text-xl mb-0.5">{info.emoji}</div>
                          <div className="font-extrabold text-xs sm:text-sm">{info.label}</div>
                          <div className="text-[11px] text-slate-400 leading-tight mt-0.5">
                            {info.desc}
                          </div>
                        </button>
                      );
                    }
                  )}
                </div>
              </div>

              {/* Count selector */}
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-[#121A28] p-3.5 rounded-xl border border-slate-800">
                <div>
                  <span className="block text-xs font-bold uppercase text-slate-300">
                    2. Quantidade de Bolinhas na Corrida
                  </span>
                  <span className="text-xs text-slate-400">
                    8 a 12 bolinhas geram ótima retenção no Shorts e Kwai!
                  </span>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {[6, 8, 12, 16, 20, 24].map((n) => (
                    <button
                      key={n}
                      type="button"
                      onClick={() => setCount(n)}
                      className={`w-10 h-10 rounded-xl font-black text-sm border transition ${
                        count === n
                          ? 'bg-amber-400 text-slate-950 border-amber-400'
                          : 'bg-[#182336] text-slate-200 border-slate-700 hover:bg-slate-700'
                      }`}
                    >
                      {n}
                    </button>
                  ))}
                </div>
              </div>

              {/* Auto-fetch photos toggle */}
              <label className="flex items-center gap-3 cursor-pointer bg-[#121A28] p-3 rounded-xl border border-slate-800">
                <input
                  type="checkbox"
                  checked={autoPhotos}
                  onChange={(e) => setAutoPhotos(e.target.checked)}
                  className="w-4 h-4 accent-amber-400"
                />
                <span className="text-xs sm:text-sm font-semibold text-slate-200">
                  Buscar e aplicar automaticamente as fotos dos personagens sorteados
                </span>
              </label>

              {/* Main Raffle Action */}
              <button
                type="button"
                disabled={loading}
                onClick={() => void handleRaffle()}
                className="w-full py-3.5 px-5 rounded-xl bg-gradient-to-r from-amber-400 via-yellow-300 to-lime-400 hover:brightness-105 text-slate-950 font-black text-base tracking-wide flex items-center justify-center gap-2 shadow-xl shadow-amber-400/20 transition"
              >
                {loading ? (
                  <>
                    <Loader2 className="w-5 h-5 animate-spin" /> {progressText}
                  </>
                ) : (
                  <>
                    <Sparkles className="w-5 h-5" /> SORTEAR {count} PERSONAGENS AGORA!
                  </>
                )}
              </button>

              {/* Viral 1-Click Themes */}
              <div>
                <div className="flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-rose-400 mb-2">
                  <Flame className="w-4 h-4" /> Ou escolha um Tema Viral Pronto (1 Clique)
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {VIRAL_THEME_PRESETS.map((preset) => (
                    <button
                      key={preset.id}
                      type="button"
                      disabled={loading}
                      onClick={() => void handleViralPreset(preset.names, preset.title)}
                      className="flex items-center gap-2.5 p-2.5 rounded-xl bg-[#141E30] hover:bg-[#1B2840] border border-slate-700/80 text-left transition"
                    >
                      <span className="text-xl">{preset.emoji}</span>
                      <div className="min-w-0">
                        <div className="font-bold text-xs text-white truncate">{preset.title}</div>
                        <div className="text-[11px] text-slate-400 truncate">
                          {preset.names.slice(0, 4).join(', ')}...
                        </div>
                      </div>
                    </button>
                  ))}
                </div>
              </div>
            </div>
          ) : (
            <div className="space-y-4">
              <div className="flex items-center justify-between">
                <label className="text-xs font-bold uppercase tracking-wider text-slate-300">
                  Cole os nomes (1 por linha ou separados por vírgula)
                </label>
                <input
                  ref={txtInputRef}
                  type="file"
                  accept=".txt,.csv"
                  className="hidden"
                  onChange={(e) => void handleTxtFile(e.target.files?.[0])}
                />
                <button
                  type="button"
                  onClick={() => txtInputRef.current?.click()}
                  className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#1A263B] hover:bg-slate-700 text-xs font-bold text-cyan-300 border border-slate-700"
                >
                  <FileUp className="w-3.5 h-3.5" /> Subir arquivo .TXT / .CSV
                </button>
              </div>

              <textarea
                rows={7}
                value={bulkText}
                onChange={(e) => setBulkText(e.target.value)}
                placeholder="Digite nomes de personagens, inscritos ou amigos (um por linha)..."
                className="w-full bg-[#090D15] border border-slate-700 rounded-xl p-3.5 text-sm text-white font-medium focus:outline-none focus:border-lime-400"
              />

              <label className="flex items-center gap-3 cursor-pointer bg-[#121A28] p-3 rounded-xl border border-slate-800">
                <input
                  type="checkbox"
                  checked={autoPhotos}
                  onChange={(e) => setAutoPhotos(e.target.checked)}
                  className="w-4 h-4 accent-lime-400"
                />
                <span className="text-xs sm:text-sm font-semibold text-slate-200">
                  Pesquisar fotos automaticamente para esses nomes (você também pode trocar/subir fotos depois)
                </span>
              </label>

              <button
                type="button"
                disabled={loading}
                onClick={() => void handleImportBulkNames()}
                className="w-full py-3.5 px-5 rounded-xl bg-lime-400 hover:bg-lime-300 text-slate-950 font-black text-base flex items-center justify-center gap-2 shadow-xl shadow-lime-400/20"
              >
                {loading ? (
                  <>
                    <Loader2 className="w-5 h-5 animate-spin" /> {progressText}
                  </>
                ) : (
                  <>
                    <Users className="w-5 h-5" /> APLICAR NOMES NAS BOLINHAS
                  </>
                )}
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
