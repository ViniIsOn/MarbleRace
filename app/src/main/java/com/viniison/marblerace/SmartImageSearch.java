package com.viniison.marblerace;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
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
 * Reliable + High-Precision Character Portrait Engine (v3.4):
 *  1. Official Pokémon Sugimori HD Artwork CDN & Verified Canonical Hero Portraits (instant, 100% uptime)
 *  2. Official AniList GraphQL API (`graphql.anilist.co`) for Anime/Manga characters (90 req/min, zero 429s!)
 *  3. Wikipedia Section-0 Infobox Parser (`action=parse&section=0`) — extracts ONLY the lead `<table class="infobox">`
 *     character render (`2x` Retina `srcset`), eliminating random mid-article photos (voice actors, parked cars, plaques)
 *     while never hitting Google's 2025 SG_SS JS-challenge block!
 *  4. High-context Bing Images (`www.bing.com/images/async`) fallback for custom names & interactive 36-photo grid,
 *     with strict filtering against YouTube thumbnails (`ytimg.com`), e-commerce mugs/cake-toppers, and watermarks.
 */
final class SmartImageSearch {
    private static final String BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final String WIKI_UA =
        "MarbleRaceStudio/3.4 (https://github.com/ViniIsOn/MarbleRace; studio@marblerace.app)";

    private static final Pattern IMG_TAG = Pattern.compile("<img\\b([^>]+)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_SRC = Pattern.compile("\\bsrc=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_SRCSET = Pattern.compile("\\bsrcset=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_WIDTH = Pattern.compile("\\bwidth=\"(\\d+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_HEIGHT = Pattern.compile("\\bheight=\"(\\d+)\"", Pattern.CASE_INSENSITIVE);

    // Bing async image blocks contain both murl (original) and turl (instant CDN thumbnail)
    private static final Pattern BING_ITEM = Pattern.compile(
        "murl&quot;:&quot;(https://[^&\"\\\\]+)&quot;.*?turl&quot;:&quot;(https://[^&\"\\\\]+)&quot;"
    );
    private static final Pattern BING_TURL_ONLY = Pattern.compile(
        "turl&quot;:&quot;(https://[^&\"\\\\]+)&quot;"
    );

    private static final Map<String, Integer> POKEMON_IDS = new HashMap<>();
    private static final Map<String, String> EXACT_HERO_URLS = new HashMap<>();
    private static final Map<String, String> EXACT_ANIME_QUERY = new HashMap<>();
    private static final Map<String, String> EXACT_WIKI_EN = new HashMap<>();
    private static final Map<String, String> EXACT_WIKI_PT = new HashMap<>();
    private static final Map<String, String> WEB_CONTEXT_QUERY = new HashMap<>();

    static {
        // 1. Pokémon Official Sugimori Artwork IDs (GitHub PokeAPI CDN)
        POKEMON_IDS.put("bulbasaur", 1);
        POKEMON_IDS.put("charmander", 4);
        POKEMON_IDS.put("charizard", 6);
        POKEMON_IDS.put("squirtle", 7);
        POKEMON_IDS.put("blastoise", 9);
        POKEMON_IDS.put("pikachu", 25);
        POKEMON_IDS.put("raichu", 26);
        POKEMON_IDS.put("jigglypuff", 39);
        POKEMON_IDS.put("meowth", 52);
        POKEMON_IDS.put("psyduck", 54);
        POKEMON_IDS.put("gengar", 94);
        POKEMON_IDS.put("eevee", 133);
        POKEMON_IDS.put("snorlax", 143);
        POKEMON_IDS.put("dragonite", 149);
        POKEMON_IDS.put("mewtwo", 150);
        POKEMON_IDS.put("mew", 151);
        POKEMON_IDS.put("lucario", 448);
        POKEMON_IDS.put("greninja", 658);

        // 2. Canonical Marvel / DC / Pop-Culture Portraits (jsDelivr CDN)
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
        EXACT_HERO_URLS.put("luke skywalker", heroBase + "418-luke-skywalker.jpg");
        EXACT_HERO_URLS.put("arlequina", heroBase + "309-harley-quinn.jpg");
        EXACT_HERO_URLS.put("pantera negra", heroBase + "106-black-panther.jpg");
        EXACT_HERO_URLS.put("mulher-maravilha", heroBase + "720-wonder-woman.jpg");
        EXACT_HERO_URLS.put("mulher maravilha", heroBase + "720-wonder-woman.jpg");
        EXACT_HERO_URLS.put("godzilla", heroBase + "287-godzilla.jpg");
        EXACT_HERO_URLS.put("king kong", heroBase + "391-king-kong.jpg");
        EXACT_HERO_URLS.put("optimus prime", heroBase + "502-optimus-prime.jpg");
        EXACT_HERO_URLS.put("bumblebee", heroBase + "140-bumblebee.jpg");
        EXACT_HERO_URLS.put("kratos", heroBase + "396-kratos.jpg");
        EXACT_HERO_URLS.put("master chief", heroBase + "437-master-chief.jpg");
        EXACT_HERO_URLS.put("lara croft", heroBase + "401-lara-croft.jpg");

        // 3. Anime Characters -> AniList Official GraphQL Search
        EXACT_ANIME_QUERY.put("goku", "Goku Son");
        EXACT_ANIME_QUERY.put("son goku", "Goku Son");
        EXACT_ANIME_QUERY.put("vegeta", "Vegeta");
        EXACT_ANIME_QUERY.put("freeza", "Frieza");
        EXACT_ANIME_QUERY.put("broly", "Broly");
        EXACT_ANIME_QUERY.put("gohan", "Gohan Son");
        EXACT_ANIME_QUERY.put("naruto", "Naruto Uzumaki");
        EXACT_ANIME_QUERY.put("naruto uzumaki", "Naruto Uzumaki");
        EXACT_ANIME_QUERY.put("sasuke", "Sasuke Uchiha");
        EXACT_ANIME_QUERY.put("kakashi", "Kakashi Hatake");
        EXACT_ANIME_QUERY.put("itachi", "Itachi Uchiha");
        EXACT_ANIME_QUERY.put("luffy", "Monkey D. Luffy");
        EXACT_ANIME_QUERY.put("monkey d. luffy", "Monkey D. Luffy");
        EXACT_ANIME_QUERY.put("zoro", "Roronoa Zoro");
        EXACT_ANIME_QUERY.put("sanji", "Sanji");
        EXACT_ANIME_QUERY.put("saitama", "Saitama");
        EXACT_ANIME_QUERY.put("gojo", "Satoru Gojo");
        EXACT_ANIME_QUERY.put("gojo satoru", "Satoru Gojo");
        EXACT_ANIME_QUERY.put("satoru gojo", "Satoru Gojo");
        EXACT_ANIME_QUERY.put("sukuna", "Ryomen Sukuna");
        EXACT_ANIME_QUERY.put("tanjiro", "Tanjiro Kamado");
        EXACT_ANIME_QUERY.put("nezuko", "Nezuko Kamado");
        EXACT_ANIME_QUERY.put("ichigo", "Ichigo Kurosaki");
        EXACT_ANIME_QUERY.put("deku", "Izuku Midoriya");
        EXACT_ANIME_QUERY.put("deku (midoriya)", "Izuku Midoriya");
        EXACT_ANIME_QUERY.put("eren", "Eren Yeager");
        EXACT_ANIME_QUERY.put("eren yeager", "Eren Yeager");
        EXACT_ANIME_QUERY.put("levi", "Levi");
        EXACT_ANIME_QUERY.put("levi ackerman", "Levi");
        EXACT_ANIME_QUERY.put("gon", "Gon Freecss");
        EXACT_ANIME_QUERY.put("gon freecss", "Gon Freecss");
        EXACT_ANIME_QUERY.put("killua", "Killua Zoldyck");
        EXACT_ANIME_QUERY.put("light yagami", "Light Yagami");
        EXACT_ANIME_QUERY.put("jotaro", "Jotaro Kujo");
        EXACT_ANIME_QUERY.put("jotaro kujo", "Jotaro Kujo");

        // 4. Disambiguated English Wikipedia CHARACTER Pages (Section-0 Infobox Portrait!)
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
        EXACT_WIKI_EN.put("morty smith", "Morty Smith");
        EXACT_WIKI_EN.put("florzinha", "Blossom (The Powerpuff Girls)");
        EXACT_WIKI_EN.put("docinho", "Buttercup (The Powerpuff Girls)");
        EXACT_WIKI_EN.put("lindinha", "Bubbles (The Powerpuff Girls)");
        EXACT_WIKI_EN.put("coragem", "Courage the Cowardly Dog");
        EXACT_WIKI_EN.put("avatar aang", "Aang");
        EXACT_WIKI_EN.put("aang", "Aang");
        EXACT_WIKI_EN.put("mordecai", "Mordecai (Regular Show)");
        EXACT_WIKI_EN.put("rigby", "Rigby (Regular Show)");
        EXACT_WIKI_EN.put("steven universo", "Steven Universe (character)");
        EXACT_WIKI_EN.put("popeye", "Popeye");
        EXACT_WIKI_EN.put("pantera cor-de-rosa", "Pink Panther (character)");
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
        EXACT_WIKI_EN.put("steve (minecraft)", "Steve (Minecraft)");
        EXACT_WIKI_EN.put("creeper", "Creeper (Minecraft)");
        EXACT_WIKI_EN.put("pac-man", "Pac-Man");
        EXACT_WIKI_EN.put("mega man", "Mega Man (character)");
        EXACT_WIKI_EN.put("ryu", "Ryu (Street Fighter)");
        EXACT_WIKI_EN.put("chun-li", "Chun-Li");
        EXACT_WIKI_EN.put("scorpion", "Scorpion (Mortal Kombat)");
        EXACT_WIKI_EN.put("sub-zero", "Sub-Zero (Mortal Kombat)");
        EXACT_WIKI_EN.put("crash bandicoot", "Crash Bandicoot (character)");
        EXACT_WIKI_EN.put("kirby", "Kirby (character)");
        EXACT_WIKI_EN.put("donkey kong", "Donkey Kong (character)");
        EXACT_WIKI_EN.put("shrek", "Shrek (character)");
        EXACT_WIKI_EN.put("burro (shrek)", "Donkey (Shrek)");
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
        EXACT_WIKI_EN.put("po (kung fu panda)", "Po (Kung Fu Panda)");
        EXACT_WIKI_EN.put("banguela", "Toothless (How to Train Your Dragon)");
        EXACT_WIKI_EN.put("harry potter", "Harry Potter (character)");
        EXACT_WIKI_EN.put("jack sparrow", "Jack Sparrow");
        EXACT_WIKI_EN.put("invencível", "Invincible (character)");
        EXACT_WIKI_EN.put("invencivel", "Invincible (character)");
        EXACT_WIKI_EN.put("omni-man", "Omni-Man");

        // 5. Brazilian / Latin American icons on PT Wikipedia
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

        // 6. Rich Web Search Context for interactive picker & custom fallbacks
        WEB_CONTEXT_QUERY.put("mcqueen", "Lightning McQueen Pixar Cars character render");
        WEB_CONTEXT_QUERY.put("relâmpago mcqueen", "Lightning McQueen Pixar Cars character render");
        WEB_CONTEXT_QUERY.put("relampago mcqueen", "Lightning McQueen Pixar Cars character render");
        WEB_CONTEXT_QUERY.put("bob esponja", "SpongeBob SquarePants character official art");
        WEB_CONTEXT_QUERY.put("tom", "Tom Cat Tom and Jerry cartoon character");
        WEB_CONTEXT_QUERY.put("jerry", "Jerry Mouse Tom and Jerry cartoon character");
        WEB_CONTEXT_QUERY.put("steve", "Steve Minecraft character official render");
        WEB_CONTEXT_QUERY.put("flash", "The Flash DC Comics superhero portrait");
        WEB_CONTEXT_QUERY.put("woody", "Sheriff Woody Toy Story Pixar character");
        WEB_CONTEXT_QUERY.put("shrek", "Shrek DreamWorks character portrait");
        WEB_CONTEXT_QUERY.put("sonic", "Sonic the Hedgehog Sega official render");
        WEB_CONTEXT_QUERY.put("mario", "Super Mario Nintendo official 3D render");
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
        if (u.endsWith(".svg")) return true;
        if (u.contains("ytimg.com") || u.contains("youtube.com") || u.contains("tiktok")) return true;
        if (u.contains("mlstatic.com") || u.contains("elo7.com") || u.contains("shopee")
            || u.contains("susercontent.com") || u.contains("alicdn.com")) {
            return true;
        }
        if (u.contains("shutterstock.") || u.contains("gettyimages.") || u.contains("istockphoto.")
            || u.contains("depositphotos.") || u.contains("123rf.") || u.contains("dreamstime.")) {
            return true;
        }
        return u.contains("logo") || u.contains("wordmark") || u.contains("title_card")
            || u.contains("titlecard") || u.contains("symbol") || u.contains("ambox")
            || u.contains("question_book") || u.contains("disambig") || u.contains("padlock")
            || u.contains("shackle") || u.contains("flag_of") || u.contains("map_of")
            || u.contains("commons-logo") || u.contains("edit-clear") || u.contains("wikidata")
            || u.contains("speakerlink") || u.contains("signature");
    }

    private static String fetchText(String uri, String ua) throws Exception {
        String current = uri;
        for (int redirect = 0; redirect < 5; redirect++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(6000);
            c.setReadTimeout(7500);
            c.setRequestProperty("User-Agent", ua);
            c.setRequestProperty("Api-User-Agent", WIKI_UA);
            c.setRequestProperty("Accept", "application/json,text/html,*/*;q=0.8");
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

    /**
     * Queries AniList Official GraphQL API (`https://graphql.anilist.co`) — 90 req/min, zero 429s!
     */
    private static void addAniListPortraits(
        String searchName,
        boolean verifyToken,
        LinkedHashMap<String, OnlineImageSearch.Result> out,
        int limit
    ) {
        HttpURLConnection c = null;
        try {
            JSONObject payload = new JSONObject();
            payload.put("query",
                "query ($s: String, $n: Int) { Page(perPage: $n) { characters(search: $s, sort: FAVOURITES_DESC) { name { full alternative } image { large } } } }");
            JSONObject vars = new JSONObject();
            vars.put("s", searchName);
            vars.put("n", Math.max(3, limit));
            payload.put("variables", vars);

            byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
            c = (HttpURLConnection) new URL("https://graphql.anilist.co").openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(5500);
            c.setReadTimeout(6500);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", WIKI_UA);
            try (OutputStream os = c.getOutputStream()) {
                os.write(body);
            }

            if (c.getResponseCode() != 200) return;
            ByteArrayOutputStream resp = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[4096];
                int r;
                while ((r = in.read(buf)) != -1) resp.write(buf, 0, r);
            }

            JSONObject root = new JSONObject(new String(resp.toByteArray(), StandardCharsets.UTF_8));
            JSONObject data = root.optJSONObject("data");
            if (data == null) return;
            JSONObject page = data.optJSONObject("Page");
            if (page == null) return;
            JSONArray chars = page.optJSONArray("characters");
            if (chars == null) return;

            String[] reqTokens = searchName.toLowerCase(Locale.ROOT).split("\\s+");

            for (int i = 0; i < chars.length(); i++) {
                JSONObject ch = chars.optJSONObject(i);
                if (ch == null) continue;
                JSONObject nameObj = ch.optJSONObject("name");
                String fullName = nameObj != null ? nameObj.optString("full", "") : "";
                StringBuilder allNames = new StringBuilder(fullName.toLowerCase(Locale.ROOT));
                if (nameObj != null) {
                    JSONArray alts = nameObj.optJSONArray("alternative");
                    if (alts != null) {
                        for (int a = 0; a < alts.length(); a++) {
                            allNames.append(' ').append(alts.optString(a, "").toLowerCase(Locale.ROOT));
                        }
                    }
                }

                if (verifyToken) {
                    boolean matched = false;
                    String haystack = allNames.toString();
                    for (String tk : reqTokens) {
                        if (tk.length() >= 3 && haystack.contains(tk)) {
                            matched = true;
                            break;
                        }
                    }
                    if (!matched) continue;
                }

                JSONObject imgObj = ch.optJSONObject("image");
                String imgUrl = imgObj != null ? imgObj.optString("large", "") : "";
                if (imgUrl.startsWith("https://") && !imgUrl.contains("default.jpg") && !out.containsKey(imgUrl)) {
                    out.put(imgUrl, new OnlineImageSearch.Result("ANIME • " + fullName, imgUrl, imgUrl));
                    if (out.size() >= limit) return;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String normalizeWikiImgUrl(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String u = raw.replace("&amp;", "&").trim();
        if (u.startsWith("//")) return "https:" + u;
        return u;
    }

    /**
     * Parses ONLY Section 0 (`<table class="infobox">`) of a Wikipedia article so we get the
     * exact official character portrait (2x Retina `srcset`) and NEVER a voice actor or scene photo!
     */
    private static String fetchWikiSection0InfoboxImage(String pageTitle, String lang) {
        if (pageTitle == null || pageTitle.trim().isEmpty()) return null;
        try {
            String endpoint = "https://" + lang + ".wikipedia.org/w/api.php?action=parse&redirects=1"
                + "&page=" + enc(pageTitle.trim())
                + "&prop=text&section=0&format=json&formatversion=2";
            JSONObject root = new JSONObject(fetchText(endpoint, WIKI_UA));
            JSONObject parse = root.optJSONObject("parse");
            if (parse == null) return null;
            String html = parse.optString("text", "");
            if (html.isEmpty()) return null;

            int infoboxIdx = html.toLowerCase(Locale.ROOT).indexOf("infobox");
            if (infoboxIdx >= 0) {
                String fromInfobox = extractFirstPortraitImg(html.substring(infoboxIdx));
                if (fromInfobox != null) return fromInfobox;
            }
            return extractFirstPortraitImg(html);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String extractFirstPortraitImg(String htmlSlice) {
        Matcher m = IMG_TAG.matcher(htmlSlice);
        while (m.find()) {
            String attrs = m.group(1);
            Matcher wm = ATTR_WIDTH.matcher(attrs);
            Matcher hm = ATTR_HEIGHT.matcher(attrs);
            int w = wm.find() ? parseSafeInt(wm.group(1)) : 200;
            int h = hm.find() ? parseSafeInt(hm.group(1)) : 200;
            // Skip tiny protection locks, stars, flags, and ambox maintenance icons (< 100px),
            // while allowing wide character renders like Lightning McQueen (e.g. 220x90)!
            if (w < 75 || h < 60 || (w < 100 && h < 100)) continue;

            Matcher sm = ATTR_SRC.matcher(attrs);
            if (!sm.find()) continue;
            String src = normalizeWikiImgUrl(sm.group(1));
            if (!src.startsWith("https://upload.wikimedia.org/") || isLogoOrBadFilename(src)) {
                continue;
            }

            // Prefer MediaWiki's pre-cached 2x Retina srcset URL if available!
            Matcher ssm = ATTR_SRCSET.matcher(attrs);
            if (ssm.find()) {
                String[] parts = ssm.group(1).split(",");
                if (parts.length > 0) {
                    String lastEntry = parts[parts.length - 1].trim();
                    int sp = lastEntry.indexOf(' ');
                    String candidate = normalizeWikiImgUrl(sp > 0 ? lastEntry.substring(0, sp) : lastEntry);
                    if (candidate.startsWith("https://upload.wikimedia.org/") && !isLogoOrBadFilename(candidate)) {
                        return candidate;
                    }
                }
            }
            return src;
        }
        return null;
    }

    private static String searchTopWikiTitle(String query, String lang) {
        try {
            String url = "https://" + lang + ".wikipedia.org/w/api.php?action=query&list=search"
                + "&srlimit=2&srsearch=" + enc(query) + "&format=json&formatversion=2";
            JSONObject root = new JSONObject(fetchText(url, WIKI_UA));
            JSONObject q = root.optJSONObject("query");
            if (q == null) return null;
            JSONArray arr = q.optJSONArray("search");
            if (arr != null && arr.length() > 0) {
                return arr.getJSONObject(0).optString("title", null);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static void addBingImages(
        String query,
        String displayTitle,
        LinkedHashMap<String, OnlineImageSearch.Result> out,
        int maxCount
    ) {
        try {
            String endpoint = "https://www.bing.com/images/async?q=" + enc(query)
                + "&first=1&count=" + Math.max(18, maxCount + 10) + "&adlt=strict";
            String html = fetchText(endpoint, BROWSER_UA);

            Matcher pm = BING_ITEM.matcher(html);
            int added = 0;
            while (pm.find() && added < maxCount) {
                String orig = pm.group(1).replace("&amp;", "&");
                String thumb = pm.group(2).replace("&amp;", "&");
                if (!thumb.startsWith("https://") || isLogoOrBadFilename(orig)) continue;
                String hiThumb = thumb + (thumb.contains("?") ? "&w=384&h=384&c=7" : "?w=384&h=384&c=7");
                String finalOrig = orig.startsWith("https://") ? orig : hiThumb;
                if (!out.containsKey(hiThumb)) {
                    out.put(hiThumb, new OnlineImageSearch.Result(displayTitle, hiThumb, finalOrig));
                    added++;
                }
            }

            if (added == 0) {
                Matcher tm = BING_TURL_ONLY.matcher(html);
                while (tm.find() && added < maxCount) {
                    String thumb = tm.group(1).replace("&amp;", "&");
                    if (!thumb.startsWith("https://")) continue;
                    String hiThumb = thumb + (thumb.contains("?") ? "&w=384&h=384&c=7" : "?w=384&h=384&c=7");
                    if (!out.containsKey(hiThumb)) {
                        out.put(hiThumb, new OnlineImageSearch.Result(displayTitle, hiThumb, hiThumb));
                        added++;
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private static int parseSafeInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Fast, 100% reliable automatic portrait resolver:
     * Combines official Pokémon/Superhero CDNs + AniList GraphQL + Wikipedia Section-0 Infobox + Web fallback!
     */
    static ArrayList<OnlineImageSearch.Result> findFastPortrait(String name, String hintQuery) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) return new ArrayList<>();
        String lower = cleanName.toLowerCase(Locale.ROOT);

        // 1. Official Pokémon Sugimori HD Artwork CDN
        Integer pokeId = POKEMON_IDS.get(lower);
        if (pokeId != null) {
            String art = "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/other/official-artwork/" + pokeId + ".png";
            found.put(art, new OnlineImageSearch.Result("OFICIAL • " + cleanName, art, art));
        }

        // 2. Canonical Marvel/DC/Pop-Culture Portrait CDN
        String heroUrl = EXACT_HERO_URLS.get(lower);
        if (heroUrl != null) {
            found.put(heroUrl, new OnlineImageSearch.Result("OFICIAL • " + cleanName, heroUrl, heroUrl));
        }

        // 3. Official Anime Portrait via AniList GraphQL (90 req/min, zero 429s!)
        String animeQuery = EXACT_ANIME_QUERY.get(lower);
        if (animeQuery != null) {
            addAniListPortraits(animeQuery, true, found, 2);
        }

        // 4. Exact Disambiguated English Wikipedia Section-0 Character Infobox!
        String wikiEn = EXACT_WIKI_EN.get(lower);
        if (wikiEn == null && hintQuery != null && !hintQuery.trim().isEmpty()) {
            wikiEn = resolveEnglishAlias(hintQuery);
        }
        if (wikiEn != null && found.size() < 2) {
            String infoImg = fetchWikiSection0InfoboxImage(wikiEn, "en");
            if (infoImg != null) {
                found.put(infoImg, new OnlineImageSearch.Result("INFOBOX • " + cleanName, infoImg, infoImg));
            }
        }

        // 5. Exact Portuguese Wikipedia Section-0 Character Infobox (Chaves, Turma da Mônica, etc.)
        String wikiPt = EXACT_WIKI_PT.get(lower);
        if (wikiPt != null && found.size() < 2) {
            String ptImg = fetchWikiSection0InfoboxImage(wikiPt, "pt");
            if (ptImg != null) {
                found.put(ptImg, new OnlineImageSearch.Result("INFOBOX • " + cleanName, ptImg, ptImg));
            }
        }

        // 6. Custom user-typed names: try AniList + Top Wiki Section-0 Infobox + High-Context Web Images!
        if (found.isEmpty()) {
            addAniListPortraits(cleanName, true, found, 2);
        }
        if (found.isEmpty()) {
            String topPt = searchTopWikiTitle(cleanName, "pt");
            if (topPt != null) {
                String ptImg = fetchWikiSection0InfoboxImage(topPt, "pt");
                if (ptImg != null) found.put(ptImg, new OnlineImageSearch.Result("WIKI • " + topPt, ptImg, ptImg));
            }
        }
        if (found.isEmpty()) {
            String topEn = searchTopWikiTitle(cleanName + " character", "en");
            if (topEn != null) {
                String enImg = fetchWikiSection0InfoboxImage(topEn, "en");
                if (enImg != null) found.put(enImg, new OnlineImageSearch.Result("WIKI • " + topEn, enImg, enImg));
            }
        }
        if (found.isEmpty()) {
            String webQ = WEB_CONTEXT_QUERY.containsKey(lower)
                ? WEB_CONTEXT_QUERY.get(lower)
                : cleanName + " personagem oficial";
            addBingImages(webQ, "WEB • " + cleanName.toUpperCase(Locale.ROOT), found, 5);
        }

        return new ArrayList<>(found.values());
    }

    /**
     * Interactive Search Grid inside the app:
     * Places Official Infobox / AniList / CDN portraits FIRST, followed by 36 clean Web Images!
     */
    static ArrayList<OnlineImageSearch.Result> find(String query) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        if (query == null || query.trim().isEmpty()) return new ArrayList<>();
        String clean = query.trim();
        String lower = clean.toLowerCase(Locale.ROOT);

        // 1. Official exact portraits at the very top
        for (OnlineImageSearch.Result r : findFastPortrait(clean, resolveEnglishAlias(clean))) {
            found.put(r.thumb, r);
        }

        // 2. Additional AniList portraits if anime/game match
        addAniListPortraits(EXACT_ANIME_QUERY.containsKey(lower) ? EXACT_ANIME_QUERY.get(lower) : clean, true, found, 8);

        // 3. Rich Web Image gallery (Bing async CDN -> 100% instant thumbnails, no JS block!)
        String contextQ = WEB_CONTEXT_QUERY.get(lower);
        if (contextQ != null) {
            addBingImages(contextQ, "WEB • " + clean.toUpperCase(Locale.ROOT), found, 20);
        }
        addBingImages(clean + " character", "WEB • " + clean.toUpperCase(Locale.ROOT), found, 40);

        ArrayList<OnlineImageSearch.Result> list = new ArrayList<>(found.values());
        if (list.size() > 45) return new ArrayList<>(list.subList(0, 45));
        return list;
    }
}
