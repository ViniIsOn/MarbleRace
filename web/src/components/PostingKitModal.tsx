import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  Copy,
  Download,
  FileText,
  Image as ImageIcon,
  Rocket,
  Sparkles,
  Trophy,
  Video,
  X,
} from 'lucide-react';
import { AspectRatioMode, GameMode, RacerConfig, RaceSummary } from '../types';
import {
  generatePostingKit,
  renderThumbnailCanvas,
} from '../services/postingKitGenerator';

interface Props {
  racers: RacerConfig[];
  mode: GameMode;
  aspect: AspectRatioMode;
  summary: RaceSummary | null;
  recordedVideoUrl?: string | null;
  recordedVideoExt?: string;
  onClose: () => void;
}

export const PostingKitModal: React.FC<Props> = ({
  racers,
  mode,
  aspect,
  summary,
  recordedVideoUrl,
  recordedVideoExt = 'webm',
  onClose,
}) => {
  const [platformTab, setPlatformTab] = useState<'youtube' | 'kwai' | 'thumbnail'>('youtube');
  const [copiedKey, setCopiedKey] = useState<string>('');
  const [thumbAspect, setThumbAspect] = useState<AspectRatioMode>(aspect);
  const [headline, setHeadline] = useState<string>('QUEM SOBREVIVE?!');
  const [subheadline, setSubheadline] = useState<string>(
    `${racers.slice(0, 3).map((r) => r.name).join(' VS ')}`
  );
  const [showWinnerSpoiler, setShowWinnerSpoiler] = useState<boolean>(false);
  const previewCanvasRef = useRef<HTMLCanvasElement>(null);

  const kit = useMemo(
    () => generatePostingKit(racers, mode, aspect, summary),
    [racers, mode, aspect, summary]
  );

  const copyText = async (key: string, text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedKey(key);
      window.setTimeout(() => {
        setCopiedKey((prev) => (prev === key ? '' : prev));
      }, 1800);
    } catch {
      // Fallback textarea copy
      const ta = document.createElement('textarea');
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      setCopiedKey(key);
    }
  };

  useEffect(() => {
    if (platformTab !== 'thumbnail') return;
    let active = true;
    void (async () => {
      const rendered = await renderThumbnailCanvas({
        racers,
        aspect: thumbAspect,
        headline,
        subheadline,
        showWinner: showWinnerSpoiler ? summary?.winner : null,
      });
      if (!active || !previewCanvasRef.current) return;
      const dest = previewCanvasRef.current;
      dest.width = rendered.width;
      dest.height = rendered.height;
      const ctx = dest.getContext('2d');
      ctx?.drawImage(rendered, 0, 0);
    })();
    return () => {
      active = false;
    };
  }, [platformTab, racers, thumbAspect, headline, subheadline, showWinnerSpoiler, summary]);

  const downloadThumbnail = async () => {
    const rendered = await renderThumbnailCanvas({
      racers,
      aspect: thumbAspect,
      headline,
      subheadline,
      showWinner: showWinnerSpoiler ? summary?.winner : null,
    });
    const url = rendered.toDataURL('image/png');
    const a = document.createElement('a');
    a.href = url;
    a.download = `Capa_MarbleRace_${thumbAspect === '9:16' ? 'Shorts_Kwai' : 'YouTube_16x9'}.png`;
    a.click();
  };

  const downloadFullTxtKit = () => {
    const fullContent = [
      '====================================================',
      'KIT DE POSTAGEM — YOUTUBE & KWAI (MARBLELAB STUDIO)',
      '====================================================',
      summary?.winner ? `CAMPEÃO DA PARTIDA: ${summary.winner.name} (${summary.durationSec}s)` : '',
      '',
      '--- [YOUTUBE: OPÇÕES DE TÍTULO] ---',
      ...kit.youtube.titles.map((t, i) => `${i + 1}. ${t}`),
      '',
      '--- [YOUTUBE: DESCRIÇÃO COMPLETA] ---',
      kit.youtube.description,
      '',
      '--- [YOUTUBE: COMENTÁRIO FIXADO] ---',
      kit.youtube.pinnedComment,
      '',
      '--- [YOUTUBE STUDIO: TAGS SEPARADAS POR VÍRGULA] ---',
      kit.youtube.studioTags,
      '',
      '====================================================',
      '--- [KWAI: TÍTULOS DE CAPA] ---',
      ...kit.kwai.coverTitles.map((t, i) => `${i + 1}. ${t}`),
      '',
      '--- [KWAI: LEGENDA + HASHTAGS] ---',
      kit.kwai.caption,
      '',
      '--- [KWAI / SHORTS: ROTEIRO DE NARRAÇÃO OPCIONAL] ---',
      kit.kwai.voiceoverScript,
    ].join('\n');

    const blob = new Blob([fullContent], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `Kit_Postagem_YouTube_Kwai_${Date.now()}.txt`;
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/85 backdrop-blur-sm p-3 overflow-y-auto">
      <div className="bg-[#0E1420] border border-slate-700/80 rounded-2xl w-full max-w-3xl shadow-2xl overflow-hidden my-auto">
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-4 bg-gradient-to-r from-[#171F32] via-[#1C1830] to-[#131B2B] border-b border-slate-800">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-amber-400/20 border border-amber-400/40 flex items-center justify-center">
              <Rocket className="w-5 h-5 text-amber-400" />
            </div>
            <div>
              <h3 className="font-black text-base sm:text-lg text-white uppercase tracking-wide">
                Kit de Postagem Viral — YouTube & Kwai
              </h3>
              <p className="text-xs text-slate-300">
                {summary?.winner ? (
                  <span className="inline-flex items-center gap-1 text-lime-400 font-bold">
                    <Trophy className="w-3.5 h-3.5" /> Campeão: {summary.winner.name} ({summary.durationSec}s) • Tudo pronto para publicar!
                  </span>
                ) : (
                  'Títulos, descrição com capítulos, tags, legenda Kwai e gerador de capa'
                )}
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Recorded Video Banner if available */}
        {recordedVideoUrl && (
          <div className="px-5 py-3 bg-lime-500/15 border-b border-lime-500/30 flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2 text-xs sm:text-sm font-bold text-lime-300">
              <Video className="w-4 h-4 shrink-0" />
              Vídeo da corrida gravado com sucesso ({aspect})! Baixe e suba no YouTube / Kwai:
            </div>
            <a
              href={recordedVideoUrl}
              download={`MarbleRace_MIKAN_${aspect.replace(':', 'x')}_${Date.now()}.${recordedVideoExt}`}
              className="px-4 py-1.5 rounded-xl bg-lime-400 hover:bg-lime-300 text-slate-950 font-black text-xs flex items-center gap-1.5"
            >
              <Download className="w-4 h-4" /> BAIXAR VÍDEO GRAVADO
            </a>
          </div>
        )}

        <div className="p-5 space-y-5 max-h-[80vh] overflow-y-auto">
          {/* Tabs: YouTube | Kwai | Capa/Thumbnail */}
          <div className="grid grid-cols-3 gap-2">
            <button
              type="button"
              onClick={() => setPlatformTab('youtube')}
              className={`py-2.5 px-3 rounded-xl font-black text-xs sm:text-sm flex items-center justify-center gap-1.5 border transition ${
                platformTab === 'youtube'
                  ? 'bg-red-500 text-white border-red-400 shadow-lg shadow-red-500/20'
                  : 'bg-[#141D2D] text-slate-300 border-slate-700 hover:bg-slate-800'
              }`}
            >
              ▶ YouTube & Shorts
            </button>
            <button
              type="button"
              onClick={() => setPlatformTab('kwai')}
              className={`py-2.5 px-3 rounded-xl font-black text-xs sm:text-sm flex items-center justify-center gap-1.5 border transition ${
                platformTab === 'kwai'
                  ? 'bg-orange-500 text-white border-orange-400 shadow-lg shadow-orange-500/20'
                  : 'bg-[#141D2D] text-slate-300 border-slate-700 hover:bg-slate-800'
              }`}
            >
              🔥 Kit Kwai
            </button>
            <button
              type="button"
              onClick={() => setPlatformTab('thumbnail')}
              className={`py-2.5 px-3 rounded-xl font-black text-xs sm:text-sm flex items-center justify-center gap-1.5 border transition ${
                platformTab === 'thumbnail'
                  ? 'bg-amber-400 text-slate-950 border-amber-300 shadow-lg shadow-amber-400/20'
                  : 'bg-[#141D2D] text-slate-300 border-slate-700 hover:bg-slate-800'
              }`}
            >
              <ImageIcon className="w-4 h-4" /> Capa / Thumb
            </button>
          </div>

          {/* YOUTUBE TAB */}
          {platformTab === 'youtube' && (
            <div className="space-y-4">
              <div>
                <span className="block text-xs font-black uppercase tracking-wider text-red-400 mb-2">
                  5 Títulos Virais para YouTube / Shorts (Sem dar spoiler!)
                </span>
                <div className="space-y-2">
                  {kit.youtube.titles.map((title, idx) => {
                    const key = `yt_title_${idx}`;
                    const done = copiedKey === key;
                    return (
                      <div
                        key={key}
                        className="flex items-center justify-between gap-3 bg-[#121A29] border border-slate-800 rounded-xl px-3.5 py-2.5"
                      >
                        <span className="text-xs sm:text-sm font-semibold text-white">{title}</span>
                        <button
                          type="button"
                          onClick={() => void copyText(key, title)}
                          className="shrink-0 px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs font-bold text-amber-300 flex items-center gap-1"
                        >
                          {done ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                          {done ? 'Copiado!' : 'Copiar'}
                        </button>
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Description */}
              <div className="bg-[#121A29] border border-slate-800 rounded-xl p-3.5 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-black uppercase tracking-wider text-slate-300">
                    Descrição Otimizada (SEO + Capítulos da Corrida)
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText('yt_desc', kit.youtube.description)}
                    className="px-3 py-1.5 rounded-lg bg-red-500/20 hover:bg-red-500/30 border border-red-500/40 text-xs font-bold text-red-200 flex items-center gap-1"
                  >
                    {copiedKey === 'yt_desc' ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                    {copiedKey === 'yt_desc' ? 'Descrição Copiada!' : 'Copiar Descrição'}
                  </button>
                </div>
                <pre className="whitespace-pre-wrap text-xs text-slate-300 bg-[#090D15] p-3 rounded-lg border border-slate-800 max-h-44 overflow-y-auto font-sans">
                  {kit.youtube.description}
                </pre>
              </div>

              {/* Pinned Comment */}
              <div className="bg-[#121A29] border border-slate-800 rounded-xl p-3.5 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-black uppercase tracking-wider text-amber-300">
                    Comentário Fixado (Aumenta Comentários em 3×)
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText('yt_pin', kit.youtube.pinnedComment)}
                    className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs font-bold text-amber-300 flex items-center gap-1"
                  >
                    {copiedKey === 'yt_pin' ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                    {copiedKey === 'yt_pin' ? 'Copiado!' : 'Copiar'}
                  </button>
                </div>
                <p className="text-xs sm:text-sm text-slate-200 bg-[#090D15] p-3 rounded-lg border border-slate-800">
                  {kit.youtube.pinnedComment}
                </p>
              </div>

              {/* Tags YouTube Studio */}
              <div className="bg-[#121A29] border border-slate-800 rounded-xl p-3.5 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-black uppercase tracking-wider text-cyan-300">
                    Tags para colar no YouTube Studio ({kit.youtube.studioTags.length}/500 caracteres)
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText('yt_tags', kit.youtube.studioTags)}
                    className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs font-bold text-cyan-300 flex items-center gap-1"
                  >
                    {copiedKey === 'yt_tags' ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                    {copiedKey === 'yt_tags' ? 'Tags Copiadas!' : 'Copiar Tags'}
                  </button>
                </div>
                <p className="text-xs text-slate-300 bg-[#090D15] p-3 rounded-lg border border-slate-800">
                  {kit.youtube.studioTags}
                </p>
              </div>
            </div>
          )}

          {/* KWAI TAB */}
          {platformTab === 'kwai' && (
            <div className="space-y-4">
              <div>
                <span className="block text-xs font-black uppercase tracking-wider text-orange-400 mb-2">
                  Frases de Capa / Topo para Kwai (Alta Retenção)
                </span>
                <div className="space-y-2">
                  {kit.kwai.coverTitles.map((title, idx) => {
                    const key = `kw_title_${idx}`;
                    const done = copiedKey === key;
                    return (
                      <div
                        key={key}
                        className="flex items-center justify-between gap-3 bg-[#121A29] border border-slate-800 rounded-xl px-3.5 py-2.5"
                      >
                        <span className="text-xs sm:text-sm font-bold text-white">{title}</span>
                        <button
                          type="button"
                          onClick={() => void copyText(key, title)}
                          className="shrink-0 px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs font-bold text-orange-300 flex items-center gap-1"
                        >
                          {done ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                          {done ? 'Copiado!' : 'Copiar'}
                        </button>
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Kwai Caption + Hashtags */}
              <div className="bg-[#121A29] border border-slate-800 rounded-xl p-3.5 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-black uppercase tracking-wider text-orange-300">
                    Legenda Completa + Hashtags Virais do Kwai
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText('kw_cap', kit.kwai.caption)}
                    className="px-3 py-1.5 rounded-lg bg-orange-500/20 hover:bg-orange-500/30 border border-orange-500/40 text-xs font-bold text-orange-200 flex items-center gap-1"
                  >
                    {copiedKey === 'kw_cap' ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                    {copiedKey === 'kw_cap' ? 'Legenda Copiada!' : 'Copiar Legenda Kwai'}
                  </button>
                </div>
                <pre className="whitespace-pre-wrap text-xs sm:text-sm text-slate-200 bg-[#090D15] p-3 rounded-lg border border-slate-800 font-sans">
                  {kit.kwai.caption}
                </pre>
              </div>

              {/* Hashtags only */}
              <div className="bg-[#121A29] border border-slate-800 rounded-xl p-3.5 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-black uppercase tracking-wider text-slate-300">
                    Apenas Hashtags Kwai
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText('kw_hash', kit.kwai.hashtags)}
                    className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs font-bold text-amber-300 flex items-center gap-1"
                  >
                    {copiedKey === 'kw_hash' ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                    {copiedKey === 'kw_hash' ? 'Copiado!' : 'Copiar'}
                  </button>
                </div>
                <p className="text-xs text-orange-300 font-semibold bg-[#090D15] p-2.5 rounded-lg border border-slate-800">
                  {kit.kwai.hashtags}
                </p>
              </div>

              {/* Voiceover Script */}
              <div className="bg-[#121A29] border border-slate-800 rounded-xl p-3.5 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-black uppercase tracking-wider text-lime-300 flex items-center gap-1">
                    <Sparkles className="w-3.5 h-3.5" /> Roteiro Rápido de Narração (CapCut / Voz IA / Locução)
                  </span>
                  <button
                    type="button"
                    onClick={() => void copyText('kw_voice', kit.kwai.voiceoverScript)}
                    className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-xs font-bold text-lime-300 flex items-center gap-1"
                  >
                    {copiedKey === 'kw_voice' ? <Check className="w-3.5 h-3.5 text-lime-400" /> : <Copy className="w-3.5 h-3.5" />}
                    {copiedKey === 'kw_voice' ? 'Copiado!' : 'Copiar Roteiro'}
                  </button>
                </div>
                <p className="text-xs sm:text-sm text-slate-300 leading-relaxed bg-[#090D15] p-3 rounded-lg border border-slate-800">
                  "{kit.kwai.voiceoverScript}"
                </p>
              </div>
            </div>
          )}

          {/* THUMBNAIL GENERATOR TAB */}
          {platformTab === 'thumbnail' && (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 items-start">
              <div className="space-y-3 bg-[#121A29] p-4 rounded-xl border border-slate-800">
                <div>
                  <label className="block text-xs font-bold uppercase text-slate-400 mb-1.5">
                    Proporção da Capa
                  </label>
                  <div className="grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={() => setThumbAspect('9:16')}
                      className={`py-2 rounded-lg text-xs font-black border ${
                        thumbAspect === '9:16'
                          ? 'bg-amber-400 text-slate-950 border-amber-400'
                          : 'bg-[#090D15] text-slate-300 border-slate-700'
                      }`}
                    >
                      📱 9:16 (Kwai / Shorts)
                    </button>
                    <button
                      type="button"
                      onClick={() => setThumbAspect('16:9')}
                      className={`py-2 rounded-lg text-xs font-black border ${
                        thumbAspect === '16:9'
                          ? 'bg-amber-400 text-slate-950 border-amber-400'
                          : 'bg-[#090D15] text-slate-300 border-slate-700'
                      }`}
                    >
                      🖥️ 16:9 (Thumb YouTube)
                    </button>
                  </div>
                </div>

                <div>
                  <label className="block text-xs font-bold uppercase text-slate-400 mb-1">
                    Texto Principal da Capa
                  </label>
                  <input
                    type="text"
                    value={headline}
                    onChange={(e) => setHeadline(e.target.value)}
                    className="w-full bg-[#090D15] border border-slate-700 rounded-lg px-3 py-2 text-sm text-white font-bold"
                  />
                </div>

                <div>
                  <label className="block text-xs font-bold uppercase text-slate-400 mb-1">
                    Subtítulo / Duelo
                  </label>
                  <input
                    type="text"
                    value={subheadline}
                    onChange={(e) => setSubheadline(e.target.value)}
                    className="w-full bg-[#090D15] border border-slate-700 rounded-lg px-3 py-2 text-sm text-white font-bold"
                  />
                </div>

                {summary?.winner && (
                  <label className="flex items-center gap-2.5 cursor-pointer pt-1">
                    <input
                      type="checkbox"
                      checked={showWinnerSpoiler}
                      onChange={(e) => setShowWinnerSpoiler(e.target.checked)}
                      className="w-4 h-4 accent-amber-400"
                    />
                    <span className="text-xs text-slate-300 font-medium">
                      Mostrar campeão na capa (desmarcado = sem spoiler, maior retenção!)
                    </span>
                  </label>
                )}

                <button
                  type="button"
                  onClick={() => void downloadThumbnail()}
                  className="w-full py-3 rounded-xl bg-amber-400 hover:bg-amber-300 text-slate-950 font-black text-sm flex items-center justify-center gap-2 shadow-lg"
                >
                  <Download className="w-4 h-4" /> BAIXAR CAPA EM PNG HD
                </button>
              </div>

              <div className="flex flex-col items-center justify-center bg-[#090D15] p-3 rounded-xl border border-slate-800">
                <canvas
                  ref={previewCanvasRef}
                  className={`rounded-lg border border-slate-700 shadow-xl ${
                    thumbAspect === '9:16' ? 'max-h-80 w-auto' : 'w-full h-auto'
                  }`}
                />
                <span className="text-[11px] text-slate-400 mt-2">
                  Prévia real em alta definição com as bolinhas e fotos atuais
                </span>
              </div>
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="flex flex-wrap items-center justify-between gap-3 px-5 py-3.5 bg-[#131B2B] border-t border-slate-800">
          <button
            type="button"
            onClick={downloadFullTxtKit}
            className="flex items-center gap-1.5 px-4 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-xs font-bold text-cyan-300 border border-slate-700"
          >
            <FileText className="w-4 h-4" /> Baixar Kit Completo (.TXT)
          </button>

          <button
            type="button"
            onClick={onClose}
            className="px-5 py-2 rounded-xl bg-lime-400 hover:bg-lime-300 text-slate-950 font-black text-xs sm:text-sm"
          >
            CONCLUÍDO
          </button>
        </div>
      </div>
    </div>
  );
};
