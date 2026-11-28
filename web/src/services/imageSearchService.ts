import { CHARACTER_CATALOG } from '../data/characterCatalog';
import { CharacterPreset } from '../types';

export interface OnlineImageItem {
  id: string;
  title: string;
  source: 'Wikipedia' | 'Anime/Games' | 'Heróis/Filmes' | 'Commons' | 'Cinema/TV';
  thumbUrl: string;
  fullUrl: string;
}

const portraitUrlCache = new Map<string, string>();
const cleanCanvasCache = new Map<string, HTMLCanvasElement>();
const inflightCanvasLoads = new Map<string, Promise<HTMLCanvasElement | null>>();

function normalizeKey(raw: string): string {
  return raw
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[_-]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

/**
 * Exact disambiguated English Wikipedia / API character titles.
 * Every entry points to the CHARACTER page — NEVER a TV show logo or disambiguation page!
 */
const EXACT_PT_EN_MAP: Record<string, string> = {
  // Cartoons
  'bob esponja': 'SpongeBob SquarePants (character)',
  'spongebob': 'SpongeBob SquarePants (character)',
  'patrick': 'Patrick Star',
  'patrick estrela': 'Patrick Star',
  'lula molusco': 'Squidward Tentacles',
  'seu sirigueijo': 'Mr. Krabs',
  'mickey': 'Mickey Mouse',
  'mickey mouse': 'Mickey Mouse',
  'pato donald': 'Donald Duck',
  'pateta': 'Goofy',
  'pernalonga': 'Bugs Bunny',
  'patolino': 'Daffy Duck',
  'tom': 'Tom Cat',
  'jerry': 'Jerry Mouse',
  'scooby doo': 'Scooby-Doo (character)',
  'ben 10': 'Ben Tennyson',
  'finn': 'Finn the Human',
  'jake': 'Jake the Dog',
  'gumball': 'Gumball Watterson',
  'darwin': 'Darwin Watterson',
  'pica pau': 'Woody Woodpecker',
  'homer': 'Homer Simpson',
  'homer simpson': 'Homer Simpson',
  'bart': 'Bart Simpson',
  'bart simpson': 'Bart Simpson',
  'rick': 'Rick Sanchez',
  'rick sanchez': 'Rick Sanchez',
  'morty': 'Morty Smith',
  'morty smith': 'Morty Smith',
  'florzinha': 'Blossom (The Powerpuff Girls)',
  'docinho': 'Buttercup (The Powerpuff Girls)',
  'lindinha': 'Bubbles (The Powerpuff Girls)',
  'aang': 'Aang',
  'avatar aang': 'Aang',
  'mordecai': 'Mordecai (Regular Show)',
  'rigby': 'Rigby (Regular Show)',
  'steven universo': 'Steven Universe (character)',
  'popeye': 'Popeye',
  'pantera cor de rosa': 'Pink Panther (character)',
  'chaves': 'El Chavo (character)',
  'quico': 'Quico',
  'seu madruga': 'Don Ramón',

  // Games
  'mario': 'Mario',
  'super mario': 'Mario',
  'luigi': 'Luigi',
  'bowser': 'Bowser',
  'yoshi': 'Yoshi',
  'peach': 'Princess Peach',
  'princesa peach': 'Princess Peach',
  'sonic': 'Sonic the Hedgehog (character)',
  'shadow': 'Shadow the Hedgehog',
  'tails': 'Tails (Sonic the Hedgehog)',
  'knuckles': 'Knuckles the Echidna',
  'link': 'Link (The Legend of Zelda)',
  'zelda': 'Princess Zelda',
  'kratos': 'Kratos (God of War)',
  'steve': 'Steve (Minecraft)',
  'steve (minecraft)': 'Steve (Minecraft)',
  'creeper': 'Creeper (Minecraft)',
  'pac man': 'Pac-Man',
  'mega man': 'Mega Man (character)',
  'ryu': 'Ryu (Street Fighter)',
  'chun li': 'Chun-Li',
  'scorpion': 'Scorpion (Mortal Kombat)',
  'sub zero': 'Sub-Zero (Mortal Kombat)',
  'crash': 'Crash Bandicoot (character)',
  'crash bandicoot': 'Crash Bandicoot (character)',
  'kirby': 'Kirby (character)',
  'donkey kong': 'Donkey Kong (character)',
  'master chief': 'Master Chief (Halo)',
  'lara croft': 'Lara Croft',
  'cj': 'Carl Johnson (Grand Theft Auto)',
  'cj (gta)': 'Carl Johnson (Grand Theft Auto)',
  'leon kennedy': 'Leon S. Kennedy',
  'sans': 'Sans (Undertale)',
  'cuphead': 'Cuphead (character)',

  // Movies & 3D Animation
  'shrek': 'Shrek (character)',
  'burro': 'Donkey (Shrek)',
  'burro (shrek)': 'Donkey (Shrek)',
  'gato de botas': 'Puss in Boots (Shrek)',
  'mcqueen': 'Lightning McQueen',
  'relampago mcqueen': 'Lightning McQueen',
  'woody': 'Sheriff Woody',
  'buzz': 'Buzz Lightyear',
  'buzz lightyear': 'Buzz Lightyear',
  'stitch': 'Stitch (Lilo & Stitch)',
  'simba': 'Simba',
  'elsa': 'Elsa (Frozen)',
  'po': 'Po (Kung Fu Panda)',
  'po (kung fu panda)': 'Po (Kung Fu Panda)',
  'kung fu panda': 'Po (Kung Fu Panda)',
  'banguela': 'Toothless (How to Train Your Dragon)',
  'minion': 'Minions (Despicable Me)',
  'minions': 'Minions (Despicable Me)',
  'darth vader': 'Darth Vader',
  'yoda': 'Yoda',
  'luke skywalker': 'Luke Skywalker',
  'harry potter': 'Harry Potter (character)',
  'jack sparrow': 'Jack Sparrow',
  'godzilla': 'Godzilla',
  'king kong': 'King Kong',
  'optimus prime': 'Optimus Prime',
  'bumblebee': 'Bumblebee (Transformers)',

  // Heroes & Villains
  'homem aranha': 'Spider-Man',
  'spider man': 'Spider-Man',
  'homem de ferro': 'Iron Man',
  'iron man': 'Iron Man',
  'capitao america': 'Captain America',
  'thor': 'Thor (Marvel Comics)',
  'hulk': 'Hulk',
  'wolverine': 'Wolverine (character)',
  'deadpool': 'Deadpool',
  'venom': 'Venom (character)',
  'thanos': 'Thanos',
  'pantera negra': 'Black Panther (character)',
  'batman': 'Batman',
  'superman': 'Superman',
  'flash': 'Flash (DC Comics character)',
  'mulher maravilha': 'Wonder Woman',
  'coringa': 'Joker (character)',
  'arlequina': 'Harley Quinn',
  'invencivel': 'Invincible (character)',
  'omni man': 'Omni-Man',

  // Anime
  'goku': 'Goku',
  'son goku': 'Goku',
  'vegeta': 'Vegeta',
  'freeza': 'Frieza',
  'broly': 'Broly',
  'gohan': 'Gohan',
  'naruto': 'Naruto Uzumaki',
  'sasuke': 'Sasuke Uchiha',
  'kakashi': 'Kakashi Hatake',
  'itachi': 'Itachi Uchiha',
  'luffy': 'Monkey D. Luffy',
  'zoro': 'Roronoa Zoro',
  'sanji': 'Sanji (One Piece)',
  'saitama': 'Saitama (One-Punch Man)',
  'gojo': 'Satoru Gojo',
  'gojo satoru': 'Satoru Gojo',
  'sukuna': 'Ryomen Sukuna',
  'tanjiro': 'Tanjiro Kamado',
  'nezuko': 'Nezuko Kamado',
  'ichigo': 'Ichigo Kurosaki',
  'eren': 'Eren Yeager',
  'eren yeager': 'Eren Yeager',
  'levi': 'Levi Ackerman',
  'levi ackerman': 'Levi Ackerman',
  'deku': 'Izuku Midoriya',
  'deku (midoriya)': 'Izuku Midoriya',
  'midoriya': 'Izuku Midoriya',
  'gon': 'Gon Freecss',
  'gon freecss': 'Gon Freecss',
  'killua': 'Killua Zoldyck',
  'light yagami': 'Light Yagami',
  'jotaro': 'Jotaro Kujo',
  'jotaro kujo': 'Jotaro Kujo',
  'ash': 'Ash Ketchum',
  'ash ketchum': 'Ash Ketchum',
};

/**
 * Exact Pokémon Official HD Artwork IDs (PokeAPI GitHub CDN, 100% CORS).
 */
const POKEMON_IDS: Record<string, number> = {
  bulbasaur: 1,
  charmander: 4,
  charizard: 6,
  squirtle: 7,
  blastoise: 9,
  pikachu: 25,
  raichu: 26,
  jigglypuff: 39,
  meowth: 52,
  psyduck: 54,
  machamp: 68,
  gengar: 94,
  eevee: 133,
  snorlax: 143,
  dragonite: 149,
  mewtwo: 150,
  mew: 151,
  lugia: 249,
  rayquaza: 384,
  lucario: 448,
  greninja: 658,
};

/**
 * Verified canonical Superhero portraits (jsDelivr CDN, 100% CORS).
 * Exact full-key lookup ONLY — zero substring matching so "goku" or "bob esponja" NEVER match 1-letter heroes!
 */
const EXACT_HERO_SLUGS: Record<string, { title: string; slug: string }> = {
  'homem aranha': { title: 'Spider-Man', slug: '620-spider-man.jpg' },
  'spider man': { title: 'Spider-Man', slug: '620-spider-man.jpg' },
  'spiderman': { title: 'Spider-Man', slug: '620-spider-man.jpg' },
  'batman': { title: 'Batman', slug: '70-batman.jpg' },
  'homem de ferro': { title: 'Iron Man', slug: '346-iron-man.jpg' },
  'iron man': { title: 'Iron Man', slug: '346-iron-man.jpg' },
  'superman': { title: 'Superman', slug: '644-superman.jpg' },
  'deadpool': { title: 'Deadpool', slug: '213-deadpool.jpg' },
  'wolverine': { title: 'Wolverine', slug: '717-wolverine.jpg' },
  'hulk': { title: 'Hulk', slug: '332-hulk.jpg' },
  'thor': { title: 'Thor', slug: '659-thor.jpg' },
  'capitao america': { title: 'Captain America', slug: '149-captain-america.jpg' },
  'captain america': { title: 'Captain America', slug: '149-captain-america.jpg' },
  'mulher maravilha': { title: 'Wonder Woman', slug: '720-wonder-woman.jpg' },
  'wonder woman': { title: 'Wonder Woman', slug: '720-wonder-woman.jpg' },
  'flash': { title: 'The Flash', slug: '265-flash-ii.jpg' },
  'the flash': { title: 'The Flash', slug: '265-flash-ii.jpg' },
  'coringa': { title: 'Joker', slug: '370-joker.jpg' },
  'joker': { title: 'Joker', slug: '370-joker.jpg' },
  'arlequina': { title: 'Harley Quinn', slug: '309-harley-quinn.jpg' },
  'harley quinn': { title: 'Harley Quinn', slug: '309-harley-quinn.jpg' },
  'venom': { title: 'Venom', slug: '687-venom.jpg' },
  'thanos': { title: 'Thanos', slug: '655-thanos.jpg' },
  'pantera negra': { title: 'Black Panther', slug: '106-black-panther.jpg' },
  'black panther': { title: 'Black Panther', slug: '106-black-panther.jpg' },
  'doutor estranho': { title: 'Doctor Strange', slug: '226-doctor-strange.jpg' },
  'doctor strange': { title: 'Doctor Strange', slug: '226-doctor-strange.jpg' },
  'darth vader': { title: 'Darth Vader', slug: '208-darth-vader.jpg' },
  'yoda': { title: 'Yoda', slug: '729-yoda.jpg' },
  'luke skywalker': { title: 'Luke Skywalker', slug: '418-luke-skywalker.jpg' },
  'godzilla': { title: 'Godzilla', slug: '287-godzilla.jpg' },
  'king kong': { title: 'King Kong', slug: '391-king-kong.jpg' },
  'optimus prime': { title: 'Optimus Prime', slug: '502-optimus-prime.jpg' },
  'bumblebee': { title: 'Bumblebee', slug: '140-bumblebee.jpg' },
  'kratos': { title: 'Kratos', slug: '396-kratos.jpg' },
  'master chief': { title: 'Master Chief', slug: '437-master-chief.jpg' },
  'lara croft': { title: 'Lara Croft', slug: '401-lara-croft.jpg' },
};

/**
 * Exact MyAnimeList (Jikan v4) character queries for anime characters.
 */
const EXACT_ANIME_QUERY: Record<string, string> = {
  goku: 'Son Goku',
  'son goku': 'Son Goku',
  vegeta: 'Vegeta',
  freeza: 'Frieza',
  frieza: 'Frieza',
  broly: 'Broly',
  gohan: 'Son Gohan',
  piccolo: 'Piccolo',
  naruto: 'Naruto Uzumaki',
  'naruto uzumaki': 'Naruto Uzumaki',
  sasuke: 'Sasuke Uchiha',
  'sasuke uchiha': 'Sasuke Uchiha',
  kakashi: 'Kakashi Hatake',
  itachi: 'Itachi Uchiha',
  madara: 'Madara Uchiha',
  luffy: 'Monkey D. Luffy',
  'monkey d. luffy': 'Monkey D. Luffy',
  zoro: 'Roronoa Zoro',
  'roronoa zoro': 'Roronoa Zoro',
  sanji: 'Sanji',
  saitama: 'Saitama',
  gojo: 'Satoru Gojo',
  'gojo satoru': 'Satoru Gojo',
  'satoru gojo': 'Satoru Gojo',
  sukuna: 'Ryomen Sukuna',
  tanjiro: 'Tanjiro Kamado',
  'tanjiro kamado': 'Tanjiro Kamado',
  nezuko: 'Nezuko Kamado',
  zenitsu: 'Zenitsu Agatsuma',
  ichigo: 'Ichigo Kurosaki',
  eren: 'Eren Yeager',
  'eren yeager': 'Eren Yeager',
  levi: 'Levi',
  'levi ackerman': 'Levi',
  deku: 'Izuku Midoriya',
  'deku (midoriya)': 'Izuku Midoriya',
  midoriya: 'Izuku Midoriya',
  bakugo: 'Katsuki Bakugou',
  gon: 'Gon Freecss',
  'gon freecss': 'Gon Freecss',
  killua: 'Killua Zoldyck',
  'light yagami': 'Light Yagami',
  jotaro: 'Jotaro Kujo',
  'jotaro kujo': 'Jotaro Kujo',
  dio: 'Dio Brando',
  'ash ketchum': 'Satoshi',
};

export function resolveEnglishQuery(raw: string): string {
  const norm = normalizeKey(raw);
  if (EXACT_PT_EN_MAP[norm]) return EXACT_PT_EN_MAP[norm];
  const catalogHit = CHARACTER_CATALOG.find((c) => normalizeKey(c.name) === norm);
  if (catalogHit?.wikiEn) return catalogHit.wikiEn;
  return raw.trim();
}

function isLogoOrBadFilename(url: string): boolean {
  const lower = url.toLowerCase();
  return (
    lower.includes('logo') ||
    lower.includes('wordmark') ||
    lower.includes('title_card') ||
    lower.includes('symbol') ||
    lower.includes('emblem') ||
    lower.includes('flag_of') ||
    lower.includes('commons-logo') ||
    lower.includes('question_book') ||
    lower.includes('disambig') ||
    lower.endsWith('.svg')
  );
}

function unwrapProxyUrl(url: string): string {
  try {
    if (url.includes('wsrv.nl/?url=') || url.includes('images.weserv.nl/?url=')) {
      const parsed = new URL(url);
      const inner = parsed.searchParams.get('url');
      if (inner) return inner;
    }
  } catch {
    // ignore
  }
  return url;
}

/**
 * Preserves aspect ratio AND PNG alpha transparency (`output=png`) so character cutouts
 * (Mario, Sonic, SpongeBob, Mickey, McQueen, Pikachu) never turn solid black!
 */
function withCorsProxy(url: string, host = 'https://wsrv.nl'): string {
  if (!url || url.startsWith('data:') || url.startsWith('blob:')) return url;
  const raw = unwrapProxyUrl(url);
  return `${host}/?url=${encodeURIComponent(raw)}&w=420&output=png`;
}

function tryLoadImageElement(src: string, useCors: boolean): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    if (useCors && !src.startsWith('data:') && !src.startsWith('blob:')) {
      img.crossOrigin = 'anonymous';
    }
    const timer = window.setTimeout(() => {
      reject(new Error('Image timeout'));
    }, 8500);
    img.onload = () => {
      window.clearTimeout(timer);
      if (img.naturalWidth > 8 && img.naturalHeight > 8) resolve(img);
      else reject(new Error('Empty image'));
    };
    img.onerror = () => {
      window.clearTimeout(timer);
      reject(new Error('Failed to load image'));
    };
    img.src = src;
  });
}

/**
 * Smart portrait framing:
 * - Transparent cutout PNGs (Mario, Sonic, SpongeBob, Pikachu, McQueen) are cleanly framed
 *   over a crisp `#F8FAFC` sticker white backdrop so ears, hats, spikes, and wheels never clip or turn black!
 * - Opaque rectangular portraits (MyAnimeList anime art, Marvel/DC comic portraits) get a
 *   top-biased cover crop directly onto the character's head & face!
 */
function drawFramedPortraitToCanvas(img: HTMLImageElement, size = 256): HTMLCanvasElement | null {
  const sw = img.naturalWidth;
  const sh = img.naturalHeight;

  // Inspect corners on a tiny probe canvas to detect transparent cutout PNGs
  const probe = document.createElement('canvas');
  probe.width = 16;
  probe.height = 16;
  const pctx = probe.getContext('2d');
  let hasTransparentBg = false;
  if (pctx) {
    pctx.drawImage(img, 0, 0, 16, 16);
    const data = pctx.getImageData(0, 0, 16, 16).data; // also verifies CORS untainted!
    const tlAlpha = data[3];
    const trAlpha = data[15 * 4 + 3];
    hasTransparentBg = tlAlpha < 40 || trAlpha < 40;
  }

  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;

  // Crisp bright sticker backdrop so dark outlines/hair/ears pop cleanly inside every marble!
  ctx.fillStyle = '#F8FAFC';
  ctx.fillRect(0, 0, size, size);

  if (hasTransparentBg) {
    if (sh > sw * 1.38) {
      // Tall standing cutout (Goku, Luigi, Woody): frame upper 72% (head & chest) cleanly
      const cropH = Math.max(sw, Math.round(sh * 0.72));
      const scale = (size * 0.90) / Math.max(sw, cropH);
      const dw = sw * scale;
      const dh = cropH * scale;
      const dx = (size - dw) * 0.5;
      const dy = (size - dh) * 0.5;
      ctx.drawImage(img, 0, 0, sw, cropH, dx, dy, dw, dh);
    } else {
      // Wide/square character cutout (McQueen, Pikachu, SpongeBob, Sonic, Mickey): contain cleanly!
      const scale = (size * 0.88) / Math.max(sw, sh);
      const dw = sw * scale;
      const dh = sh * scale;
      const dx = (size - dw) * 0.5;
      const dy = (size - dh) * 0.5;
      ctx.drawImage(img, dx, dy, dw, dh);
    }
  } else {
    // Opaque rectangular portrait (Anime / Superhero comic art): top-biased cover crop onto face!
    const scale = Math.max(size / sw, size / sh);
    const dw = sw * scale;
    const dh = sh * scale;
    const dx = (size - dw) * 0.5;
    const dy = sh > sw * 1.08 ? (size - dh) * 0.08 : (size - dh) * 0.5;
    ctx.drawImage(img, dx, dy, dw, dh);
  }

  // Final untainted verification
  ctx.getImageData(0, 0, 1, 1);
  return canvas;
}

export async function getCorsSafeAvatarCanvas(url?: string): Promise<HTMLCanvasElement | null> {
  if (!url) return null;
  const cached = cleanCanvasCache.get(url);
  if (cached) return cached;

  const inflight = inflightCanvasLoads.get(url);
  if (inflight) return inflight;

  const task = (async (): Promise<HTMLCanvasElement | null> => {
    const raw = unwrapProxyUrl(url);
    const candidates =
      url.startsWith('data:') || url.startsWith('blob:')
        ? [url]
        : Array.from(
            new Set([
              raw,
              withCorsProxy(raw, 'https://wsrv.nl'),
              withCorsProxy(raw, 'https://images.weserv.nl'),
            ])
          );

    for (const candidate of candidates) {
      try {
        const img = await tryLoadImageElement(candidate, true);
        const canvas = drawFramedPortraitToCanvas(img, 256);
        if (!canvas) continue;
        cleanCanvasCache.set(url, canvas);
        cleanCanvasCache.set(raw, canvas);
        return canvas;
      } catch {
        // Try next mirror
      }
    }
    return null;
  })();

  inflightCanvasLoads.set(url, task);
  try {
    return await task;
  } finally {
    inflightCanvasLoads.delete(url);
  }
}

export function getCachedAvatarCanvasSync(url?: string): HTMLCanvasElement | null {
  if (!url) return null;
  const hit = cleanCanvasCache.get(url) || cleanCanvasCache.get(unwrapProxyUrl(url));
  if (hit) return hit;
  void getCorsSafeAvatarCanvas(url);
  return null;
}

async function fetchJsonWithTimeout(url: string, timeoutMs = 6500): Promise<any> {
  const controller = new AbortController();
  const id = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    window.clearTimeout(id);
  }
}

function getExactCdnPortraits(rawQuery: string): OnlineImageItem[] {
  const results: OnlineImageItem[] = [];
  const norm = normalizeKey(rawQuery);
  const normNoParens = normalizeKey(rawQuery.replace(/\s*\(.*?\)\s*/g, ''));

  // 1. Exact Pokémon Official Artwork (GitHub CDN, 100% CORS)
  const pokeId = POKEMON_IDS[norm] || POKEMON_IDS[normNoParens];
  if (pokeId) {
    const art = `https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/other/official-artwork/${pokeId}.png`;
    results.push({
      id: `poke_${pokeId}`,
      title: rawQuery.toUpperCase(),
      source: 'Anime/Games',
      thumbUrl: art,
      fullUrl: art,
    });
  }

  // 2. Exact Canonical Superhero Portrait (jsDelivr CDN, 100% CORS — zero fuzzy matching!)
  const hero = EXACT_HERO_SLUGS[norm] || EXACT_HERO_SLUGS[normNoParens];
  if (hero) {
    const img = `https://cdn.jsdelivr.net/gh/akabab/superhero-api@0.3.0/api/images/md/${hero.slug}`;
    results.push({
      id: `hero_${hero.slug}`,
      title: hero.title,
      source: 'Heróis/Filmes',
      thumbUrl: img,
      fullUrl: img,
    });
  }

  return results;
}

async function searchWikipediaTitle(title: string, lang: 'en' | 'pt'): Promise<string | null> {
  if (!title) return null;
  try {
    const endpoint =
      `https://${lang}.wikipedia.org/w/api.php?action=query&redirects=1` +
      `&titles=${encodeURIComponent(title)}` +
      `&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 5500);
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      for (const p of pages) {
        const src = p?.thumbnail?.source;
        if (typeof src === 'string' && src.startsWith('https://') && !isLogoOrBadFilename(src)) {
          return withCorsProxy(src);
        }
      }
    }
  } catch {
    // ignore
  }
  return null;
}

function jikanNameMatches(returnedName: string, expectedQuery: string): boolean {
  const retNorm = normalizeKey(returnedName);
  const tokens = normalizeKey(expectedQuery)
    .split(' ')
    .filter((t) => t.length >= 3);
  if (tokens.length === 0) return true;
  return tokens.some((tok) => retNorm.includes(tok));
}

async function searchJikanPortrait(query: string, requireTokenMatch = false): Promise<OnlineImageItem[]> {
  try {
    const url = `https://api.jikan.moe/v4/characters?q=${encodeURIComponent(query)}&limit=8&order_by=favorites&sort=desc`;
    const data = await fetchJsonWithTimeout(url, 6000);
    const items: OnlineImageItem[] = [];
    if (Array.isArray(data?.data)) {
      for (const row of data.data) {
        const name = String(row?.name || '');
        if (requireTokenMatch && !jikanNameMatches(name, query)) continue;
        const img = row?.images?.jpg?.image_url || row?.images?.webp?.image_url;
        if (typeof img === 'string' && img.startsWith('https://') && !img.includes('questionmark')) {
          const proxied = withCorsProxy(img);
          items.push({
            id: `jikan_${row.mal_id}`,
            title: name || query,
            source: 'Anime/Games',
            thumbUrl: proxied,
            fullUrl: proxied,
          });
        }
      }
    }
    return items;
  } catch {
    return [];
  }
}

async function searchWikiGenerator(query: string, lang: 'pt' | 'en'): Promise<OnlineImageItem[]> {
  try {
    const endpoint =
      `https://${lang}.wikipedia.org/w/api.php?action=query` +
      `&generator=search&gsrnamespace=0&gsrlimit=10&gsrsearch=${encodeURIComponent(query)}` +
      `&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 6000);
    const items: OnlineImageItem[] = [];
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      // Sort by search index so most relevant character page comes first!
      const sorted = [...pages].sort((a, b) => (a?.index ?? 99) - (b?.index ?? 99));
      for (const p of sorted) {
        const src = p?.thumbnail?.source;
        if (typeof src === 'string' && src.startsWith('https://') && !isLogoOrBadFilename(src)) {
          const proxied = withCorsProxy(src);
          items.push({
            id: `wiki_${lang}_${p.pageid}`,
            title: p.title || query,
            source: 'Wikipedia',
            thumbUrl: proxied,
            fullUrl: proxied,
          });
        }
      }
    }
    return items;
  } catch {
    return [];
  }
}

async function searchWikimediaCommons(query: string): Promise<OnlineImageItem[]> {
  try {
    const endpoint =
      `https://commons.wikimedia.org/w/api.php?action=query` +
      `&generator=search&gsrnamespace=6&gsrlimit=14&gsrsearch=${encodeURIComponent(query)}` +
      `&prop=imageinfo&iiprop=url|mime&iiurlwidth=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 6500);
    const items: OnlineImageItem[] = [];
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      for (const p of pages) {
        const info = p?.imageinfo?.[0];
        if (!info) continue;
        const mime = String(info.mime || '');
        if (!['image/png', 'image/jpeg', 'image/webp'].includes(mime)) continue;
        const thumb = info.thumburl || info.url;
        if (typeof thumb === 'string' && thumb.startsWith('https://') && !isLogoOrBadFilename(thumb)) {
          const proxied = withCorsProxy(thumb);
          items.push({
            id: `commons_${p.pageid}`,
            title: String(p.title || query).replace(/^File:/i, '').replace(/\.[a-z0-9]+$/i, ''),
            source: 'Commons',
            thumbUrl: proxied,
            fullUrl: proxied,
          });
        }
      }
    }
    return items;
  } catch {
    return [];
  }
}

/**
 * Interactive multi-source search inside the Character Editor modal,
 * ordered strictly from most accurate character portraits to broader sources!
 */
export async function searchCharacterImagesOnline(query: string): Promise<OnlineImageItem[]> {
  const clean = query.trim();
  if (!clean) return [];
  const norm = normalizeKey(clean);
  const enQuery = resolveEnglishQuery(clean);
  const animeQuery = EXACT_ANIME_QUERY[norm] || enQuery;

  const exactCdn = getExactCdnPortraits(clean);

  const [exactWikiEn, wikiEn, jikan, wikiPt, commons] = await Promise.all([
    searchWikipediaTitle(enQuery, 'en'),
    searchWikiGenerator(`${enQuery} character`, 'en'),
    searchJikanPortrait(animeQuery, false),
    searchWikiGenerator(`${clean} personagem`, 'pt'),
    searchWikimediaCommons(enQuery),
  ]);

  const merged = new Map<string, OnlineImageItem>();
  for (const item of exactCdn) {
    merged.set(unwrapProxyUrl(item.thumbUrl), item);
  }
  if (exactWikiEn) {
    merged.set(unwrapProxyUrl(exactWikiEn), {
      id: `wiki_exact_${norm}`,
      title: enQuery,
      source: 'Wikipedia',
      thumbUrl: exactWikiEn,
      fullUrl: exactWikiEn,
    });
  }
  for (const list of [jikan, wikiEn, wikiPt, commons]) {
    for (const item of list) {
      const dedupKey = unwrapProxyUrl(item.thumbUrl);
      if (!merged.has(dedupKey)) {
        merged.set(dedupKey, item);
      }
    }
  }
  return Array.from(merged.values()).slice(0, 48);
}

/**
 * Precision-first automatic character portrait resolver:
 * 1. Matches typed names against CHARACTER_CATALOG so strings get curated metadata.
 * 2. Exact Pokémon Official Artwork CDN & Verified Canonical Superhero Slugs (zero substring false positives!).
 * 3. Token-verified MyAnimeList (Jikan v4) official anime character portraits.
 * 4. Disambiguated English & Portuguese Wikipedia infobox character portraits (`pilicense=any`, logos filtered out).
 * 5. Targeted Wikipedia `(character)` search fallback.
 */
export async function resolveCharacterPortrait(
  presetOrName: CharacterPreset | string
): Promise<string | undefined> {
  const rawName = typeof presetOrName === 'string' ? presetOrName.trim() : presetOrName.name.trim();
  if (!rawName) return undefined;

  const norm = normalizeKey(rawName);
  if (portraitUrlCache.has(norm)) return portraitUrlCache.get(norm);

  // Match string names against CHARACTER_CATALOG so default racers & bulk imports get exact metadata!
  const preset: CharacterPreset | undefined =
    typeof presetOrName !== 'string'
      ? presetOrName
      : CHARACTER_CATALOG.find((c) => normalizeKey(c.name) === norm);

  // 1. Exact Official Pokémon Artwork or Verified Canonical Superhero CDN
  const exactCdn = getExactCdnPortraits(rawName);
  for (const hit of exactCdn) {
    if (await getCorsSafeAvatarCanvas(hit.fullUrl)) {
      portraitUrlCache.set(norm, hit.fullUrl);
      return hit.fullUrl;
    }
  }

  // 2. Official Anime Character Portrait via Jikan v4 (token-verified!)
  const animeQuery =
    EXACT_ANIME_QUERY[norm] ||
    (preset?.category === 'animes' ? preset.searchHint || preset.wikiEn || preset.name : undefined);
  if (animeQuery) {
    const jikanHits = await searchJikanPortrait(animeQuery, true);
    for (const hit of jikanHits.slice(0, 2)) {
      if (await getCorsSafeAvatarCanvas(hit.fullUrl)) {
        portraitUrlCache.set(norm, hit.fullUrl);
        return hit.fullUrl;
      }
    }
  }

  // 3. Exact Disambiguated English Wikipedia Character Infobox (`pilicense=any`, logos rejected!)
  const wikiEnTitle = preset?.wikiEn || EXACT_PT_EN_MAP[norm] || resolveEnglishQuery(rawName);
  const enExactImg = await searchWikipediaTitle(wikiEnTitle, 'en');
  if (enExactImg && (await getCorsSafeAvatarCanvas(enExactImg))) {
    portraitUrlCache.set(norm, enExactImg);
    return enExactImg;
  }

  // Also try `<Name> (character)` on English Wikipedia if not already suffixed
  if (!wikiEnTitle.includes('(')) {
    const enCharImg = await searchWikipediaTitle(`${wikiEnTitle} (character)`, 'en');
    if (enCharImg && (await getCorsSafeAvatarCanvas(enCharImg))) {
      portraitUrlCache.set(norm, enCharImg);
      return enCharImg;
    }
  }

  // 4. Exact Portuguese Wikipedia Character Infobox (great for Chaves, Turma da Mônica, etc.)
  const wikiPtTitle = preset?.wikiPt || `${rawName} (personagem)`;
  const ptExactImg = await searchWikipediaTitle(wikiPtTitle, 'pt');
  if (ptExactImg && (await getCorsSafeAvatarCanvas(ptExactImg))) {
    portraitUrlCache.set(norm, ptExactImg);
    return ptExactImg;
  }

  // 5. Targeted Wikipedia Character Search + Token-Verified Jikan fallback for unknown custom characters
  const [wikiSearchEn, jikanFallback, wikiSearchPt] = await Promise.all([
    searchWikiGenerator(`${wikiEnTitle} character`, 'en'),
    searchJikanPortrait(rawName, true),
    searchWikiGenerator(`${rawName} personagem`, 'pt'),
  ]);

  for (const cand of [...wikiSearchEn.slice(0, 2), ...jikanFallback.slice(0, 2), ...wikiSearchPt.slice(0, 2)]) {
    if (await getCorsSafeAvatarCanvas(cand.fullUrl)) {
      portraitUrlCache.set(norm, cand.fullUrl);
      return cand.fullUrl;
    }
  }

  return undefined;
}

export function readFileAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') resolve(reader.result);
      else reject(new Error('Falha na leitura da imagem'));
    };
    reader.onerror = () => reject(new Error('Arquivo inválido'));
    reader.readAsDataURL(file);
  });
}
