import React, { useEffect, useRef, useState } from 'react';
import {
  ImagePlus,
  Link2,
  Search,
  Sparkles,
  Trash2,
  Upload,
  X,
  ZoomIn,
} from 'lucide-react';
import { RacerConfig } from '../types';
import { NEON_PALETTE } from '../data/characterCatalog';
import {
  getCorsSafeAvatarCanvas,
  OnlineImageItem,
  readFileAsDataUrl,
  resolveBestDisplayUrl,
  searchCharacterImagesOnline,
} from '../services/imageSearchService';

interface Props {
  racer: RacerConfig;
  canDelete: boolean;
  onSave: (updated: RacerConfig) => void;
  onDelete: (id: string) => void;
  onClose: () => void;
}

export const CharacterEditorModal: React.FC<Props> = ({
  racer,
  canDelete,
  onSave,
  onDelete,
  onClose,
}) => {
  const [name, setName] = useState(racer.name);
  const [color, setColor] = useState(racer.color);
  const [imageUrl, setImageUrl] = useState(racer.imageUrl || '');
  const [cropZoom, setCropZoom] = useState(racer.cropZoom || 1);
  const [cropX, setCropX] = useState(racer.cropX || 0);
  const [cropY, setCropY] = useState(racer.cropY || 0);

  const [tab, setTab] = useState<'search' | 'upload'>('search');
  const [query, setQuery] = useState(racer.name);
  const [searching, setSearching] = useState(false);
  const [results, setResults] = useState<OnlineImageItem[]>([]);
  const [statusMsg, setStatusMsg] = useState('Pesquise qualquer personagem de desenho, jogo, filme ou anime!');
  const [pasteUrl, setPasteUrl] = useState('');

  const fileInputRef = useRef<HTMLInputElement>(null);

  const runSearch = async (term: string) => {
    const clean = term.trim();
    if (!clean) return;
    setSearching(true);
    setStatusMsg(`Buscando no Google Imagens por "${clean}"...`);
    try {
      const items = await searchCharacterImagesOnline(clean);
      setResults(items);
      if (items.length > 0 && !imageUrl) {
        const verified = await resolveBestDisplayUrl(items[0]);
        setImageUrl(verified);
      }
      setStatusMsg(
        items.length > 0
          ? `${items.length} fotos do Google Imagens! Toque em qualquer uma para trocar.`
          : 'Nenhuma imagem encontrada com esse termo. Tente outro nome ou suba da galeria.'
      );
    } catch {
      setStatusMsg('Erro ao pesquisar. Verifique a conexão ou envie uma imagem do aparelho.');
    } finally {
      setSearching(false);
    }
  };

  useEffect(() => {
    if (racer.name && !racer.name.startsWith('CORREDOR')) {
      void runSearch(racer.name);
    }
  }, [racer.name]);

  const handleFileUpload = async (file?: File | null) => {
    if (!file) return;
    try {
      const dataUrl = await readFileAsDataUrl(file);
      await getCorsSafeAvatarCanvas(dataUrl);
      setImageUrl(dataUrl);
      setCropZoom(1);
      setCropX(0);
      setCropY(0);
      setStatusMsg('Foto carregada do dispositivo com sucesso!');
    } catch {
      setStatusMsg('Não foi possível abrir esse arquivo de imagem.');
    }
  };

  const applyOnlineImage = async (item: OnlineImageItem) => {
    setStatusMsg(`Importando foto do Google...`);
    const verified = await resolveBestDisplayUrl(item);
    setImageUrl(verified);
    setCropZoom(1);
    setCropX(0);
    setCropY(0);
    setStatusMsg(`Foto do Google aplicada! Ajuste o zoom se quiser focar no rosto.`);
  };

  const applyDirectUrl = async () => {
    if (!pasteUrl.trim()) return;
    const clean = pasteUrl.trim();
    await getCorsSafeAvatarCanvas(clean);
    setImageUrl(clean);
    setPasteUrl('');
    setStatusMsg('Link de imagem aplicado!');
  };

  const handleConfirm = () => {
    const trimmed = name.trim() || 'Personagem';
    onSave({
      ...racer,
      name: trimmed.slice(0, 28),
      color,
      imageUrl: imageUrl || undefined,
      cropZoom,
      cropX,
      cropY,
    });
    onClose();
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 backdrop-blur-sm p-3 overflow-y-auto">
      <div className="bg-[#0E1420] border border-slate-700/80 rounded-2xl w-full max-w-2xl shadow-2xl overflow-hidden my-auto">
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-3.5 bg-[#131B2B] border-b border-slate-800">
          <div className="flex items-center gap-2.5">
            <span
              className="w-4 h-4 rounded-full shadow-lg"
              style={{ backgroundColor: color, boxShadow: `0 0 12px ${color}` }}
            />
            <h3 className="font-black text-base tracking-wide text-white uppercase">
              Editar Bolinha & Foto do Personagem
            </h3>
          </div>
          <button
            onClick={onClose}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-5 space-y-5 max-h-[82vh] overflow-y-auto">
          {/* Top Row: Live Marble Preview + Name + Color */}
          <div className="flex flex-col sm:flex-row items-center gap-5 bg-[#090D15] p-4 rounded-xl border border-slate-800">
            {/* Live Circular Marble Preview */}
            <div className="flex flex-col items-center gap-2 shrink-0">
              <div
                className="relative w-24 h-24 rounded-full overflow-hidden flex items-center justify-center border-4 shadow-xl"
                style={{
                  borderColor: color,
                  boxShadow: `0 0 24px ${color}66`,
                  backgroundColor: imageUrl ? '#F8FAFC' : '#111827',
                }}
              >
                {imageUrl ? (
                  <img
                    src={imageUrl}
                    alt={name}
                    className="w-full h-full object-contain object-top pointer-events-none"
                    style={{
                      transform: `scale(${cropZoom}) translate(${cropX * 28}%, ${cropY * 28}%)`,
                    }}
                  />
                ) : (
                  <span className="text-2xl font-black text-white">
                    {(name || '?').slice(0, 2).toUpperCase()}
                  </span>
                )}
                <div className="absolute inset-x-3 top-1 h-5 rounded-full bg-gradient-to-b from-white/45 to-transparent pointer-events-none" />
              </div>
              {imageUrl && (
                <button
                  onClick={() => setImageUrl('')}
                  className="text-xs text-rose-400 hover:text-rose-300 font-semibold"
                >
                  Remover foto
                </button>
              )}
            </div>

            {/* Name & Color Picker */}
            <div className="flex-1 w-full space-y-3">
              <div>
                <label className="block text-xs font-bold uppercase tracking-wider text-slate-400 mb-1">
                  Nome do Personagem / Competidor
                </label>
                <input
                  type="text"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  placeholder="Ex: Goku, Bob Esponja, Sonic..."
                  className="w-full bg-[#151E2E] border border-slate-700 rounded-xl px-3.5 py-2.5 text-white font-bold focus:outline-none focus:border-amber-400"
                />
              </div>

              <div>
                <label className="block text-xs font-bold uppercase tracking-wider text-slate-400 mb-1.5">
                  Cor do Brilho e Rastro Neon
                </label>
                <div className="flex flex-wrap gap-2">
                  {NEON_PALETTE.slice(0, 12).map((hex) => (
                    <button
                      key={hex}
                      type="button"
                      onClick={() => setColor(hex)}
                      className={`w-6 h-6 rounded-full transition-transform ${
                        color === hex ? 'scale-125 ring-2 ring-white' : 'opacity-80 hover:opacity-100'
                      }`}
                      style={{ backgroundColor: hex }}
                    />
                  ))}
                </div>
              </div>
            </div>
          </div>

          {/* Framing Sliders when image exists */}
          {imageUrl && (
            <div className="bg-[#121A29] p-3.5 rounded-xl border border-slate-800 grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div>
                <label className="flex items-center gap-1 text-xs font-bold text-slate-300 mb-1">
                  <ZoomIn className="w-3.5 h-3.5 text-amber-400" /> Zoom ({cropZoom.toFixed(1)}×)
                </label>
                <input
                  type="range"
                  min={1}
                  max={2.6}
                  step={0.05}
                  value={cropZoom}
                  onChange={(e) => setCropZoom(parseFloat(e.target.value))}
                  className="w-full accent-amber-400"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-300 mb-1">
                  Horizontal ({Math.round(cropX * 100)}%)
                </label>
                <input
                  type="range"
                  min={-1}
                  max={1}
                  step={0.05}
                  value={cropX}
                  onChange={(e) => setCropX(parseFloat(e.target.value))}
                  className="w-full accent-amber-400"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-300 mb-1">
                  Vertical ({Math.round(cropY * 100)}%)
                </label>
                <input
                  type="range"
                  min={-1}
                  max={1}
                  step={0.05}
                  value={cropY}
                  onChange={(e) => setCropY(parseFloat(e.target.value))}
                  className="w-full accent-amber-400"
                />
              </div>
            </div>
          )}

          {/* Tabs: Pesquisar no App vs Subir Foto */}
          <div>
            <div className="grid grid-cols-2 gap-2 mb-3">
              <button
                type="button"
                onClick={() => setTab('search')}
                className={`py-2.5 px-3 rounded-xl font-bold text-xs sm:text-sm flex items-center justify-center gap-2 border transition ${
                  tab === 'search'
                    ? 'bg-amber-400 text-slate-950 border-amber-400'
                    : 'bg-[#141D2D] text-slate-300 border-slate-700 hover:bg-slate-800'
                }`}
              >
                <Search className="w-4 h-4" /> Google Imagens (no App)
              </button>
              <button
                type="button"
                onClick={() => setTab('upload')}
                className={`py-2.5 px-3 rounded-xl font-bold text-xs sm:text-sm flex items-center justify-center gap-2 border transition ${
                  tab === 'upload'
                    ? 'bg-cyan-400 text-slate-950 border-cyan-400'
                    : 'bg-[#141D2D] text-slate-300 border-slate-700 hover:bg-slate-800'
                }`}
              >
                <Upload className="w-4 h-4" /> Subir Foto / Link
              </button>
            </div>

            {tab === 'search' ? (
              <div className="space-y-3">
                <div className="flex gap-2">
                  <input
                    type="text"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                    onKeyDown={(e) => e.key === 'Enter' && void runSearch(query)}
                    placeholder="Digite ex: Goku, Sonic, Shrek, Bob Esponja, Homem-Aranha..."
                    className="flex-1 bg-[#151E2E] border border-slate-700 rounded-xl px-3.5 py-2.5 text-sm text-white focus:outline-none focus:border-amber-400"
                  />
                  <button
                    type="button"
                    onClick={() => void runSearch(query)}
                    disabled={searching}
                    className="px-4 py-2.5 rounded-xl bg-amber-400 hover:bg-amber-300 text-slate-950 font-black text-sm shrink-0 transition"
                  >
                    {searching ? 'Buscando...' : 'BUSCAR'}
                  </button>
                </div>

                {/* Quick search suggestions */}
                <div className="flex flex-wrap gap-1.5">
                  {['Goku', 'Sonic', 'Mario', 'Bob Esponja', 'Shrek', 'Naruto', 'Pikachu', 'Homem-Aranha'].map(
                    (chip) => (
                      <button
                        key={chip}
                        type="button"
                        onClick={() => {
                          setQuery(chip);
                          if (!name || name.startsWith('CORREDOR')) setName(chip);
                          void runSearch(chip);
                        }}
                        className="px-2.5 py-1 rounded-lg bg-[#182336] hover:bg-slate-700 text-xs text-amber-300 font-semibold border border-slate-700/70"
                      >
                        <Sparkles className="w-3 h-3 inline mr-1" />
                        {chip}
                      </button>
                    )
                  )}
                </div>

                <p className="text-xs text-slate-400">{statusMsg}</p>

                <div className="grid grid-cols-3 sm:grid-cols-4 gap-2.5 max-h-60 overflow-y-auto pr-1">
                  {results.map((item) => (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => void applyOnlineImage(item)}
                      className="group relative bg-[#151F30] rounded-xl overflow-hidden border border-slate-700/80 hover:border-amber-400 transition text-left"
                    >
                      <div className="aspect-square w-full bg-slate-100 p-1 overflow-hidden">
                        <img
                          src={item.thumbUrl}
                          alt={item.title}
                          referrerPolicy="no-referrer"
                          loading="lazy"
                          onError={(e) => {
                            const btn = e.currentTarget.closest('button');
                            if (btn) btn.style.display = 'none';
                          }}
                          className="w-full h-full object-contain object-top group-hover:scale-105 transition"
                        />
                      </div>
                      <div className="p-1.5">
                        <span className="block text-[10px] font-bold text-amber-400 uppercase">
                          {item.source}
                        </span>
                        <span className="block text-xs text-slate-200 truncate font-medium">
                          {item.title}
                        </span>
                      </div>
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              <div className="space-y-4">
                <input
                  ref={fileInputRef}
                  type="file"
                  accept="image/*"
                  className="hidden"
                  onChange={(e) => void handleFileUpload(e.target.files?.[0])}
                />
                <div
                  onClick={() => fileInputRef.current?.click()}
                  onDragOver={(e) => e.preventDefault()}
                  onDrop={(e) => {
                    e.preventDefault();
                    void handleFileUpload(e.dataTransfer.files?.[0]);
                  }}
                  className="cursor-pointer border-2 border-dashed border-cyan-500/50 hover:border-cyan-400 bg-[#111927] rounded-2xl p-6 text-center transition"
                >
                  <ImagePlus className="w-10 h-10 text-cyan-400 mx-auto mb-2" />
                  <p className="font-bold text-white text-sm">
                    Toque para escolher foto da Galeria / Computador
                  </p>
                  <p className="text-xs text-slate-400 mt-1">
                    Aceita PNG, JPG, WEBP ou GIF • Ou arraste e solte a foto aqui
                  </p>
                </div>

                <div className="flex gap-2">
                  <div className="relative flex-1">
                    <Link2 className="w-4 h-4 text-slate-400 absolute left-3 top-3" />
                    <input
                      type="url"
                      value={pasteUrl}
                      onChange={(e) => setPasteUrl(e.target.value)}
                      placeholder="Ou cole aqui o link direto (https://...) de uma imagem"
                      className="w-full bg-[#151E2E] border border-slate-700 rounded-xl pl-9 pr-3 py-2 text-sm text-white focus:outline-none focus:border-cyan-400"
                    />
                  </div>
                  <button
                    type="button"
                    onClick={() => void applyDirectUrl()}
                    className="px-4 py-2 rounded-xl bg-cyan-400 text-slate-950 font-black text-xs uppercase"
                  >
                    Usar Link
                  </button>
                </div>
                <p className="text-xs text-slate-400">{statusMsg}</p>
              </div>
            )}
          </div>
        </div>

        {/* Footer Actions */}
        <div className="flex items-center justify-between px-5 py-3.5 bg-[#131B2B] border-t border-slate-800">
          {canDelete ? (
            <button
              type="button"
              onClick={() => {
                onDelete(racer.id);
                onClose();
              }}
              className="flex items-center gap-1.5 px-3 py-2 rounded-xl text-rose-400 hover:bg-rose-500/10 font-bold text-xs transition"
            >
              <Trash2 className="w-4 h-4" /> Excluir
            </button>
          ) : (
            <span className="text-xs text-slate-500">Mínimo 2 corredores</span>
          )}

          <div className="flex items-center gap-2.5">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 font-bold text-sm"
            >
              Cancelar
            </button>
            <button
              type="button"
              onClick={handleConfirm}
              className="px-5 py-2.5 rounded-xl bg-lime-400 hover:bg-lime-300 text-slate-950 font-black text-sm shadow-lg shadow-lime-400/20"
            >
              SALVAR BOLINHA
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
