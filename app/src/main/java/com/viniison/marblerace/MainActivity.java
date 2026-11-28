package com.viniison.marblerace;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Simple Marble Race + MIKAN Creator Studio (v3.0):
 * - 100% Full-Screen edge-to-edge Simple Marble Race view
 * - Iconic Black Starting Ring + Pastel Pink / Navy Plinko / Sunny Orange / Cosmic / MIKAN tracks
 * - Subtle bottom-right Eye toggle (👁) for 100% clean view/recording just like Simple Marble Race
 * - Up to 24 marbles with Character Raffle, Gallery Upload + Crop, In-App Image Search
 * - 9:16 (Shorts/Kwai) & 16:9 (YouTube) preview + MP4 export + End-of-Race Posting Kit
 */
public final class MainActivity extends Activity {
    private static final int CHOOSE_IMAGE = 1001;
    private static final int BG = 0xFF0A1018;
    private static final int SHEET_BG = 0xEE0F1724;
    private static final int CARD = 0xFF182436;
    private static final int STROKE = 0xFF2B3E58;
    private static final int LIME = 0xFF28E06A;
    private static final int ORANGE = 0xFFFF8C00;
    private static final int CORAL = 0xFFFF5252;
    private static final int GOLD = 0xFFFFC843;

    private final ArrayList<RaceEngine.Racer> racers = new ArrayList<>();
    private final ExecutorService io = Executors.newCachedThreadPool();
    private final ExecutorService autoSaveQueue = Executors.newSingleThreadExecutor();
    private final AtomicBoolean backupBusy = new AtomicBoolean(false);

    private MusicLibrary music;
    private SimpleMarbleEngine simpleRace;
    private ModeEngine mini;
    private RaceView preview;
    private FrameLayout stageWrapper;

    // Overlays
    private LinearLayout setupSheet;
    private LinearLayout finishBar;
    private TextView pauseMenuChip;
    private TextView eyeToggleBtn;

    // Controls inside setupSheet
    private LinearLayout racerRow;
    private LinearLayout classicTrackRow;
    private TextView startButton;
    private TextView trackButton;
    private TextView modeButton;
    private TextView musicButton;
    private TextView ratioButton;
    private TextView countBadge;

    private RaceEngine.Racer pendingPicker;
    private int selectedTrack = 0;
    private int selectedMode = 0; // 0 == Simple Marble Race (Default!)
    private boolean horizontal16x9 = false;
    private boolean cleanHudMode = false; // Eye toggle (👁): hides HUD + name tags
    private boolean coreScoreRecorded = false;
    private boolean finishBarShownForRun = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(0xFF0A1018);
            getWindow().setNavigationBarColor(0xFF0A1018);
        }

        music = new MusicLibrary(this);
        music.onUpdate(() -> {
            if (musicButton != null) {
                musicButton.setText("♫ " + music.label());
            }
        });

        loadRacers();
        // Default to Mode 0 (Simple Marble Race) and Track 0 (Pastel Pink Funnel Maze)
        selectedTrack = clampTrack(getPreferences(0).getInt("track_v4", 0));
        selectedMode = clampMode(getPreferences(0).getInt("mode_v4", 0));
        horizontal16x9 = getPreferences(0).getBoolean("ratio_16x9_v1", false);

        // ROOT: 100% Full-Screen FrameLayout
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        // 1. FULL-SCREEN RACE STAGE
        stageWrapper = new FrameLayout(this);
        preview = new RaceView(this);
        stageWrapper.addView(preview, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addView(stageWrapper, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        // 2. TOP-LEFT SUBTLE PAUSE / MENU PILL (visible during race unless cleanHudMode == true)
        pauseMenuChip = text("⏸  MENU", 11, Color.WHITE, true);
        pauseMenuChip.setGravity(Gravity.CENTER);
        pauseMenuChip.setPadding(dp(12), dp(7), dp(12), dp(7));
        pauseMenuChip.setBackground(pillBg(0xAA0D1522, 0x773B5374, 20));
        pauseMenuChip.setVisibility(View.GONE);
        pauseMenuChip.setOnClickListener(v -> pauseAndShowSetup());
        FrameLayout.LayoutParams pauseLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pauseLp.setMargins(dp(12), dp(12), 0, 0);
        root.addView(pauseMenuChip, pauseLp);

        // 3. BOTTOM-RIGHT EYE ICON (👁) — Signature Simple Marble Race Clean-View Toggle!
        eyeToggleBtn = text("👁", 17, Color.WHITE, false);
        eyeToggleBtn.setGravity(Gravity.CENTER);
        eyeToggleBtn.setBackground(pillBg(0x880D1522, 0x66FFFFFF, 99));
        eyeToggleBtn.setOnClickListener(v -> {
            cleanHudMode = !cleanHudMode;
            eyeToggleBtn.setAlpha(cleanHudMode ? 0.38f : 0.92f);
            syncOverlays();
            if (preview != null) preview.invalidate();
            toast(cleanHudMode ? "Modo Limpo ativado (sem textos na tela)" : "Nomes e botões visíveis");
        });
        FrameLayout.LayoutParams eyeLp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.BOTTOM | Gravity.END);
        eyeLp.setMargins(0, 0, dp(12), dp(12));
        root.addView(eyeToggleBtn, eyeLp);

        // 4. POST-RACE FLOATING BAR (appears cleanly at bottom when race finishes)
        finishBar = buildFinishBar();
        finishBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams finLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        finLp.setMargins(dp(10), 0, dp(58), dp(10));
        root.addView(finishBar, finLp);

        // 5. COLLAPSIBLE BOTTOM SETUP SHEET (lets you see the live track in the top half!)
        setupSheet = buildSetupSheet();
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        sheetLp.setMargins(dp(8), dp(40), dp(8), dp(8));
        root.addView(setupSheet, sheetLp);

        setContentView(root);
        applyAspectRatioLayout();
        refresh();
        autoLoadMissingAvatars();
    }

    private void autoLoadMissingAvatars() {
        CharacterRaffle.fetchMissingAvatars(this, io, racers, new CharacterRaffle.Callback() {
            @Override
            public void onRacersReady(List<RaceEngine.Racer> list) {}

            @Override
            public void onAvatarProgress(int loadedCount, int totalCount, boolean finished) {
                redrawRacers();
                saveRacers();
                if (countBadge != null) {
                    countBadge.setText(finished
                        ? "BOLINHAS (" + racers.size() + "/24)"
                        : "BOLINHAS (" + racers.size() + "/24) • FOTOS " + loadedCount + "/" + totalCount);
                }
                if (preview != null) preview.invalidate();
            }
        });
    }

    private LinearLayout buildSetupSheet() {
        LinearLayout sheet = column();
        sheet.setPadding(dp(12), dp(10), dp(12), dp(10));
        sheet.setBackground(pillBg(SHEET_BG, STROKE, 20));
        sheet.setClickable(true);

        // Row 1: App Icon + Title + Aspect Ratio + Close Sheet (Preview Track)
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView iconView = new ImageView(this);
        iconView.setImageResource(R.drawable.app_icon);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        iconLp.rightMargin = dp(8);
        header.addView(iconView, iconLp);

        LinearLayout titleCol = column();
        titleCol.addView(text("SIMPLE MARBLE RACE", 13, Color.WHITE, true));
        titleCol.addView(text("Pistas Coloridas • Sorteador • MIKAN", 9, ORANGE, true));
        header.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));

        ratioButton = chip(horizontal16x9 ? "▭ 16:9" : "▯ 9:16", GOLD);
        ratioButton.setOnClickListener(v -> toggleAspectRatio());
        LinearLayout.LayoutParams ratioLp = new LinearLayout.LayoutParams(-2, dp(30));
        ratioLp.rightMargin = dp(6);
        header.addView(ratioButton, ratioLp);

        TextView hideBtn = chip("✕ TELA CHEIA", 0xFF94A3B8);
        hideBtn.setOnClickListener(v -> {
            setupSheet.setVisibility(View.GONE);
            pauseMenuChip.setVisibility(cleanHudMode ? View.GONE : View.VISIBLE);
        });
        header.addView(hideBtn, new LinearLayout.LayoutParams(-2, dp(30)));
        sheet.addView(header);

        // Row 2: Mode Selector + Track Color Theme Selector
        LinearLayout selectors = row();
        selectors.setPadding(0, dp(8), 0, dp(6));

        modeButton = actionBtn(modeName() + " ▾", CARD, 0xFF38BDF8, 11);
        modeButton.setOnClickListener(v -> selectMode());
        selectors.addView(modeButton, new LinearLayout.LayoutParams(0, dp(36), 1));

        classicTrackRow = row();
        trackButton = actionBtn(SimpleMarbleEngine.THEME_NAMES[selectedTrack] + " ▾", CARD, 0xFFFF9BD2, 11);
        trackButton.setOnClickListener(v -> selectTrack());
        LinearLayout.LayoutParams trkLp = new LinearLayout.LayoutParams(0, dp(36), 1.05f);
        trkLp.leftMargin = dp(6);
        selectors.addView(trackButton, trkLp);
        trackButton.setVisibility(selectedMode == 0 ? View.VISIBLE : View.GONE);

        sheet.addView(selectors);

        // Row 3: Racers Header + Raffle + Add
        LinearLayout racersHdr = row();
        racersHdr.setGravity(Gravity.CENTER_VERTICAL);
        countBadge = text("BOLINHAS (" + racers.size() + "/24)", 10, 0xFFCBD5E1, true);
        racersHdr.addView(countBadge, new LinearLayout.LayoutParams(0, -2, 1));

        TextView raffleBtn = chip("🎲 SORTEAR", ORANGE);
        raffleBtn.setOnClickListener(v -> openCharacterRaffle());
        LinearLayout.LayoutParams rfLp = new LinearLayout.LayoutParams(-2, dp(28));
        rfLp.rightMargin = dp(6);
        racersHdr.addView(raffleBtn, rfLp);

        TextView addBtn = chip("+ BOLINHA", LIME);
        addBtn.setOnClickListener(v -> addRacer());
        racersHdr.addView(addBtn, new LinearLayout.LayoutParams(-2, dp(28)));
        sheet.addView(racersHdr);

        // Row 4: Horizontal Marble Avatar Strip
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setPadding(0, dp(6), 0, dp(6));
        racerRow = row();
        scroll.addView(racerRow);
        sheet.addView(scroll);

        // Row 5: Big PLAY Button + Export MP4 + Posting Kit + Music + Backup
        LinearLayout mainActions = row();
        mainActions.setPadding(0, dp(2), 0, 0);

        startButton = actionBtn("▶  JOGAR AGORA", LIME, 0xFF06210F, 14);
        startButton.setOnClickListener(v -> togglePlay());
        mainActions.addView(startButton, new LinearLayout.LayoutParams(0, dp(44), 1.45f));

        TextView exportBtn = actionBtn("● MP4", CORAL, Color.WHITE, 12);
        exportBtn.setOnClickListener(v -> exportVideo());
        LinearLayout.LayoutParams expLp = new LinearLayout.LayoutParams(0, dp(44), 0.72f);
        expLp.leftMargin = dp(6);
        mainActions.addView(exportBtn, expLp);

        TextView kitBtn = actionBtn("🚀 KIT", ORANGE, 0xFF1F1100, 12);
        kitBtn.setOnClickListener(v -> openPostingKit());
        LinearLayout.LayoutParams kitLp = new LinearLayout.LayoutParams(0, dp(44), 0.72f);
        kitLp.leftMargin = dp(6);
        mainActions.addView(kitBtn, kitLp);

        sheet.addView(mainActions);

        // Row 6: Utility mini-bar (Music + Shuffle Seed + Backup)
        LinearLayout tools = row();
        tools.setPadding(0, dp(6), 0, 0);

        musicButton = actionBtn("♫ " + music.label(), 0xFF152030, Color.WHITE, 10);
        musicButton.setOnClickListener(v -> music.showDialog());
        tools.addView(musicButton, new LinearLayout.LayoutParams(0, dp(32), 1));

        TextView newTrackBtn = actionBtn("↻ NOVO MAPA", 0xFF152030, 0xFF93C5FD, 10);
        newTrackBtn.setOnClickListener(v -> refresh());
        LinearLayout.LayoutParams ntLp = new LinearLayout.LayoutParams(0, dp(32), 1);
        ntLp.leftMargin = dp(6);
        tools.addView(newTrackBtn, ntLp);

        TextView backupBtn = actionBtn("💾 DADOS", 0xFF152030, GOLD, 10);
        backupBtn.setOnClickListener(v -> showDataMenu());
        LinearLayout.LayoutParams bkLp = new LinearLayout.LayoutParams(0, dp(32), 0.85f);
        bkLp.leftMargin = dp(6);
        tools.addView(backupBtn, bkLp);

        sheet.addView(tools);
        return sheet;
    }

    private LinearLayout buildFinishBar() {
        LinearLayout bar = row();
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        bar.setBackground(pillBg(0xEE0F1724, STROKE, 18));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView replayBtn = actionBtn("↻ NOVA", LIME, 0xFF06210F, 11);
        replayBtn.setOnClickListener(v -> {
            refresh();
            startRaceFullScreen();
        });
        bar.addView(replayBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));

        TextView mp4Btn = actionBtn("● MP4", CORAL, Color.WHITE, 11);
        mp4Btn.setOnClickListener(v -> exportVideo());
        LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(0, dp(38), 0.9f);
        mpLp.leftMargin = dp(5);
        bar.addView(mp4Btn, mpLp);

        TextView kitBtn = actionBtn("🚀 KIT YT/KWAI", ORANGE, 0xFF1E1000, 11);
        kitBtn.setOnClickListener(v -> openPostingKit());
        LinearLayout.LayoutParams ktLp = new LinearLayout.LayoutParams(0, dp(38), 1.25f);
        ktLp.leftMargin = dp(5);
        bar.addView(kitBtn, ktLp);

        TextView menuBtn = actionBtn("⚙", CARD, Color.WHITE, 13);
        menuBtn.setOnClickListener(v -> {
            finishBar.setVisibility(View.GONE);
            setupSheet.setVisibility(View.VISIBLE);
            syncOverlays();
        });
        LinearLayout.LayoutParams mnLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        mnLp.leftMargin = dp(5);
        bar.addView(menuBtn, mnLp);

        return bar;
    }

    private void syncOverlays() {
        boolean running = isCurrentlyRunning();
        if (setupSheet.getVisibility() == View.VISIBLE) {
            pauseMenuChip.setVisibility(View.GONE);
        } else {
            pauseMenuChip.setVisibility(cleanHudMode ? View.GONE : View.VISIBLE);
            pauseMenuChip.setText(running ? "⏸  MENU" : "⚙  MENU");
        }
        if (cleanHudMode && running) {
            finishBar.setVisibility(View.GONE);
        }
    }

    private boolean isCurrentlyRunning() {
        return selectedMode == 0
            ? (simpleRace != null && simpleRace.running)
            : (mini != null && mini.running);
    }

    private void startRaceFullScreen() {
        finishBarShownForRun = false;
        finishBar.setVisibility(View.GONE);
        setupSheet.setVisibility(View.GONE);
        if (selectedMode == 0) {
            if (simpleRace.finished == simpleRace.marbles.size() && simpleRace.marbles.size() > 0) {
                refresh();
            }
            simpleRace.running = true;
        } else {
            boolean done = mini.winner() != null && (mini.mode <= ModeEngine.CORE || mini.mode == ModeEngine.MIKAN_ELIM || mini.finished == mini.orbs.size());
            if (done) refresh();
            mini.running = true;
        }
        music.play();
        syncOverlays();
        if (preview != null) preview.invalidate();
    }

    private void pauseAndShowSetup() {
        if (selectedMode == 0 && simpleRace != null) simpleRace.running = false;
        if (selectedMode != 0 && mini != null) mini.running = false;
        music.stop();
        finishBar.setVisibility(View.GONE);
        setupSheet.setVisibility(View.VISIBLE);
        if (startButton != null) startButton.setText("▶  CONTINUAR");
        syncOverlays();
    }

    private void togglePlay() {
        if (isCurrentlyRunning()) {
            pauseAndShowSetup();
        } else {
            startRaceFullScreen();
        }
    }

    private void toggleAspectRatio() {
        horizontal16x9 = !horizontal16x9;
        getPreferences(0).edit().putBoolean("ratio_16x9_v1", horizontal16x9).apply();
        ratioButton.setText(horizontal16x9 ? "▭ 16:9" : "▯ 9:16");
        applyAspectRatioLayout();
        toast(horizontal16x9 ? "Formato 16:9 Horizontal (YouTube)" : "Formato 9:16 Tela Cheia (Shorts / Kwai)");
    }

    private void applyAspectRatioLayout() {
        if (stageWrapper == null || preview == null) return;
        stageWrapper.post(() -> {
            int availW = stageWrapper.getWidth();
            int availH = stageWrapper.getHeight();
            if (availW <= 0 || availH <= 0) return;
            FrameLayout.LayoutParams lp;
            if (!horizontal16x9) {
                // 100% Full-Screen edge-to-edge Simple Marble Race!
                lp = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
            } else {
                int targetW = availW;
                int targetH = Math.round(targetW * 9f / 16f);
                if (targetH > availH) {
                    targetH = availH;
                    targetW = Math.round(targetH * 16f / 9f);
                }
                lp = new FrameLayout.LayoutParams(targetW, targetH, Gravity.CENTER);
            }
            preview.setLayoutParams(lp);
            preview.invalidate();
        });
    }

    private void openCharacterRaffle() {
        new CharacterRaffle(this, io).showMenu(new CharacterRaffle.Callback() {
            @Override
            public void onRacersReady(List<RaceEngine.Racer> raffled) {
                racers.clear();
                racers.addAll(raffled);
                refresh();
            }

            @Override
            public void onAvatarProgress(int loadedCount, int totalCount, boolean finished) {
                redrawRacers();
                saveRacers();
                if (countBadge != null) {
                    countBadge.setText(finished
                        ? "BOLINHAS (" + racers.size() + "/24) • ✓ " + loadedCount + " FOTOS"
                        : "BOLINHAS (" + racers.size() + "/24) • BAIXANDO " + loadedCount + "/" + totalCount + "...");
                }
                if (preview != null) preview.invalidate();
            }
        });
    }

    private void openPostingKit() {
        String winnerName = racers.isEmpty() ? "CAMPEÃO" : racers.get(0).name;
        if (selectedMode == 0 && simpleRace != null && simpleRace.winner() != null) {
            winnerName = simpleRace.winner().racer.name;
        } else if (selectedMode != 0 && mini != null && mini.winner() != null) {
            winnerName = mini.winner().racer.name;
        }
        new PostingKitDialog(this).show(racers, modeName(), winnerName, horizontal16x9);
    }

    private final class RaceView extends View {
        final SimpleMarbleRenderer simpleRenderer = new SimpleMarbleRenderer();
        final ModeRenderer modeRenderer = new ModeRenderer();
        long lastFrameNs = 0;

        RaceView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            long now = System.nanoTime();
            float dt = lastFrameNs == 0 ? 1 / 60f : (now - lastFrameNs) / 1_000_000_000f;
            lastFrameNs = now;

            if (selectedMode == 0) {
                if (simpleRace != null) {
                    simpleRace.advance(dt);
                    simpleRenderer.render(canvas, simpleRace, false, !cleanHudMode);
                    boolean done = !simpleRace.running && simpleRace.finished == simpleRace.marbles.size() && simpleRace.finished > 0;
                    if (done && !finishBarShownForRun) {
                        finishBarShownForRun = true;
                        music.stop();
                        if (startButton != null) startButton.setText("▶  NOVA CORRIDA");
                        if (!cleanHudMode && setupSheet.getVisibility() != View.VISIBLE) {
                            finishBar.setVisibility(View.VISIBLE);
                        }
                        syncOverlays();
                    }
                }
            } else {
                if (mini != null) {
                    mini.advance(dt);
                    recordCoreWinOnce();
                    modeRenderer.render(canvas, mini, false);
                    boolean done = !mini.running && mini.winner() != null;
                    if (done && !finishBarShownForRun) {
                        finishBarShownForRun = true;
                        music.stop();
                        if (startButton != null) startButton.setText("▶  NOVA DISPUTA");
                        if (!cleanHudMode && setupSheet.getVisibility() != View.VISIBLE) {
                            finishBar.setVisibility(View.VISIBLE);
                        }
                        syncOverlays();
                    }
                }
            }
            postInvalidateOnAnimation();
        }
    }

    private void redrawRacers() {
        if (racerRow == null) return;
        if (countBadge != null) countBadge.setText("BOLINHAS (" + racers.size() + "/24)");
        racerRow.removeAllViews();
        for (int i = 0; i < racers.size(); i++) {
            final RaceEngine.Racer racer = racers.get(i);
            LinearLayout card = column();
            card.setGravity(Gravity.CENTER);
            card.setBackground(pillBg(CARD, STROKE, 12));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(74), dp(78));
            if (i > 0) cp.leftMargin = dp(6);
            racerRow.addView(card, cp);

            FrameLayout circle = new FrameLayout(this);
            ImageView photo = new ImageView(this);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo.setBackground(pillBg(racer.color, Color.WHITE, 99));
            photo.setClipToOutline(true);
            if (racer.avatar != null) {
                photo.setImageBitmap(racer.avatar);
            } else {
                TextView letter = text(
                    racer.name.isEmpty() ? "?" : racer.name.substring(0, 1).toUpperCase(Locale.ROOT),
                    17, 0xFF10201A, true
                );
                letter.setGravity(Gravity.CENTER);
                circle.addView(letter, new FrameLayout.LayoutParams(-1, -1));
            }
            circle.addView(photo, 0, new FrameLayout.LayoutParams(-1, -1));
            card.addView(circle, new LinearLayout.LayoutParams(dp(40), dp(40)));

            TextView name = text(racer.name, 9, Color.WHITE, true);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine();
            name.setMaxWidth(dp(66));
            name.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(name, new LinearLayout.LayoutParams(-1, dp(18)));

            TextView edit = text("FOTO/NOME", 8, LIME, true);
            edit.setGravity(Gravity.CENTER);
            card.addView(edit);
            card.setOnClickListener(v -> editRacer(racer));
        }
    }

    private void refresh() {
        music.stop();
        finishBarShownForRun = false;
        if (finishBar != null) finishBar.setVisibility(View.GONE);
        simpleRace = new SimpleMarbleEngine(racers, selectedTrack);
        mini = new ModeEngine(racers, Math.max(0, selectedMode - 1));
        loadCoreScore();
        if (preview != null) {
            preview.simpleRenderer.resetCamera();
            preview.modeRenderer.resetCamera();
            preview.invalidate();
        }
        if (startButton != null) startButton.setText("▶  JOGAR AGORA");
        redrawRacers();
        saveRacers();
        syncOverlays();
    }

    private void loadCoreScore() {
        coreScoreRecorded = false;
        if (mini != null && mini.coreBattle != null) {
            SharedPreferences score = getSharedPreferences("core_score_v1", MODE_PRIVATE);
            mini.coreBattle.winTotals[0] = score.getInt("blue", 0);
            mini.coreBattle.winTotals[1] = score.getInt("red", 0);
        }
    }

    private void recordCoreWinOnce() {
        if (selectedMode != ModeEngine.CORE + 1 || mini == null ||
            mini.coreBattle == null || !mini.coreBattle.finished || coreScoreRecorded) return;
        coreScoreRecorded = true;
        int side = mini.coreBattle.winner;
        if (side < 0 || side > 1) return;
        SharedPreferences score = getSharedPreferences("core_score_v1", MODE_PRIVATE);
        String key = side == 0 ? "blue" : "red";
        int wins = score.getInt(key, 0) + 1;
        score.edit().putInt(key, wins).apply();
        mini.coreBattle.winTotals[side] = wins;
    }

    private String modeName() {
        return selectedMode == 0 ? "SIMPLE MARBLE RACE" : ModeEngine.NAMES[selectedMode - 1];
    }

    private void selectMode() {
        music.stop();
        String[] names = new String[ModeEngine.NAMES.length + 1];
        names[0] = "SIMPLE MARBLE RACE — Anel preto + funis + Plinko + rastros";
        for (int i = 0; i < ModeEngine.NAMES.length; i++) {
            names[i + 1] = ModeEngine.NAMES[i] + " — " + ModeEngine.DESCRIPTIONS[i];
        }
        new AlertDialog.Builder(this)
            .setTitle("ESCOLHER ESTILO DE CORRIDA")
            .setSingleChoiceItems(names, selectedMode, (dialog, which) -> {
                selectedMode = which;
                getPreferences(0).edit().putInt("mode_v4", selectedMode).apply();
                modeButton.setText(modeName() + " ▾");
                trackButton.setVisibility(selectedMode == 0 ? View.VISIBLE : View.GONE);
                refresh();
                dialog.dismiss();
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void selectTrack() {
        String[] names = new String[SimpleMarbleEngine.THEME_NAMES.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = SimpleMarbleEngine.THEME_NAMES[i] + " — " + SimpleMarbleEngine.THEME_DETAILS[i];
        }
        new AlertDialog.Builder(this)
            .setTitle("COR E TEMA DA PISTA (SIMPLE MARBLE RACE)")
            .setSingleChoiceItems(names, selectedTrack, (dialog, which) -> {
                selectedTrack = which;
                getPreferences(0).edit().putInt("track_v4", selectedTrack).apply();
                trackButton.setText(SimpleMarbleEngine.THEME_NAMES[selectedTrack] + " ▾");
                refresh();
                dialog.dismiss();
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void addRacer() {
        if (racers.size() >= 24) {
            toast("Limite máximo de 24 bolinhas simultâneas!");
            return;
        }
        int i = racers.size();
        RaceEngine.Racer racer = new RaceEngine.Racer(
            "BOLINHA " + (i + 1), "", null, SimpleMarbleEngine.VIBRANT_PALETTE[i % SimpleMarbleEngine.VIBRANT_PALETTE.length]
        );
        racers.add(racer);
        refresh();
        editRacer(racer);
    }

    private void editRacer(RaceEngine.Racer racer) {
        String[] choices = {
            "⚡  Baixar retrato oficial agora (" + racer.name + ")",
            "🔍  Pesquisar e escolher foto online no app",
            "▣  Subir imagem da Galeria do celular",
            "✎  Renomear personagem",
            "●  Escolher cor da bolinha e rastro",
            "◯  Remover imagem (usar cor lisa)",
            "×  Excluir bolinha"
        };
        new AlertDialog.Builder(this)
            .setTitle("EDITAR • " + racer.name)
            .setItems(choices, (dlg, n) -> {
                switch (n) {
                    case 0:
                        racer.avatar = null;
                        racer.imagePath = "";
                        ArrayList<RaceEngine.Racer> single = new ArrayList<>();
                        single.add(racer);
                        toast("Baixando foto de " + racer.name + "...");
                        CharacterRaffle.fetchMissingAvatars(this, io, single, new CharacterRaffle.Callback() {
                            @Override public void onRacersReady(List<RaceEngine.Racer> list) {}
                            @Override public void onAvatarProgress(int ok, int tot, boolean fin) {
                                redrawRacers();
                                saveRacers();
                                if (preview != null) preview.invalidate();
                                if (fin) toast(ok > 0 ? "Foto aplicada em " + racer.name + "!" : "Não encontrei automático — use Pesquisar online!");
                            }
                        });
                        break;
                    case 1:
                        new OnlineImageSearch(this, io).open(racer.name, (bitmap, title) -> {
                            Bitmap cleanBmp = CharacterRaffle.framePortraitForMarble(bitmap);
                            new PortraitCropper(this, cleanBmp, cut -> saveAvatarAsync(racer, cut)).show();
                        });
                        break;
                    case 2:
                        chooseGallery(racer);
                        break;
                    case 3:
                        rename(racer);
                        break;
                    case 4:
                        chooseColor(racer);
                        break;
                    case 5:
                        racer.avatar = null;
                        racer.imagePath = "";
                        refresh();
                        break;
                    case 6:
                        if (racers.size() <= 2) {
                            toast("A corrida precisa de pelo menos 2 bolinhas.");
                            return;
                        }
                        racers.remove(racer);
                        refresh();
                        break;
                }
            })
            .setNegativeButton("Voltar", null)
            .show();
    }

    private void chooseColor(RaceEngine.Racer racer) {
        String[] colors = {
            "VERMELHO CORAL", "CIANO", "AMARELO SOL", "VERDE MENTA",
            "ROXO NEON", "LARANJA", "AZUL ROYAL", "ROSA CHOQUE",
            "VERDE LIMA", "TURQUESA", "DOURADO", "BRANCO PURO"
        };
        int selected = 0;
        for (int i = 0; i < colors.length; i++) {
            if (SimpleMarbleEngine.VIBRANT_PALETTE[i] == racer.color) {
                selected = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
            .setTitle("COR DA BOLINHA E DO RASTRO")
            .setSingleChoiceItems(colors, selected, (dialog, which) -> {
                racer.color = SimpleMarbleEngine.VIBRANT_PALETTE[which];
                refresh();
                dialog.dismiss();
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void rename(RaceEngine.Racer racer) {
        EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setText(racer.name);
        edit.setSelectAllOnFocus(true);
        LinearLayout container = column();
        container.setPadding(dp(24), 0, dp(24), 0);
        container.addView(edit);
        new AlertDialog.Builder(this)
            .setTitle("Nome na bolinha")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", (d, w) -> {
                String n = edit.getText().toString().trim();
                if (n.isEmpty()) {
                    toast("Digite um nome.");
                    return;
                }
                String oldName = racer.name;
                String newName = n.length() > 24 ? n.substring(0, 24) : n;
                racer.name = newName;
                boolean wasAutoOrEmpty = racer.avatar == null
                    || racer.imagePath == null
                    || racer.imagePath.isEmpty()
                    || racer.imagePath.contains("avatar_v34_")
                    || racer.imagePath.contains("avatar_v33_")
                    || racer.imagePath.contains("avatar_v32_")
                    || racer.imagePath.contains("avatar_auto_");
                if (!newName.equalsIgnoreCase(oldName) && wasAutoOrEmpty) {
                    racer.avatar = null;
                    racer.imagePath = "";
                }
                refresh();
                if (racer.avatar == null) {
                    autoLoadMissingAvatars();
                }
            })
            .show();
    }

    private void showDataMenu() {
        if (backupBusy.get()) {
            toast("Aguarde o backup terminar.");
            return;
        }
        String[] choices = {
            "SALVAR BACKUP (.ZIP) • personagens + músicas",
            "RESTAURAR BACKUP (.ZIP ou .JSON)",
            "Sortear 12 novos personagens agora"
        };
        new AlertDialog.Builder(this)
            .setTitle("DADOS E PERSONAGENS")
            .setItems(choices, (dialog, which) -> {
                if (which == 0) {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.setType("application/zip");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    String date = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
                    i.putExtra(Intent.EXTRA_TITLE, "SimpleMarbleStudio_backup_" + date + ".zip");
                    startActivityForResult(i, RacerBackup.SAVE_REQUEST);
                } else if (which == 1) {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, RacerBackup.RESTORE_REQUEST);
                } else {
                    openCharacterRaffle();
                }
            })
            .setNegativeButton("Fechar", null)
            .show();
    }

    private AlertDialog showBackupProgress(String title, String message) {
        AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .create();
        dlg.show();
        return dlg;
    }

    private void saveCreatorBackup(Uri uri) {
        if (!backupBusy.compareAndSet(false, true)) {
            toast("Aguarde a operação anterior terminar.");
            return;
        }
        ArrayList<RaceEngine.Racer> snapshot = new ArrayList<>(racers);
        final int mode = selectedMode, track = selectedTrack;
        AlertDialog progress = showBackupProgress("Salvando backup completo", "Gravando personagens e músicas...");
        io.execute(() -> {
            try {
                StudioBackup.write(this, uri, snapshot, mode, track, music);
                runOnUiThread(() -> {
                    backupBusy.set(false);
                    progress.dismiss();
                    toast("Backup ZIP salvo com sucesso!");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    backupBusy.set(false);
                    progress.dismiss();
                    toast("Erro no backup: " + e.getMessage());
                });
            }
        });
    }

    private void restoreCreatorBackup(Uri uri) {
        if (!backupBusy.compareAndSet(false, true)) return;
        AlertDialog progress = showBackupProgress("Restaurando backup", "Lendo arquivo...");
        io.execute(() -> {
            try {
                StudioBackup.Loaded backup = StudioBackup.read(this, uri);
                runOnUiThread(() -> {
                    backupBusy.set(false);
                    progress.dismiss();
                    music.stop();
                    racers.clear();
                    racers.addAll(backup.creator.racers);
                    selectedMode = clampMode(backup.creator.mode);
                    selectedTrack = clampTrack(backup.creator.track);
                    if (backup.hasMusic) music.restoreTracks(backup.music, backup.selected, backup.shuffle);
                    getPreferences(0).edit()
                        .putInt("mode_v4", selectedMode)
                        .putInt("track_v4", selectedTrack)
                        .apply();
                    modeButton.setText(modeName() + " ▾");
                    trackButton.setText(SimpleMarbleEngine.THEME_NAMES[selectedTrack] + " ▾");
                    trackButton.setVisibility(selectedMode == 0 ? View.VISIBLE : View.GONE);
                    refresh();
                    toast("Backup restaurado!");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    backupBusy.set(false);
                    progress.dismiss();
                    toast("Falha ao restaurar: " + e.getMessage());
                });
            }
        });
    }

    private void chooseGallery(RaceEngine.Racer racer) {
        pendingPicker = racer;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, CHOOSE_IMAGE);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == RacerBackup.SAVE_REQUEST || request == RacerBackup.RESTORE_REQUEST) {
            if (result == RESULT_OK && data != null && data.getData() != null) {
                if (request == RacerBackup.SAVE_REQUEST) saveCreatorBackup(data.getData());
                else restoreCreatorBackup(data.getData());
            }
            return;
        }
        if (request == MusicLibrary.PICK_AUDIO) {
            if (result == RESULT_OK) music.onPickerResult(data);
            return;
        }
        if (request != CHOOSE_IMAGE || result != RESULT_OK || data == null || data.getData() == null || pendingPicker == null) return;
        RaceEngine.Racer target = pendingPicker;
        Uri uri = data.getData();
        io.execute(() -> {
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    BitmapFactory.decodeStream(in, null, bounds);
                }
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 1;
                while (Math.max(bounds.outWidth, bounds.outHeight) / opts.inSampleSize > 650) opts.inSampleSize *= 2;
                Bitmap bitmap;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    bitmap = BitmapFactory.decodeStream(in, null, opts);
                }
                if (bitmap == null) throw new Exception("Imagem inválida");
                runOnUiThread(() -> new PortraitCropper(this, bitmap, cut -> saveAvatarAsync(target, cut)).show());
            } catch (Exception e) {
                runOnUiThread(() -> toast("Não foi possível abrir essa imagem."));
            }
        });
    }

    private void saveAvatarAsync(RaceEngine.Racer racer, Bitmap bitmap) {
        io.execute(() -> {
            try {
                saveAvatar(racer, bitmap);
                runOnUiThread(() -> {
                    refresh();
                    toast("Foto aplicada na bolinha!");
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Erro ao salvar foto."));
            }
        });
    }

    private void saveAvatar(RaceEngine.Racer racer, Bitmap bitmap) throws Exception {
        int max = Math.max(bitmap.getWidth(), bitmap.getHeight());
        float factor = Math.min(1f, 384f / Math.max(1, max));
        int w = Math.max(1, Math.round(bitmap.getWidth() * factor));
        int h = Math.max(1, Math.round(bitmap.getHeight() * factor));
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, w, h, true);
        File dir = new File(getFilesDir(), "avatars");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("Sem espaço");
        File out = new File(dir, "avatar_" + System.nanoTime() + ".png");
        try (FileOutputStream stream = new FileOutputStream(out)) {
            if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new Exception("Erro PNG");
        }
        racer.imagePath = out.getAbsolutePath();
        racer.avatar = scaled;
    }

    private void loadRacers() {
        try {
            String stored = getPreferences(0).getString("racers_v7_portraits", "");
            if (stored.isEmpty()) {
                stored = getPreferences(0).getString("racers_v6_google", "");
            }
            if (stored.isEmpty()) {
                stored = getPreferences(0).getString("racers_v5_accurate", "");
            }
            if (stored.isEmpty()) {
                stored = getPreferences(0).getString("racers_v4", "");
            }
            if (!stored.isEmpty()) {
                JSONArray a = new JSONArray(stored);
                for (int i = 0; i < a.length() && i < 24; i++) {
                    JSONObject o = a.getJSONObject(i);
                    String path = o.optString("path", "");
                    // Discard old auto-portraits so v3.4 loads 100% verified official portraits!
                    if (path.contains("avatar_v33_") || path.contains("avatar_v32_")
                        || path.contains("avatar_auto_") || path.contains("avatar_raffle_")) {
                        path = "";
                    }
                    Bitmap b = path.isEmpty() ? null : BitmapFactory.decodeFile(path);
                    int fallbackColor = SimpleMarbleEngine.VIBRANT_PALETTE[i % SimpleMarbleEngine.VIBRANT_PALETTE.length];
                    racers.add(new RaceEngine.Racer(
                        o.optString("name", "BOLINHA " + (i + 1)),
                        path, b, o.optInt("color", fallbackColor)
                    ));
                }
            }
        } catch (Exception ignored) {}

        if (racers.size() < 2) {
            racers.clear();
            // 12 lively default marbles so the Black Starting Ring is packed right away like Simple Marble Race!
            String[] defaults = {
                "GOKU", "SONIC", "MARIO", "BOB ESPONJA",
                "SHREK", "HOMEM-ARANHA", "NARUTO", "PIKACHU",
                "MICKEY", "BATMAN", "LUFFY", "MCQUEEN"
            };
            for (int i = 0; i < defaults.length; i++) {
                racers.add(new RaceEngine.Racer(
                    defaults[i], "", null, SimpleMarbleEngine.VIBRANT_PALETTE[i % SimpleMarbleEngine.VIBRANT_PALETTE.length]
                ));
            }
        }
    }

    private void saveRacers() {
        try {
            JSONArray array = new JSONArray();
            for (RaceEngine.Racer r : racers) {
                JSONObject o = new JSONObject();
                o.put("name", r.name);
                o.put("path", r.imagePath);
                o.put("color", r.color);
                array.put(o);
            }
            getPreferences(0).edit().putString("racers_v7_portraits", array.toString()).apply();
            ArrayList<RaceEngine.Racer> snapshot = new ArrayList<>(racers);
            final int mode = selectedMode, track = selectedTrack;
            autoSaveQueue.execute(() -> {
                try {
                    RacerBackup.autoSave(this, snapshot, mode, track);
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }

    private void exportVideo() {
        if (racers.size() < 2) {
            toast("Adicione pelo menos 2 bolinhas.");
            return;
        }
        AtomicBoolean cancel = new AtomicBoolean(false);
        LinearLayout pane = column();
        pane.setPadding(dp(24), dp(10), dp(24), dp(12));
        TextView message = text(
            horizontal16x9 ? "Preparando vídeo 16:9 (1280×720)..." : "Preparando vídeo 9:16 (720×1280)...",
            14, Color.WHITE, false
        );
        pane.addView(message, new LinearLayout.LayoutParams(-1, dp(42)));
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        pane.addView(bar, new LinearLayout.LayoutParams(-1, dp(12)));
        TextView advice = text("Renderizando física e rastros da corrida em MP4...", 12, 0xFF94ACB8, false);
        advice.setPadding(0, dp(16), 0, 0);
        pane.addView(advice);

        AlertDialog progressDialog = new AlertDialog.Builder(this)
            .setTitle(horizontal16x9 ? "EXPORTANDO VÍDEO 16:9" : "EXPORTANDO SHORT / KWAI 9:16")
            .setView(pane)
            .setNegativeButton("Cancelar", (d, w) -> cancel.set(true))
            .setCancelable(false)
            .create();
        progressDialog.show();

        ArrayList<RaceEngine.Racer> snapshot = new ArrayList<>(racers);
        final int exportTrack = selectedTrack, exportMode = selectedMode;
        final boolean exportWide = horizontal16x9;
        final String exportMusic = music.selectedUri();
        final long exportSeed = exportMode == 0 ? simpleRace.seed : mini.seed;
        final String[] audioWarning = {null};
        final long startedAt = SystemClock.elapsedRealtime();

        io.execute(() -> {
            try {
                Uri video = VideoExporter.export(
                    this, snapshot, exportTrack, exportMode, exportSeed, exportWide, exportMusic,
                    new VideoExporter.Progress() {
                        @Override
                        public void update(int pct) {
                            runOnUiThread(() -> {
                                if (!cancel.get()) {
                                    bar.setProgress(pct);
                                    long elapsed = (SystemClock.elapsedRealtime() - startedAt) / 1000L;
                                    message.setText("Exportando... " + pct + "% • " + elapsed + "s");
                                }
                            });
                        }

                        @Override
                        public void stage(String stage) {
                            runOnUiThread(() -> {
                                if (!cancel.get()) advice.setText(stage);
                            });
                        }

                        @Override
                        public void musicWarning(String warning) {
                            audioWarning[0] = warning;
                        }
                    },
                    cancel
                );
                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    toast("MP4 salvo em Filmes/MarbleRace!");
                    new AlertDialog.Builder(this)
                        .setTitle("VÍDEO PRONTO!")
                        .setMessage("Salvo em Filmes/MarbleRace (" + (exportWide ? "1280×720 16:9" : "720×1280 9:16") + ").")
                        .setNegativeButton("Fechar", null)
                        .setNeutralButton("🚀 Kit YT/Kwai", (d, w) -> openPostingKit())
                        .setPositiveButton("Assistir MP4", (d, w) -> {
                            Intent i = new Intent(Intent.ACTION_VIEW);
                            i.setDataAndType(video, "video/mp4");
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            try {
                                startActivity(i);
                            } catch (Exception e) {
                                toast("Abra o vídeo pela Galeria.");
                            }
                        })
                        .show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    if (cancel.get()) {
                        toast("Exportação cancelada.");
                        return;
                    }
                    new AlertDialog.Builder(this)
                        .setTitle("Erro ao exportar MP4")
                        .setMessage(error.getMessage() + "\n\nDica: ative o ícone 👁 no canto inferior direito e grave a tela limpa!")
                        .setPositiveButton("Entendi", null)
                        .show();
                });
            }
        });
    }

    private int clampTrack(int t) {
        return Math.max(0, Math.min(SimpleMarbleEngine.THEME_NAMES.length - 1, t));
    }

    private int clampMode(int m) {
        return Math.max(0, Math.min(ModeEngine.NAMES.length, m));
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView chip(String label, int textColor) {
        TextView t = text(label, 10, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setBackground(pillBg(0xFF152234, STROKE, 99));
        return t;
    }

    private TextView actionBtn(String label, int bg, int fg, float sp) {
        TextView b = text(label, sp, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine();
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackground(pillBg(bg, STROKE, 12));
        return b;
    }

    private GradientDrawable pillBg(int fill, int border, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(dp(1), border);
        return d;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (music != null) music.stop();
        if (simpleRace != null && simpleRace.running) simpleRace.running = false;
        if (mini != null && mini.running) mini.running = false;
        syncOverlays();
    }

    @Override
    protected void onDestroy() {
        if (music != null) music.close();
        autoSaveQueue.shutdown();
        io.shutdownNow();
        super.onDestroy();
    }
}
