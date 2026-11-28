package com.viniison.marblerace;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Character raffle (Cartoons, Games, Movies, Anime, Heroes) + bulk name uploader
 * with optional automatic online portrait downloading for Android.
 */
final class CharacterRaffle {
    interface Callback {
        void onRacersReady(List<RaceEngine.Racer> list);
        default void onAvatarProgress(int loadedCount, int totalCount, boolean finished) {}
    }

    static final class Entry {
        final String name, searchQuery;
        final int category; // 0 cartoons, 1 games, 2 movies, 3 anime, 4 heroes
        Entry(String name, String searchQuery, int category) {
            this.name = name;
            this.searchQuery = searchQuery;
            this.category = category;
        }
    }

    private static final Entry[] CATALOG = {
        // 0: Desenhos Animados
        new Entry("Bob Esponja", "SpongeBob SquarePants (character)", 0),
        new Entry("Patrick Estrela", "Patrick Star", 0),
        new Entry("Mickey Mouse", "Mickey Mouse", 0),
        new Entry("Pato Donald", "Donald Duck", 0),
        new Entry("Pernalonga", "Bugs Bunny", 0),
        new Entry("Tom", "Tom Cat", 0),
        new Entry("Jerry", "Jerry Mouse", 0),
        new Entry("Scooby-Doo", "Scooby-Doo (character)", 0),
        new Entry("Ben 10", "Ben Tennyson", 0),
        new Entry("Finn", "Finn the Human", 0),
        new Entry("Jake", "Jake the Dog", 0),
        new Entry("Gumball", "Gumball Watterson", 0),
        new Entry("Pica-Pau", "Woody Woodpecker", 0),
        new Entry("Homer Simpson", "Homer Simpson", 0),
        new Entry("Rick Sanchez", "Rick Sanchez", 0),
        new Entry("Avatar Aang", "Aang", 0),
        // 1: Jogos
        new Entry("Mario", "Mario", 1),
        new Entry("Luigi", "Luigi", 1),
        new Entry("Bowser", "Bowser", 1),
        new Entry("Yoshi", "Yoshi", 1),
        new Entry("Sonic", "Sonic the Hedgehog (character)", 1),
        new Entry("Shadow", "Shadow the Hedgehog", 1),
        new Entry("Tails", "Tails (Sonic the Hedgehog)", 1),
        new Entry("Knuckles", "Knuckles the Echidna", 1),
        new Entry("Pikachu", "Pikachu", 1),
        new Entry("Charizard", "Charizard", 1),
        new Entry("Link", "Link (The Legend of Zelda)", 1),
        new Entry("Kratos", "Kratos (God of War)", 1),
        new Entry("Steve", "Steve (Minecraft)", 1),
        new Entry("Pac-Man", "Pac-Man", 1),
        new Entry("Ryu", "Ryu (Street Fighter)", 1),
        new Entry("Scorpion", "Scorpion (Mortal Kombat)", 1),
        new Entry("Sub-Zero", "Sub-Zero (Mortal Kombat)", 1),
        new Entry("Crash Bandicoot", "Crash Bandicoot (character)", 1),
        // 2: Filmes
        new Entry("Shrek", "Shrek (character)", 2),
        new Entry("Gato de Botas", "Puss in Boots (Shrek)", 2),
        new Entry("McQueen", "Lightning McQueen", 2),
        new Entry("Woody", "Sheriff Woody", 2),
        new Entry("Buzz Lightyear", "Buzz Lightyear", 2),
        new Entry("Stitch", "Stitch (Lilo & Stitch)", 2),
        new Entry("Simba", "Simba", 2),
        new Entry("Elsa", "Elsa (Frozen)", 2),
        new Entry("Kung Fu Panda", "Po (Kung Fu Panda)", 2),
        new Entry("Darth Vader", "Darth Vader", 2),
        new Entry("Harry Potter", "Harry Potter (character)", 2),
        new Entry("Godzilla", "Godzilla", 2),
        new Entry("Optimus Prime", "Optimus Prime", 2),
        // 3: Animes
        new Entry("Goku", "Son Goku", 3),
        new Entry("Vegeta", "Vegeta", 3),
        new Entry("Naruto", "Naruto Uzumaki", 3),
        new Entry("Sasuke", "Sasuke Uchiha", 3),
        new Entry("Luffy", "Monkey D. Luffy", 3),
        new Entry("Zoro", "Roronoa Zoro", 3),
        new Entry("Saitama", "Saitama", 3),
        new Entry("Gojo Satoru", "Satoru Gojo", 3),
        new Entry("Tanjiro", "Tanjiro Kamado", 3),
        new Entry("Ichigo", "Ichigo Kurosaki", 3),
        new Entry("Deku", "Izuku Midoriya", 3),
        // 4: Heróis & Vilões
        new Entry("Homem-Aranha", "Spider-Man", 4),
        new Entry("Homem de Ferro", "Iron Man", 4),
        new Entry("Batman", "Batman", 4),
        new Entry("Superman", "Superman", 4),
        new Entry("Deadpool", "Deadpool", 4),
        new Entry("Wolverine", "Wolverine (character)", 4),
        new Entry("Coringa", "Joker (character)", 4),
        new Entry("Flash", "Flash (DC Comics character)", 4),
        new Entry("Hulk", "Hulk", 4),
        new Entry("Thanos", "Thanos", 4)
    };

    private final Activity activity;
    private final ExecutorService io;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int selectedCount = 12;

    CharacterRaffle(Activity activity, ExecutorService io) {
        this.activity = activity;
        this.io = io;
    }

    private int dp(float v) {
        return (int) (v * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable bg(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    void showMenu(Callback callback) {
        String[] options = {
            "🎲  Sortear: Tudo Misturado (Desenhos, Jogos, Filmes, Animes)",
            "📺  Sortear: Desenhos Animados",
            "🎮  Sortear: Jogos (Games)",
            "🍿  Sortear: Filmes & Cinema",
            "⚡  Sortear: Animes",
            "🦸  Sortear: Heróis & Vilões",
            "🔥  Duelo Pronto: Sonic vs Mario",
            "📝  Subir Lista de Nomes (Digitar / Colar Vários)"
        };
        new AlertDialog.Builder(activity)
            .setTitle("SORTEADOR & SUBIR NOMES")
            .setItems(options, (d, which) -> {
                if (which == 7) {
                    showBulkNamesDialog(callback);
                } else if (which == 6) {
                    String[] preset = {"Mario", "Sonic", "Luigi", "Shadow", "Bowser", "Knuckles", "Yoshi", "Tails"};
                    buildFromNames(preset, true, callback);
                } else {
                    int cat = which == 0 ? -1 : (which - 1);
                    showCountConfirm(cat, callback);
                }
            })
            .setNegativeButton("Fechar", null)
            .show();
    }

    private void showCountConfirm(int category, Callback callback) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(8));

        TextView label = new TextView(activity);
        label.setText("Quantos personagens sortear para a corrida?");
        label.setTextColor(Color.WHITE);
        label.setTextSize(14);
        root.addView(label);

        LinearLayout counts = new LinearLayout(activity);
        counts.setOrientation(LinearLayout.HORIZONTAL);
        counts.setPadding(0, dp(12), 0, dp(10));
        final int[] choices = {6, 12, 16, 24};
        final TextView[] btns = new TextView[choices.length];
        for (int i = 0; i < choices.length; i++) {
            final int val = choices[i];
            TextView b = new TextView(activity);
            b.setText(String.valueOf(val));
            b.setGravity(Gravity.CENTER);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setTextSize(13);
            btns[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            if (i > 0) lp.leftMargin = dp(8);
            counts.addView(b, lp);
            b.setOnClickListener(v -> {
                selectedCount = val;
                updateCountButtons(btns, choices);
            });
        }
        updateCountButtons(btns, choices);
        root.addView(counts);

        CheckBox autoPhotos = new CheckBox(activity);
        autoPhotos.setText("Buscar fotos automaticamente online");
        autoPhotos.setChecked(true);
        autoPhotos.setTextColor(0xFFDDE8F0);
        root.addView(autoPhotos);

        AlertDialog dlg = new AlertDialog.Builder(activity)
            .setTitle("CONFIRMAR SORTEIO")
            .setView(root)
            .setNegativeButton("Voltar", null)
            .setPositiveButton("SORTEAR AGORA", (d, w) -> {
                raffleCategory(category, selectedCount, autoPhotos.isChecked(), callback);
            })
            .create();
        dlg.show();
    }

    private void updateCountButtons(TextView[] btns, int[] choices) {
        for (int i = 0; i < btns.length; i++) {
            boolean active = choices[i] == selectedCount;
            btns[i].setBackground(bg(active ? 0xFFC6F47A : 0xFF243442, 12));
            btns[i].setTextColor(active ? 0xFF102016 : Color.WHITE);
        }
    }

    private void showBulkNamesDialog(Callback callback) {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(8));

        TextView info = new TextView(activity);
        info.setText("Digite ou cole até 24 nomes (um por linha ou separados por vírgula):");
        info.setTextSize(13);
        info.setTextColor(0xFFCBD5E1);
        box.addView(info);

        EditText input = new EditText(activity);
        input.setMinLines(5);
        input.setMaxLines(10);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setText("Goku\nSonic\nBob Esponja\nMario\nShrek\nHomem-Aranha\nNaruto\nPikachu\nMickey\nBatman\nLuffy\nMcQueen");
        box.addView(input);

        CheckBox autoPhotos = new CheckBox(activity);
        autoPhotos.setText("Pesquisar e colocar fotos automaticamente");
        autoPhotos.setChecked(true);
        box.addView(autoPhotos);

        scroll.addView(box);
        new AlertDialog.Builder(activity)
            .setTitle("SUBIR LISTA DE NOMES")
            .setView(scroll)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Aplicar Nomes", (d, w) -> {
                String raw = input.getText().toString();
                String[] split = raw.split("[\\n,;]+");
                ArrayList<String> clean = new ArrayList<>();
                for (String s : split) {
                    String t = s.trim();
                    if (!t.isEmpty() && clean.size() < 24) clean.add(t);
                }
                if (clean.size() < 2) {
                    Toast.makeText(activity, "Digite pelo menos 2 nomes.", Toast.LENGTH_SHORT).show();
                    return;
                }
                buildFromNames(clean.toArray(new String[0]), autoPhotos.isChecked(), callback);
            })
            .show();
    }

    private void raffleCategory(int category, int count, boolean fetchPhotos, Callback callback) {
        ArrayList<Entry> pool = new ArrayList<>();
        for (Entry e : CATALOG) {
            if (category < 0 || e.category == category) pool.add(e);
        }
        Collections.shuffle(pool);
        int limit = Math.min(24, Math.min(count, pool.size()));
        List<Entry> chosen = pool.subList(0, limit);

        ArrayList<RaceEngine.Racer> racers = new ArrayList<>();
        for (int i = 0; i < chosen.size(); i++) {
            Entry e = chosen.get(i);
            racers.add(new RaceEngine.Racer(
                e.name, "", null, SimpleMarbleEngine.VIBRANT_PALETTE[i % SimpleMarbleEngine.VIBRANT_PALETTE.length]
            ));
        }
        callback.onRacersReady(racers);
        if (fetchPhotos) fetchAvatarsInBackground(racers, chosen, callback);
    }

    private void buildFromNames(String[] names, boolean fetchPhotos, Callback callback) {
        ArrayList<RaceEngine.Racer> racers = new ArrayList<>();
        ArrayList<Entry> queries = new ArrayList<>();
        for (int i = 0; i < Math.min(24, names.length); i++) {
            String nm = names[i].length() > 24 ? names[i].substring(0, 24) : names[i];
            racers.add(new RaceEngine.Racer(
                nm, "", null, SimpleMarbleEngine.VIBRANT_PALETTE[i % SimpleMarbleEngine.VIBRANT_PALETTE.length]
            ));
            String q = findCatalogHint(nm);
            queries.add(new Entry(nm, q, -1));
        }
        callback.onRacersReady(racers);
        if (fetchPhotos) fetchAvatarsInBackground(racers, queries, callback);
    }

    static String findCatalogHint(String name) {
        if (name == null) return "";
        for (Entry e : CATALOG) {
            if (e.name.equalsIgnoreCase(name.trim())) {
                return e.searchQuery;
            }
        }
        return SmartImageSearch.resolveEnglishAlias(name);
    }

    /**
     * Automatically downloads missing avatars in parallel (used on first app launch & rename!).
     */
    static void fetchMissingAvatars(
        Activity activity,
        ExecutorService io,
        List<RaceEngine.Racer> racers,
        Callback progressCallback
    ) {
        ArrayList<RaceEngine.Racer> missing = new ArrayList<>();
        ArrayList<Entry> entries = new ArrayList<>();
        for (RaceEngine.Racer r : racers) {
            if (r.avatar == null && !r.name.toUpperCase().startsWith("BOLINHA ") && !r.name.toUpperCase().startsWith("CORREDOR ")) {
                missing.add(r);
                entries.add(new Entry(r.name, findCatalogHint(r.name), -1));
            }
        }
        if (missing.isEmpty()) return;
        new CharacterRaffle(activity, io).runParallelDownload(missing, entries, progressCallback, false);
    }

    private void fetchAvatarsInBackground(
        List<RaceEngine.Racer> racers,
        List<Entry> entries,
        Callback callback
    ) {
        Toast.makeText(activity, "Baixando fotos dos personagens...", Toast.LENGTH_SHORT).show();
        runParallelDownload(racers, entries, callback, true);
    }

    private void runParallelDownload(
        List<RaceEngine.Racer> targets,
        List<Entry> entries,
        Callback callback,
        boolean showToasts
    ) {
        final int total = Math.min(targets.size(), entries.size());
        if (total == 0) return;

        final File dir = new File(activity.getFilesDir(), "avatars");
        if (!dir.exists()) dir.mkdirs();

        final Semaphore gate = new Semaphore(3); // 3 concurrent Google Images queries -> fast & never rate-limited!
        final AtomicInteger completed = new AtomicInteger(0);
        final AtomicInteger succeeded = new AtomicInteger(0);

        for (int idx = 0; idx < total; idx++) {
            final int i = idx;
            final RaceEngine.Racer racer = targets.get(i);
            final Entry entry = entries.get(i);

            io.execute(() -> {
                boolean gotOne = false;
                try {
                    gate.acquire();
                    try {
                        ArrayList<OnlineImageSearch.Result> candidates =
                            SmartImageSearch.findFastPortrait(entry.name, entry.searchQuery);
                        if (candidates.isEmpty()) {
                            candidates = SmartImageSearch.find(entry.name);
                        }
                        for (int c = 0; c < Math.min(5, candidates.size()); c++) {
                            OnlineImageSearch.Result cand = candidates.get(c);
                            try {
                                Bitmap bmp = OnlineImageSearch.download(cand.original);
                                if (bmp == null && !cand.thumb.equals(cand.original)) {
                                    bmp = OnlineImageSearch.download(cand.thumb);
                                }
                                if (bmp != null && bmp.getWidth() > 8 && bmp.getHeight() > 8) {
                                    Bitmap scaled = framePortraitForMarble(bmp);

                                    File out = new File(dir, "avatar_v33_" + System.nanoTime() + "_" + i + ".png");
                                    try (FileOutputStream fos = new FileOutputStream(out)) {
                                        scaled.compress(Bitmap.CompressFormat.PNG, 100, fos);
                                    }
                                    racer.imagePath = out.getAbsolutePath();
                                    racer.avatar = scaled;
                                    gotOne = true;
                                    break;
                                }
                            } catch (Exception ignored) {}
                        }
                    } finally {
                        gate.release();
                    }
                } catch (InterruptedException ignored) {}

                final int okCount = gotOne ? succeeded.incrementAndGet() : succeeded.get();
                final int doneCount = completed.incrementAndGet();
                final boolean allDone = (doneCount == total);

                ui.post(() -> {
                    callback.onAvatarProgress(okCount, total, allDone);
                    if (allDone && showToasts) {
                        if (okCount > 0) {
                            Toast.makeText(activity, "✓ " + okCount + "/" + total + " fotos colocadas nas bolinhas!", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(activity, "Sem internet para baixar fotos agora. Verifique o Wi-Fi/4G ou suba da Galeria.", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            });
        }
    }

    /**
     * Frames both transparent character renders (Mario, Sonic, SpongeBob, Pikachu, McQueen)
     * and opaque anime/hero portraits cleanly onto a bright 384x384 sticker square!
     */
    public static Bitmap framePortraitForMarble(Bitmap src) {
        final int SIZE = 384;
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(0xFFF8FAFC); // Crisp sticker white backdrop so dark hair/ears pop!

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        int w = src.getWidth();
        int h = src.getHeight();

        // Detect if corner pixels are transparent (cutout PNG character render)
        boolean hasTransparentBg = src.hasAlpha() && (
            Color.alpha(src.getPixel(0, 0)) < 40 ||
            Color.alpha(src.getPixel(w - 1, 0)) < 40
        );

        if (hasTransparentBg) {
            if (h > w * 1.38f) {
                // Tall standing cutout (e.g. Goku, Luigi, Woody): zoom slightly onto upper 72% (head & chest!)
                int cropH = Math.max(w, Math.round(h * 0.72f));
                float scale = (SIZE * 0.90f) / Math.max(w, cropH);
                float dw = w * scale;
                float dh = cropH * scale;
                float dx = (SIZE - dw) * 0.5f;
                float dy = (SIZE - dh) * 0.5f;
                canvas.drawBitmap(src, new Rect(0, 0, w, cropH), new RectF(dx, dy, dx + dw, dy + dh), p);
            } else {
                // Wide or square cutout (McQueen, Pikachu, SpongeBob, Sonic): contain cleanly with 6% margin!
                float scale = (SIZE * 0.88f) / Math.max(w, h);
                float dw = w * scale;
                float dh = h * scale;
                float dx = (SIZE - dw) * 0.5f;
                float dy = (SIZE - dh) * 0.5f;
                canvas.drawBitmap(src, null, new RectF(dx, dy, dx + dw, dy + dh), p);
            }
        } else {
            // Opaque portrait photo (MyAnimeList / Superhero comic art): top-biased cover crop onto face!
            int side = Math.min(w, h);
            int ox = (w - side) / 2;
            int oy = h > w ? Math.max(0, Math.round((h - side) * 0.08f)) : 0;
            canvas.drawBitmap(src, new Rect(ox, oy, ox + side, oy + side), new RectF(0, 0, SIZE, SIZE), p);
        }
        return out;
    }
}
