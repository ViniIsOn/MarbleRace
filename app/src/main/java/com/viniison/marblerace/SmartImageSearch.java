package com.viniison.marblerace;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Precision-first Character Portrait Search:
 * Priority order for automatic portraits:
 *  1. Curated Official Pokémon & Exact Superhero CDN Portraits (100% exact character art)
 *  2. Exact English Wikipedia Character Infobox (`(character)` disambiguated + `pilicense=any` + logo rejection)
 *  3. Exact MyAnimeList / Jikan Character Portrait (name-verified so wrong characters never slip in)
 *  4. Exact Portuguese Wikipedia Character Infobox (for Brazilian/Latin icons: Chaves, Turma da Mônica, etc.)
 *  5. Clean, unpolluted Bing Image Search fallback ONLY when encyclopedic sources have no portrait.
 */
final class SmartImageSearch {
    private static final String BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final String WIKI_UA =
        "MarbleRaceStudio/3.2 (https://github.com/ViniIsOn/MarbleRace; studio@marblerace.app)";

    private static final Pattern BING_TURL = Pattern.compile("turl&quot;:&quot;(https://[^&\"\\\\]+)&quot;");

    // Exact Pokémon National Dex IDs -> Official Sugimori HD Artwork on GitHub CDN
    private static final Map<String, Integer> POKEMON_IDS = new HashMap<>();
    // Exact Akabab Superhero CDN slugs -> Verified canonical Marvel/DC/StarWars character portraits
    private static final Map<String, String> EXACT_HERO_URLS = new HashMap<>();
    // Exact Portuguese/Short Name -> Disambiguated English Wikipedia CHARACTER article (never franchise logo!)
    private static final Map<String, String> EXACT_WIKI_EN = new HashMap<>();
    // Exact Portuguese Wikipedia articles for Brazilian / Latin American characters
    private static final Map<String, String> EXACT_WIKI_PT = new HashMap<>();
    // Anime characters that should prioritize MyAnimeList (Jikan) official character portraits
    private static final Map<String, String> EXACT_ANIME_QUERY = new HashMap<>();

    static {
        // Pokémon Official Artwork
        POKEMON_IDS.put("pikachu", 25);
        POKEMON_IDS.put("charizard", 6);
        POKEMON_IDS.put("mewtwo", 150);
        POKEMON_IDS.put("lucario", 448);
        POKEMON_IDS.put("greninja", 658);
        POKEMON_IDS.put("gengar", 94);
        POKEMON_IDS.put("eevee", 133);
        POKEMON_IDS.put("snorlax", 143);
        POKEMON_IDS.put("bulbasaur", 1);
        POKEMON_IDS.put("charmander", 4);
        POKEMON_IDS.put("squirtle", 7);

        // Verified Exact Canonical Hero Portraits (jsDelivr Superhero API CDN — zero ambiguity!)
        String heroBase = "https://cdn.jsdelivr.net/gh/akabab/superhero-api@0.3.0/api/images/md/";
        EXACT_HERO_URLS.put("homem-aranha", heroBase + "620-spider-man.jpg");
        EXACT_HERO_URLS.put("homem aranha", heroBase + "620-spider-man.jpg");
        EXACT_HERO_URLS.put("spider-man", heroBase + "620-spider-man.jpg");
        EXACT_HERO_URLS.put("homem de ferro", heroBase + "346-iron-man.jpg");
        EXACT_HERO_URLS.put("iron man", heroBase + "346-iron-man.jpg");
        EXACT_HERO_URLS.put("batman", heroBase + "70-batman.jpg");
        EXACT_HERO_URLS.put("superman", heroBase + "644-superman.jpg");
        EXACT_HERO_URLS.put("hulk", heroBase + "332-hulk.jpg");
        EXACT_HERO_URLS.put("thor", heroBase + "659-thor.jpg");
        EXACT_HERO_URLS.put("capitao america", heroBase + "149-captain-america.jpg");
        EXACT_HERO_URLS.put("capitão américa", heroBase + "149-captain-america.jpg");
        EXACT_HERO_URLS.put("deadpool", heroBase + "213-deadpool.jpg");
        EXACT_HERO_URLS.put("wolverine", heroBase + "717-wolverine.jpg");
        EXACT_HERO_URLS.put("thanos", heroBase + "655-thanos.jpg");
        EXACT_HERO_URLS.put("coringa", heroBase + "370-joker.jpg");
        EXACT_HERO_URLS.put("joker", heroBase + "370-joker.jpg");
        EXACT_HERO_URLS.put("flash", heroBase + "265-flash-ii.jpg");
        EXACT_HERO_URLS.put("venom", heroBase + "687-venom.jpg");
        EXACT_HERO_URLS.put("darth vader", heroBase + "208-darth-vader.jpg");
        EXACT_HERO_URLS.put("yoda", heroBase + "729-yoda.jpg");
        EXACT_HERO_URLS.put("arlequina", heroBase + "309-harley-quinn.jpg");
        EXACT_HERO_URLS.put("pantera negra", heroBase + "106-black-panther.jpg");
        EXACT_HERO_URLS.put("mulher-maravilha", heroBase + "720-wonder-woman.jpg");

        // Anime exact full character names for Jikan
        EXACT_ANIME_QUERY.put("goku", "Son Goku");
        EXACT_ANIME_QUERY.put("son goku", "Son Goku");
        EXACT_ANIME_QUERY.put("vegeta", "Vegeta");
        EXACT_ANIME_QUERY.put("freeza", "Frieza");
        EXACT_ANIME_QUERY.put("broly", "Broly");
        EXACT_ANIME_QUERY.put("naruto", "Naruto Uzumaki");
        EXACT_ANIME_QUERY.put("naruto uzumaki", "Naruto Uzumaki");
        EXACT_ANIME_QUERY.put("sasuke", "Sasuke Uchiha");
        EXACT_ANIME_QUERY.put("kakashi", "Kakashi Hatake");
        EXACT_ANIME_QUERY.put("itachi", "Itachi Uchiha");
        EXACT_ANIME_QUERY.put("luffy", "Monkey D. Luffy");
        EXACT_ANIME_QUERY.put("monkey d. luffy", "Monkey D. Luffy");
        EXACT_ANIME_QUERY.put("zoro", "Roronoa Zoro");
        EXACT_ANIME_QUERY.put("sanji", "Vinsmoke Sanji");
        EXACT_ANIME_QUERY.put("saitama", "Saitama");
        EXACT_ANIME_QUERY.put("gojo", "Satoru Gojo");
        EXACT_ANIME_QUERY.put("gojo satoru", "Satoru Gojo");
        EXACT_ANIME_QUERY.put("satoru gojo", "Satoru Gojo");
        EXACT_ANIME_QUERY.put("sukuna", "Ryomen Sukuna");
        EXACT_ANIME_QUERY.put("tanjiro", "Tanjiro Kamado");
        EXACT_ANIME_QUERY.put("nezuko", "Nezuko Kamado");
        EXACT_ANIME_QUERY.put("ichigo", "Ichigo Kurosaki");
        EXACT_ANIME_QUERY.put("deku", "Izuku Midoriya");
        EXACT_ANIME_QUERY.put("eren", "Eren Yeager");
        EXACT_ANIME_QUERY.put("eren yeager", "Eren Yeager");
        EXACT_ANIME_QUERY.put("levi", "Levi Ackerman");
        EXACT_ANIME_QUERY.put("gon", "Gon Freecss");
        EXACT_ANIME_QUERY.put("killua", "Killua Zoldyck");
        EXACT_ANIME_QUERY.put("light yagami", "Light Yagami");
        EXACT_ANIME_QUERY.put("jotaro", "Jotaro Kujo");

        // Disambiguated English Wikipedia CHARACTER articles (avoids TV/movie title logos!)
        EXACT_WIKI_EN.put("bob esponja", "SpongeBob SquarePants (character)");
        EXACT_WIKI_EN.put("spongebob", "SpongeBob SquarePants (character)");
        EXACT_WIKI_EN.put("patrick", "Patrick Star");
        EXACT_WIKI_EN.put("patrick estrela", "Patrick Star");
        EXACT_WIKI_EN.put("lula molusco", "Squidward Tentacles");
        EXACT_WIKI_EN.put("mickey", "Mickey Mouse");
        EXACT_WIKI_EN.put("mickey mouse", "Mickey Mouse");
        EXACT_WIKI_EN.put("pato donald", "Donald Duck");
        EXACT_WIKI_EN.put("pernalonga", "Bugs Bunny");
        EXACT_WIKI_EN.put("patolino", "Daffy Duck");
        EXACT_WIKI_EN.put("tom", "Tom Cat");
        EXACT_WIKI_EN.put("jerry", "Jerry Mouse");
        EXACT_WIKI_EN.put("scooby-doo", "Scooby-Doo (character)");
        EXACT_WIKI_EN.put("scooby doo", "Scooby-Doo (character)");
        EXACT_WIKI_EN.put("ben 10", "Ben Tennyson");
        EXACT_WIKI_EN.put("finn", "Finn the Human");
        EXACT_WIKI_EN.put("jake", "Jake the Dog");
        EXACT_WIKI_EN.put("gumball", "Gumball Watterson");
        EXACT_WIKI_EN.put("darwin", "Darwin Watterson");
        EXACT_WIKI_EN.put("pica-pau", "Woody Woodpecker");
        EXACT_WIKI_EN.put("pica pau", "Woody Woodpecker");
        EXACT_WIKI_EN.put("homer simpson", "Homer Simpson");
        EXACT_WIKI_EN.put("homer", "Homer Simpson");
        EXACT_WIKI_EN.put("bart simpson", "Bart Simpson");
        EXACT_WIKI_EN.put("bart", "Bart Simpson");
        EXACT_WIKI_EN.put("rick sanchez", "Rick Sanchez");
        EXACT_WIKI_EN.put("morty", "Morty Smith");
        EXACT_WIKI_EN.put("avatar aang", "Aang");
        EXACT_WIKI_EN.put("aang", "Aang");
        EXACT_WIKI_EN.put("mordecai", "Mordecai (Regular Show)");
        EXACT_WIKI_EN.put("rigby", "Rigby (Regular Show)");
        EXACT_WIKI_EN.put("popeye", "Popeye");
        EXACT_WIKI_EN.put("mario", "Mario");
        EXACT_WIKI_EN.put("super mario", "Mario");
        EXACT_WIKI_EN.put("luigi", "Luigi");
        EXACT_WIKI_EN.put("bowser", "Bowser");
        EXACT_WIKI_EN.put("yoshi", "Yoshi");
        EXACT_WIKI_EN.put("princesa peach", "Princess Peach");
        EXACT_WIKI_EN.put("sonic", "Sonic the Hedgehog (character)");
        EXACT_WIKI_EN.put("shadow", "Shadow the Hedgehog");
        EXACT_WIKI_EN.put("tails", "Tails (Sonic the Hedgehog)");
        EXACT_WIKI_EN.put("knuckles", "Knuckles the Echidna");
        EXACT_WIKI_EN.put("link", "Link (The Legend of Zelda)");
        EXACT_WIKI_EN.put("kratos", "Kratos (God of War)");
        EXACT_WIKI_EN.put("steve", "Steve (Minecraft)");
        EXACT_WIKI_EN.put("pac-man", "Pac-Man");
        EXACT_WIKI_EN.put("ryu", "Ryu (Street Fighter)");
        EXACT_WIKI_EN.put("chun-li", "Chun-Li");
        EXACT_WIKI_EN.put("scorpion", "Scorpion (Mortal Kombat)");
        EXACT_WIKI_EN.put("sub-zero", "Sub-Zero (Mortal Kombat)");
        EXACT_WIKI_EN.put("crash bandicoot", "Crash Bandicoot (character)");
        EXACT_WIKI_EN.put("kirby", "Kirby (character)");
        EXACT_WIKI_EN.put("donkey kong", "Donkey Kong (character)");
        EXACT_WIKI_EN.put("shrek", "Shrek (character)");
        EXACT_WIKI_EN.put("gato de botas", "Puss in Boots (Shrek)");
        EXACT_WIKI_EN.put("mcqueen", "Lightning McQueen");
        EXACT_WIKI_EN.put("relampago mcqueen", "Lightning McQueen");
        EXACT_WIKI_EN.put("relâmpago mcqueen", "Lightning McQueen");
        EXACT_WIKI_EN.put("woody", "Sheriff Woody");
        EXACT_WIKI_EN.put("buzz lightyear", "Buzz Lightyear");
        EXACT_WIKI_EN.put("buzz", "Buzz Lightyear");
        EXACT_WIKI_EN.put("stitch", "Stitch (Lilo & Stitch)");
        EXACT_WIKI_EN.put("simba", "Simba");
        EXACT_WIKI_EN.put("elsa", "Elsa (Frozen)");
        EXACT_WIKI_EN.put("kung fu panda", "Po (Kung Fu Panda)");
        EXACT_WIKI_EN.put("po", "Po (Kung Fu Panda)");
        EXACT_WIKI_EN.put("banguela", "Toothless (How to Train Your Dragon)");
        EXACT_WIKI_EN.put("harry potter", "Harry Potter (character)");
        EXACT_WIKI_EN.put("jack sparrow", "Jack Sparrow");
        EXACT_WIKI_EN.put("godzilla", "Godzilla");
        EXACT_WIKI_EN.put("king kong", "King Kong");
        EXACT_WIKI_EN.put("optimus prime", "Optimus Prime");
        EXACT_WIKI_EN.put("bumblebee", "Bumblebee (Transformers)");
        EXACT_WIKI_EN.put("goku", "Goku");
        EXACT_WIKI_EN.put("vegeta", "Vegeta");
        EXACT_WIKI_EN.put("naruto", "Naruto Uzumaki");
        EXACT_WIKI_EN.put("sasuke", "Sasuke Uchiha");
        EXACT_WIKI_EN.put("luffy", "Monkey D. Luffy");
        EXACT_WIKI_EN.put("zoro", "Roronoa Zoro");
        EXACT_WIKI_EN.put("homem-aranha", "Spider-Man");
        EXACT_WIKI_EN.put("homem de ferro", "Iron Man");
        EXACT_WIKI_EN.put("batman", "Batman");
        EXACT_WIKI_EN.put("superman", "Superman");
        EXACT_WIKI_EN.put("hulk", "Hulk");
        EXACT_WIKI_EN.put("deadpool", "Deadpool");
        EXACT_WIKI_EN.put("wolverine", "Wolverine (character)");
        EXACT_WIKI_EN.put("coringa", "Joker (character)");
        EXACT_WIKI_EN.put("flash", "Flash (DC Comics character)");
        EXACT_WIKI_EN.put("thanos", "Thanos");

        // Brazilian & Latin American classics on PT Wikipedia
        EXACT_WIKI_PT.put("chaves", "Chaves (personagem)");
        EXACT_WIKI_PT.put("seu madruga", "Seu Madruga");
        EXACT_WIKI_PT.put("quico", "Quico");
        EXACT_WIKI_PT.put("kiko", "Quico");
        EXACT_WIKI_PT.put("chapolin", "El Chapulín Colorado");
        EXACT_WIKI_PT.put("monica", "Mônica (Turma da Mônica)");
        EXACT_WIKI_PT.put("mônica", "Mônica (Turma da Mônica)");
        EXACT_WIKI_PT.put("cebolinha", "Cebolinha (personagem)");
        EXACT_WIKI_PT.put("cascao", "Cascão");
        EXACT_WIKI_PT.put("cascão", "Cascão");
        EXACT_WIKI_PT.put("magali", "Magali");
    }

    private SmartImageSearch() {}

    private static String enc(String q) throws Exception {
        return URLEncoder.encode(q, "UTF-8");
    }

    static String resolveEnglishAlias(String raw) {
        if (raw == null) return "";
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        String hit = EXACT_WIKI_EN.get(lower);
        return hit != null ? hit : raw.trim();
    }

    private static boolean isLogoOrBadFilename(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        return u.contains("logo") || u.contains("wordmark") || u.contains("title_card")
            || u.contains("titlecard") || u.contains("signature") || u.contains("symbol")
            || u.contains("emblem") || u.contains("flag_of") || u.contains("commons-logo");
    }

    private static String fetchText(String uri, String ua) throws Exception {
        String current = uri;
        for (int redirect = 0; redirect < 5; redirect++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(7500);
            c.setReadTimeout(8500);
            c.setRequestProperty("User-Agent", ua);
            c.setRequestProperty("Api-User-Agent", WIKI_UA);
            c.setRequestProperty("Accept", "application/json,text/html,*/*");
            c.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7");
            try {
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    if (loc != null && !loc.isEmpty()) {
                        current = new URL(new URL(current), loc).toString();
                        continue;
                    }
                }
                if (code != 200) throw new Exception("HTTP " + code);
                try (InputStream stream = c.getInputStream(); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = stream.read(buf)) != -1) {
                        if (data.size() + n > 1_800_000) break;
                        data.write(buf, 0, n);
                    }
                    return new String(data.toByteArray(), StandardCharsets.UTF_8);
                }
            } finally {
                c.disconnect();
            }
        }
        throw new Exception("Too many redirects");
    }

    private static JSONObject fetchJson(String uri) throws Exception {
        return new JSONObject(fetchText(uri, WIKI_UA));
    }

    /**
     * High-precision automatic portrait resolver for Raffle, Startup & Rename.
     * Always prioritizes canonical encyclopedic/official portraits BEFORE any generic web search!
     */
    static ArrayList<OnlineImageSearch.Result> findFastPortrait(String name, String hintQuery) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        String cleanName = name == null ? "" : name.trim();
        String lower = cleanName.toLowerCase(Locale.ROOT);

        // 1. Exact Official Pokémon Artwork (100% accurate Sugimori character render)
        Integer pokeId = POKEMON_IDS.get(lower);
        if (pokeId != null) {
            String art = "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/other/official-artwork/" + pokeId + ".png";
            found.put(art, new OnlineImageSearch.Result("POKÉMON • " + cleanName, art, art));
        }

        // 2. Exact Canonical Superhero / Pop-Culture Portrait (jsDelivr CDN)
        String heroUrl = EXACT_HERO_URLS.get(lower);
        if (heroUrl != null) {
            found.put(heroUrl, new OnlineImageSearch.Result("HERÓI • " + cleanName, heroUrl, heroUrl));
        }

        // 3. Exact Anime Character Portrait via MyAnimeList / Jikan (with strict name token check!)
        String animeQuery = EXACT_ANIME_QUERY.get(lower);
        if (animeQuery != null) {
            try {
                String jikanUrl = "https://api.jikan.moe/v4/characters?q=" + enc(animeQuery)
                    + "&limit=5&order_by=favorites&sort=desc";
                addJikanVerified(fetchJson(jikanUrl), animeQuery, found);
            } catch (Exception ignored) {}
        }

        // 4. Exact Disambiguated English Wikipedia Character Infobox (pilicense=any + 500px step)
        String wikiTitle = EXACT_WIKI_EN.get(lower);
        if (wikiTitle == null && hintQuery != null && !hintQuery.trim().isEmpty()) {
            wikiTitle = resolveEnglishAlias(hintQuery);
        }
        if (wikiTitle != null) {
            try {
                String wikiUrl = "https://en.wikipedia.org/w/api.php?action=query&redirects=1"
                    + "&titles=" + enc(wikiTitle)
                    + "&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2";
                addWiki(fetchJson(wikiUrl), found, "WIKIPEDIA");
            } catch (Exception ignored) {}
        }

        // 5. Exact Portuguese Wikipedia Infobox (for Chaves, Turma da Mônica, etc.)
        String wikiPt = EXACT_WIKI_PT.get(lower);
        if (wikiPt != null || found.isEmpty()) {
            try {
                String ptTarget = wikiPt != null ? wikiPt : cleanName;
                String ptUrl = "https://pt.wikipedia.org/w/api.php?action=query&redirects=1"
                    + "&titles=" + enc(ptTarget)
                    + "&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2";
                addWiki(fetchJson(ptUrl), found, "WIKIPEDIA PT");
            } catch (Exception ignored) {}
        }

        // 6. If user typed a custom anime/game character not in our dictionary, try verified Jikan + EN Wiki title
        if (found.isEmpty()) {
            try {
                String wikiDirect = "https://en.wikipedia.org/w/api.php?action=query&redirects=1"
                    + "&titles=" + enc(cleanName)
                    + "&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2";
                addWiki(fetchJson(wikiDirect), found, "WIKIPEDIA");
            } catch (Exception ignored) {}

            try {
                String jikanUrl = "https://api.jikan.moe/v4/characters?q=" + enc(cleanName)
                    + "&limit=4&order_by=favorites&sort=desc";
                addJikanVerified(fetchJson(jikanUrl), cleanName, found);
            } catch (Exception ignored) {}
        }

        // 7. Clean Bing fallback ONLY when encyclopedic/official databases didn't have this custom name!
        // Never append "rosto" (which causes cursed meme results). Use clean character query.
        if (found.isEmpty()) {
            addBingThumbnails(cleanName + " character icon", found, 4);
        }

        return new ArrayList<>(found.values());
    }

    /**
     * Interactive picker search: puts Official / Wikipedia / Anime portraits AT THE TOP,
     * followed by clean Bing results for the exact user query so custom characters also have plenty of choices.
     */
    static ArrayList<OnlineImageSearch.Result> find(String query) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        if (query == null || query.trim().isEmpty()) return new ArrayList<>();
        String clean = query.trim();
        String lower = clean.toLowerCase(Locale.ROOT);
        String enAlias = resolveEnglishAlias(clean);

        // 1. Put exact verified portraits first so the very first tiles are 100% accurate!
        for (OnlineImageSearch.Result exact : findFastPortrait(clean, enAlias)) {
            found.put(exact.thumb, exact);
        }

        // 2. Jikan Anime/Games search
        try {
            String qJikan = EXACT_ANIME_QUERY.containsKey(lower) ? EXACT_ANIME_QUERY.get(lower) : enAlias;
            String endpoint = "https://api.jikan.moe/v4/characters?q=" + enc(qJikan)
                + "&limit=8&order_by=favorites&sort=desc";
            addJikanVerified(fetchJson(endpoint), clean, found);
        } catch (Exception ignored) {}

        // 3. Wikipedia Search Generator (EN & PT with pilicense=any & pithumbsize=500)
        for (String lang : new String[]{"en", "pt"}) {
            try {
                String qTerm = lang.equals("en") ? enAlias : clean;
                String endpoint = "https://" + lang + ".wikipedia.org/w/api.php?action=query"
                    + "&generator=search&gsrnamespace=0&gsrlimit=8&gsrsearch=" + enc(qTerm)
                    + "&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2";
                addWiki(fetchJson(endpoint), found, "WIKIPEDIA");
            } catch (Exception ignored) {}
        }

        // 4. Clean Bing results for exact user query (no "rosto" meme pollution!)
        addBingThumbnails(clean, found, 18);

        ArrayList<OnlineImageSearch.Result> list = new ArrayList<>(found.values());
        if (list.size() > 48) return new ArrayList<>(list.subList(0, 48));
        return list;
    }

    private static void addBingThumbnails(String query, LinkedHashMap<String, OnlineImageSearch.Result> results, int maxCount) {
        try {
            String endpoint = "https://www.bing.com/images/async?q=" + enc(query)
                + "&first=1&count=" + Math.max(10, maxCount + 6) + "&adlt=strict";
            String html = fetchText(endpoint, BROWSER_UA);

            Matcher tm = BING_TURL.matcher(html);
            int added = 0;
            while (tm.find() && added < maxCount) {
                String thumb = tm.group(1).replace("&amp;", "&");
                if (!thumb.startsWith("https://")) continue;
                String hiThumb = thumb + (thumb.contains("?") ? "&w=360&h=360&c=7" : "?w=360&h=360&c=7");
                if (!results.containsKey(hiThumb)) {
                    results.put(hiThumb, new OnlineImageSearch.Result(
                        "WEB • " + query.toUpperCase(Locale.ROOT),
                        hiThumb,
                        hiThumb
                    ));
                    added++;
                }
            }
        } catch (Exception ignored) {}
    }

    private static void addWiki(JSONObject root, LinkedHashMap<String, OnlineImageSearch.Result> results, String source) {
        JSONObject query = root.optJSONObject("query");
        if (query == null) return;
        JSONArray pages = query.optJSONArray("pages");
        if (pages == null) return;
        for (int i = 0; i < pages.length(); i++) {
            JSONObject page = pages.optJSONObject(i);
            if (page == null) continue;
            JSONObject thumb = page.optJSONObject("thumbnail");
            if (thumb == null) continue;
            String uri = thumb.optString("source");
            String title = page.optString("title");
            if (uri.startsWith("https://") && !isLogoOrBadFilename(uri) && !results.containsKey(uri)) {
                results.put(uri, new OnlineImageSearch.Result(source + " • " + title, uri, uri));
            }
        }
    }

    private static void addJikanVerified(JSONObject root, String expectedQuery, LinkedHashMap<String, OnlineImageSearch.Result> results) {
        JSONArray data = root.optJSONArray("data");
        if (data == null) return;
        String[] tokens = expectedQuery.toLowerCase(Locale.ROOT).split("\\s+");
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item == null) continue;
            String charName = item.optString("name", "");
            String charLower = charName.toLowerCase(Locale.ROOT);
            boolean matchesToken = false;
            for (String tk : tokens) {
                if (tk.length() >= 3 && charLower.contains(tk)) {
                    matchesToken = true;
                    break;
                }
            }
            if (!matchesToken) continue;

            JSONObject images = item.optJSONObject("images");
            if (images == null) continue;
            JSONObject jpg = images.optJSONObject("jpg");
            if (jpg == null) continue;
            String url = jpg.optString("image_url");
            if (url.startsWith("https://") && !url.contains("questionmark") && !results.containsKey(url)) {
                results.put(url, new OnlineImageSearch.Result("ANIME • " + charName, url, url));
            }
        }
    }
}
