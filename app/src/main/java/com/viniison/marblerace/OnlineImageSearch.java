package com.viniison.marblerace;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;

final class OnlineImageSearch {
    interface Listener {
        void onImage(Bitmap bitmap, String title);
    }

    static class Result {
        String title, thumb, original;
        Result(String a, String b, String c) {
            title = a;
            thumb = b;
            original = c;
        }
    }

    private static final String BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final String WIKI_UA =
        "MarbleRaceStudio/3.1 (https://github.com/ViniIsOn/MarbleRace; studio@marblerace.app)";

    private final Activity activity;
    private final ExecutorService io;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> thumbnails = new LruCache<>(64);
    private final ArrayList<Result> results = new ArrayList<>();
    private AlertDialog dialog;
    private GridView grid;
    private TextView status;
    private ProgressBar loading;
    private ResultAdapter adapter;
    private Listener listener;
    private int searchSerial = 0;

    OnlineImageSearch(Activity a, ExecutorService e) {
        activity = a;
        io = e;
    }

    private static GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private int dp(float v) {
        return (int) (v * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static byte[] requestBytes(String url, int limit) throws Exception {
        String current = url;
        for (int redirect = 0; redirect < 5; redirect++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setRequestMethod("GET");
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", current.contains("wikimedia.org") ? WIKI_UA : BROWSER_UA);
            c.setRequestProperty("Api-User-Agent", WIKI_UA);
            c.setRequestProperty("Accept", "image/jpeg,image/png,image/webp,image/*,*/*;q=0.8");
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
                try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] b = new byte[8192];
                    int n;
                    int size = 0;
                    while ((n = in.read(b)) != -1) {
                        size += n;
                        if (size > limit) throw new Exception("Imagem muito grande");
                        out.write(b, 0, n);
                    }
                    return out.toByteArray();
                }
            } finally {
                c.disconnect();
            }
        }
        throw new Exception("Redirecionamentos demais");
    }

    private static Bitmap decodeSampled(byte[] data) {
        if (data == null || data.length < 32) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        int max = Math.max(bounds.outWidth, bounds.outHeight);
        while (max / options.inSampleSize > 512) options.inSampleSize *= 2;
        Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (bmp != null && bmp.getWidth() > 8 && bmp.getHeight() > 8) {
            return bmp;
        }
        return null;
    }

    /**
     * Downloads an image with automatic wsrv.nl JPEG transcoder fallback so WebP/AVIF/SVG
     * or Wikimedia rate-limited URLs still decode 100% reliably into a Bitmap.
     */
    static Bitmap download(String url) throws Exception {
        try {
            byte[] direct = requestBytes(url, 8 * 1024 * 1024);
            Bitmap bmp = decodeSampled(direct);
            if (bmp != null) return bmp;
        } catch (Exception ignored) {}

        // Fallback: wsrv.nl converts any remote image into clean 384x384 PNG preserving alpha!
        if (!url.contains("wsrv.nl")) {
            String proxyUrl = "https://wsrv.nl/?url=" + URLEncoder.encode(url, "UTF-8")
                + "&w=384&h=384&fit=contain&output=png";
            byte[] proxied = requestBytes(proxyUrl, 6 * 1024 * 1024);
            Bitmap bmp = decodeSampled(proxied);
            if (bmp != null) return bmp;
        }
        throw new Exception("Não foi possível decodificar a imagem");
    }

    void open(Listener chosen) {
        open("", chosen);
    }

    void open(String initialQuery, Listener chosen) {
        listener = chosen;
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(12), dp(16), dp(8));
        body.setBackgroundColor(0xFF101A23);

        TextView explanation = new TextView(activity);
        explanation.setText("Pesquise qualquer personagem (Desenhos, Animes, Jogos, Filmes) e toque na foto para colocar na bolinha!");
        explanation.setTextSize(12);
        explanation.setTextColor(0xFFB1C3CE);
        body.addView(explanation, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout form = new LinearLayout(activity);
        form.setGravity(Gravity.CENTER_VERTICAL);
        form.setPadding(0, dp(10), 0, dp(8));

        EditText query = new EditText(activity);
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT);
        query.setHint("Goku, Bob Esponja, Sonic, Shrek...");
        query.setHintTextColor(0xFF7C91A0);
        query.setTextColor(Color.WHITE);
        query.setTextSize(14);
        query.setBackground(bg(0xFF253541, dp(10)));
        query.setPadding(dp(12), 0, dp(12), 0);
        if (initialQuery != null && !initialQuery.trim().isEmpty()
            && !initialQuery.toUpperCase().startsWith("BOLINHA ")
            && !initialQuery.toUpperCase().startsWith("CORREDOR ")) {
            query.setText(initialQuery.trim());
        }
        form.addView(query, new LinearLayout.LayoutParams(0, dp(44), 1));

        Button searchBtn = new Button(activity);
        searchBtn.setText("BUSCAR");
        searchBtn.setAllCaps(false);
        searchBtn.setTextColor(0xFF112015);
        searchBtn.setTextSize(12);
        searchBtn.setBackground(bg(0xFF28E06A, dp(12)));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(92), dp(44));
        sl.leftMargin = dp(8);
        form.addView(searchBtn, sl);
        body.addView(form);

        LinearLayout quick = new LinearLayout(activity);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setGravity(Gravity.CENTER_VERTICAL);
        for (String term : new String[]{"Goku", "Bob Esponja", "Sonic"}) {
            TextView chip = new TextView(activity);
            chip.setText(term);
            chip.setTextSize(11);
            chip.setTextColor(0xFFCCF7A3);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(bg(0xFF273942, dp(10)));
            LinearLayout.LayoutParams chipLayout = new LinearLayout.LayoutParams(0, dp(34), 1);
            chipLayout.rightMargin = dp(5);
            quick.addView(chip, chipLayout);
            chip.setOnClickListener(v -> {
                query.setText(term);
                search(term);
            });
        }

        TextView web = new TextView(activity);
        web.setText("GOOGLE ↗");
        web.setTextSize(11);
        web.setGravity(Gravity.CENTER);
        web.setTextColor(Color.WHITE);
        web.setBackground(bg(0xFF405575, dp(10)));
        quick.addView(web, new LinearLayout.LayoutParams(0, dp(34), 1));
        web.setOnClickListener(v -> {
            String q = query.getText().toString().trim();
            new GoogleImagePicker(activity, io).open(q, bitmap -> {
                if (dialog != null && dialog.isShowing()) dialog.dismiss();
                listener.onImage(bitmap, "Google Imagens");
            });
        });
        body.addView(quick, new LinearLayout.LayoutParams(-1, dp(40)));

        loading = new ProgressBar(activity);
        loading.setVisibility(View.GONE);
        body.addView(loading, new LinearLayout.LayoutParams(-1, dp(24)));

        status = new TextView(activity);
        status.setText("Digite um personagem ou toque em um resultado abaixo.");
        status.setTextSize(12);
        status.setTextColor(0xFFB8C6CE);
        body.addView(status, new LinearLayout.LayoutParams(-1, dp(28)));

        grid = new GridView(activity);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(7));
        grid.setVerticalSpacing(dp(7));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        adapter = new ResultAdapter();
        grid.setAdapter(adapter);
        body.addView(grid, new LinearLayout.LayoutParams(-1, dp(320)));

        dialog = new AlertDialog.Builder(activity)
            .setTitle("BUSCAR FOTO DO PERSONAGEM")
            .setView(body)
            .setNegativeButton("Fechar", null)
            .create();
        dialog.setOnShowListener(v -> {
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(bg(0xFF101A23, dp(20)));
            }
            String autoQ = query.getText().toString().trim();
            if (!autoQ.isEmpty()) {
                search(autoQ);
            }
        });

        grid.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= results.size()) return;
            Result image = results.get(position);
            // If thumbnail is already in LruCache, apply almost instantaneously!
            Bitmap cachedThumb = thumbnails.get(image.thumb);
            loading.setVisibility(View.VISIBLE);
            status.setText("Aplicando imagem...");
            io.execute(() -> {
                try {
                    Bitmap pic = download(image.original);
                    ui.post(() -> {
                        loading.setVisibility(View.GONE);
                        if (dialog != null && dialog.isShowing()) dialog.dismiss();
                        listener.onImage(pic, image.title);
                    });
                } catch (Exception e) {
                    if (cachedThumb != null) {
                        ui.post(() -> {
                            loading.setVisibility(View.GONE);
                            if (dialog != null && dialog.isShowing()) dialog.dismiss();
                            listener.onImage(cachedThumb, image.title);
                        });
                    } else {
                        ui.post(() -> {
                            loading.setVisibility(View.GONE);
                            status.setText("Falha nessa miniatura. Toque em outra foto ao lado!");
                        });
                    }
                }
            });
        });

        searchBtn.setOnClickListener(v -> search(query.getText().toString().trim()));
        query.setOnEditorActionListener((v, action, event) -> {
            search(query.getText().toString().trim());
            return true;
        });
        dialog.show();
    }

    private void search(String q) {
        if (q.isEmpty()) {
            status.setText("Digite o nome de um personagem.");
            return;
        }
        final int serial = ++searchSerial;
        status.setText("Buscando fotos de \"" + q + "\"...");
        loading.setVisibility(View.VISIBLE);
        results.clear();
        adapter.notifyDataSetChanged();

        io.execute(() -> {
            ArrayList<Result> found = SmartImageSearch.find(q);
            ui.post(() -> {
                if (serial != searchSerial || dialog == null || !dialog.isShowing()) return;
                loading.setVisibility(View.GONE);
                results.clear();
                results.addAll(found);
                adapter.notifyDataSetChanged();
                status.setText(found.isEmpty()
                    ? "Sem resultados (verifique sua internet) ou toque em GOOGLE ↗."
                    : found.size() + " fotos encontradas! Toque em qualquer uma para usar.");
            });
        });
    }

    private class ResultAdapter extends BaseAdapter {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int n) { return results.get(n); }
        @Override public long getItemId(int n) { return n; }

        @Override
        public View getView(int pos, View old, ViewGroup parent) {
            LinearLayout item = new LinearLayout(activity);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setBackground(bg(0xFF22313B, dp(9)));

            ImageView preview = new ImageView(activity);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            item.addView(preview, new LinearLayout.LayoutParams(-1, dp(90)));

            TextView label = new TextView(activity);
            label.setPadding(dp(5), dp(3), dp(5), dp(3));
            label.setTextColor(Color.WHITE);
            label.setTextSize(10);
            label.setMaxLines(1);
            item.addView(label, new LinearLayout.LayoutParams(-1, dp(24)));

            Result result = results.get(pos);
            label.setText(result.title);

            Bitmap cached = thumbnails.get(result.thumb);
            if (cached != null) {
                preview.setImageBitmap(cached);
            } else {
                preview.setImageDrawable(null);
                preview.setTag(result.thumb);
                io.execute(() -> {
                    try {
                        Bitmap img = download(result.thumb);
                        thumbnails.put(result.thumb, img);
                        ui.post(() -> {
                            if (result.thumb.equals(preview.getTag())) {
                                preview.setImageBitmap(img);
                            }
                        });
                    } catch (Exception ignored) {}
                });
            }
            return item;
        }
    }
}
