import { CharacterCategory, CharacterPreset } from '../types';

export const NEON_PALETTE = [
  '#FF3B5C', // Neon Red-Pink
  '#00E5FF', // Electric Cyan
  '#FFB800', // Mikan Amber Gold
  '#39FF14', // Neon Lime
  '#B84DFF', // Hyper Violet
  '#FF6B00', // Bright Orange
  '#00FFA3', // Mint Glow
  '#FF47DA', // Magenta Glow
  '#4D79FF', // Royal Neon Blue
  '#FFE600', // Laser Yellow
  '#FF2E2E', // Crimson Glow
  '#14F1D9', // Aqua Neon
  '#C8FF00', // Volt Lime
  '#FF85A1', // Coral Neon
  '#7B61FF', // Indigo Glow
  '#FFFFFF', // Pure White Glow
];

export const CATEGORY_LABELS: Record<CharacterCategory | 'todos', { label: string; emoji: string; desc: string }> = {
  todos: { label: 'Tudo Misturado', emoji: '🎲', desc: 'Desenhos, Jogos, Filmes, Animes e Heróis' },
  desenhos: { label: 'Desenhos Animados', emoji: '📺', desc: 'Clássicos da TV, Cartoon, Nick e Disney' },
  jogos: { label: 'Jogos (Games)', emoji: '🎮', desc: 'Ícones dos videogames, PC e mobile' },
  filmes: { label: 'Filmes & Cinema', emoji: '🍿', desc: 'Animações 3D, blockbusters e cultura pop' },
  animes: { label: 'Animes', emoji: '⚡', desc: 'Protagonistas e vilões lendários dos animes' },
  herois: { label: 'Heróis & Vilões', emoji: '🦸', desc: 'Marvel, DC e super-heróis famosos' },
  personalizado: { label: 'Personalizado', emoji: '✨', desc: 'Criado por você' },
};

export const CHARACTER_CATALOG: CharacterPreset[] = [
  // ================= DESENHOS ANIMADOS =================
  { name: 'Bob Esponja', category: 'desenhos', franchise: 'Bob Esponja', color: '#FFE600', wikiEn: 'SpongeBob SquarePants (character)', wikiPt: 'Bob Esponja (personagem)' },
  { name: 'Patrick Estrela', category: 'desenhos', franchise: 'Bob Esponja', color: '#FF85A1', wikiEn: 'Patrick Star', wikiPt: 'Patrick Estrela' },
  { name: 'Lula Molusco', category: 'desenhos', franchise: 'Bob Esponja', color: '#14F1D9', wikiEn: 'Squidward Tentacles', wikiPt: 'Lula Molusco' },
  { name: 'Mickey Mouse', category: 'desenhos', franchise: 'Disney', color: '#FF2E2E', wikiEn: 'Mickey Mouse', wikiPt: 'Mickey Mouse' },
  { name: 'Pato Donald', category: 'desenhos', franchise: 'Disney', color: '#4D79FF', wikiEn: 'Donald Duck', wikiPt: 'Pato Donald' },
  { name: 'Pernalonga', category: 'desenhos', franchise: 'Looney Tunes', color: '#A3B8CC', wikiEn: 'Bugs Bunny', wikiPt: 'Pernalonga' },
  { name: 'Patolino', category: 'desenhos', franchise: 'Looney Tunes', color: '#FFB800', wikiEn: 'Daffy Duck', wikiPt: 'Patolino' },
  { name: 'Tom', category: 'desenhos', franchise: 'Tom & Jerry', color: '#5E81AC', wikiEn: 'Tom Cat', wikiPt: 'Tom e Jerry' },
  { name: 'Jerry', category: 'desenhos', franchise: 'Tom & Jerry', color: '#FF9E3B', wikiEn: 'Jerry Mouse', wikiPt: 'Jerry (Tom e Jerry)' },
  { name: 'Scooby-Doo', category: 'desenhos', franchise: 'Scooby-Doo', color: '#D0873E', wikiEn: 'Scooby-Doo (character)', wikiPt: 'Scooby-Doo' },
  { name: 'Ben 10', category: 'desenhos', franchise: 'Ben 10', color: '#39FF14', wikiEn: 'Ben Tennyson', wikiPt: 'Ben Tennyson' },
  { name: 'Finn', category: 'desenhos', franchise: 'Hora de Aventura', color: '#00E5FF', wikiEn: 'Finn the Human', wikiPt: 'Finn (Hora de Aventura)' },
  { name: 'Jake', category: 'desenhos', franchise: 'Hora de Aventura', color: '#FFB800', wikiEn: 'Jake the Dog', wikiPt: 'Jake (Hora de Aventura)' },
  { name: 'Gumball', category: 'desenhos', franchise: 'Incrível Mundo de Gumball', color: '#38BDF8', wikiEn: 'Gumball Watterson', wikiPt: 'O Incrível Mundo de Gumball' },
  { name: 'Darwin', category: 'desenhos', franchise: 'Incrível Mundo de Gumball', color: '#FF6B00', wikiEn: 'Darwin Watterson', wikiPt: 'O Incrível Mundo de Gumball' },
  { name: 'Pica-Pau', category: 'desenhos', franchise: 'Pica-Pau', color: '#FF2E2E', wikiEn: 'Woody Woodpecker', wikiPt: 'Pica-Pau (personagem)' },
  { name: 'Homer Simpson', category: 'desenhos', franchise: 'Os Simpsons', color: '#FFE600', wikiEn: 'Homer Simpson', wikiPt: 'Homer Simpson' },
  { name: 'Bart Simpson', category: 'desenhos', franchise: 'Os Simpsons', color: '#FF6B00', wikiEn: 'Bart Simpson', wikiPt: 'Bart Simpson' },
  { name: 'Rick Sanchez', category: 'desenhos', franchise: 'Rick and Morty', color: '#00FFA3', wikiEn: 'Rick Sanchez', wikiPt: 'Rick Sanchez' },
  { name: 'Morty Smith', category: 'desenhos', franchise: 'Rick and Morty', color: '#FFE600', wikiEn: 'Morty Smith', wikiPt: 'Morty Smith' },
  { name: 'Florzinha', category: 'desenhos', franchise: 'Meninas Superpoderosas', color: '#FF47DA', wikiEn: 'Blossom (The Powerpuff Girls)', wikiPt: 'As Meninas Superpoderosas' },
  { name: 'Docinho', category: 'desenhos', franchise: 'Meninas Superpoderosas', color: '#39FF14', wikiEn: 'Buttercup (The Powerpuff Girls)', wikiPt: 'As Meninas Superpoderosas' },
  { name: 'Lindinha', category: 'desenhos', franchise: 'Meninas Superpoderosas', color: '#00E5FF', wikiEn: 'Bubbles (The Powerpuff Girls)', wikiPt: 'As Meninas Superpoderosas' },
  { name: 'Coragem', category: 'desenhos', franchise: 'Coragem o Cão Covarde', color: '#FF85A1', wikiEn: 'Courage the Cowardly Dog', wikiPt: 'Coragem, o Cão Covarde' },
  { name: 'Avatar Aang', category: 'desenhos', franchise: 'Avatar', color: '#38BDF8', wikiEn: 'Aang', wikiPt: 'Aang' },
  { name: 'Mordecai', category: 'desenhos', franchise: 'Apenas um Show', color: '#4D79FF', wikiEn: 'Mordecai (Regular Show)', wikiPt: 'Apenas um Show' },
  { name: 'Rigby', category: 'desenhos', franchise: 'Apenas um Show', color: '#C08457', wikiEn: 'Rigby (Regular Show)', wikiPt: 'Apenas um Show' },
  { name: 'Steven Universo', category: 'desenhos', franchise: 'Steven Universo', color: '#FF3B5C', wikiEn: 'Steven Universe (character)', wikiPt: 'Steven Universe' },
  { name: 'Popeye', category: 'desenhos', franchise: 'Popeye', color: '#FFFFFF', wikiEn: 'Popeye', wikiPt: 'Popeye' },
  { name: 'Pantera Cor-de-Rosa', category: 'desenhos', franchise: 'Pantera Cor-de-Rosa', color: '#FF47DA', wikiEn: 'Pink Panther (character)', wikiPt: 'Pantera Cor-de-Rosa' },

  // ================= JOGOS (GAMES) =================
  { name: 'Mario', category: 'jogos', franchise: 'Super Mario', color: '#FF2E2E', wikiEn: 'Mario', wikiPt: 'Mario (personagem)' },
  { name: 'Luigi', category: 'jogos', franchise: 'Super Mario', color: '#39FF14', wikiEn: 'Luigi', wikiPt: 'Luigi' },
  { name: 'Bowser', category: 'jogos', franchise: 'Super Mario', color: '#FF6B00', wikiEn: 'Bowser', wikiPt: 'Bowser' },
  { name: 'Yoshi', category: 'jogos', franchise: 'Super Mario', color: '#00FFA3', wikiEn: 'Yoshi', wikiPt: 'Yoshi' },
  { name: 'Princesa Peach', category: 'jogos', franchise: 'Super Mario', color: '#FF85A1', wikiEn: 'Princess Peach', wikiPt: 'Princesa Peach' },
  { name: 'Sonic', category: 'jogos', franchise: 'Sonic the Hedgehog', color: '#00A8FF', wikiEn: 'Sonic the Hedgehog (character)', wikiPt: 'Sonic the Hedgehog (personagem)' },
  { name: 'Shadow', category: 'jogos', franchise: 'Sonic the Hedgehog', color: '#FF2E2E', wikiEn: 'Shadow the Hedgehog', wikiPt: 'Shadow the Hedgehog' },
  { name: 'Tails', category: 'jogos', franchise: 'Sonic the Hedgehog', color: '#FFB800', wikiEn: 'Tails (Sonic the Hedgehog)', wikiPt: 'Miles "Tails" Prower' },
  { name: 'Knuckles', category: 'jogos', franchise: 'Sonic the Hedgehog', color: '#FF3B5C', wikiEn: 'Knuckles the Echidna', wikiPt: 'Knuckles the Echidna' },
  { name: 'Pikachu', category: 'jogos', franchise: 'Pokémon', color: '#FFE600', wikiEn: 'Pikachu', wikiPt: 'Pikachu' },
  { name: 'Charizard', category: 'jogos', franchise: 'Pokémon', color: '#FF6B00', wikiEn: 'Charizard', wikiPt: 'Charizard' },
  { name: 'Mewtwo', category: 'jogos', franchise: 'Pokémon', color: '#B84DFF', wikiEn: 'Mewtwo', wikiPt: 'Mewtwo' },
  { name: 'Link', category: 'jogos', franchise: 'The Legend of Zelda', color: '#39FF14', wikiEn: 'Link (The Legend of Zelda)', wikiPt: 'Link (The Legend of Zelda)' },
  { name: 'Kratos', category: 'jogos', franchise: 'God of War', color: '#FF2E2E', wikiEn: 'Kratos (God of War)', wikiPt: 'Kratos' },
  { name: 'Steve (Minecraft)', category: 'jogos', franchise: 'Minecraft', color: '#00E5FF', wikiEn: 'Steve (Minecraft)', wikiPt: 'Steve (Minecraft)' },
  { name: 'Creeper', category: 'jogos', franchise: 'Minecraft', color: '#39FF14', wikiEn: 'Creeper (Minecraft)', wikiPt: 'Minecraft' },
  { name: 'Pac-Man', category: 'jogos', franchise: 'Pac-Man', color: '#FFE600', wikiEn: 'Pac-Man', wikiPt: 'Pac-Man' },
  { name: 'Mega Man', category: 'jogos', franchise: 'Mega Man', color: '#00E5FF', wikiEn: 'Mega Man (character)', wikiPt: 'Mega Man' },
  { name: 'Ryu', category: 'jogos', franchise: 'Street Fighter', color: '#FFFFFF', wikiEn: 'Ryu (Street Fighter)', wikiPt: 'Ryu (Street Fighter)' },
  { name: 'Chun-Li', category: 'jogos', franchise: 'Street Fighter', color: '#4D79FF', wikiEn: 'Chun-Li', wikiPt: 'Chun-Li' },
  { name: 'Scorpion', category: 'jogos', franchise: 'Mortal Kombat', color: '#FFB800', wikiEn: 'Scorpion (Mortal Kombat)', wikiPt: 'Scorpion (Mortal Kombat)' },
  { name: 'Sub-Zero', category: 'jogos', franchise: 'Mortal Kombat', color: '#00E5FF', wikiEn: 'Sub-Zero (Mortal Kombat)', wikiPt: 'Sub-Zero' },
  { name: 'Crash Bandicoot', category: 'jogos', franchise: 'Crash Bandicoot', color: '#FF6B00', wikiEn: 'Crash Bandicoot (character)', wikiPt: 'Crash Bandicoot' },
  { name: 'Kirby', category: 'jogos', franchise: 'Kirby', color: '#FF85A1', wikiEn: 'Kirby (character)', wikiPt: 'Kirby (personagem)' },
  { name: 'Donkey Kong', category: 'jogos', franchise: 'Donkey Kong', color: '#D0873E', wikiEn: 'Donkey Kong (character)', wikiPt: 'Donkey Kong' },
  { name: 'Master Chief', category: 'jogos', franchise: 'Halo', color: '#65A30D', wikiEn: 'Master Chief (Halo)', wikiPt: 'Master Chief' },
  { name: 'Lara Croft', category: 'jogos', franchise: 'Tomb Raider', color: '#14F1D9', wikiEn: 'Lara Croft', wikiPt: 'Lara Croft' },
  { name: 'CJ (GTA)', category: 'jogos', franchise: 'GTA San Andreas', color: '#39FF14', wikiEn: 'Carl Johnson (Grand Theft Auto)', wikiPt: 'Carl Johnson' },
  { name: 'Leon Kennedy', category: 'jogos', franchise: 'Resident Evil', color: '#4D79FF', wikiEn: 'Leon S. Kennedy', wikiPt: 'Leon S. Kennedy' },
  { name: 'Sans', category: 'jogos', franchise: 'Undertale', color: '#00E5FF', wikiEn: 'Sans (Undertale)', wikiPt: 'Sans (Undertale)' },
  { name: 'Cuphead', category: 'jogos', franchise: 'Cuphead', color: '#FF3B5C', wikiEn: 'Cuphead', wikiPt: 'Cuphead' },

  // ================= FILMES & CINEMA =================
  { name: 'Shrek', category: 'filmes', franchise: 'Shrek', color: '#84CC16', wikiEn: 'Shrek (character)', wikiPt: 'Shrek (personagem)' },
  { name: 'Burro (Shrek)', category: 'filmes', franchise: 'Shrek', color: '#A3B8CC', wikiEn: 'Donkey (Shrek)', wikiPt: 'Burro (Shrek)' },
  { name: 'Gato de Botas', category: 'filmes', franchise: 'Shrek', color: '#FF6B00', wikiEn: 'Puss in Boots (Shrek)', wikiPt: 'Gato de Botas (Shrek)' },
  { name: 'Relâmpago McQueen', category: 'filmes', franchise: 'Carros', color: '#FF2E2E', wikiEn: 'Lightning McQueen', wikiPt: 'Lightning McQueen' },
  { name: 'Woody', category: 'filmes', franchise: 'Toy Story', color: '#FFB800', wikiEn: 'Sheriff Woody', wikiPt: 'Sheriff Woody' },
  { name: 'Buzz Lightyear', category: 'filmes', franchise: 'Toy Story', color: '#39FF14', wikiEn: 'Buzz Lightyear', wikiPt: 'Buzz Lightyear' },
  { name: 'Stitch', category: 'filmes', franchise: 'Lilo & Stitch', color: '#4D79FF', wikiEn: 'Stitch (Lilo & Stitch)', wikiPt: 'Stitch' },
  { name: 'Simba', category: 'filmes', franchise: 'O Rei Leão', color: '#FFB800', wikiEn: 'Simba', wikiPt: 'Simba' },
  { name: 'Elsa', category: 'filmes', franchise: 'Frozen', color: '#00E5FF', wikiEn: 'Elsa (Frozen)', wikiPt: 'Elsa (Frozen)' },
  { name: 'Po (Kung Fu Panda)', category: 'filmes', franchise: 'Kung Fu Panda', color: '#FFFFFF', wikiEn: 'Po (Kung Fu Panda)', wikiPt: 'Po (Kung Fu Panda)' },
  { name: 'Banguela', category: 'filmes', franchise: 'Como Treinar o Seu Dragão', color: '#7B61FF', wikiEn: 'Toothless (How to Train Your Dragon)', wikiPt: 'Como Treinar o Seu Dragão' },
  { name: 'Minion', category: 'filmes', franchise: ' Meu Malvado Favorito', color: '#FFE600', wikiEn: 'Minions (Despicable Me)', wikiPt: 'Minions' },
  { name: 'Darth Vader', category: 'filmes', franchise: 'Star Wars', color: '#FF2E2E', wikiEn: 'Darth Vader', wikiPt: 'Darth Vader' },
  { name: 'Yoda', category: 'filmes', franchise: 'Star Wars', color: '#39FF14', wikiEn: 'Yoda', wikiPt: 'Yoda' },
  { name: 'Luke Skywalker', category: 'filmes', franchise: 'Star Wars', color: '#00E5FF', wikiEn: 'Luke Skywalker', wikiPt: 'Luke Skywalker' },
  { name: 'Harry Potter', category: 'filmes', franchise: 'Harry Potter', color: '#FFB800', wikiEn: 'Harry Potter (character)', wikiPt: 'Harry Potter (personagem)' },
  { name: 'Jack Sparrow', category: 'filmes', franchise: 'Piratas do Caribe', color: '#D0873E', wikiEn: 'Jack Sparrow', wikiPt: 'Jack Sparrow' },
  { name: 'Godzilla', category: 'filmes', franchise: 'MonsterVerse', color: '#00E5FF', wikiEn: 'Godzilla', wikiPt: 'Godzilla' },
  { name: 'King Kong', category: 'filmes', franchise: 'MonsterVerse', color: '#FF6B00', wikiEn: 'King Kong', wikiPt: 'King Kong' },
  { name: 'Optimus Prime', category: 'filmes', franchise: 'Transformers', color: '#4D79FF', wikiEn: 'Optimus Prime', wikiPt: 'Optimus Prime' },
  { name: 'Bumblebee', category: 'filmes', franchise: 'Transformers', color: '#FFE600', wikiEn: 'Bumblebee (Transformers)', wikiPt: 'Bumblebee (Transformers)' },
  { name: 'Blu (Rio)', category: 'filmes', franchise: 'Rio', color: '#00A8FF', wikiEn: 'Rio (2011 film)', wikiPt: 'Rio (filme)' },

  // ================= ANIMES =================
  { name: 'Goku', category: 'animes', franchise: 'Dragon Ball', color: '#FF6B00', wikiEn: 'Goku', wikiPt: 'Son Goku', searchHint: 'Son Goku Dragon Ball' },
  { name: 'Vegeta', category: 'animes', franchise: 'Dragon Ball', color: '#4D79FF', wikiEn: 'Vegeta', wikiPt: 'Vegeta', searchHint: 'Vegeta Dragon Ball' },
  { name: 'Freeza', category: 'animes', franchise: 'Dragon Ball', color: '#B84DFF', wikiEn: 'Frieza', wikiPt: 'Freeza', searchHint: 'Frieza' },
  { name: 'Broly', category: 'animes', franchise: 'Dragon Ball', color: '#39FF14', wikiEn: 'Broly', wikiPt: 'Broly', searchHint: 'Broly' },
  { name: 'Naruto', category: 'animes', franchise: 'Naruto', color: '#FF8C00', wikiEn: 'Naruto Uzumaki', wikiPt: 'Naruto Uzumaki', searchHint: 'Naruto Uzumaki' },
  { name: 'Sasuke', category: 'animes', franchise: 'Naruto', color: '#7B61FF', wikiEn: 'Sasuke Uchiha', wikiPt: 'Sasuke Uchiha', searchHint: 'Sasuke Uchiha' },
  { name: 'Kakashi', category: 'animes', franchise: 'Naruto', color: '#A3B8CC', wikiEn: 'Kakashi Hatake', wikiPt: 'Kakashi Hatake', searchHint: 'Kakashi Hatake' },
  { name: 'Itachi', category: 'animes', franchise: 'Naruto', color: '#FF2E2E', wikiEn: 'Itachi Uchiha', wikiPt: 'Itachi Uchiha', searchHint: 'Itachi Uchiha' },
  { name: 'Luffy', category: 'animes', franchise: 'One Piece', color: '#FF2E2E', wikiEn: 'Monkey D. Luffy', wikiPt: 'Monkey D. Luffy', searchHint: 'Monkey D. Luffy' },
  { name: 'Zoro', category: 'animes', franchise: 'One Piece', color: '#39FF14', wikiEn: 'Roronoa Zoro', wikiPt: 'Roronoa Zoro', searchHint: 'Roronoa Zoro' },
  { name: 'Sanji', category: 'animes', franchise: 'One Piece', color: '#FFE600', wikiEn: 'Sanji (One Piece)', wikiPt: 'Sanji', searchHint: 'Vinsmoke Sanji' },
  { name: 'Saitama', category: 'animes', franchise: 'One Punch Man', color: '#FFE600', wikiEn: 'Saitama (One-Punch Man)', wikiPt: 'One Punch-Man', searchHint: 'Saitama' },
  { name: 'Gojo Satoru', category: 'animes', franchise: 'Jujutsu Kaisen', color: '#00E5FF', wikiEn: 'Satoru Gojo', wikiPt: 'Satoru Gojo', searchHint: 'Satoru Gojo' },
  { name: 'Sukuna', category: 'animes', franchise: 'Jujutsu Kaisen', color: '#FF3B5C', wikiEn: 'Ryomen Sukuna', wikiPt: 'Jujutsu Kaisen', searchHint: 'Ryomen Sukuna' },
  { name: 'Tanjiro', category: 'animes', franchise: 'Demon Slayer', color: '#00FFA3', wikiEn: 'Tanjiro Kamado', wikiPt: 'Tanjiro Kamado', searchHint: 'Tanjiro Kamado' },
  { name: 'Nezuko', category: 'animes', franchise: 'Demon Slayer', color: '#FF85A1', wikiEn: 'Nezuko Kamado', wikiPt: 'Nezuko Kamado', searchHint: 'Nezuko Kamado' },
  { name: 'Ichigo', category: 'animes', franchise: 'Bleach', color: '#FF6B00', wikiEn: 'Ichigo Kurosaki', wikiPt: 'Ichigo Kurosaki', searchHint: 'Ichigo Kurosaki' },
  { name: 'Eren Yeager', category: 'animes', franchise: 'Attack on Titan', color: '#14F1D9', wikiEn: 'Eren Yeager', wikiPt: 'Eren Yeager', searchHint: 'Eren Yeager' },
  { name: 'Levi Ackerman', category: 'animes', franchise: 'Attack on Titan', color: '#94A3B8', wikiEn: 'Levi Ackerman', wikiPt: 'Levi Ackerman', searchHint: 'Levi Ackerman' },
  { name: 'Deku (Midoriya)', category: 'animes', franchise: 'My Hero Academia', color: '#39FF14', wikiEn: 'Izuku Midoriya', wikiPt: 'Izuku Midoriya', searchHint: 'Izuku Midoriya' },
  { name: 'Gon Freecss', category: 'animes', franchise: 'Hunter x Hunter', color: '#39FF14', wikiEn: 'Gon Freecss', wikiPt: 'Gon Freecss', searchHint: 'Gon Freecss' },
  { name: 'Killua', category: 'animes', franchise: 'Hunter x Hunter', color: '#00E5FF', wikiEn: 'Killua Zoldyck', wikiPt: 'Killua Zoldyck', searchHint: 'Killua Zoldyck' },
  { name: 'Light Yagami', category: 'animes', franchise: 'Death Note', color: '#FF3B5C', wikiEn: 'Light Yagami', wikiPt: 'Light Yagami', searchHint: 'Light Yagami' },
  { name: 'Jotaro Kujo', category: 'animes', franchise: 'JoJo', color: '#B84DFF', wikiEn: 'Jotaro Kujo', wikiPt: 'Jotaro Kujo', searchHint: 'Jotaro Kujo' },

  // ================= HERÓIS & VILÕES =================
  { name: 'Homem-Aranha', category: 'herois', franchise: 'Marvel', color: '#FF2E2E', wikiEn: 'Spider-Man', wikiPt: 'Homem-Aranha' },
  { name: 'Homem de Ferro', category: 'herois', franchise: 'Marvel', color: '#FFB800', wikiEn: 'Iron Man', wikiPt: 'Homem de Ferro' },
  { name: 'Capitão América', category: 'herois', franchise: 'Marvel', color: '#4D79FF', wikiEn: 'Captain America', wikiPt: 'Capitão América' },
  { name: 'Thor', category: 'herois', franchise: 'Marvel', color: '#00E5FF', wikiEn: 'Thor (Marvel Comics)', wikiPt: 'Thor (Marvel Comics)' },
  { name: 'Hulk', category: 'herois', franchise: 'Marvel', color: '#39FF14', wikiEn: 'Hulk', wikiPt: 'Hulk' },
  { name: 'Wolverine', category: 'herois', franchise: 'Marvel', color: '#FFE600', wikiEn: 'Wolverine (character)', wikiPt: 'Wolverine' },
  { name: 'Deadpool', category: 'herois', franchise: 'Marvel', color: '#FF3B5C', wikiEn: 'Deadpool', wikiPt: 'Deadpool' },
  { name: 'Venom', category: 'herois', franchise: 'Marvel', color: '#B84DFF', wikiEn: 'Venom (character)', wikiPt: 'Venom (Marvel Comics)' },
  { name: 'Thanos', category: 'herois', franchise: 'Marvel', color: '#B84DFF', wikiEn: 'Thanos', wikiPt: 'Thanos' },
  { name: 'Batman', category: 'herois', franchise: 'DC Comics', color: '#94A3B8', wikiEn: 'Batman', wikiPt: 'Batman' },
  { name: 'Superman', category: 'herois', franchise: 'DC Comics', color: '#4D79FF', wikiEn: 'Superman', wikiPt: 'Superman' },
  { name: 'Flash', category: 'herois', franchise: 'DC Comics', color: '#FF2E2E', wikiEn: 'Flash (DC Comics character)', wikiPt: 'Flash (DC Comics)' },
  { name: 'Mulher-Maravilha', category: 'herois', franchise: 'DC Comics', color: '#FFB800', wikiEn: 'Wonder Woman', wikiPt: 'Mulher-Maravilha' },
  { name: 'Coringa', category: 'herois', franchise: 'DC Comics', color: '#39FF14', wikiEn: 'Joker (character)', wikiPt: 'Coringa (DC Comics)' },
  { name: 'Invencível', category: 'herois', franchise: 'Invincible', color: '#FFE600', wikiEn: 'Invincible (character)', wikiPt: 'Invincible (quadrinhos)' },
  { name: 'Omni-Man', category: 'herois', franchise: 'Invincible', color: '#FF2E2E', wikiEn: 'Omni-Man', wikiPt: 'Omni-Man' },
];

export interface ViralThemePreset {
  id: string;
  title: string;
  emoji: string;
  names: string[];
}

export const VIRAL_THEME_PRESETS: ViralThemePreset[] = [
  {
    id: 'sonic_vs_mario',
    title: 'Sonic vs Mario (8 Lendas)',
    emoji: '🍄⚡',
    names: ['Mario', 'Sonic', 'Luigi', 'Shadow', 'Bowser', 'Knuckles', 'Yoshi', 'Tails'],
  },
  {
    id: 'anime_titans',
    title: 'Batalha dos Animes',
    emoji: '🔥🐉',
    names: ['Goku', 'Naruto', 'Luffy', 'Saitama', 'Gojo Satoru', 'Tanjiro', 'Vegeta', 'Sasuke'],
  },
  {
    id: 'classic_cartoons',
    title: 'Desenhos Clássicos da TV',
    emoji: '📺✨',
    names: ['Bob Esponja', 'Mickey Mouse', 'Pernalonga', 'Tom', 'Jerry', 'Scooby-Doo', 'Pica-Pau', 'Ben 10'],
  },
  {
    id: 'movies_3d',
    title: 'Pixar vs DreamWorks',
    emoji: '🍿🏆',
    names: ['Shrek', 'Relâmpago McQueen', 'Woody', 'Buzz Lightyear', 'Po (Kung Fu Panda)', 'Stitch', 'Banguela', 'Gato de Botas'],
  },
  {
    id: 'marvel_vs_dc',
    title: 'Marvel vs DC',
    emoji: '🦸⚡',
    names: ['Homem-Aranha', 'Batman', 'Homem de Ferro', 'Superman', 'Deadpool', 'Coringa', 'Wolverine', 'Flash'],
  },
  {
    id: 'mega_crossover_12',
    title: 'Mega Crossover (12 Bolinhas)',
    emoji: '💥🎱',
    names: ['Goku', 'Sonic', 'Mario', 'Bob Esponja', 'Shrek', 'Homem-Aranha', 'Pikachu', 'Naruto', 'Batman', 'Relâmpago McQueen', 'Steve (Minecraft)', 'Luffy'],
  },
];

export function raffleCharacters(
  category: CharacterCategory | 'todos',
  count: number
): CharacterPreset[] {
  const pool =
    category === 'todos' || category === 'personalizado'
      ? [...CHARACTER_CATALOG]
      : CHARACTER_CATALOG.filter((c) => c.category === category);

  // Fisher-Yates shuffle
  const copy = [...pool];
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  const picked = copy.slice(0, Math.max(2, Math.min(count, copy.length)));
  // Ensure distinct colors when possible
  return picked.map((item, idx) => ({
    ...item,
    color: idx < NEON_PALETTE.length ? NEON_PALETTE[idx] : item.color,
  }));
}
