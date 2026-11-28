export type CharacterCategory =
  | 'desenhos'
  | 'jogos'
  | 'filmes'
  | 'animes'
  | 'herois'
  | 'personalizado';

export type GameMode = 'simple' | 'elimination' | 'core' | 'worms' | 'classic';

export type AspectRatioMode = '9:16' | '16:9';

export type SimpleThemeId =
  | 'pink_funnel'
  | 'navy_plinko'
  | 'sunny_orange'
  | 'cosmic_zigzag'
  | 'mikan_neon';

export type ClassicTheme = 'mikan_dark' | 'cyber_neon' | 'lava_forge' | 'sky_circuit';

export interface RacerConfig {
  id: string;
  name: string;
  category: CharacterCategory;
  franchise?: string;
  color: string;
  imageUrl?: string;
  /** Zoom factor for framing portrait inside marble (1 = fit cover) */
  cropZoom: number;
  /** Horizontal pan offset (-1 to 1) */
  cropX: number;
  /** Vertical pan offset (-1 to 1) */
  cropY: number;
  /** Optional Wikipedia / search hint for auto-fetching portrait */
  searchQuery?: string;
}

export interface RaceEventLog {
  timeSec: number;
  type: 'start' | 'elimination' | 'stage' | 'lead' | 'weapon' | 'proliferation' | 'winner';
  message: string;
  racerName?: string;
  racerColor?: string;
}

export interface RaceResultItem {
  racer: RacerConfig;
  place: number;
  eliminatedStage?: number;
  finishTimeSec?: number;
  score?: number;
}

export interface RaceSummary {
  mode: GameMode;
  aspect: AspectRatioMode;
  durationSec: number;
  winner: RacerConfig;
  rankings: RaceResultItem[];
  participants: RacerConfig[];
  events: RaceEventLog[];
  seed: number;
  themeLabel?: string;
}

export interface CharacterPreset {
  name: string;
  category: Exclude<CharacterCategory, 'personalizado'>;
  franchise: string;
  color: string;
  wikiEn: string;
  wikiPt?: string;
  searchHint?: string;
}
