import { CHARACTER_CATALOG } from '../data/characterCatalog';
import { CharacterPreset } from '../types';

export interface OnlineImageItem {
  id: string;
  title: string;
  source: 'Google' | 'Anime/Games' | 'Heróis/Filmes' | 'Wikipedia';
  thumbUrl: string;
  fullUrl: string;
}

const portraitUrlCache = new Map<string, string>();
const cleanCanvasCache = new Map<string, HTMLCanvasElement>();
const inflightCanvasLoads = new Map<string, Promise<HTMLCanvasElement | null>>();
const gstaticFallbackByUrl = new Map<string, string>();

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
 * Rich Google Images search queries for famous/ambiguous characters so "Tom", "McQueen",
 * "Flash", "Steve", "Woody", "Bob Esponja", etc. ALWAYS return 100% in-context character portraits!
 */
const GOOGLE_CONTEXT_QUERY: Record<string, string> = {
  // Cartoons
  'bob esponja': 'Bob Esponja SpongeBob SquarePants personagem oficial',
  spongebob: 'SpongeBob SquarePants character official art',
  patrick: 'Patrick Estrela SpongeBob character official',
  'patrick estrela': 'Patrick Estrela SpongeBob character official',
  'lula molusco': 'Lula Molusco Squidward SpongeBob character',
  mickey: 'Mickey Mouse Disney character official render',
  'mickey mouse': 'Mickey Mouse Disney character official render',
  'pato donald': 'Donald Duck Disney character official render',
  pernalonga: 'Pernalonga Bugs Bunny Looney Tunes character',
  patolino: 'Patolino Daffy Duck Looney Tunes character',
  tom: 'Tom Cat Tom and Jerry cartoon character',
  jerry: 'Jerry Mouse Tom and Jerry cartoon character',
  'scooby doo': 'Scooby-Doo cartoon character official',
  'ben 10': 'Ben 10 Ben Tennyson Cartoon Network personagem',
  finn: 'Finn the Human Adventure Time character',
  jake: 'Jake the Dog Adventure Time character',
  gumball: 'Gumball Watterson Amazing World of Gumball character',
  darwin: 'Darwin Watterson Amazing World of Gumball character',
  'pica pau': 'Pica-Pau Woody Woodpecker cartoon character',
  homer: 'Homer Simpson The Simpsons character official',
  'homer simpson': 'Homer Simpson The Simpsons character official',
  bart: 'Bart Simpson The Simpsons character official',
  'bart simpson': 'Bart Simpson The Simpsons character official',
  'rick sanchez': 'Rick Sanchez Rick and Morty character',
  'morty smith': 'Morty Smith Rick and Morty character',
  florzinha: 'Blossom Powerpuff Girls Florzinha character',
  docinho: 'Buttercup Powerpuff Girls Docinho character',
  lindinha: 'Bubbles Powerpuff Girls Lindinha character',
  coragem: 'Coragem o Cao Covarde Courage the Cowardly Dog character',
  'avatar aang': 'Aang Avatar The Last Airbender character',
  aang: 'Aang Avatar The Last Airbender character',
  mordecai: 'Mordecai Regular Show character',
  rigby: 'Rigby Regular Show character',
  'steven universo': 'Steven Universe cartoon character',
  popeye: 'Popeye cartoon character official',
  'pantera cor de rosa': 'Pink Panther cartoon character',
  chaves: 'Chaves personagem Roberto Gomez Bolanos rosto',
  'seu madruga': 'Seu Madruga Don Ramon Chaves personagem',
  quico: 'Quico Kiko Chaves personagem',
  monica: 'Monica Turma da Monica personagem Mauricio de Sousa',
  cebolinha: 'Cebolinha Turma da Monica personagem',
  cascao: 'Cascao Turma da Monica personagem',
  magali: 'Magali Turma da Monica personagem',

  // Games
  mario: 'Super Mario Nintendo character official 3D render',
  'super mario': 'Super Mario Nintendo character official 3D render',
  luigi: 'Luigi Super Mario Nintendo character official render',
  bowser: 'Bowser Super Mario Nintendo character official render',
  yoshi: 'Yoshi Super Mario Nintendo character official render',
  'princesa peach': 'Princess Peach Super Mario official render',
  sonic: 'Sonic the Hedgehog Sega character official render',
  shadow: 'Shadow the Hedgehog Sonic character official render',
  tails: 'Miles Tails Prower Sonic character official render',
  knuckles: 'Knuckles the Echidna Sonic character official render',
  pikachu: 'Pikachu Pokemon official artwork',
  charizard: 'Charizard Pokemon official artwork',
  mewtwo: 'Mewtwo Pokemon official artwork',
  link: 'Link Legend of Zelda Nintendo character art',
  kratos: 'Kratos God of War PlayStation character portrait',
  steve: 'Steve Minecraft character official render',
  'steve (minecraft)': 'Steve Minecraft character official render',
  creeper: 'Creeper Minecraft official render',
  'pac man': 'Pac-Man Namco character official render',
  'mega man': 'Mega Man Capcom character official art',
  ryu: 'Ryu Street Fighter Capcom character portrait',
  'chun li': 'Chun-Li Street Fighter Capcom character portrait',
  scorpion: 'Scorpion Mortal Kombat character portrait',
  'sub zero': 'Sub-Zero Mortal Kombat character portrait',
  'crash bandicoot': 'Crash Bandicoot character official render',
  kirby: 'Kirby Nintendo character official render',
  'donkey kong': 'Donkey Kong Nintendo character official render',
  'master chief': 'Master Chief Halo character portrait',
  'lara croft': 'Lara Croft Tomb Raider character portrait',
  'cj (gta)': 'Carl Johnson CJ GTA San Andreas character',
  'leon kennedy': 'Leon S Kennedy Resident Evil character portrait',
  sans: 'Sans Undertale character sprite art',
  cuphead: 'Cuphead game character official art',

  // Movies & 3D Animation
  shrek: 'Shrek DreamWorks character portrait official',
  'burro (shrek)': 'Donkey Burro Shrek DreamWorks character',
  'gato de botas': 'Puss in Boots Gato de Botas Shrek DreamWorks character',
  mcqueen: 'Lightning McQueen Relampago McQueen Disney Pixar Cars render',
  'relampago mcqueen': 'Lightning McQueen Relampago McQueen Disney Pixar Cars render',
  woody: 'Sheriff Woody Toy Story Disney Pixar character render',
  'buzz lightyear': 'Buzz Lightyear Toy Story Disney Pixar character render',
  stitch: 'Stitch Lilo and Stitch Disney character official',
  simba: 'Simba The Lion King Disney character official',
  elsa: 'Elsa Frozen Disney character portrait official',
  'po (kung fu panda)': 'Po Kung Fu Panda DreamWorks character official',
  po: 'Po Kung Fu Panda DreamWorks character official',
  banguela: 'Toothless Banguela How to Train Your Dragon character',
  minion: 'Minion Bob Stuart Despicable Me character render',
  'darth vader': 'Darth Vader Star Wars character portrait',
  yoda: 'Yoda Star Wars character portrait',
  'luke skywalker': 'Luke Skywalker Star Wars character portrait',
  'harry potter': 'Harry Potter Daniel Radcliffe character portrait',
  'jack sparrow': 'Captain Jack Sparrow Pirates of the Caribbean portrait',
  godzilla: 'Godzilla MonsterVerse character portrait',
  'king kong': 'King Kong MonsterVerse character portrait',
  'optimus prime': 'Optimus Prime Transformers character render',
  bumblebee: 'Bumblebee Transformers character render',
  'blu (rio)': 'Blu arara azul Rio filme character',

  // Anime
  goku: 'Son Goku Dragon Ball Super anime character official art',
  vegeta: 'Vegeta Dragon Ball Super anime character official art',
  freeza: 'Frieza Freeza Dragon Ball anime character official',
  broly: 'Broly Dragon Ball Super anime character official',
  naruto: 'Naruto Uzumaki anime character official portrait',
  sasuke: 'Sasuke Uchiha Naruto anime character official portrait',
  kakashi: 'Kakashi Hatake Naruto anime character portrait',
  itachi: 'Itachi Uchiha Naruto anime character portrait',
  luffy: 'Monkey D Luffy One Piece anime character official portrait',
  zoro: 'Roronoa Zoro One Piece anime character official portrait',
  sanji: 'Vinsmoke Sanji One Piece anime character portrait',
  saitama: 'Saitama One Punch Man anime character portrait',
  gojo: 'Satoru Gojo Jujutsu Kaisen anime character portrait',
  'gojo satoru': 'Satoru Gojo Jujutsu Kaisen anime character portrait',
  sukuna: 'Ryomen Sukuna Jujutsu Kaisen anime character portrait',
  tanjiro: 'Tanjiro Kamado Demon Slayer anime character portrait',
  nezuko: 'Nezuko Kamado Demon Slayer anime character portrait',
  ichigo: 'Ichigo Kurosaki Bleach anime character portrait',
  'eren yeager': 'Eren Yeager Attack on Titan anime character portrait',
  'levi ackerman': 'Levi Ackerman Attack on Titan anime character portrait',
  'deku (midoriya)': 'Izuku Midoriya Deku My Hero Academia character portrait',
  deku: 'Izuku Midoriya Deku My Hero Academia character portrait',
  'gon freecss': 'Gon Freecss Hunter x Hunter anime character portrait',
  killua: 'Killua Zoldyck Hunter x Hunter anime character portrait',
  'light yagami': 'Light Yagami Death Note anime character portrait',
  'jotaro kujo': 'Jotaro Kujo JoJo anime character portrait',

  // Heroes & Villains
  'homem aranha': 'Spider-Man Homem Aranha Marvel character portrait',
  'homem de ferro': 'Iron Man Homem de Ferro Marvel character portrait',
  'capitao america': 'Captain America Marvel character portrait',
  thor: 'Thor Marvel superhero character portrait',
  hulk: 'Hulk Marvel superhero character portrait',
  wolverine: 'Wolverine Marvel X-Men character portrait',
  deadpool: 'Deadpool Marvel superhero character portrait',
  venom: 'Venom Marvel character portrait',
  thanos: 'Thanos Marvel character portrait',
  batman: 'Batman DC Comics superhero character portrait',
  superman: 'Superman DC Comics superhero character portrait',
  flash: 'The Flash Barry Allen DC superhero portrait',
  'mulher maravilha': 'Wonder Woman DC superhero portrait',
  coringa: 'Joker Coringa DC Comics character portrait',
  invencivel: 'Invincible Mark Grayson comic animated character portrait',
  'omni man': 'Omni-Man Invincible character portrait',
};

// Emergency backup exact CDNs ONLY if all Google CORS relays are blocked on a restricted firewall
const POKEMON_IDS: Record<string, number> = {
  bulbasaur: 1,
  charmander: 4,
  charizard: 6,
  squirtle: 7,
  pikachu: 25,
  gengar: 94,
  eevee: 133,
  snorlax: 143,
  mewtwo: 150,
  lucario: 448,
  greninja: 658,
};

const EXACT_HERO_SLUGS: Record<string, string> = {
  'homem aranha': '620-spider-man.jpg',
  batman: '70-batman.jpg',
  'homem de ferro': '346-iron-man.jpg',
  superman: '644-superman.jpg',
  deadpool: '213-deadpool.jpg',
  wolverine: '717-wolverine.jpg',
  hulk: '332-hulk.jpg',
  thor: '659-thor.jpg',
  'capitao america': '149-captain-america.jpg',
  'mulher maravilha': '720-wonder-woman.jpg',
  flash: '265-flash-ii.jpg',
  coringa: '370-joker.jpg',
  venom: '687-venom.jpg',
  thanos: '655-thanos.jpg',
  'darth vader': '208-darth-vader.jpg',
  yoda: '729-yoda.jpg',
};

export function resolveEnglishQuery(raw: string): string {
  const norm = normalizeKey(raw);
  if (GOOGLE_CONTEXT_QUERY[norm]) return GOOGLE_CONTEXT_QUERY[norm];
  const preset = CHARACTER_CATALOG.find((c) => normalizeKey(c.name) === norm);
  if (preset) {
    return `${preset.name} ${preset.franchise} character`;
  }
  return raw.trim();
}

function isUnwantedDomainOrLogo(url: string): boolean {
  const u = url.toLowerCase();
  if (u.endsWith('.svg')) return true;
  // Video screenshots (16:9 clickbait scenes with low context inside marbles)
  if (
    u.includes('ytimg.com') ||
    u.includes('youtube.com') ||
    u.includes('tiktokcdn') ||
    u.includes('tiktok.com') ||
    u.includes('dailymotion.com') ||
    u.includes('vimeo.com')
  ) {
    return true;
  }
  // E-commerce merchandise (cake toppers, mugs, t-shirts, party balloons)
  if (
    u.includes('mlstatic.com') ||
    u.includes('mercadolivre') ||
    u.includes('elo7.com') ||
    u.includes('susercontent.com') ||
    u.includes('shopee') ||
    u.includes('alicdn.com') ||
    u.includes('aliexpress') ||
    u.includes('ltwebstatic.com') ||
    u.includes('shein') ||
    u.includes('magazineluiza') ||
    u.includes('americanas.com') ||
    u.includes('enjoei.com')
  ) {
    return true;
  }
  // Watermarked stock sites & login walls
  if (
    u.includes('shutterstock.') ||
    u.includes('gettyimages.') ||
    u.includes('istockphoto.') ||
    u.includes('depositphotos.') ||
    u.includes('123rf.') ||
    u.includes('dreamstime.') ||
    u.includes('alamy.') ||
    u.includes('lookaside.fbsbx.com') ||
    u.includes('instagram.com')
  ) {
    return true;
  }
  return (
    u.includes('google.com/') ||
    u.includes('googleapis.com/') ||
    u.includes('googleusercontent.com/a/') ||
    u.includes('wordmark') ||
    u.includes('title_card') ||
    u.includes('commons-logo')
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
    }, 6500);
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

function drawFramedPortraitToCanvas(img: HTMLImageElement, size = 256): HTMLCanvasElement | null {
  const sw = img.naturalWidth;
  const sh = img.naturalHeight;

  const probe = document.createElement('canvas');
  probe.width = 16;
  probe.height = 16;
  const pctx = probe.getContext('2d');
  let hasTransparentBg = false;
  if (pctx) {
    pctx.drawImage(img, 0, 0, 16, 16);
    const data = pctx.getImageData(0, 0, 16, 16).data; // Verifies CORS untainted
    hasTransparentBg = data[3] < 40 || data[15 * 4 + 3] < 40;
  }

  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;

  ctx.fillStyle = '#F8FAFC';
  ctx.fillRect(0, 0, size, size);

  if (hasTransparentBg) {
    if (sh > sw * 1.38) {
      const cropH = Math.max(sw, Math.round(sh * 0.72));
      const scale = (size * 0.9) / Math.max(sw, cropH);
      const dw = sw * scale;
      const dh = cropH * scale;
      ctx.drawImage(img, 0, 0, sw, cropH, (size - dw) * 0.5, (size - dh) * 0.5, dw, dh);
    } else {
      const scale = (size * 0.88) / Math.max(sw, sh);
      const dw = sw * scale;
      const dh = sh * scale;
      ctx.drawImage(img, (size - dw) * 0.5, (size - dh) * 0.5, dw, dh);
    }
  } else {
    const scale = Math.max(size / sw, size / sh);
    const dw = sw * scale;
    const dh = sh * scale;
    const dx = (size - dw) * 0.5;
    const dy = sh > sw * 1.08 ? (size - dh) * 0.08 : (size - dh) * 0.5;
    ctx.drawImage(img, dx, dy, dw, dh);
  }

  ctx.getImageData(0, 0, 1, 1);
  return canvas;
}

/**
 * Loads any image URL onto an untainted 256x256 HTMLCanvasElement.
 * If a Google Image's origin server blocks hotlinking, automatically falls back
 * to its paired `encrypted-tbn0.gstatic.com` Google CDN copy!
 */
export async function getCorsSafeAvatarCanvas(url?: string): Promise<HTMLCanvasElement | null> {
  if (!url) return null;
  const cached = cleanCanvasCache.get(url);
  if (cached) return cached;

  const inflight = inflightCanvasLoads.get(url);
  if (inflight) return inflight;

  const task = (async (): Promise<HTMLCanvasElement | null> => {
    const raw = unwrapProxyUrl(url);
    const gstaticFallback = gstaticFallbackByUrl.get(url) || gstaticFallbackByUrl.get(raw);

    const candidates =
      url.startsWith('data:') || url.startsWith('blob:')
        ? [url]
        : Array.from(
            new Set([
              withCorsProxy(raw, 'https://wsrv.nl'),
              withCorsProxy(raw, 'https://images.weserv.nl'),
              raw,
              ...(gstaticFallback
                ? [
                    withCorsProxy(gstaticFallback, 'https://wsrv.nl'),
                    withCorsProxy(gstaticFallback, 'https://images.weserv.nl'),
                  ]
                : []),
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
        // Try next mirror or gstatic fallback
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

// Smooth concurrency limiter (max 3 simultaneous Google HTML relay requests)
let activeGoogleFetches = 0;
const googleQueue: Array<() => void> = [];

async function withGoogleSlot<T>(fn: () => Promise<T>): Promise<T> {
  if (activeGoogleFetches >= 3) {
    await new Promise<void>((resolve) => googleQueue.push(resolve));
  }
  activeGoogleFetches++;
  try {
    return await fn();
  } finally {
    activeGoogleFetches--;
    const next = googleQueue.shift();
    if (next) next();
  }
}

async function fetchTextWithTimeout(
  url: string,
  timeoutMs = 6000,
  expectJsonContents = false
): Promise<string> {
  const controller = new AbortController();
  const id = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    if (expectJsonContents) {
      const json = await res.json();
      const body = String(json?.contents || '');
      if (!body.includes('gstatic.com')) throw new Error('No Google payload');
      return body;
    }
    const text = await res.text();
    if (!text.includes('gstatic.com')) throw new Error('No Google payload');
    return text;
  } finally {
    window.clearTimeout(id);
  }
}

function unescapeGoogleHtml(rawHtml: string): string {
  return rawHtml
    .replace(/\\u003d/g, '=')
    .replace(/\\u0026/g, '&')
    .replace(/\\u002f/g, '/')
    .replace(/\\x3d/g, '=')
    .replace(/\\x26/g, '&')
    .replace(/\\x22/g, '"')
    .replace(/\\\//g, '/')
    .replace(/\\"/g, '"')
    .replace(/&amp;/g, '&');
}

function parseGoogleImagesHtml(
  rawHtml: string,
  displayTitle: string,
  strictAspectFirst: boolean
): OnlineImageItem[] {
  const clean = unescapeGoogleHtml(rawHtml);
  const portraitBucket: OnlineImageItem[] = [];
  const widerBucket: OnlineImageItem[] = [];
  const seenThumbs = new Set<string>();

  const fwdRegex =
    /\[\s*"(https:\/\/encrypted-tbn0\.gstatic\.com\/images\?q=tbn:[^"]+)"\s*,\s*(\d+)\s*,\s*(\d+)\s*\](?:(?!https:\/\/encrypted-tbn0\.gstatic\.com).){0,180}?\[\s*"(https:\/\/(?!encrypted-tbn0\.gstatic\.com)[^"]+)"\s*,\s*(\d+)\s*,\s*(\d+)\s*\]/gs;

  const revRegex =
    /\[\s*"(https:\/\/(?!encrypted-tbn0\.gstatic\.com)[^"]+)"\s*,\s*(\d+)\s*,\s*(\d+)\s*\](?:(?!https:\/\/encrypted-tbn0\.gstatic\.com).){0,180}?\[\s*"(https:\/\/encrypted-tbn0\.gstatic\.com\/images\?q=tbn:[^"]+)"\s*,\s*(\d+)\s*,\s*(\d+)\s*\]/gs;

  const collectPairs = (regex: RegExp, gstaticFirst: boolean) => {
    let m: RegExpExecArray | null;
    while ((m = regex.exec(clean)) !== null) {
      const gstatic = gstaticFirst ? m[1] : m[4];
      const thH = Number(gstaticFirst ? m[2] : m[5]);
      const thW = Number(gstaticFirst ? m[3] : m[6]);
      const orig = gstaticFirst ? m[4] : m[1];
      const orH = Number(gstaticFirst ? m[5] : m[2]);
      const orW = Number(gstaticFirst ? m[6] : m[3]);

      if (thH < 90 || thW < 90 || orH < 160 || orW < 160) continue;
      if (seenThumbs.has(gstatic) || orig.includes('gstatic.com') || isUnwantedDomainOrLogo(orig)) {
        continue;
      }
      const ratio = orW / orH;
      if (ratio > 1.95 || ratio < 0.38) continue;

      seenThumbs.add(gstatic);
      const proxiedFull = withCorsProxy(orig);
      gstaticFallbackByUrl.set(proxiedFull, gstatic);
      gstaticFallbackByUrl.set(orig, gstatic);

      const item: OnlineImageItem = {
        id: `google_${seenThumbs.size}_${thW}`,
        title: displayTitle,
        source: 'Google',
        thumbUrl: gstatic, // Direct Google CDN thumbnail -> instant grid load!
        fullUrl: proxiedFull,
      };

      if (ratio >= 0.52 && ratio <= 1.48) {
        portraitBucket.push(item);
      } else {
        widerBucket.push(item);
      }
      if (portraitBucket.length >= 36) break;
    }
  };

  collectPairs(fwdRegex, true);
  if (portraitBucket.length + widerBucket.length < 4) {
    collectPairs(revRegex, false);
  }

  const ordered = strictAspectFirst
    ? [...portraitBucket, ...(portraitBucket.length === 0 ? widerBucket : [])]
    : [...portraitBucket, ...widerBucket];

  if (ordered.length >= 3) return ordered;

  // Basic HTML (`gbv=1`) gstatic thumbnail extraction fallback
  const gstaticRegex = /(https:\/\/encrypted-tbn0\.gstatic\.com\/images\?q=tbn:[A-Za-z0-9_-]+(?:&s)?)/g;
  let gm: RegExpExecArray | null;
  while ((gm = gstaticRegex.exec(clean)) !== null && ordered.length < 36) {
    const gthumb = gm[1];
    if (seenThumbs.has(gthumb)) continue;
    seenThumbs.add(gthumb);
    const proxied = withCorsProxy(gthumb);
    gstaticFallbackByUrl.set(proxied, gthumb);
    ordered.push({
      id: `google_basic_${seenThumbs.size}`,
      title: displayTitle,
      source: 'Google',
      thumbUrl: gthumb,
      fullUrl: proxied,
    });
  }

  return ordered;
}

/**
 * Fetches real Google Images search results directly in the browser via multi-relay CORS racing!
 */
async function fetchGoogleImagesBrowser(
  query: string,
  displayTitle: string,
  strictAspectFirst: boolean
): Promise<OnlineImageItem[]> {
  return withGoogleSlot(async () => {
    const desktopGoogleUrl = `https://www.google.com/search?q=${encodeURIComponent(query)}&tbm=isch&hl=pt-BR&safe=active&ijn=0`;
    const basicGoogleUrl = `https://www.google.com/search?q=${encodeURIComponent(query)}&tbm=isch&gbv=1&hl=pt-BR&safe=active`;

    try {
      const html = await Promise.any([
        fetchTextWithTimeout(`https://corsproxy.io/?url=${encodeURIComponent(desktopGoogleUrl)}`, 5800, false),
        fetchTextWithTimeout(`https://api.allorigins.win/get?url=${encodeURIComponent(desktopGoogleUrl)}`, 6200, true),
        fetchTextWithTimeout(`https://api.codetabs.com/v1/proxy?quest=${encodeURIComponent(desktopGoogleUrl)}`, 6200, false),
      ]);
      const parsed = parseGoogleImagesHtml(html, displayTitle, strictAspectFirst);
      if (parsed.length > 0) return parsed;
    } catch {
      // Try basic Google Images HTML (`gbv=1`)
    }

    try {
      const basicHtml = await Promise.any([
        fetchTextWithTimeout(`https://corsproxy.io/?url=${encodeURIComponent(basicGoogleUrl)}`, 5500, false),
        fetchTextWithTimeout(`https://api.allorigins.win/get?url=${encodeURIComponent(basicGoogleUrl)}`, 6000, true),
        fetchTextWithTimeout(`https://api.allorigins.win/raw?url=${encodeURIComponent(basicGoogleUrl)}`, 6000, false),
      ]);
      return parseGoogleImagesHtml(basicHtml, displayTitle, strictAspectFirst);
    } catch {
      return [];
    }
  });
}

async function searchEmergencyFallback(rawName: string): Promise<OnlineImageItem[]> {
  const norm = normalizeKey(rawName);
  const items: OnlineImageItem[] = [];

  const pokeId = POKEMON_IDS[norm];
  if (pokeId) {
    const art = `https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/other/official-artwork/${pokeId}.png`;
    items.push({ id: `poke_${pokeId}`, title: rawName, source: 'Anime/Games', thumbUrl: art, fullUrl: art });
  }

  const heroSlug = EXACT_HERO_SLUGS[norm];
  if (heroSlug) {
    const img = `https://cdn.jsdelivr.net/gh/akabab/superhero-api@0.3.0/api/images/md/${heroSlug}`;
    items.push({ id: `hero_${heroSlug}`, title: rawName, source: 'Heróis/Filmes', thumbUrl: img, fullUrl: img });
  }

  try {
    const controller = new AbortController();
    const timer = window.setTimeout(() => controller.abort(), 5000);
    const res = await fetch(
      `https://api.jikan.moe/v4/characters?q=${encodeURIComponent(rawName)}&limit=4&order_by=favorites&sort=desc`,
      { signal: controller.signal }
    );
    window.clearTimeout(timer);
    if (res.ok) {
      const data = await res.json();
      for (const row of data?.data || []) {
        const img = row?.images?.jpg?.image_url;
        if (typeof img === 'string' && img.startsWith('https://') && !img.includes('questionmark')) {
          const proxied = withCorsProxy(img);
          items.push({
            id: `jikan_${row.mal_id}`,
            title: row.name || rawName,
            source: 'Anime/Games',
            thumbUrl: proxied,
            fullUrl: proxied,
          });
        }
      }
    }
  } catch {
    // ignore
  }

  return items;
}

/**
 * Interactive search inside CharacterEditorModal — powered directly by Google Images!
 */
export async function searchCharacterImagesOnline(query: string): Promise<OnlineImageItem[]> {
  const clean = query.trim();
  if (!clean) return [];
  const norm = normalizeKey(clean);
  const richQuery = GOOGLE_CONTEXT_QUERY[norm];

  const [richHits, exactHits] = await Promise.all([
    richQuery ? fetchGoogleImagesBrowser(richQuery, clean, false) : Promise.resolve([]),
    fetchGoogleImagesBrowser(clean, clean, false),
  ]);

  const merged = new Map<string, OnlineImageItem>();
  for (const item of [...richHits.slice(0, 20), ...exactHits]) {
    if (!merged.has(item.thumbUrl)) {
      merged.set(item.thumbUrl, item);
    }
  }

  if (merged.size === 0) {
    for (const fb of await searchEmergencyFallback(clean)) {
      merged.set(fb.thumbUrl, fb);
    }
  }

  return Array.from(merged.values()).slice(0, 48);
}

/**
 * Automatic character portrait resolver — uses Google Images FIRST with full franchise context!
 */
export async function resolveCharacterPortrait(
  presetOrName: CharacterPreset | string
): Promise<string | undefined> {
  const rawName = typeof presetOrName === 'string' ? presetOrName.trim() : presetOrName.name.trim();
  if (!rawName) return undefined;

  const norm = normalizeKey(rawName);
  if (portraitUrlCache.has(norm)) return portraitUrlCache.get(norm);

  const preset: CharacterPreset | undefined =
    typeof presetOrName !== 'string'
      ? presetOrName
      : CHARACTER_CATALOG.find((c) => normalizeKey(c.name) === norm);

  const googleQuery =
    GOOGLE_CONTEXT_QUERY[norm] ||
    (preset ? `${preset.name} ${preset.franchise} personagem oficial` : rawName);

  // 1. PRIMARY: Google Images Search!
  const googleResults = await fetchGoogleImagesBrowser(googleQuery, rawName, true);
  for (const cand of googleResults.slice(0, 4)) {
    const canvas = await getCorsSafeAvatarCanvas(cand.fullUrl);
    if (canvas) {
      // Check if fullUrl itself or gstatic fallback loaded so <img> tags also render cleanly!
      const verifiedUrl = await verifyImgTagUrl(cand.fullUrl, cand.thumbUrl);
      cleanCanvasCache.set(verifiedUrl, canvas);
      portraitUrlCache.set(norm, verifiedUrl);
      return verifiedUrl;
    }
  }

  // 2. Emergency fallback ONLY if Google relays are blocked by a corporate firewall
  const fallbacks = await searchEmergencyFallback(rawName);
  for (const fb of fallbacks.slice(0, 2)) {
    if (await getCorsSafeAvatarCanvas(fb.fullUrl)) {
      portraitUrlCache.set(norm, fb.fullUrl);
      return fb.fullUrl;
    }
  }

  return undefined;
}

async function verifyImgTagUrl(primaryProxied: string, gstaticRaw: string): Promise<string> {
  try {
    await tryLoadImageElement(primaryProxied, false);
    return primaryProxied;
  } catch {
    return withCorsProxy(gstaticRaw);
  }
}

export async function resolveBestDisplayUrl(item: OnlineImageItem): Promise<string> {
  const canvas = await getCorsSafeAvatarCanvas(item.fullUrl);
  const bestUrl = await verifyImgTagUrl(item.fullUrl, item.thumbUrl);
  if (canvas) {
    cleanCanvasCache.set(bestUrl, canvas);
  }
  return bestUrl;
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
