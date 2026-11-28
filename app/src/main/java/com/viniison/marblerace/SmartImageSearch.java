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
 * Google Images Character Portrait Search (v3.3-google):
 * Uses Google Images (`google.com/search?tbm=isch`) as the primary engine with:
 *  - Rich franchise/context queries for known characters so ambiguous names ("Tom", "McQueen", "Flash", "Steve")
 *    never return actors or out-of-context photos;
 *  - Direct Google Images search for any custom name typed by the user;
 *  - Domain & aspect-ratio filtering that blocks YouTube clickbait thumbnails (`ytimg.com`),
 *    e-commerce party/mug merchandise (`mlstatic`, `elo7`, `shopee`, `alicdn`), watermarked stock sites,
 *    and wide banners — keeping only clean, high-context character portraits;
 *  - Paired `(gstaticThumbnail, fullResOriginal)` URLs so every Google result has both HD resolution
 *    and an instant 100%-reliable `encrypted-tbn0.gstatic.com` fallback.
 */
final class SmartImageSearch {
    private static final String DESKTOP_CHROME_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
    private static final String BASIC_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final String WIKI_UA =
        "MarbleRaceStudio/3.3 (https://github.com/ViniIsOn/MarbleRace; studio@marblerace.app)";
    private static final String GOOGLE_CONSENT_COOKIE =
        "CONSENT=YES+cb.20240115-07-p0.pt+FX+999; SOCS=CAISHAgBEhJnd3NfMjAyNDA1MTUtMF9SQzIaAnB0IAEaBgiA_LyaBg";

    // Forward pair in Google Images payload: ["https://encrypted-tbn0.gstatic.com/...", thH, thW] ... ["https://orig...", orH, orW]
    private static final Pattern GOOGLE_PAIR_FWD = Pattern.compile(
        "\\[\\s*\"(https://encrypted-tbn0\\.gstatic\\.com/images\\?q=tbn:[^\"]+)\"\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\]"
        + "(?:(?!https://encrypted-tbn0\\.gstatic\\.com).){0,180}?"
        + "\\[\\s*\"(https://(?!encrypted-tbn0\\.gstatic\\.com)[^\"]+)\"\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\]",
        Pattern.DOTALL
    );

    // Reverse pair in Google Images payload: ["https://orig...", orH, orW] ... ["https://encrypted-tbn0.gstatic.com/...", thH, thW]
    private static final Pattern GOOGLE_PAIR_REV = Pattern.compile(
        "\\[\\s*\"(https://(?!encrypted-tbn0\\.gstatic\\.com)[^\"]+)\"\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\]"
        + "(?:(?!https://encrypted-tbn0\\.gstatic\\.com).){0,180}?"
        + "\\[\\s*\"(https://encrypted-tbn0\\.gstatic\\.com/images\\?q=tbn:[^\"]+)\"\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\]",
        Pattern.DOTALL
    );

    // Standalone Google thumbnail URLs (used for gbv=1 basic HTML fallback)
    private static final Pattern GOOGLE_GSTATIC_THUMB = Pattern.compile(
        "(https://encrypted-tbn0\\.gstatic\\.com/images\\?q=tbn:[A-Za-z0-9_-]+(?:&s)?)"
    );

    // Rich Google Images search queries for ambiguous/famous characters so results always have 100% context
    private static final Map<String, String> GOOGLE_CONTEXT_QUERY = new HashMap<>();
    // Backup exact CDNs ONLY if Google is unreachable on a restricted network
    private static final Map<String, Integer> POKEMON_IDS = new HashMap<>();
    private static final Map<String, String> EXACT_HERO_URLS = new HashMap<>();

    static {
        // Cartoons
        GOOGLE_CONTEXT_QUERY.put("bob esponja", "Bob Esponja SpongeBob SquarePants personagem oficial");
        GOOGLE_CONTEXT_QUERY.put("spongebob", "SpongeBob SquarePants character official art");
        GOOGLE_CONTEXT_QUERY.put("patrick", "Patrick Estrela SpongeBob character official");
        GOOGLE_CONTEXT_QUERY.put("patrick estrela", "Patrick Estrela SpongeBob character official");
        GOOGLE_CONTEXT_QUERY.put("lula molusco", "Lula Molusco Squidward SpongeBob character");
        GOOGLE_CONTEXT_QUERY.put("mickey", "Mickey Mouse Disney character official render");
        GOOGLE_CONTEXT_QUERY.put("mickey mouse", "Mickey Mouse Disney character official render");
        GOOGLE_CONTEXT_QUERY.put("pato donald", "Donald Duck Disney character official render");
        GOOGLE_CONTEXT_QUERY.put("pernalonga", "Pernalonga Bugs Bunny Looney Tunes character");
        GOOGLE_CONTEXT_QUERY.put("patolino", "Patolino Daffy Duck Looney Tunes character");
        GOOGLE_CONTEXT_QUERY.put("tom", "Tom Cat Tom and Jerry cartoon character");
        GOOGLE_CONTEXT_QUERY.put("jerry", "Jerry Mouse Tom and Jerry cartoon character");
        GOOGLE_CONTEXT_QUERY.put("scooby-doo", "Scooby-Doo cartoon character official");
        GOOGLE_CONTEXT_QUERY.put("scooby doo", "Scooby-Doo cartoon character official");
        GOOGLE_CONTEXT_QUERY.put("ben 10", "Ben 10 Ben Tennyson Cartoon Network personagem");
        GOOGLE_CONTEXT_QUERY.put("finn", "Finn the Human Adventure Time character");
        GOOGLE_CONTEXT_QUERY.put("jake", "Jake the Dog Adventure Time character");
        GOOGLE_CONTEXT_QUERY.put("gumball", "Gumball Watterson Amazing World of Gumball character");
        GOOGLE_CONTEXT_QUERY.put("darwin", "Darwin Watterson Amazing World of Gumball character");
        GOOGLE_CONTEXT_QUERY.put("pica-pau", "Pica-Pau Woody Woodpecker cartoon character");
        GOOGLE_CONTEXT_QUERY.put("pica pau", "Pica-Pau Woody Woodpecker cartoon character");
        GOOGLE_CONTEXT_QUERY.put("homer simpson", "Homer Simpson The Simpsons character official");
        GOOGLE_CONTEXT_QUERY.put("homer", "Homer Simpson The Simpsons character official");
        GOOGLE_CONTEXT_QUERY.put("bart simpson", "Bart Simpson The Simpsons character official");
        GOOGLE_CONTEXT_QUERY.put("rick sanchez", "Rick Sanchez Rick and Morty character");
        GOOGLE_CONTEXT_QUERY.put("morty", "Morty Smith Rick and Morty character");
        GOOGLE_CONTEXT_QUERY.put("avatar aang", "Aang Avatar The Last Airbender character");
        GOOGLE_CONTEXT_QUERY.put("aang", "Aang Avatar The Last Airbender character");
        GOOGLE_CONTEXT_QUERY.put("mordecai", "Mordecai Regular Show character");
        GOOGLE_CONTEXT_QUERY.put("rigby", "Rigby Regular Show character");
        GOOGLE_CONTEXT_QUERY.put("popeye", "Popeye cartoon character official");
        GOOGLE_CONTEXT_QUERY.put("chaves", "Chaves personagem Roberto Gomez Bolanos rosto");
        GOOGLE_CONTEXT_QUERY.put("seu madruga", "Seu Madruga Don Ramon Chaves personagem");
        GOOGLE_CONTEXT_QUERY.put("quico", "Quico Kiko Chaves personagem");
        GOOGLE_CONTEXT_QUERY.put("kiko", "Quico Kiko Chaves personagem");
        GOOGLE_CONTEXT_QUERY.put("monica", "Monica Turma da Monica personagem Mauricio de Sousa");
        GOOGLE_CONTEXT_QUERY.put("mônica", "Monica Turma da Monica personagem Mauricio de Sousa");
        GOOGLE_CONTEXT_QUERY.put("cebolinha", "Cebolinha Turma da Monica personagem");
        GOOGLE_CONTEXT_QUERY.put("cascao", "Cascao Turma da Monica personagem");
        GOOGLE_CONTEXT_QUERY.put("cascão", "Cascao Turma da Monica personagem");
        GOOGLE_CONTEXT_QUERY.put("magali", "Magali Turma da Monica personagem");

        // Games
        GOOGLE_CONTEXT_QUERY.put("mario", "Super Mario Nintendo character official 3D render");
        GOOGLE_CONTEXT_QUERY.put("super mario", "Super Mario Nintendo character official 3D render");
        GOOGLE_CONTEXT_QUERY.put("luigi", "Luigi Super Mario Nintendo character official render");
        GOOGLE_CONTEXT_QUERY.put("bowser", "Bowser Super Mario Nintendo character official render");
        GOOGLE_CONTEXT_QUERY.put("yoshi", "Yoshi Super Mario Nintendo character official render");
        GOOGLE_CONTEXT_QUERY.put("princesa peach", "Princess Peach Super Mario official render");
        GOOGLE_CONTEXT_QUERY.put("sonic", "Sonic the Hedgehog Sega character official render");
        GOOGLE_CONTEXT_QUERY.put("shadow", "Shadow the Hedgehog Sonic character official render");
        GOOGLE_CONTEXT_QUERY.put("tails", "Miles Tails Prower Sonic character official render");
        GOOGLE_CONTEXT_QUERY.put("knuckles", "Knuckles the Echidna Sonic character official render");
        GOOGLE_CONTEXT_QUERY.put("pikachu", "Pikachu Pokemon official artwork");
        GOOGLE_CONTEXT_QUERY.put("charizard", "Charizard Pokemon official artwork");
        GOOGLE_CONTEXT_QUERY.put("mewtwo", "Mewtwo Pokemon official artwork");
        GOOGLE_CONTEXT_QUERY.put("link", "Link Legend of Zelda Nintendo character art");
        GOOGLE_CONTEXT_QUERY.put("kratos", "Kratos God of War PlayStation character portrait");
        GOOGLE_CONTEXT_QUERY.put("steve", "Steve Minecraft character official render");
        GOOGLE_CONTEXT_QUERY.put("steve (minecraft)", "Steve Minecraft character official render");
        GOOGLE_CONTEXT_QUERY.put("creeper", "Creeper Minecraft official render");
        GOOGLE_CONTEXT_QUERY.put("pac-man", "Pac-Man Namco character official render");
        GOOGLE_CONTEXT_QUERY.put("ryu", "Ryu Street Fighter Capcom character portrait");
        GOOGLE_CONTEXT_QUERY.put("chun-li", "Chun-Li Street Fighter Capcom character portrait");
        GOOGLE_CONTEXT_QUERY.put("scorpion", "Scorpion Mortal Kombat character portrait");
        GOOGLE_CONTEXT_QUERY.put("sub-zero", "Sub-Zero Mortal Kombat character portrait");
        GOOGLE_CONTEXT_QUERY.put("crash bandicoot", "Crash Bandicoot character official render");
        GOOGLE_CONTEXT_QUERY.put("kirby", "Kirby Nintendo character official render");
        GOOGLE_CONTEXT_QUERY.put("donkey kong", "Donkey Kong Nintendo character official render");

        // Movies & 3D Animation
        GOOGLE_CONTEXT_QUERY.put("shrek", "Shrek DreamWorks character portrait official");
        GOOGLE_CONTEXT_QUERY.put("gato de botas", "Puss in Boots Gato de Botas Shrek DreamWorks character");
        GOOGLE_CONTEXT_QUERY.put("mcqueen", "Lightning McQueen Relampago McQueen Disney Pixar Cars render");
        GOOGLE_CONTEXT_QUERY.put("relampago mcqueen", "Lightning McQueen Relampago McQueen Disney Pixar Cars render");
        GOOGLE_CONTEXT_QUERY.put("relâmpago mcqueen", "Lightning McQueen Relampago McQueen Disney Pixar Cars render");
        GOOGLE_CONTEXT_QUERY.put("woody", "Sheriff Woody Toy Story Disney Pixar character render");
        GOOGLE_CONTEXT_QUERY.put("buzz lightyear", "Buzz Lightyear Toy Story Disney Pixar character render");
        GOOGLE_CONTEXT_QUERY.put("buzz", "Buzz Lightyear Toy Story Disney Pixar character render");
        GOOGLE_CONTEXT_QUERY.put("stitch", "Stitch Lilo and Stitch Disney character official");
        GOOGLE_CONTEXT_QUERY.put("simba", "Simba The Lion King Disney character official");
        GOOGLE_CONTEXT_QUERY.put("elsa", "Elsa Frozen Disney character portrait official");
        GOOGLE_CONTEXT_QUERY.put("kung fu panda", "Po Kung Fu Panda DreamWorks character official");
        GOOGLE_CONTEXT_QUERY.put("po", "Po Kung Fu Panda DreamWorks character official");
        GOOGLE_CONTEXT_QUERY.put("banguela", "Toothless Banguela How to Train Your Dragon character");
        GOOGLE_CONTEXT_QUERY.put("darth vader", "Darth Vader Star Wars character portrait");
        GOOGLE_CONTEXT_QUERY.put("harry potter", "Harry Potter Daniel Radcliffe character portrait");
        GOOGLE_CONTEXT_QUERY.put("godzilla", "Godzilla MonsterVerse character portrait");
        GOOGLE_CONTEXT_QUERY.put("optimus prime", "Optimus Prime Transformers character render");

        // Anime
        GOOGLE_CONTEXT_QUERY.put("goku", "Son Goku Dragon Ball Super anime character official art");
        GOOGLE_CONTEXT_QUERY.put("vegeta", "Vegeta Dragon Ball Super anime character official art");
        GOOGLE_CONTEXT_QUERY.put("freeza", "Frieza Freeza Dragon Ball anime character official");
        GOOGLE_CONTEXT_QUERY.put("naruto", "Naruto Uzumaki anime character official portrait");
        GOOGLE_CONTEXT_QUERY.put("sasuke", "Sasuke Uchiha Naruto anime character official portrait");
        GOOGLE_CONTEXT_QUERY.put("kakashi", "Kakashi Hatake Naruto anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("itachi", "Itachi Uchiha Naruto anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("luffy", "Monkey D Luffy One Piece anime character official portrait");
        GOOGLE_CONTEXT_QUERY.put("zoro", "Roronoa Zoro One Piece anime character official portrait");
        GOOGLE_CONTEXT_QUERY.put("saitama", "Saitama One Punch Man anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("gojo", "Satoru Gojo Jujutsu Kaisen anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("gojo satoru", "Satoru Gojo Jujutsu Kaisen anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("sukuna", "Ryomen Sukuna Jujutsu Kaisen anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("tanjiro", "Tanjiro Kamado Demon Slayer anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("nezuko", "Nezuko Kamado Demon Slayer anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("ichigo", "Ichigo Kurosaki Bleach anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("deku", "Izuku Midoriya Deku My Hero Academia character portrait");
        GOOGLE_CONTEXT_QUERY.put("eren", "Eren Yeager Attack on Titan anime character portrait");
        GOOGLE_CONTEXT_QUERY.put("levi", "Levi Ackerman Attack on Titan anime character portrait");

        // Heroes & Villains
        GOOGLE_CONTEXT_QUERY.put("homem-aranha", "Spider-Man Homem Aranha Marvel character portrait");
        GOOGLE_CONTEXT_QUERY.put("homem aranha", "Spider-Man Homem Aranha Marvel character portrait");
        GOOGLE_CONTEXT_QUERY.put("homem de ferro", "Iron Man Homem de Ferro Marvel character portrait");
        GOOGLE_CONTEXT_QUERY.put("capitao america", "Captain America Marvel character portrait");
        GOOGLE_CONTEXT_QUERY.put("capitão américa", "Captain America Marvel character portrait");
        GOOGLE_CONTEXT_QUERY.put("batman", "Batman DC Comics superhero character portrait");
        GOOGLE_CONTEXT_QUERY.put("superman", "Superman DC Comics superhero character portrait");
        GOOGLE_CONTEXT_QUERY.put("deadpool", "Deadpool Marvel superhero character portrait");
        GOOGLE_CONTEXT_QUERY.put("wolverine", "Wolverine Marvel X-Men character portrait");
        GOOGLE_CONTEXT_QUERY.put("coringa", "Joker Coringa DC Comics character portrait");
        GOOGLE_CONTEXT_QUERY.put("flash", "The Flash Barry Allen DC superhero portrait");
        GOOGLE_CONTEXT_QUERY.put("hulk", "Hulk Marvel superhero character portrait");
        GOOGLE_CONTEXT_QUERY.put("thanos", "Thanos Marvel character portrait");
        GOOGLE_CONTEXT_QUERY.put("thor", "Thor Marvel superhero character portrait");
        GOOGLE_CONTEXT_QUERY.put("venom", "Venom Marvel character portrait");

        // Offline/Firewall emergency backup CDNs
        POKEMON_IDS.put("pikachu", 25);
        POKEMON_IDS.put("charizard", 6);
        POKEMON_IDS.put("mewtwo", 150);

        String heroBase = "https://cdn.jsdelivr.net/gh/akabab/superhero-api@0.3.0/api/images/md/";
        EXACT_HERO_URLS.put("homem-aranha", heroBase + "620-spider-man.jpg");
        EXACT_HERO_URLS.put("batman", heroBase + "70-batman.jpg");
        EXACT_HERO_URLS.put("homem de ferro", heroBase + "346-iron-man.jpg");
        EXACT_HERO_URLS.put("superman", heroBase + "644-superman.jpg");
        EXACT_HERO_URLS.put("deadpool", heroBase + "213-deadpool.jpg");
        EXACT_HERO_URLS.put("wolverine", heroBase + "717-wolverine.jpg");
        EXACT_HERO_URLS.put("hulk", heroBase + "332-hulk.jpg");
        EXACT_HERO_URLS.put("flash", heroBase + "265-flash-ii.jpg");
        EXACT_HERO_URLS.put("coringa", heroBase + "370-joker.jpg");
        EXACT_HERO_URLS.put("thanos", heroBase + "655-thanos.jpg");
    }

    private SmartImageSearch() {}

    private static String enc(String q) throws Exception {
        return URLEncoder.encode(q, "UTF-8");
    }

    static String resolveEnglishAlias(String raw) {
        if (raw == null) return "";
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        String ctx = GOOGLE_CONTEXT_QUERY.get(lower);
        return ctx != null ? ctx : raw.trim();
    }

    /**
     * Filters out clickbait YouTube video thumbnails, e-commerce mugs/cake-toppers,
     * stock watermarks, login-walled social links, and franchise wordmark logos.
     */
    private static boolean isUnwantedDomainOrLogo(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        if (u.endsWith(".svg")) return true;
        // Video scene screenshots (low character context inside circular marbles)
        if (u.contains("ytimg.com") || u.contains("youtube.com") || u.contains("tiktokcdn")
            || u.contains("tiktok.com") || u.contains("dailymotion.com") || u.contains("vimeo.com")) {
            return true;
        }
        // E-commerce merchandise (mugs, party cake toppers, backpacks, t-shirts)
        if (u.contains("mlstatic.com") || u.contains("mercadolivre") || u.contains("elo7.com")
            || u.contains("susercontent.com") || u.contains("shopee") || u.contains("alicdn.com")
            || u.contains("aliexpress") || u.contains("ltwebstatic.com") || u.contains("shein")
            || u.contains("magazineluiza") || u.contains("americanas.com") || u.contains("enjoei.com")) {
            return true;
        }
        // Watermarked stock agencies & login walls
        if (u.contains("shutterstock.") || u.contains("gettyimages.") || u.contains("istockphoto.")
            || u.contains("depositphotos.") || u.contains("123rf.") || u.contains("dreamstime.")
            || u.contains("alamy.") || u.contains("lookaside.fbsbx.com") || u.contains("instagram.com")) {
            return true;
        }
        // Google UI / blank assets / franchise logos
        return u.contains("google.com/") || u.contains("googleapis.com/")
            || u.contains("googleusercontent.com/a/") || u.contains("wordmark")
            || u.contains("title_card") || u.contains("commons-logo");
    }

    private static String fetchHtml(String uri, String ua, boolean sendGoogleCookie) throws Exception {
        String current = uri;
        for (int redirect = 0; redirect < 5; redirect++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(6500);
            c.setReadTimeout(7500);
            c.setRequestProperty("User-Agent", ua);
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json,*/*;q=0.8");
            c.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7");
            if (sendGoogleCookie) {
                c.setRequestProperty("Cookie", GOOGLE_CONSENT_COOKIE);
            }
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
                        if (data.size() + n > 2_200_000) break;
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

    private static String unescapeGoogleScript(String rawHtml) {
        return rawHtml
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\u002f", "/")
            .replace("\\x3d", "=")
            .replace("\\x26", "&")
            .replace("\\x22", "\"")
            .replace("\\/", "/")
            .replace("\\\"", "\"")
            .replace("&amp;", "&");
    }

    /**
     * Queries Google Images directly (`google.com/search?tbm=isch`) and extracts ranked character portraits.
     * Prioritizes square/portrait images (`0.52 <= w/h <= 1.55`) first so faces & bodies fit circular marbles cleanly!
     */
    private static void addGoogleImages(
        String query,
        String displayLabel,
        LinkedHashMap<String, OnlineImageSearch.Result> out,
        int maxResults,
        boolean strictAspectFirst
    ) {
        ArrayList<OnlineImageSearch.Result> portraitShaped = new ArrayList<>();
        ArrayList<OnlineImageSearch.Result> widerAcceptable = new ArrayList<>();

        // 1. Primary Desktop Google Images (returns both HD original URLs and gstatic CDN thumbnails)
        try {
            String googleUrl = "https://www.google.com/search?q=" + enc(query)
                + "&tbm=isch&hl=pt-BR&safe=active&ijn=0";
            String html = unescapeGoogleScript(fetchHtml(googleUrl, DESKTOP_CHROME_UA, true));

            parsePairedGoogleResults(html, GOOGLE_PAIR_FWD, true, displayLabel, portraitShaped, widerAcceptable);
            if (portraitShaped.size() + widerAcceptable.size() < 4) {
                parsePairedGoogleResults(html, GOOGLE_PAIR_REV, false, displayLabel, portraitShaped, widerAcceptable);
            }
        } catch (Exception ignored) {}

        for (OnlineImageSearch.Result r : portraitShaped) {
            if (out.size() >= maxResults) return;
            out.put(r.thumb, r);
        }
        if (!strictAspectFirst || out.isEmpty()) {
            for (OnlineImageSearch.Result r : widerAcceptable) {
                if (out.size() >= maxResults) return;
                out.put(r.thumb, r);
            }
        }

        // 2. Fallback Basic HTML Google Images (`gbv=1`) if desktop layout returned fewer than 3 results
        if (out.size() < 3) {
            try {
                String basicUrl = "https://www.google.com/search?q=" + enc(query)
                    + "&tbm=isch&gbv=1&hl=pt-BR&safe=active";
                String basicHtml = unescapeGoogleScript(fetchHtml(basicUrl, BASIC_MOBILE_UA, true));
                Matcher tm = GOOGLE_GSTATIC_THUMB.matcher(basicHtml);
                while (tm.find() && out.size() < maxResults) {
                    String gthumb = tm.group(1);
                    if (!out.containsKey(gthumb)) {
                        out.put(gthumb, new OnlineImageSearch.Result("GOOGLE • " + displayLabel, gthumb, gthumb));
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    private static void parsePairedGoogleResults(
        String cleanHtml,
        Pattern pattern,
        boolean gstaticFirst,
        String label,
        ArrayList<OnlineImageSearch.Result> portraitBucket,
        ArrayList<OnlineImageSearch.Result> widerBucket
    ) {
        Matcher m = pattern.matcher(cleanHtml);
        while (m.find()) {
            String gstatic = gstaticFirst ? m.group(1) : m.group(4);
            int thH = parseSafeInt(gstaticFirst ? m.group(2) : m.group(5));
            int thW = parseSafeInt(gstaticFirst ? m.group(3) : m.group(6));
            String orig = gstaticFirst ? m.group(4) : m.group(1);
            int orH = parseSafeInt(gstaticFirst ? m.group(5) : m.group(2));
            int orW = parseSafeInt(gstaticFirst ? m.group(6) : m.group(3));

            // Skip tiny top refinement chip icons (< 90px) and tiny icons (< 160px)
            if (thH < 90 || thW < 90 || orH < 160 || orW < 160) continue;
            if (orig.contains("gstatic.com") || isUnwantedDomainOrLogo(orig)) continue;

            float ratio = (float) orW / (float) orH;
            if (ratio > 1.95f || ratio < 0.38f) continue; // Reject ultra-wide banners & long vertical strips

            OnlineImageSearch.Result item = new OnlineImageSearch.Result("GOOGLE • " + label, gstatic, orig);
            if (ratio >= 0.52f && ratio <= 1.48f) {
                portraitBucket.add(item);
            } else {
                widerBucket.add(item);
            }
            if (portraitBucket.size() >= 36) break;
        }
    }

    private static int parseSafeInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Automatic portrait resolver for Raffle, First Launch & Rename:
     * Queries Google Images FIRST with full character context!
     */
    static ArrayList<OnlineImageSearch.Result> findFastPortrait(String name, String hintQuery) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) return new ArrayList<>();
        String lower = cleanName.toLowerCase(Locale.ROOT);

        // Build high-context Google Images query
        String googleQuery = GOOGLE_CONTEXT_QUERY.get(lower);
        if (googleQuery == null) {
            if (hintQuery != null && !hintQuery.trim().isEmpty() && !hintQuery.equalsIgnoreCase(cleanName)) {
                googleQuery = cleanName + " " + hintQuery.replace("(character)", "").trim();
            } else {
                googleQuery = cleanName;
            }
        }

        // 1. PRIMARY: Google Images Search!
        addGoogleImages(googleQuery, cleanName.toUpperCase(Locale.ROOT), found, 6, true);

        // 2. Emergency fallback ONLY if Google was unreachable
        if (found.isEmpty()) {
            Integer pokeId = POKEMON_IDS.get(lower);
            if (pokeId != null) {
                String art = "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/other/official-artwork/" + pokeId + ".png";
                found.put(art, new OnlineImageSearch.Result("POKÉMON • " + cleanName, art, art));
            }
            String heroUrl = EXACT_HERO_URLS.get(lower);
            if (heroUrl != null) {
                found.put(heroUrl, new OnlineImageSearch.Result("HERÓI • " + cleanName, heroUrl, heroUrl));
            }
            if (found.isEmpty()) {
                try {
                    String jikanUrl = "https://api.jikan.moe/v4/characters?q=" + enc(cleanName)
                        + "&limit=3&order_by=favorites&sort=desc";
                    JSONObject root = new JSONObject(fetchHtml(jikanUrl, WIKI_UA, false));
                    JSONArray data = root.optJSONArray("data");
                    if (data != null && data.length() > 0) {
                        JSONObject jpg = data.getJSONObject(0).optJSONObject("images").optJSONObject("jpg");
                        if (jpg != null) {
                            String u = jpg.optString("image_url");
                            if (u.startsWith("https://")) found.put(u, new OnlineImageSearch.Result("ANIME • " + cleanName, u, u));
                        }
                    }
                } catch (Exception ignored) {}
            }
        }

        return new ArrayList<>(found.values());
    }

    /**
     * Interactive Google Images picker search inside the app:
     * Returns up to 42 Google Images results directly for the user's query!
     */
    static ArrayList<OnlineImageSearch.Result> find(String query) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        if (query == null || query.trim().isEmpty()) return new ArrayList<>();
        String clean = query.trim();
        String lower = clean.toLowerCase(Locale.ROOT);

        // If user searched a known character name (e.g. "McQueen", "Tom", "Bob Esponja"), include rich context first,
        // then also include raw query results so custom edits always show exact Google Images hits!
        String richQuery = GOOGLE_CONTEXT_QUERY.get(lower);
        if (richQuery != null) {
            addGoogleImages(richQuery, clean.toUpperCase(Locale.ROOT), found, 24, false);
        }
        addGoogleImages(clean, clean.toUpperCase(Locale.ROOT), found, 42, false);

        return new ArrayList<>(found.values());
    }
}
