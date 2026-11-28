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
 * High-reliability multi-source character image finder:
 * 1. Bing Image Thumbnails (tse*.mm.bing.net direct JPEGs — fast, works for any character in PT/EN)
 * 2. Wikipedia PageImages with pilicense=any & pithumbsize=500 (official infobox portraits, standard step width)
 * 3. Jikan / MyAnimeList API (cdn.myanimelist.net anime & game character portraits)
 * 4. Wikimedia Commons with iiurlwidth=500 (standard step width)
 */
final class SmartImageSearch {
    private static final String BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final String WIKI_UA =
        "MarbleRaceStudio/3.1 (https://github.com/ViniIsOn/MarbleRace; studio@marblerace.app)";

    private static final Pattern BING_TURL = Pattern.compile("turl&quot;:&quot;(https://[^&\"\\\\]+)&quot;");
    private static final Pattern BING_MURL = Pattern.compile("murl&quot;:&quot;(https://[^&\"\\\\]+)&quot;");

    private static final Map<String, String> PT_EN_ALIASES = new HashMap<>();
    static {
        PT_EN_ALIASES.put("bob esponja", "SpongeBob SquarePants");
        PT_EN_ALIASES.put("homem-aranha", "Spider-Man");
        PT_EN_ALIASES.put("homem aranha", "Spider-Man");
        PT_EN_ALIASES.put("homem de ferro", "Iron Man");
        PT_EN_ALIASES.put("capitao america", "Captain America");
        PT_EN_ALIASES.put("capitão américa", "Captain America");
        PT_EN_ALIASES.put("relampago mcqueen", "Lightning McQueen");
        PT_EN_ALIASES.put("relâmpago mcqueen", "Lightning McQueen");
        PT_EN_ALIASES.put("mcqueen", "Lightning McQueen");
        PT_EN_ALIASES.put("pica-pau", "Woody Woodpecker");
        PT_EN_ALIASES.put("pica pau", "Woody Woodpecker");
        PT_EN_ALIASES.put("patrulha canina", "PAW Patrol");
        PT_EN_ALIASES.put("chaves", "El Chavo del Ocho");
        PT_EN_ALIASES.put("pernalonga", "Bugs Bunny");
        PT_EN_ALIASES.put("patolino", "Daffy Duck");
        PT_EN_ALIASES.put("meninas superpoderosas", "The Powerpuff Girls");
        PT_EN_ALIASES.put("tartarugas ninja", "Teenage Mutant Ninja Turtles");
        PT_EN_ALIASES.put("coringa", "Joker (character)");
        PT_EN_ALIASES.put("arlequina", "Harley Quinn");
        PT_EN_ALIASES.put("pantera negra", "Black Panther (character)");
        PT_EN_ALIASES.put("mulher-maravilha", "Wonder Woman");
        PT_EN_ALIASES.put("incrivel mundo de gumball", "Gumball Watterson");
        PT_EN_ALIASES.put("gumball", "Gumball Watterson");
        PT_EN_ALIASES.put("hora de aventura", "Finn the Human");
        PT_EN_ALIASES.put("finn", "Finn the Human");
        PT_EN_ALIASES.put("jake", "Jake the Dog");
        PT_EN_ALIASES.put("mordecai", "Mordecai (Regular Show)");
        PT_EN_ALIASES.put("rigby", "Rigby (Regular Show)");
        PT_EN_ALIASES.put("patrick", "Patrick Star");
        PT_EN_ALIASES.put("patrick estrela", "Patrick Star");
        PT_EN_ALIASES.put("lula molusco", "Squidward Tentacles");
        PT_EN_ALIASES.put("buzz", "Buzz Lightyear");
        PT_EN_ALIASES.put("woody", "Sheriff Woody");
        PT_EN_ALIASES.put("elsa", "Elsa (Frozen)");
        PT_EN_ALIASES.put("stitch", "Stitch (Lilo & Stitch)");
        PT_EN_ALIASES.put("banguela", "Toothless (How to Train Your Dragon)");
        PT_EN_ALIASES.put("shrek", "Shrek (character)");
        PT_EN_ALIASES.put("sonic", "Sonic the Hedgehog (character)");
        PT_EN_ALIASES.put("mario", "Mario");
        PT_EN_ALIASES.put("luigi", "Luigi");
        PT_EN_ALIASES.put("bowser", "Bowser");
        PT_EN_ALIASES.put("pikachu", "Pikachu");
        PT_EN_ALIASES.put("charizard", "Charizard");
        PT_EN_ALIASES.put("goku", "Goku");
        PT_EN_ALIASES.put("vegeta", "Vegeta");
        PT_EN_ALIASES.put("naruto", "Naruto Uzumaki");
        PT_EN_ALIASES.put("sasuke", "Sasuke Uchiha");
        PT_EN_ALIASES.put("luffy", "Monkey D. Luffy");
        PT_EN_ALIASES.put("zoro", "Roronoa Zoro");
        PT_EN_ALIASES.put("gojo", "Satoru Gojo");
        PT_EN_ALIASES.put("tanjiro", "Tanjiro Kamado");
        PT_EN_ALIASES.put("saitama", "Saitama (One-Punch Man)");
        PT_EN_ALIASES.put("mickey", "Mickey Mouse");
        PT_EN_ALIASES.put("batman", "Batman");
        PT_EN_ALIASES.put("superman", "Superman");
        PT_EN_ALIASES.put("hulk", "Hulk");
        PT_EN_ALIASES.put("deadpool", "Deadpool");
        PT_EN_ALIASES.put("wolverine", "Wolverine (character)");
        PT_EN_ALIASES.put("thanos", "Thanos");
    }

    private SmartImageSearch() {}

    private static String enc(String q) throws Exception {
        return URLEncoder.encode(q, "UTF-8");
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

    static String resolveEnglishAlias(String raw) {
        if (raw == null) return "";
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        String hit = PT_EN_ALIASES.get(lower);
        return hit != null ? hit : raw.trim();
    }

    /**
     * Fast single-portrait lookup for Raffle & Startup auto-avatars (avoids slow 5-API waterfall).
     */
    static ArrayList<OnlineImageSearch.Result> findFastPortrait(String name, String hintQuery) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        String qMain = (hintQuery != null && !hintQuery.trim().isEmpty()) ? hintQuery.trim() : name.trim();
        String enTitle = resolveEnglishAlias(name);

        // 1. Bing Direct Thumbnail Search (fastest & works for 99.9% of characters in PT/EN!)
        addBingThumbnails(name + " personagem rosto", found, 6);
        if (found.size() >= 3) return new ArrayList<>(found.values());

        // 2. Exact English Wikipedia Infobox with pilicense=any & standard pithumbsize=500
        try {
            String wikiUrl = "https://en.wikipedia.org/w/api.php?action=query&redirects=1"
                + "&titles=" + enc(enTitle)
                + "&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2";
            addWiki(fetchJson(wikiUrl), found, "WIKIPEDIA");
        } catch (Exception ignored) {}

        // 3. Jikan (Anime / Games)
        if (found.size() < 2) {
            try {
                String jikanUrl = "https://api.jikan.moe/v4/characters?q=" + enc(qMain)
                    + "&limit=5&order_by=favorites&sort=desc";
                addJikan(fetchJson(jikanUrl), found);
            } catch (Exception ignored) {}
        }

        if (found.isEmpty() && !qMain.equalsIgnoreCase(name)) {
            addBingThumbnails(qMain + " character", found, 6);
        }

        return new ArrayList<>(found.values());
    }

    /**
     * Full interactive search grid (returns up to 48 diverse character images).
     */
    static ArrayList<OnlineImageSearch.Result> find(String query) {
        LinkedHashMap<String, OnlineImageSearch.Result> found = new LinkedHashMap<>();
        if (query == null || query.trim().isEmpty()) return new ArrayList<>();
        String clean = query.trim();
        String enAlias = resolveEnglishAlias(clean);

        // 1. Bing Image Thumbnails (instant square JPEGs on mm.bing.net CDN)
        addBingThumbnails(clean, found, 24);

        // 2. Exact Wikipedia Title (pilicense=any + standard 500px step!)
        try {
            String endpoint = "https://en.wikipedia.org/w/api.php?action=query&redirects=1"
                + "&titles=" + enc(enAlias)
                + "&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2";
            addWiki(fetchJson(endpoint), found, "WIKIPEDIA");
        } catch (Exception ignored) {}

        // 3. Jikan Anime/Games Character Portraits
        try {
            String endpoint = "https://api.jikan.moe/v4/characters?q=" + enc(enAlias)
                + "&limit=10&order_by=favorites&sort=desc";
            addJikan(fetchJson(endpoint), found);
        } catch (Exception ignored) {}

        // 4. Wikipedia Search Generator (EN & PT with pilicense=any & pithumbsize=500!)
        for (String lang : new String[]{"en", "pt"}) {
            try {
                String qTerm = lang.equals("en") ? enAlias : clean;
                String endpoint = "https://" + lang + ".wikipedia.org/w/api.php?action=query"
                    + "&generator=search&gsrnamespace=0&gsrlimit=12&gsrsearch=" + enc(qTerm)
                    + "&prop=pageimages&pilicense=any&piprop=thumbnail&pithumbsize=500&format=json&formatversion=2";
                addWiki(fetchJson(endpoint), found, "WIKIPEDIA");
            } catch (Exception ignored) {}
        }

        // 5. Wikimedia Commons (standard iiurlwidth=500!)
        if (found.size() < 12) {
            try {
                String endpoint = "https://commons.wikimedia.org/w/api.php?action=query"
                    + "&generator=search&gsrnamespace=6&gsrlimit=20&gsrsearch=" + enc(enAlias)
                    + "&prop=imageinfo&iiprop=url%7Cmime&iiurlwidth=500&format=json&formatversion=2";
                addCommons(fetchJson(endpoint), found);
            } catch (Exception ignored) {}
        }

        ArrayList<OnlineImageSearch.Result> list = new ArrayList<>(found.values());
        if (list.size() > 48) return new ArrayList<>(list.subList(0, 48));
        return list;
    }

    private static void addBingThumbnails(String query, LinkedHashMap<String, OnlineImageSearch.Result> results, int maxCount) {
        try {
            String endpoint = "https://www.bing.com/images/async?q=" + enc(query)
                + "&first=1&count=" + Math.max(10, maxCount + 6) + "&adlt=strict";
            String html = fetchText(endpoint, BROWSER_UA);

            ArrayList<String> turls = new ArrayList<>();
            Matcher tm = BING_TURL.matcher(html);
            while (tm.find()) {
                String u = tm.group(1).replace("&amp;", "&");
                turls.add(u);
            }

            ArrayList<String> murls = new ArrayList<>();
            Matcher mm = BING_MURL.matcher(html);
            while (mm.find()) {
                String u = mm.group(1).replace("&amp;", "&");
                murls.add(u);
            }

            int added = 0;
            for (int i = 0; i < turls.size() && added < maxCount; i++) {
                String thumb = turls.get(i);
                if (!thumb.startsWith("https://")) continue;
                // Prefer high-res 360x360 crop from mm.bing.net CDN (super fast, clean JPEG!)
                String hiThumb = thumb + (thumb.contains("?") ? "&w=360&h=360&c=7" : "?w=360&h=360&c=7");
                String orig = (i < murls.size() && murls.get(i).startsWith("https://")) ? hiThumb : hiThumb;
                if (!results.containsKey(hiThumb)) {
                    results.put(hiThumb, new OnlineImageSearch.Result(
                        query.toUpperCase(Locale.ROOT) + " #" + (added + 1),
                        hiThumb,
                        orig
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
            if (uri.startsWith("https://") && !results.containsKey(uri)) {
                results.put(uri, new OnlineImageSearch.Result(source + " • " + title, uri, uri));
            }
        }
    }

    private static void addJikan(JSONObject root, LinkedHashMap<String, OnlineImageSearch.Result> results) {
        JSONArray data = root.optJSONArray("data");
        if (data == null) return;
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item == null) continue;
            JSONObject images = item.optJSONObject("images");
            if (images == null) continue;
            JSONObject jpg = images.optJSONObject("jpg");
            if (jpg == null) continue;
            String url = jpg.optString("image_url");
            if (url.startsWith("https://") && !url.contains("questionmark") && !results.containsKey(url)) {
                results.put(url, new OnlineImageSearch.Result("ANIME • " + item.optString("name", "Personagem"), url, url));
            }
        }
    }

    private static void addCommons(JSONObject root, LinkedHashMap<String, OnlineImageSearch.Result> results) {
        JSONObject query = root.optJSONObject("query");
        if (query == null) return;
        JSONArray pages = query.optJSONArray("pages");
        if (pages == null) return;
        for (int i = 0; i < pages.length(); i++) {
            JSONObject page = pages.optJSONObject(i);
            if (page == null) continue;
            JSONArray infos = page.optJSONArray("imageinfo");
            if (infos == null || infos.length() == 0) continue;
            JSONObject image = infos.optJSONObject(0);
            if (image == null) continue;
            String mime = image.optString("mime");
            if (!(mime.equals("image/png") || mime.equals("image/jpeg") || mime.equals("image/gif") || mime.equals("image/webp"))) continue;
            String thumb = image.optString("thumburl", image.optString("url"));
            if (!thumb.startsWith("https://")) continue;
            String name = page.optString("title").replaceFirst("^File:", "");
            if (!results.containsKey(thumb)) {
                results.put(thumb, new OnlineImageSearch.Result("COMMONS • " + name, thumb, thumb));
            }
        }
    }
}
