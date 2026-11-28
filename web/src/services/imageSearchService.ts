import { CharacterPreset } from '../types';

export interface OnlineImageItem {
  id: string;
  title: string;
  source: 'Wikipedia' | 'Anime/Games' | 'Commons' | 'Cinema/TV';
  thumbUrl: string;
  fullUrl: string;
}

const portraitUrlCache = new Map<string, string>();
const cleanCanvasCache = new Map<string, HTMLCanvasElement>();
const inflightCanvasLoads = new Map<string, Promise<HTMLCanvasElement | null>>();

function withCorsProxy(url: string): string {
  if (!url || url.startsWith('data:') || url.startsWith('blob:')) return url;
  return `https://wsrv.nl/?url=${encodeURIComponent(url)}&w=384&h=384&fit=cover&output=png`;
}

function tryLoadImageElement(src: string, useCors: boolean): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    if (useCors && !src.startsWith('data:') && !src.startsWith('blob:')) {
      img.crossOrigin = 'anonymous';
    }
    const timer = window.setTimeout(() => {
      reject(new Error('Image timeout'));
    }, 9000);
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
 * so drawing onto the simulation or thumbnail canvas NEVER taints MediaRecorder or toDataURL.
 */
export async function getCorsSafeAvatarCanvas(url?: string): Promise<HTMLCanvasElement | null> {
  if (!url) return null;
  const cached = cleanCanvasCache.get(url);
  if (cached) return cached;

  const inflight = inflightCanvasLoads.get(url);
  if (inflight) return inflight;

  const task = (async (): Promise<HTMLCanvasElement | null> => {
    const candidates =
      url.startsWith('data:') || url.startsWith('blob:')
        ? [url]
        : [url, withCorsProxy(url)];

    for (const candidate of candidates) {
      try {
        const img = await tryLoadImageElement(candidate, true);
        const canvas = document.createElement('canvas');
        const size = 256;
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext('2d');
        if (!ctx) continue;

        // Draw centered cover square while preserving aspect ratio
        const sw = img.naturalWidth;
        const sh = img.naturalHeight;
        const scale = Math.max(size / sw, size / sh);
        const dw = sw * scale;
        const dh = sh * scale;
        // Bias slightly toward top-center for character portraits so faces stay centered
        const dx = (size - dw) * 0.5;
        const dy = sh > sw * 1.18 ? (size - dh) * 0.22 : (size - dh) * 0.5;
        ctx.drawImage(img, dx, dy, dw, dh);

        // Verify canvas is NOT tainted
        ctx.getImageData(0, 0, 1, 1);
        cleanCanvasCache.set(url, canvas);
        return canvas;
      } catch {
        // Try next candidate (e.g. wsrv CORS proxy)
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
  const hit = cleanCanvasCache.get(url);
  if (hit) return hit;
  // Trigger async load in background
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

async function searchWikipediaTitle(title: string, lang: 'en' | 'pt'): Promise<string | null> {
  try {
    const endpoint =
      `https://${lang}.wikipedia.org/w/api.php?action=query&redirects=1` +
      `&titles=${encodeURIComponent(title)}` +
      `&prop=pageimages&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 5000);
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      for (const p of pages) {
        const src = p?.thumbnail?.source;
        if (typeof src === 'string' && src.startsWith('https://')) {
          return src;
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
          items.push({
            id: `jikan_${row.mal_id}`,
            title: row.name || query,
            source: 'Anime/Games',
            thumbUrl: withCorsProxy(img),
            fullUrl: withCorsProxy(img),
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
      `&generator=search&gsrnamespace=0&gsrlimit=12&gsrsearch=${encodeURIComponent(query)}` +
      `&prop=pageimages&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2&origin=*`;
    const data = await fetchJsonWithTimeout(endpoint, 6000);
    const items: OnlineImageItem[] = [];
    const pages = data?.query?.pages;
    if (Array.isArray(pages)) {
      for (const p of pages) {
        const src = p?.thumbnail?.source;
        if (typeof src === 'string' && src.startsWith('https://')) {
          items.push({
            id: `wiki_${lang}_${p.pageid}`,
            title: p.title || query,
            source: 'Wikipedia',
            thumbUrl: src,
            fullUrl: src,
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
      `&generator=search&gsrnamespace=6&gsrlimit=20&gsrsearch=${encodeURIComponent(query)}` +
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
          items.push({
            id: `commons_${p.pageid}`,
            title: String(p.title || query).replace(/^File:/i, '').replace(/\.[a-z0-9]+$/i, ''),
            source: 'Commons',
            thumbUrl: thumb,
            fullUrl: thumb,
          });
        }
      }
    }
    return items;
  } catch {
    return [];
  }
}

async function searchTvMazeAndItunes(query: string): Promise<OnlineImageItem[]> {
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
          results.push({
            id: `tv_${entry.show.id}`,
            title: entry.show.name || query,
            source: 'Cinema/TV',
            thumbUrl: withCorsProxy(img),
            fullUrl: withCorsProxy(img),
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
 * from cartoons, games, movies, and anime without leaving the studio.
 */
export async function searchCharacterImagesOnline(query: string): Promise<OnlineImageItem[]> {
  const clean = query.trim();
  if (!clean) return [];

  const [wikiPt, wikiEn, jikan, commons, tv] = await Promise.all([
    searchWikiGenerator(clean, 'pt'),
    searchWikiGenerator(clean, 'en'),
    searchJikanPortrait(clean),
    searchWikimediaCommons(clean),
    searchTvMazeAndItunes(clean),
  ]);

  const merged = new Map<string, OnlineImageItem>();
  for (const list of [jikan, wikiEn, wikiPt, tv, commons]) {
    for (const item of list) {
      if (!merged.has(item.thumbUrl)) {
        merged.set(item.thumbUrl, item);
      }
    }
  }
  return Array.from(merged.values()).slice(0, 48);
}

/**
 * Automatically resolves a portrait URL for a raffled preset or typed character name.
 */
export async function resolveCharacterPortrait(
  presetOrName: CharacterPreset | string
): Promise<string | undefined> {
  const key = typeof presetOrName === 'string' ? presetOrName.toLowerCase() : presetOrName.name.toLowerCase();
  if (portraitUrlCache.has(key)) return portraitUrlCache.get(key);

  if (typeof presetOrName !== 'string') {
    // For anime characters, Jikan has dedicated character face portraits
    if (presetOrName.category === 'animes') {
      const jikanHits = await searchJikanPortrait(presetOrName.searchHint || presetOrName.wikiEn || presetOrName.name);
      if (jikanHits.length > 0) {
        const chosen = jikanHits[0].fullUrl;
        portraitUrlCache.set(key, chosen);
        void getCorsSafeAvatarCanvas(chosen);
        return chosen;
      }
    }

    const enImg = await searchWikipediaTitle(presetOrName.wikiEn, 'en');
    if (enImg) {
      portraitUrlCache.set(key, enImg);
      void getCorsSafeAvatarCanvas(enImg);
      return enImg;
    }

    if (presetOrName.wikiPt) {
      const ptImg = await searchWikipediaTitle(presetOrName.wikiPt, 'pt');
      if (ptImg) {
        portraitUrlCache.set(key, ptImg);
        void getCorsSafeAvatarCanvas(ptImg);
        return ptImg;
      }
    }
  }

  // Fallback general search
  const name = typeof presetOrName === 'string' ? presetOrName : presetOrName.name;
  const found = await searchCharacterImagesOnline(name);
  if (found.length > 0) {
    const url = found[0].fullUrl;
    portraitUrlCache.set(key, url);
    void getCorsSafeAvatarCanvas(url);
    return url;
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
