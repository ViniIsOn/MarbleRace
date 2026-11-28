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

const PT_EN_MAP: Record<string, string> = {
  'bob esponja': 'SpongeBob SquarePants',
  'homem-aranha': 'Spider-Man',
  'homem aranha': 'Spider-Man',
  'homem de ferro': 'Iron Man',
  'capitão américa': 'Captain America',
  'capitao america': 'Captain America',
  'relâmpago mcqueen': 'Lightning McQueen',
  'relampago mcqueen': 'Lightning McQueen',
  mcqueen: 'Lightning McQueen',
  'pica-pau': 'Woody Woodpecker',
  'pica pau': 'Woody Woodpecker',
  chaves: 'El Chavo del Ocho',
  pernalonga: 'Bugs Bunny',
  patolino: 'Daffy Duck',
  coringa: 'Joker (character)',
  arlequina: 'Harley Quinn',
  'pantera negra': 'Black Panther (character)',
  'mulher-maravilha': 'Wonder Woman',
  gumball: 'Gumball Watterson',
  finn: 'Finn the Human',
  jake: 'Jake the Dog',
  patrick: 'Patrick Star',
  'patrick estrela': 'Patrick Star',
  'lula molusco': 'Squidward Tentacles',
  banguela: 'Toothless (How to Train Your Dragon)',
  shrek: 'Shrek (character)',
  sonic: 'Sonic the Hedgehog (character)',
  mario: 'Mario',
  luigi: 'Luigi',
  bowser: 'Bowser',
  mickey: 'Mickey Mouse',
  goku: 'Goku',
  vegeta: 'Vegeta',
  naruto: 'Naruto Uzumaki',
  sasuke: 'Sasuke Uchiha',
  luffy: 'Monkey D. Luffy',
  zoro: 'Roronoa Zoro',
  gojo: 'Satoru Gojo',
  tanjiro: 'Tanjiro Kamado',
  pikachu: 'Pikachu',
  charizard: 'Charizard',
  mewtwo: 'Mewtwo',
};

const POKEMON_IDS: Record<string, number> = {
  pikachu: 25,
  charizard: 6,
  mewtwo: 150,
  lucario: 448,
  greninja: 658,
  gengar: 94,
  eevee: 133,
  snorlax: 143,
  bulbasaur: 1,
  squirtle: 7,
  charmander: 4,
};

interface SuperheroEntry {
  id: number;
  name: string;
  images?: { md?: string; lg?: string; sm?: string };
}

let superheroCachePromise: Promise<SuperheroEntry[]> | null = null;

function loadSuperheroCatalog(): Promise<SuperheroEntry[]> {
  if (!superheroCachePromise) {
    superheroCachePromise = fetch(
      'https://cdn.jsdelivr.net/gh/akabab/superhero-api@0.3.0/api/all.json'
    )
      .then((r) => (r.ok ? r.json() : []))
      .catch(() => []);
  }
  return superheroCachePromise;
}

export function resolveEnglishQuery(raw: string): string {
  const key = raw.trim().toLowerCase();
  return PT_EN_MAP[key] || raw.trim();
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

function withCorsProxy(url: string, host = 'https://wsrv.nl'): string {
  if (!url || url.startsWith('data:') || url.startsWith('blob:')) return url;
  const raw = unwrapProxyUrl(url);
  return `${host}/?url=${encodeURIComponent(raw)}&w=384&h=384&fit=cover&output=jpg`;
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
      if (img.naturalWidth > 0 && img.naturalHeight > 0) resolve(img);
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
 * Converts any URL or dataURI into a verified, untainted HTMLCanvasElement (256x256)
 * with triple fallback (Direct -> wsrv.nl -> images.weserv.nl) so portraits ALWAYS appear!
 */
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
              withCorsProxy(raw, 'https://wsrv.nl'),
              withCorsProxy(raw, 'https://images.weserv.nl'),
              raw,
            ])
          );

    for (const candidate of candidates) {
      try {
        const img = await tryLoadImageElement(candidate, true);
        const canvas = document.createElement('canvas');
        const size = 256;
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext('2d');
        if (!ctx) continue;

        const sw = img.naturalWidth;
        const sh = img.naturalHeight;
        const scale = Math.max(size / sw, size / sh);
        const dw = sw * scale;
        const dh = sh * scale;
        const dx = (size - dw) * 0.5;
        const dy = sh > sw * 1.18 ? (size - dh) * 0.2 : (size - dh) * 0.5;
        ctx.drawImage(img, dx, dy, dw, dh);

        // Verify canvas is untainted
        ctx.getImageData(0, 0, 1, 1);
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

async function searchSuperheroAndPokemon(query: string): Promise<OnlineImageItem[]> {
  const results: OnlineImageItem[] = [];
  const lower = query.trim().toLowerCase();
  const enLower = resolveEnglishQuery(query).toLowerCase();

  // Official Pokémon HD Artwork (GitHub CDN, 100% CORS)
  for (const [pkName, pkId] of Object.entries(POKEMON_IDS)) {
    if (lower.includes(pkName) || enLower.includes(pkName)) {
      const art = `https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/other/official-artwork/${pkId}.png`;
      results.push({
        id: `poke_${pkId}`,
        title: pkName.toUpperCase(),
        source: 'Anime/Games',
        thumbUrl: art,
        fullUrl: art,
      });
    }
  }

  // Akabab Superhero & Pop-Culture Catalog (jsDelivr CDN, 100% CORS)
  try {
    const all = await loadSuperheroCatalog();
    const cleanEn = enLower.replace(/\s*\(.*?\)\s*/g, '').trim();
    for (const hero of all) {
      const hName = hero.name.toLowerCase();
      if (hName === cleanEn || hName.includes(cleanEn) || cleanEn.includes(hName)) {
        const img = hero.images?.md || hero.images?.lg;
        if (img) {
          results.push({
            id: `hero_${hero.id}`,
            title: hero.name,
            source: 'Heróis/Filmes',
            thumbUrl: img,
            fullUrl: img,
          });
        }
        if (results.length >= 8) break;
      }
    }
  } catch {
    // ignore
  }
  return results;
}

async function searchWikipediaTitle(title: string, lang: 'en' | 'pt'): Promise<string | null> {
  try {
    // CRITICAL: pilicense=any unlocks fair-use official character infobox portraits!
    const endpoint =
      `https://${lang}.wikipedia.org/w/api.php?action=query&redirects=1` +
      `&titles=${encodeURIComponent(title)}` +
      `&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 5500);
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      for (const p of pages) {
        const src = p?.thumbnail?.source;
        if (typeof src === 'string' && src.startsWith('https://')) {
          return withCorsProxy(src);
        }
      }
    }
  } catch {
    // ignore
  }
  return null;
}

async function searchJikanPortrait(query: string): Promise<OnlineImageItem[]> {
  try {
    const url = `https://api.jikan.moe/v4/characters?q=${encodeURIComponent(query)}&limit=10&order_by=favorites&sort=desc`;
    const data = await fetchJsonWithTimeout(url, 6000);
    const items: OnlineImageItem[] = [];
    if (Array.isArray(data?.data)) {
      for (const row of data.data) {
        const img = row?.images?.jpg?.image_url || row?.images?.webp?.image_url;
        if (typeof img === 'string' && img.startsWith('https://') && !img.includes('questionmark')) {
          const proxied = withCorsProxy(img);
          items.push({
            id: `jikan_${row.mal_id}`,
            title: row.name || query,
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
    // CRITICAL: pilicense=any + standard 500px step size!
    const endpoint =
      `https://${lang}.wikipedia.org/w/api.php?action=query` +
      `&generator=search&gsrnamespace=0&gsrlimit=12&gsrsearch=${encodeURIComponent(query)}` +
      `&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 6000);
    const items: OnlineImageItem[] = [];
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      for (const p of pages) {
        const src = p?.thumbnail?.source;
        if (typeof src === 'string' && src.startsWith('https://')) {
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
      `&generator=search&gsrnamespace=6&gsrlimit=18&gsrsearch=${encodeURIComponent(query)}` +
      `&prop=imageinfo&iiprop=url|mime&iiurlwidth=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 6500);
    const items: OnlineImageItem[] = [];
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      for (const p of pages) {
        const info = p?.imageinfo?.[0];
        if (!info) continue;
        const mime = String(info.mime || '');
        if (!['image/png', 'image/jpeg', 'image/webp', 'image/gif'].includes(mime)) continue;
        const thumb = info.thumburl || info.url;
        if (typeof thumb === 'string' && thumb.startsWith('https://')) {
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

async function searchTvMaze(query: string): Promise<OnlineImageItem[]> {
  const results: OnlineImageItem[] = [];
  try {
    const tvData = await fetchJsonWithTimeout(
      `https://api.tvmaze.com/search/shows?q=${encodeURIComponent(query)}`,
      5000
    );
    if (Array.isArray(tvData)) {
      for (const entry of tvData.slice(0, 6)) {
        const img = entry?.show?.image?.original || entry?.show?.image?.medium;
        if (typeof img === 'string' && img.startsWith('https://')) {
          const proxied = withCorsProxy(img);
          results.push({
            id: `tv_${entry.show.id}`,
            title: entry.show.name || query,
            source: 'Cinema/TV',
            thumbUrl: proxied,
            fullUrl: proxied,
          });
        }
      }
    }
  } catch {
    // ignore
  }
  return results;
}

/**
 * Full multi-source search inside the app so users can find character pictures
 * from cartoons, games, movies, heroes, and anime without leaving the studio.
 */
export async function searchCharacterImagesOnline(query: string): Promise<OnlineImageItem[]> {
  const clean = query.trim();
  if (!clean) return [];
  const enQuery = resolveEnglishQuery(clean);

  const [heroPoke, wikiEn, jikan, wikiPt, tv, commons] = await Promise.all([
    searchSuperheroAndPokemon(clean),
    searchWikiGenerator(enQuery, 'en'),
    searchJikanPortrait(enQuery),
    searchWikiGenerator(clean, 'pt'),
    searchTvMaze(enQuery),
    searchWikimediaCommons(enQuery),
  ]);

  const merged = new Map<string, OnlineImageItem>();
  for (const list of [heroPoke, wikiEn, jikan, wikiPt, tv, commons]) {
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
 * Automatically resolves and pixel-verifies a portrait URL for a raffled preset or typed character name!
 */
export async function resolveCharacterPortrait(
  presetOrName: CharacterPreset | string
): Promise<string | undefined> {
  const key =
    typeof presetOrName === 'string'
      ? presetOrName.trim().toLowerCase()
      : presetOrName.name.trim().toLowerCase();
  if (portraitUrlCache.has(key)) return portraitUrlCache.get(key);

  const rawName = typeof presetOrName === 'string' ? presetOrName : presetOrName.name;

  // 1. Check instant CDN catalogs (Pokémon & Superhero/Pop-Culture HD CDN)
  const fastCdn = await searchSuperheroAndPokemon(rawName);
  for (const hit of fastCdn.slice(0, 2)) {
    const canvas = await getCorsSafeAvatarCanvas(hit.fullUrl);
    if (canvas) {
      portraitUrlCache.set(key, hit.fullUrl);
      return hit.fullUrl;
    }
  }

  // 2. Preset-specific Wikipedia (with pilicense=any!) & Jikan
  if (typeof presetOrName !== 'string') {
    if (presetOrName.category === 'animes') {
      const jikanHits = await searchJikanPortrait(
        presetOrName.searchHint || presetOrName.wikiEn || presetOrName.name
      );
      for (const hit of jikanHits.slice(0, 2)) {
        const canvas = await getCorsSafeAvatarCanvas(hit.fullUrl);
        if (canvas) {
          portraitUrlCache.set(key, hit.fullUrl);
          return hit.fullUrl;
        }
      }
    }

    const enImg = await searchWikipediaTitle(presetOrName.wikiEn, 'en');
    if (enImg && (await getCorsSafeAvatarCanvas(enImg))) {
      portraitUrlCache.set(key, enImg);
      return enImg;
    }

    if (presetOrName.wikiPt) {
      const ptImg = await searchWikipediaTitle(presetOrName.wikiPt, 'pt');
      if (ptImg && (await getCorsSafeAvatarCanvas(ptImg))) {
        portraitUrlCache.set(key, ptImg);
        return ptImg;
      }
    }
  } else {
    const enTitle = resolveEnglishQuery(rawName);
    const enImg = await searchWikipediaTitle(enTitle, 'en');
    if (enImg && (await getCorsSafeAvatarCanvas(enImg))) {
      portraitUrlCache.set(key, enImg);
      return enImg;
    }
  }

  // 3. Multi-source fallback — pixel-verify up to top 3 candidates!
  const found = await searchCharacterImagesOnline(rawName);
  for (const cand of found.slice(0, 3)) {
    const canvas = await getCorsSafeAvatarCanvas(cand.fullUrl);
    if (canvas) {
      portraitUrlCache.set(key, cand.fullUrl);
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
