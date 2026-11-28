import { AspectRatioMode, GameMode, RacerConfig, RaceSummary } from '../types';
import { getCorsSafeAvatarCanvas } from './imageSearchService';

export interface GeneratedPostingKit {
  youtube: {
    titles: string[];
    description: string;
    pinnedComment: string;
    hashtags: string;
    studioTags: string;
  };
  kwai: {
    coverTitles: string[];
    caption: string;
    hashtags: string;
    voiceoverScript: string;
  };
}

function formatTime(sec: number): string {
  const s = Math.max(0, Math.floor(sec));
  const mm = String(Math.floor(s / 60)).padStart(2, '0');
  const ss = String(s % 60).padStart(2, '0');
  return `${mm}:${ss}`;
}

function slugHashtag(name: string): string {
  return (
    '#' +
    name
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .replace(/[^a-zA-Z0-9]/g, '')
      .toLowerCase()
  );
}

const MODE_PT: Record<GameMode, string> = {
  simple: 'Simple Marble Race (Funis & Plinko)',
  elimination: 'Corrida de Eliminação MIKAN',
  core: 'Destruição de Núcleo (Guindaste)',
  worms: 'Corrida de Minhocas',
  classic: 'Mega Corrida de Obstáculos',
};

const MODE_EN: Record<GameMode, string> = {
  simple: 'Simple Marble Race',
  elimination: 'Elimination Marble Race',
  core: 'Core Destruction Crane Game',
  worms: 'Elimination Worm Race',
  classic: 'Mega Marble Race',
};

export function generatePostingKit(
  racers: RacerConfig[],
  mode: GameMode,
  aspect: AspectRatioMode,
  summary?: RaceSummary | null
): GeneratedPostingKit {
  const names = racers.map((r) => r.name);
  const topNames = names.slice(0, 4).join(' vs ');
  const firstTwo = names.length >= 2 ? `${names[0]} vs ${names[1]}` : names[0] || 'Bolinhas';
  const modePt = MODE_PT[mode];
  const modeEn = MODE_EN[mode];
  const isShort = aspect === '9:16';

  const charHashtags = racers
    .slice(0, 6)
    .map((r) => slugHashtag(r.name))
    .filter((h) => h.length > 2);

  // Build non-spoiler timestamps from real race events
  const chapterLines: string[] = ['00:00 Escolha seu personagem!'];
  if (summary && summary.events.length > 0) {
    let lastSec = 0;
    for (const ev of summary.events) {
      if (ev.type === 'winner') continue; // Avoid spoiling winner in description!
      if (ev.timeSec >= lastSec + 4 && chapterLines.length < 8) {
        lastSec = ev.timeSec;
        const cleanMsg =
          ev.type === 'elimination'
            ? `Eliminação tensa na pista!`
            : ev.type === 'weapon'
            ? `Armadilha do Guindaste ativada!`
            : ev.message;
        chapterLines.push(`${formatTime(ev.timeSec)} ${cleanMsg}`);
      }
    }
    if (summary.durationSec > lastSec + 3) {
      chapterLines.push(`${formatTime(Math.max(1, summary.durationSec - 3))} Decisão Final Insana!`);
    }
  } else {
    chapterLines.push('00:10 Primeiros obstáculos e reviravoltas');
    chapterLines.push('00:35 Disputa final pelo 1º lugar!');
  }

  const youtubeTitles = [
    `QUEM SOBREVIVE ATÉ O FINAL?! 😱🔥 ${topNames}! (${modePt})`,
    `ESCOLHA 1 ANTES DE COMEÇAR! 🎯 ${firstTwo} e mais ${Math.max(0, names.length - 2)} na ${modePt}!`,
    `O FINAL NOS ÚLTIMOS SEGUNDOS FOI INSANO! 🤯🎱 ${topNames}`,
    `${modeEn}: ${topNames} 🏆 Quem vence essa batalha?`,
    `99% ERRAM O VENCEDOR! 😱 Qual bolinha você escolheu? (${names.slice(0, 3).join(', ')})`,
  ];

  const ytHashtags = [
    isShort ? '#shorts' : '#marblerace',
    '#corridadebolinhas',
    '#marblerace',
    '#mikan',
    '#jogos',
    '#desenhos',
    ...charHashtags.slice(0, 4),
  ].join(' ');

  const ytDescription = [
    `🎱 QUEM VENCE ESSA BATALHA INSANA?! Escolha o seu personagem favorito nos primeiros 3 segundos e torça até o final na ${modePt}!`,
    ``,
    `🔥 COMPETIDORES DE HOJE (${racers.length}):`,
    names.map((n, i) => `• ${i + 1}. ${n}`).join('\n'),
    ``,
    `⏱️ MOMENTOS DA DISPUTA:`,
    chapterLines.join('\n'),
    ``,
    `👇 DESAFIO NOS COMENTÁRIOS:`,
    `1️⃣ Comente qual personagem você escolheu ANTES da corrida acabar!`,
    `2️⃣ Sugira quais personagens de desenhos, jogos, filmes ou animes devem entrar na PRÓXIMA corrida!`,
    ``,
    `Inscreva-se no canal e deixe o LIKE 👍 para mais vídeos diários de Corrida de Bolinhas!`,
    ``,
    ytHashtags,
  ].join('\n');

  const rawTags = [
    'corrida de bolinhas',
    'marble race',
    'marble race brasil',
    'elimination marble race',
    'mikan',
    'mikan marble race',
    'quem ganha',
    'escolha um personagem',
    'corrida de personagens',
    'bolinhas',
    'algodoo',
    modePt.toLowerCase(),
    ...names.map((n) => n.toLowerCase()),
  ];
  let studioTags = '';
  for (const tag of rawTags) {
    const next = studioTags ? `${studioTags}, ${tag}` : tag;
    if (next.length <= 475) studioTags = next;
  }

  const pinnedComment = `👇 VALENDO! Sem roubar: comenta aqui qual personagem você escolheu nos primeiros 3 segundos (${names.slice(0, 4).join(', ')}...)! E quem você quer ver na PRÓXIMA batalha? 🔥🎱`;

  // KWAI KIT
  const kwaiCoverTitles = [
    `ESCOLHA 1 BOLINHA! DUVIDO ACERTAR 😱👇`,
    `SÓ 1 SOBREVIVE! ${firstTwo.toUpperCase()} 🔥`,
    `QUAL PERSONAGEM VOCÊ ESCOLHE?! 🎯🎱`,
    `OLHA ESSA VIRADA NO FINAL! 🤯🏆`,
  ];

  const kwaiHashtags = [
    '#kwai',
    '#corridadebolinhas',
    '#quemganha',
    '#desafio',
    '#jogos',
    '#desenhos',
    '#animes',
    '#fy',
    '#viral',
    ...charHashtags.slice(0, 4),
  ].join(' ');

  const kwaiCaption = [
    `🎯 ESCOLHA 1 PERSONAGEM ANTES DE COMEÇAR! (${names.join(' ⚡ ')})`,
    `Assista até o final pra ver se o seu sobreviveu 😱🔥`,
    `👇 Comenta aqui quem você escolheu e manda pra um amigo disputar com você!`,
    ``,
    kwaiHashtags,
  ].join('\n');

  const winnerLine = summary?.winner
    ? `E olha essa reviravolta absurda no final dando a vitória para ${summary.winner.name}!`
    : `Fica de olho porque nos últimos segundos tudo pode mudar!`;

  const voiceoverScript = [
    `Rápido! Escolha agora um personagem antes da largada: ${names.slice(0, 5).join(', ')}!`,
    `Só um vai escapar dos obstáculos e vencer essa ${modePt}!`,
    `Será que o seu favorito vai sobreviver ou vai cair nos eliminados?`,
    winnerLine,
    `Já comenta aí se o seu personagem ganhou e segue o perfil pra escolher quem entra na próxima corrida!`,
  ].join(' ');

  return {
    youtube: {
      titles: youtubeTitles,
      description: ytDescription,
      pinnedComment,
      hashtags: ytHashtags,
      studioTags,
    },
    kwai: {
      coverTitles: kwaiCoverTitles,
      caption: kwaiCaption,
      hashtags: kwaiHashtags,
      voiceoverScript,
    },
  };
}

export async function renderThumbnailCanvas(options: {
  racers: RacerConfig[];
  aspect: AspectRatioMode;
  headline: string;
  subheadline: string;
  showWinner?: RacerConfig | null;
}): Promise<HTMLCanvasElement> {
  const { racers, aspect, headline, subheadline, showWinner } = options;
  const w = aspect === '9:16' ? 1080 : 1280;
  const h = aspect === '9:16' ? 1920 : 720;

  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d')!;

  // Preload avatars cleanly
  const avatars = await Promise.all(racers.map((r) => getCorsSafeAvatarCanvas(r.imageUrl)));

  // MIKAN Dark Checkerboard + Dramatic Radial Burst
  ctx.fillStyle = '#07090F';
  ctx.fillRect(0, 0, w, h);

  const sq = 64;
  ctx.fillStyle = '#0F1420';
  for (let y = 0; y < h; y += sq) {
    for (let x = 0; x < w; x += sq) {
      if ((Math.floor(x / sq) + Math.floor(y / sq)) % 2 === 0) {
        ctx.fillRect(x, y, sq, sq);
      }
    }
  }

  const burst = ctx.createRadialGradient(w * 0.5, h * 0.48, 40, w * 0.5, h * 0.48, Math.max(w, h) * 0.65);
  burst.addColorStop(0, 'rgba(255, 184, 0, 0.28)');
  burst.addColorStop(0.5, 'rgba(0, 229, 255, 0.12)');
  burst.addColorStop(1, 'rgba(7, 9, 15, 0.92)');
  ctx.fillStyle = burst;
  ctx.fillRect(0, 0, w, h);

  // Neon Border
  ctx.strokeStyle = '#FFE600';
  ctx.lineWidth = 14;
  ctx.strokeRect(18, 18, w - 36, h - 36);

  // Draw Grid of Character Marbles
  const visible = racers.slice(0, 8);
  const cols = aspect === '9:16' ? (visible.length <= 4 ? 2 : 3) : Math.min(4, visible.length);
  const rows = Math.ceil(visible.length / cols);
  const areaTop = aspect === '9:16' ? 420 : 205;
  const areaBottom = aspect === '9:16' ? 1480 : 595;
  const areaH = areaBottom - areaTop;
  const radius = aspect === '9:16' ? (cols === 2 ? 145 : 108) : 88;

  visible.forEach((r, idx) => {
    const col = idx % cols;
    const row = Math.floor(idx / cols);
    const cellW = (w - 180) / cols;
    const cellH = areaH / Math.max(1, rows);
    const cx = 90 + cellW * (col + 0.5);
    const cy = areaTop + cellH * (row + 0.5);

    // Glow
    ctx.save();
    ctx.shadowColor = r.color;
    ctx.shadowBlur = 32;
    ctx.fillStyle = r.color;
    ctx.beginPath();
    ctx.arc(cx, cy, radius + 8, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    ctx.save();
    ctx.beginPath();
    ctx.arc(cx, cy, radius - 2, 0, Math.PI * 2);
    ctx.clip();
    const av = avatars[idx];
    if (av) {
      ctx.drawImage(av, cx - radius, cy - radius, radius * 2, radius * 2);
    } else {
      ctx.fillStyle = r.color;
      ctx.fillRect(cx - radius, cy - radius, radius * 2, radius * 2);
      ctx.fillStyle = '#090D16';
      ctx.font = `900 ${Math.round(radius * 0.8)}px Inter, system-ui, sans-serif`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(r.name.slice(0, 2).toUpperCase(), cx, cy);
    }
    ctx.restore();

    // Name plate
    ctx.fillStyle = 'rgba(7, 10, 18, 0.92)';
    ctx.strokeStyle = r.color;
    ctx.lineWidth = 3;
    const nw = radius * 2.05;
    ctx.beginPath();
    ctx.roundRect(cx - nw * 0.5, cy + radius - 18, nw, 40, 10);
    ctx.fill();
    ctx.stroke();

    ctx.fillStyle = '#FFFFFF';
    ctx.font = `900 ${aspect === '9:16' ? 24 : 20}px Inter, system-ui, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    const label = r.name.length > 13 ? r.name.slice(0, 12) + '…' : r.name;
    ctx.fillText(label.toUpperCase(), cx, cy + radius + 3);
  });

  // Top Headline Banner
  ctx.save();
  ctx.fillStyle = '#FFE600';
  ctx.shadowColor = 'rgba(0,0,0,0.85)';
  ctx.shadowBlur = 18;
  const titleFont = aspect === '9:16' ? 78 : 64;
  ctx.font = `900 ${titleFont}px Inter, system-ui, sans-serif`;
  ctx.textAlign = 'center';
  ctx.fillText(headline.toUpperCase(), w * 0.5, aspect === '9:16' ? 190 : 102);

  ctx.fillStyle = '#00E5FF';
  ctx.font = `800 ${aspect === '9:16' ? 42 : 32}px Inter, system-ui, sans-serif`;
  ctx.fillText(subheadline.toUpperCase(), w * 0.5, aspect === '9:16' ? 268 : 152);
  ctx.restore();

  // Optional Winner Crown or VS Badge at Bottom
  const footerY = aspect === '9:16' ? h - 170 : h - 52;
  ctx.fillStyle = showWinner ? '#39FF14' : '#FF3B5C';
  ctx.beginPath();
  ctx.roundRect(w * 0.5 - 380, footerY - 44, 760, 82, 22);
  ctx.fill();

  ctx.fillStyle = showWinner ? '#07090F' : '#FFFFFF';
  ctx.font = `900 ${aspect === '9:16' ? 40 : 32}px Inter, system-ui, sans-serif`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(
    showWinner ? `🏆 VENCEDOR: ${showWinner.name.toUpperCase()}` : 'ESCOLHA 1 NOS 3 PRIMEIROS SEGUNDOS!',
    w * 0.5,
    footerY - 2
  );

  return canvas;
}
