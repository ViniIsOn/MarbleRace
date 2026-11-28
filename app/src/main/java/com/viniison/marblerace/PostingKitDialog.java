package com.viniison.marblerace;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.OutputStream;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Generates copy-ready YouTube (Shorts & 16:9) + Kwai posting kits and
 * exports custom thumbnails (9:16 or 16:9 PNG) to the Android Gallery.
 */
final class PostingKitDialog {
    private final Activity activity;

    PostingKitDialog(Activity activity) {
        this.activity = activity;
    }

    private int dp(float v) {
        return (int) (v * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable bg(int color, int radDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radDp));
        return d;
    }

    private void copy(String label, String content) {
        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, content));
            Toast.makeText(activity, label + " copiado!", Toast.LENGTH_SHORT).show();
        }
    }

    private static String slugTag(String name) {
        String norm = Normalizer.normalize(name, Normalizer.Form.NFD)
            .replaceAll("[\\p{InCombiningDiacriticalMarks}]", "")
            .replaceAll("[^a-zA-Z0-9]", "")
            .toLowerCase(Locale.ROOT);
        return norm.isEmpty() ? "" : "#" + norm;
    }

    void show(List<RaceEngine.Racer> racers, String modeName, String winnerName, boolean horizontal16x9) {
        StringBuilder vsTop = new StringBuilder();
        StringBuilder listBullets = new StringBuilder();
        StringBuilder charTags = new StringBuilder();
        StringBuilder commaNames = new StringBuilder();

        for (int i = 0; i < racers.size(); i++) {
            String n = racers.get(i).name;
            if (i < 4) {
                if (vsTop.length() > 0) vsTop.append(" vs ");
                vsTop.append(n);
            }
            listBullets.append("• ").append(i + 1).append(". ").append(n).append("\n");
            String ht = slugTag(n);
            if (!ht.isEmpty() && i < 5) charTags.append(" ").append(ht);
            if (commaNames.length() > 0) commaNames.append(", ");
            commaNames.append(n.toLowerCase(Locale.ROOT));
        }

        final String ytTitle1 = "QUEM SOBREVIVE ATÉ O FINAL?! 😱🔥 " + vsTop + " (" + modeName + ")";
        final String ytTitle2 = "ESCOLHA 1 NOS PRIMEIROS 3 SEGUNDOS! 🎯 Só 1 vence a corrida!";
        final String ytTitle3 = "Elimination Marble Race: " + vsTop + " 🏆 Final Insano!";

        final String ytDesc =
            "🎱 ESCOLHA SEU PERSONAGEM FAVORITO ANTES DE COMEÇAR!\n" +
            "Quem sobrevive até o final nessa disputa de " + modeName + "?\n\n" +
            "🔥 COMPETIDORES DE HOJE:\n" + listBullets + "\n" +
            "⏱️ CAPÍTULOS:\n" +
            "00:00 Escolha seu personagem!\n" +
            "00:08 Obstáculos e reviravoltas\n" +
            "00:32 Decisão Final!\n\n" +
            "👇 Comente quem você escolheu nos 3 primeiros segundos e quem deve entrar na PRÓXIMA corrida!\n\n" +
            (horizontal16x9 ? "#marblerace" : "#shorts") + " #corridadebolinhas #mikan #jogos #desenhos" + charTags;

        final String ytPinned =
            "👇 VALENDO (sem roubar!): comenta aqui qual bolinha você escolheu no começo (" + vsTop + ")! E qual personagem você quer no próximo vídeo? 🔥🎱";

        String rawTags = "corrida de bolinhas, marble race, elimination marble race, mikan, quem ganha, escolha um personagem, " + commaNames;
        if (rawTags.length() > 475) rawTags = rawTags.substring(0, 475);
        final String studioTags = rawTags;

        final String kwaiTitle = "ESCOLHA 1 BOLINHA! DUVIDO ACERTAR 😱👇";
        final String kwaiCaption =
            "🎯 ESCOLHA 1 PERSONAGEM ANTES DE COMEÇAR! (" + vsTop + ")\n" +
            "Assista até o fim pra ver se o seu sobreviveu 😱🔥\n" +
            "👇 Comenta quem você escolheu e manda pra um amigo!\n\n" +
            "#kwai #corridadebolinhas #quemganha #desafio #fy #viral #jogos #desenhos" + charTags;

        final String voiceScript =
            "Rápido! Escolha agora um personagem antes da largada: " + vsTop + "! " +
            "Só um vai escapar das armadilhas e vencer! " +
            (winnerName != null && !winnerName.isEmpty()
                ? "E olha essa virada absurda no final dando a vitória para " + winnerName + "! "
                : "Fica de olho até o último segundo! ") +
            "Já comenta aí se o seu ganhou e segue pra escolher os próximos!";

        ScrollView scroll = new ScrollView(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0E1520);
        root.setPadding(dp(16), dp(14), dp(16), dp(16));

        if (winnerName != null && !winnerName.isEmpty()) {
            TextView winBadge = makeText("🏆 CAMPEÃO DA RODADA: " + winnerName.toUpperCase(Locale.ROOT), 13, 0xFFC6F47A, true);
            winBadge.setPadding(0, 0, 0, dp(10));
            root.addView(winBadge);
        }

        // Thumbnail export buttons
        LinearLayout thumbRow = new LinearLayout(activity);
        thumbRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnThumb916 = makeActionBtn("🖼 SALVAR CAPA 9:16", 0xFFFFB800, 0xFF101820);
        TextView btnThumb169 = makeActionBtn("🖼 SALVAR THUMB 16:9", 0xFF38BDF8, 0xFF101820);
        LinearLayout.LayoutParams tp1 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        LinearLayout.LayoutParams tp2 = new LinearLayout.LayoutParams(0, dp(42), 1f);
        tp2.leftMargin = dp(8);
        thumbRow.addView(btnThumb916, tp1);
        thumbRow.addView(btnThumb169, tp2);
        btnThumb916.setOnClickListener(v -> saveThumbnailPng(racers, vsTop.toString(), false));
        btnThumb169.setOnClickListener(v -> saveThumbnailPng(racers, vsTop.toString(), true));
        root.addView(thumbRow);

        addCopyCard(root, "🔴 YOUTUBE • TÍTULO VIRAL #1", ytTitle1);
        addCopyCard(root, "🔴 YOUTUBE • TÍTULO VIRAL #2", ytTitle2);
        addCopyCard(root, "🔴 YOUTUBE • TÍTULO MIKAN #3", ytTitle3);
        addCopyCard(root, "🔴 YOUTUBE • DESCRIÇÃO COMPLETA + CAPÍTULOS", ytDesc);
        addCopyCard(root, "📌 YOUTUBE • COMENTÁRIO FIXADO", ytPinned);
        addCopyCard(root, "🏷️ YOUTUBE STUDIO • TAGS (SEPARADAS POR VÍRGULA)", studioTags);

        addCopyCard(root, "🟠 KWAI • FRASE DE CAPA / TOPO", kwaiTitle);
        addCopyCard(root, "🟠 KWAI • LEGENDA + HASHTAGS VIRAIS", kwaiCaption);
        addCopyCard(root, "🎙️ ROTEIRO DE NARRAÇÃO OPCIONAL (15-25s)", voiceScript);

        scroll.addView(root);
        new AlertDialog.Builder(activity)
            .setTitle("🚀 KIT DE POSTAGEM YOUTUBE & KWAI")
            .setView(scroll)
            .setPositiveButton("Concluído", null)
            .show();
    }

    private TextView makeText(String s, int sizeSp, int color, boolean bold) {
        TextView tv = new TextView(activity);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }

    private TextView makeActionBtn(String label, int bgColor, int textColor) {
        TextView b = makeText(label, 11, textColor, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(bg(bgColor, 11));
        return b;
    }

    private void addCopyCard(LinearLayout parent, String heading, final String value) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(bg(0xFF182433, 12));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = makeText(heading, 11, 0xFFFFD166, true);
        top.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView copyBtn = makeActionBtn("COPIAR", 0xFFC6F47A, 0xFF102016);
        copyBtn.setPadding(dp(12), dp(5), dp(12), dp(5));
        copyBtn.setOnClickListener(v -> copy(heading, value));
        top.addView(copyBtn);
        card.addView(top);

        TextView body = makeText(value, 12, 0xFFE2E8F0, false);
        body.setPadding(0, dp(6), 0, 0);
        card.addView(body);

        parent.addView(card, lp);
    }

    private void saveThumbnailPng(List<RaceEngine.Racer> racers, String subtitle, boolean wide16x9) {
        try {
            int w = wide16x9 ? 1280 : 1080;
            int h = wide16x9 ? 720 : 1920;
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            c.drawColor(0xFF080B12);
            p.setColor(0xFF101624);
            for (int y = 0; y < h; y += 64) {
                for (int x = 0; x < w; x += 64) {
                    if (((x / 64) + (y / 64)) % 2 == 0) c.drawRect(x, y, x + 64, y + 64, p);
                }
            }

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(14f);
            p.setColor(0xFFFFE600);
            c.drawRect(18f, 18f, w - 18f, h - 18f, p);

            p.setStyle(Paint.Style.FILL);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xFFFFE600);
            p.setTextSize(wide16x9 ? 66f : 82f);
            c.drawText("QUEM SOBREVIVE?!", w * 0.5f, wide16x9 ? 105f : 195f, p);

            p.setColor(0xFF00E5FF);
            p.setTextSize(wide16x9 ? 32f : 42f);
            String sub = subtitle.length() > 36 ? subtitle.substring(0, 35) + "…" : subtitle;
            c.drawText(sub.toUpperCase(Locale.ROOT), w * 0.5f, wide16x9 ? 155f : 265f, p);

            int count = Math.min(8, racers.size());
            int cols = wide16x9 ? Math.min(4, count) : (count <= 4 ? 2 : 3);
            int rows = (count + cols - 1) / cols;
            float top = wide16x9 ? 205f : 410f;
            float bottom = wide16x9 ? 600f : 1520f;
            float rad = wide16x9 ? 84f : (cols == 2 ? 135f : 105f);

            for (int i = 0; i < count; i++) {
                RaceEngine.Racer r = racers.get(i);
                int col = i % cols, row = i / cols;
                float cellW = (w - 160f) / cols;
                float cellH = (bottom - top) / Math.max(1, rows);
                float cx = 80f + cellW * (col + 0.5f);
                float cy = top + cellH * (row + 0.5f);

                p.reset();
                p.setAntiAlias(true);
                p.setColor(r.color);
                c.drawCircle(cx, cy, rad + 7f, p);

                if (r.avatar != null && !r.avatar.isRecycled()) {
                    BitmapShader sh = new BitmapShader(r.avatar, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    Matrix m = new Matrix();
                    float sc = Math.max((rad * 2f) / r.avatar.getWidth(), (rad * 2f) / r.avatar.getHeight());
                    m.setScale(sc, sc);
                    m.postTranslate(cx - r.avatar.getWidth() * sc * 0.5f, cy - r.avatar.getHeight() * sc * 0.5f);
                    sh.setLocalMatrix(m);
                    p.setShader(sh);
                    c.drawCircle(cx, cy, rad - 2f, p);
                    p.setShader(null);
                } else {
                    p.setColor(0xFF0F172A);
                    c.drawCircle(cx, cy, rad - 2f, p);
                }

                p.setColor(Color.WHITE);
                p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(wide16x9 ? 24f : 28f);
                c.drawText(r.name.toUpperCase(Locale.ROOT), cx, cy + rad + 34f, p);
            }

            ContentResolver resolver = activity.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME,
                "Capa_MarbleRace_" + (wide16x9 ? "16x9_" : "9x16_") + System.currentTimeMillis() + ".png");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MarbleRace");
            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("Sem permissão na galeria");
            try (OutputStream out = resolver.openOutputStream(uri)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            bmp.recycle();
            Toast.makeText(activity, "Capa salva em Imagens/MarbleRace!", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(activity, "Erro ao salvar capa: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
