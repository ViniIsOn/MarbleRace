package com.viniison.tasblockblast;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Main cyber-neon control center for TAS Block Blast (pt-BR).
 * Tabs:
 * 1. TAS Real (permissions, floating overlay launch, Block Blast launcher, speed/AI/offset settings)
 * 2. Arena TAS (live in-app 8x8 simulator running the exact 64-bit Bitboard solver up to MAX TAS)
 * 3. Diagnóstico (live telemetry, calibration readout, and timestamped TAS event log)
 */
public final class MainActivity extends Activity implements TasStateBus.Listener {

    private static final int REQ_NOTIF = 7001;

    private static final String[] BLOCK_BLAST_PACKAGES = {
            "com.block.juggle",
            "com.block.puzzle.game.hippo.box",
            "com.easybrain.block.puzzle.games",
            "com.oakever.trixcube",
            "com.block.blast.adventure"
    };

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private float dp;

    // Tabs
    private int currentTab = 0;
    private TextView[] tabBtns = new TextView[3];
    private View[] tabPanels = new View[3];

    // Header badge
    private TextView headerBadge;

    // Tab 0 (TAS Real) widgets
    private TextView permOverlayStatus, permAccStatus, permCapStatus;
    private TextView btnToggleOverlay;
    private TextView[] speedChips = new TextView[3];
    private TextView[] aiChips = new TextView[3];
    private TextView[] execChips = new TextView[2];
    private TextView txtDragVal, txtSettleVal, txtLiftVal;
    private SeekBar seekDrag, seekSettle, seekLift;
    private Switch swHoldLock, swAutoCorrect, swShowArrows;

    // Tab 1 (Arena TAS) widgets
    private ArenaSimView arenaView;
    private TextView arenaScoreTxt, arenaComboTxt, arenaPiecesTxt, arenaSpeedMsTxt;
    private TextView btnArenaPlay;
    private TextView[] arenaSpeedBtns = new TextView[4];

    // Tab 2 (Diagnóstico) widgets
    private TextView diagMetricsTxt, diagLogsTxt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;

        requestNotificationsIfNeeded();
        buildRootUi();
        TasStateBus.addListener(this);
        refreshAllUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAllUi();
    }

    @Override
    protected void onDestroy() {
        TasStateBus.removeListener(this);
        super.onDestroy();
    }

    private void requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{ Manifest.permission.POST_NOTIFICATIONS }, REQ_NOTIF);
            }
        }
    }

    private void buildRootUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF050814);

        // Header
        root.addView(buildHeader());

        // Tab bar
        root.addView(buildTabBar());

        // Tab containers
        tabPanels[0] = buildRealTasTab();
        tabPanels[1] = buildArenaTab();
        tabPanels[2] = buildDiagTab();

        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            tabPanels[i].setLayoutParams(lp);
            tabPanels[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            root.addView(tabPanels[i]);
        }

        setContentView(root);
        selectTab(0);
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(px(16), px(14), px(16), px(10));
        header.setBackgroundColor(0xFF080E22);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.app_icon_art);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        icon.setClipToOutline(true);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setCornerRadius(px(14));
        iconBg.setStroke(px(1.5f), 0xFF00E5FF);
        icon.setBackground(iconBg);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(px(50), px(50));
        iconLp.rightMargin = px(12);
        icon.setLayoutParams(iconLp);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("TAS Block Blast");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(20f);
        title.setTypeface(Typeface.DEFAULT_BOLD);

        TextView sub = new TextView(this);
        sub.setText("IA Bitboard 64-bit • Recorde & Velocidade Máxima");
        sub.setTextColor(0xFF7FA8DC);
        sub.setTextSize(11.5f);

        titles.addView(title);
        titles.addView(sub);

        headerBadge = new TextView(this);
        headerBadge.setText("OFFLINE");
        headerBadge.setTextSize(10.5f);
        headerBadge.setTypeface(Typeface.DEFAULT_BOLD);
        headerBadge.setPadding(px(10), px(5), px(10), px(5));
        headerBadge.setBackground(makeRounded(0xFF1A2542, 0xFF00E5FF, 12));

        header.addView(icon);
        header.addView(titles);
        header.addView(headerBadge);
        return header;
    }

    private View buildTabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(px(12), px(8), px(12), px(8));
        bar.setBackgroundColor(0xFF070C1D);

        String[] labels = { "🎮 TAS Real", "⚡ Arena TAS", "🔧 Diagnóstico" };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(12.5f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setPadding(px(6), px(9), px(6), px(9));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 2) lp.rightMargin = px(8);
            tv.setLayoutParams(lp);
            tv.setOnClickListener(v -> selectTab(idx));
            tabBtns[i] = tv;
            bar.addView(tv);
        }
        return bar;
    }

    private void selectTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < 3; i++) {
            boolean active = (i == idx);
            tabPanels[i].setVisibility(active ? View.VISIBLE : View.GONE);
            tabBtns[i].setTextColor(active ? 0xFF04101C : 0xFF8FA6CC);
            tabBtns[i].setBackground(makeRounded(active ? 0xFF00E5FF : 0xFF111A34,
                    active ? 0xFF00E5FF : 0xFF1D2C52, 12));
        }
        if (idx != 1 && arenaView != null && arenaView.isRunning()) {
            arenaView.pauseAuto();
            refreshArenaPlayBtn();
        }
        refreshAllUi();
    }

    // =========================================================================
    // TAB 0: TAS REAL (Controls for playing the real Block Blast mobile game)
    // =========================================================================
    private View buildRealTasTab() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(14), px(10), px(14), px(28));

        // Main Action Hero Buttons
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = px(12);
        heroRow.setLayoutParams(hLp);

        btnToggleOverlay = new TextView(this);
        btnToggleOverlay.setText("⚡ ATIVAR OVERLAY TAS");
        btnToggleOverlay.setTextColor(0xFF03140A);
        btnToggleOverlay.setTextSize(13.5f);
        btnToggleOverlay.setTypeface(Typeface.DEFAULT_BOLD);
        btnToggleOverlay.setGravity(Gravity.CENTER);
        btnToggleOverlay.setPadding(px(10), px(14), px(10), px(14));
        btnToggleOverlay.setBackground(makeRounded(0xFF00E676, 0xFF69F0AE, 14));
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f);
        b1Lp.rightMargin = px(8);
        btnToggleOverlay.setLayoutParams(b1Lp);
        btnToggleOverlay.setOnClickListener(v -> toggleOverlayService());

        TextView btnLaunchGame = new TextView(this);
        btnLaunchGame.setText("🎮 ABRIR JOGO");
        btnLaunchGame.setTextColor(0xFFFFFFFF);
        btnLaunchGame.setTextSize(13f);
        btnLaunchGame.setTypeface(Typeface.DEFAULT_BOLD);
        btnLaunchGame.setGravity(Gravity.CENTER);
        btnLaunchGame.setPadding(px(10), px(14), px(10), px(14));
        btnLaunchGame.setBackground(makeRounded(0xFF1F2F63, 0xFF00E5FF, 14));
        btnLaunchGame.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f));
        btnLaunchGame.setOnClickListener(v -> launchBlockBlast());

        heroRow.addView(btnToggleOverlay);
        heroRow.addView(btnLaunchGame);
        col.addView(heroRow);

        // Permissions Card
        LinearLayout permCard = makeCard("1. Permissões Necessárias (Sem Root)");
        permOverlayStatus = addPermRow(permCard, "Sobreposição na Tela",
                "Exibe o controle flutuante e a grade de calibração",
                v -> requestOverlayPermission());
        permAccStatus = addPermRow(permCard, "Acessibilidade (Toque TAS)",
                "Arrasta e solta as peças em velocidade máxima",
                v -> openAccessibilitySettings());
        permCapStatus = addPermRow(permCard, "Visão TAS (Captura de Tela)",
                "Lê o tabuleiro 8×8 e as 3 peças a 60 FPS",
                v -> requestScreenCapture());

        TextView tip = new TextView(this);
        tip.setText("Dica Android 13–15: se aparecer \"Configuração restrita\" na Acessibilidade, vá em Configurações → Apps → TAS Block Blast → menu (⋮) → Permitir configurações restritas.");
        tip.setTextColor(0xFF90A7D1);
        tip.setTextSize(11f);
        tip.setPadding(0, px(6), 0, 0);
        permCard.addView(tip);
        col.addView(permCard);

        // Speed Profile Card
        LinearLayout speedCard = makeCard("2. Velocidade & Mira a Laser (Precisão)");
        LinearLayout speedRow = new LinearLayout(this);
        speedRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] spLabels = { "⚡ LUDICROUS", "🚀 TURBO", "🎯 MIRA LASER" };
        for (int i = 0; i < 3; i++) {
            final int p = i;
            TextView chip = makeChip(spLabels[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 2) lp.rightMargin = px(6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                TasConfig cfg = TasConfig.load(this);
                cfg.applySpeedPreset(p);
                cfg.save(this);
                refreshAllUi();
            });
            speedChips[i] = chip;
            speedRow.addView(chip);
        }
        speedCard.addView(speedRow);

        TextView laserHint = new TextView(this);
        laserHint.setText("🎯 MIRA LASER (recomendado): segura cada peça sobre o tabuleiro, mede a posição real pela câmera e solta exatamente no quadrado certo!");
        laserHint.setTextColor(0xFF8BE9FD);
        laserHint.setTextSize(11f);
        laserHint.setPadding(0, px(6), 0, px(2));
        speedCard.addView(laserHint);

        txtDragVal = addSliderLabel(speedCard);
        seekDrag = addSeekBar(speedCard, 190, progress -> {
            TasConfig cfg = TasConfig.load(this);
            cfg.dragDurationMs = 72 + progress;
            cfg.save(this);
            updateSliderTexts(cfg);
        });

        txtSettleVal = addSliderLabel(speedCard);
        seekSettle = addSeekBar(speedCard, 210, progress -> {
            TasConfig cfg = TasConfig.load(this);
            cfg.settleDelayMs = 40 + progress;
            cfg.save(this);
            updateSliderTexts(cfg);
        });

        txtLiftVal = addSliderLabel(speedCard);
        seekLift = addSeekBar(speedCard, 300, progress -> {
            TasConfig cfg = TasConfig.load(this);
            cfg.liftOffsetCells = 0.60f + progress * 0.01f;
            cfg.save(this);
            updateSliderTexts(cfg);
        });

        col.addView(speedCard);

        // AI & Execution Mode Card
        LinearLayout aiCard = makeCard("3. Estratégia de Pontuação & Execução");
        LinearLayout aiRow = new LinearLayout(this);
        aiRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] aiLabels = { "👑 Recorde", "🛡️ Infinito", "🔥 Combos" };
        for (int i = 0; i < 3; i++) {
            final int m = i;
            TextView chip = makeChip(aiLabels[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 2) lp.rightMargin = px(6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                TasConfig cfg = TasConfig.load(this);
                cfg.aiMode = m;
                cfg.save(this);
                if (arenaView != null) arenaView.setAiMode(m);
                refreshAllUi();
            });
            aiChips[i] = chip;
            aiRow.addView(chip);
        }
        aiCard.addView(aiRow);

        LinearLayout execRow = new LinearLayout(this);
        execRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams erLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        erLp.topMargin = px(8);
        execRow.setLayoutParams(erLp);

        String[] exLabels = { "🤖 Automático Total (TAS)", "👁️ Apenas Guia Visual" };
        for (int i = 0; i < 2; i++) {
            final int em = i;
            TextView chip = makeChip(exLabels[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i == 0) lp.rightMargin = px(6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                TasConfig cfg = TasConfig.load(this);
                cfg.execMode = em;
                cfg.save(this);
                refreshAllUi();
            });
            execChips[i] = chip;
            execRow.addView(chip);
        }
        aiCard.addView(execRow);

        swHoldLock = addToggleRow(aiCard, "Auto-Calibração Hold-Lock no 1º lance", (v, checked) -> {
            TasConfig cfg = TasConfig.load(this);
            cfg.holdLockFirstMove = checked;
            cfg.save(this);
        });
        swAutoCorrect = addToggleRow(aiCard, "Auto-Correção de Offset em tempo real", (v, checked) -> {
            TasConfig cfg = TasConfig.load(this);
            cfg.autoCorrectOffset = checked;
            cfg.save(this);
        });
        swShowArrows = addToggleRow(aiCard, "Exibir setas e alvos neon durante Auto-TAS", (v, checked) -> {
            TasConfig cfg = TasConfig.load(this);
            cfg.showArrowsInAuto = checked;
            cfg.save(this);
        });

        col.addView(aiCard);

        // Quick Guide Card
        LinearLayout guideCard = makeCard("Como Usar no Block Blast (5 segundos)");
        TextView steps = new TextView(this);
        steps.setText(
                "1) Ative as 3 permissões acima e toque em \"ATIVAR OVERLAY TAS\".\n" +
                "2) Abra o seu Block Blast em uma partida ativa.\n" +
                "3) Na barra flutuante, toque em 🎯 CAL → ✨ AUTO-DETECTAR → 🔍 TESTAR VISÃO para confirmar que a grade 8×8 e as 3 peças estão sendo lidas com 100% de precisão → ✓ SALVAR.\n" +
                "4) Toque em ▶ PLAY e veja o TAS destruir o recorde na velocidade máxima!"
        );
        steps.setTextColor(0xFFC2D4F2);
        steps.setTextSize(12f);
        steps.setLineSpacing(px(3), 1f);
        guideCard.addView(steps);
        col.addView(guideCard);

        scroll.addView(col);
        return scroll;
    }

    // =========================================================================
    // TAB 1: ARENA TAS (Built-in 60 FPS Block Blast Simulator + Bitboard AI)
    // =========================================================================
    private View buildArenaTab() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(14), px(8), px(14), px(14));

        // Top stats strip
        LinearLayout statsRow = new LinearLayout(this);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.bottomMargin = px(8);
        statsRow.setLayoutParams(srLp);

        arenaScoreTxt = addStatBox(statsRow, "PONTUAÇÃO", "0");
        arenaComboTxt = addStatBox(statsRow, "COMBO", "0x");
        arenaPiecesTxt = addStatBox(statsRow, "PEÇAS", "0");
        arenaSpeedMsTxt = addStatBox(statsRow, "IA", "0ms");
        col.addView(statsRow);

        // Arena Canvas
        arenaView = new ArenaSimView(this);
        TasConfig cfg = TasConfig.load(this);
        arenaView.setAiMode(cfg.aiMode);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        avLp.bottomMargin = px(10);
        arenaView.setLayoutParams(avLp);
        arenaView.setStatsListener((score, best, combo, maxCombo, pieces, lines, solveMs, over) ->
                uiHandler.post(() -> {
                    arenaScoreTxt.setText(String.format(Locale.US, "%,d", score));
                    arenaComboTxt.setText(combo + "x (" + maxCombo + ")");
                    arenaPiecesTxt.setText(String.valueOf(pieces));
                    arenaSpeedMsTxt.setText(String.format(Locale.US, "%.1fms", solveMs));
                    refreshArenaPlayBtn();
                }));
        col.addView(arenaView);

        // Speed selector row
        LinearLayout spRow = new LinearLayout(this);
        spRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.bottomMargin = px(8);
        spRow.setLayoutParams(spLp);
        String[] spNames = { "1×", "5×", "25×", "MAX TAS ⚡" };
        for (int i = 0; i < 4; i++) {
            final int lv = i;
            TextView b = makeChip(spNames[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 3) lp.rightMargin = px(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                arenaView.setSpeedLevel(lv);
                refreshArenaSpeedBtns();
            });
            arenaSpeedBtns[i] = b;
            spRow.addView(b);
        }
        col.addView(spRow);

        // Play / Reset controls
        LinearLayout ctrlRow = new LinearLayout(this);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);

        btnArenaPlay = new TextView(this);
        btnArenaPlay.setText("▶ RODAR TAS NA ARENA");
        btnArenaPlay.setGravity(Gravity.CENTER);
        btnArenaPlay.setTextSize(13.5f);
        btnArenaPlay.setTypeface(Typeface.DEFAULT_BOLD);
        btnArenaPlay.setPadding(px(10), px(13), px(10), px(13));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        pLp.rightMargin = px(8);
        btnArenaPlay.setLayoutParams(pLp);
        btnArenaPlay.setOnClickListener(v -> {
            if (arenaView.isRunning()) arenaView.pauseAuto();
            else arenaView.startAuto();
            refreshArenaPlayBtn();
        });

        TextView btnReset = new TextView(this);
        btnReset.setText("↺ REINICIAR");
        btnReset.setTextColor(0xFFFFFFFF);
        btnReset.setGravity(Gravity.CENTER);
        btnReset.setTextSize(13f);
        btnReset.setTypeface(Typeface.DEFAULT_BOLD);
        btnReset.setPadding(px(10), px(13), px(10), px(13));
        btnReset.setBackground(makeRounded(0xFF1D294A, 0xFF4262A8, 12));
        btnReset.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f));
        btnReset.setOnClickListener(v -> {
            arenaView.resetGame();
            refreshArenaPlayBtn();
        });

        ctrlRow.addView(btnArenaPlay);
        ctrlRow.addView(btnReset);
        col.addView(ctrlRow);

        refreshArenaSpeedBtns();
        refreshArenaPlayBtn();
        return col;
    }

    // =========================================================================
    // TAB 2: DIAGNÓSTICO & TELEMETRIA AO VIVO
    // =========================================================================
    private View buildDiagTab() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(14), px(10), px(14), px(24));

        LinearLayout metricsCard = makeCard("Telemetria em Tempo Real");
        diagMetricsTxt = new TextView(this);
        diagMetricsTxt.setTextColor(0xFFD6E4FF);
        diagMetricsTxt.setTextSize(12f);
        diagMetricsTxt.setTypeface(Typeface.MONOSPACE);
        metricsCard.addView(diagMetricsTxt);

        TextView btnResetCal = new TextView(this);
        btnResetCal.setText("↺ Resetar Calibração Padrão");
        btnResetCal.setTextColor(0xFFFFD600);
        btnResetCal.setTextSize(12f);
        btnResetCal.setTypeface(Typeface.DEFAULT_BOLD);
        btnResetCal.setGravity(Gravity.CENTER);
        btnResetCal.setPadding(px(12), px(10), px(12), px(10));
        btnResetCal.setBackground(makeRounded(0xFF231E3E, 0xFFFFD600, 10));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = px(10);
        btnResetCal.setLayoutParams(rLp);
        btnResetCal.setOnClickListener(v -> {
            TasConfig fresh = new TasConfig();
            fresh.save(this);
            TasStateBus.log("Calibração restaurada para os valores padrão.");
            Toast.makeText(this, "Calibração resetada!", Toast.LENGTH_SHORT).show();
            refreshAllUi();
        });
        metricsCard.addView(btnResetCal);
        col.addView(metricsCard);

        LinearLayout logsCard = makeCard("Log do Motor TAS");
        diagLogsTxt = new TextView(this);
        diagLogsTxt.setTextColor(0xFF92B0DC);
        diagLogsTxt.setTextSize(11f);
        diagLogsTxt.setTypeface(Typeface.MONOSPACE);
        logsCard.addView(diagLogsTxt);
        col.addView(logsCard);

        scroll.addView(col);
        return scroll;
    }

    // =========================================================================
    // Actions & Permission Handlers
    // =========================================================================
    private void requestOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Permissão de sobreposição já ativa!", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        startActivity(i);
    }

    private void openAccessibilitySettings() {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        Toast.makeText(this, "Procure por \"TAS Block Blast (Toque Automático)\" e ative.", Toast.LENGTH_LONG).show();
    }

    private void requestScreenCapture() {
        if (TasCaptureService.isRunning()) {
            Intent stop = new Intent(this, TasCaptureService.class);
            stop.setAction(TasCaptureService.ACTION_STOP);
            startService(stop);
            Toast.makeText(this, "Captura de tela pausada.", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(this, ProjectionConsentActivity.class));
    }

    private void toggleOverlayService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Ative a permissão de Sobreposição na Tela primeiro!", Toast.LENGTH_SHORT).show();
            requestOverlayPermission();
            return;
        }
        if (TasStateBus.overlayActive) {
            Intent stop = new Intent(this, TasOverlayService.class);
            stop.setAction(TasOverlayService.ACTION_STOP);
            startService(stop);
        } else {
            Intent start = new Intent(this, TasOverlayService.class);
            start.setAction(TasOverlayService.ACTION_START);
            startForegroundService(start);
        }
    }

    private void launchBlockBlast() {
        if (Settings.canDrawOverlays(this) && !TasStateBus.overlayActive) {
            Intent start = new Intent(this, TasOverlayService.class);
            start.setAction(TasOverlayService.ACTION_START);
            startForegroundService(start);
        }
        PackageManager pm = getPackageManager();
        for (String pkg : BLOCK_BLAST_PACKAGES) {
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                TasStateBus.log("Abrindo jogo: " + pkg);
                return;
            }
        }
        Toast.makeText(this, "Overlay pronto! Abra o seu Block Blast na tela inicial do celular.", Toast.LENGTH_LONG).show();
    }

    // =========================================================================
    // UI Refresh
    // =========================================================================
    @Override
    public void onTasStateChanged() {
        uiHandler.post(this::refreshAllUi);
    }

    private void refreshAllUi() {
        boolean hasOverlay = Settings.canDrawOverlays(this);
        boolean hasAcc = TasAccessibilityService.isConnected();
        boolean hasCap = TasCaptureService.isRunning();
        TasConfig cfg = TasConfig.load(this);

        // Header badge
        if (TasStateBus.tasRunning) {
            headerBadge.setText("⚡ RODANDO");
            headerBadge.setTextColor(0xFF03140A);
            headerBadge.setBackground(makeRounded(0xFF00E676, 0xFF69F0AE, 12));
        } else if (TasStateBus.overlayActive) {
            headerBadge.setText("OVERLAY ON");
            headerBadge.setTextColor(0xFF00E5FF);
            headerBadge.setBackground(makeRounded(0xFF102546, 0xFF00E5FF, 12));
        } else {
            headerBadge.setText("PRONTO");
            headerBadge.setTextColor(0xFF9EB5DA);
            headerBadge.setBackground(makeRounded(0xFF131D38, 0xFF283A66, 12));
        }

        // Permission badges
        setPermBadge(permOverlayStatus, hasOverlay, "ATIVO", "ATIVAR");
        setPermBadge(permAccStatus, hasAcc, "CONECTADO", "ATIVAR");
        setPermBadge(permCapStatus, hasCap, "CAPTURANDO", "ATIVAR");

        // Overlay hero button
        if (TasStateBus.overlayActive) {
            btnToggleOverlay.setText("⏹ FECHAR OVERLAY TAS");
            btnToggleOverlay.setTextColor(0xFFFFFFFF);
            btnToggleOverlay.setBackground(makeRounded(0xFFD81B60, 0xFFFF5C8D, 14));
        } else {
            btnToggleOverlay.setText("⚡ ATIVAR OVERLAY TAS");
            btnToggleOverlay.setTextColor(0xFF03140A);
            btnToggleOverlay.setBackground(makeRounded(0xFF00E676, 0xFF69F0AE, 14));
        }

        // Chips
        for (int i = 0; i < 3; i++) styleChip(speedChips[i], cfg.speedPreset == i, 0xFFFFD600);
        for (int i = 0; i < 3; i++) styleChip(aiChips[i], cfg.aiMode == i, 0xFF00E5FF);
        for (int i = 0; i < 2; i++) styleChip(execChips[i], cfg.execMode == i, 0xFFFF2E93);

        seekDrag.setProgress(Math.max(0, Math.min(190, cfg.dragDurationMs - 72)));
        seekSettle.setProgress(Math.max(0, Math.min(210, cfg.settleDelayMs - 40)));
        seekLift.setProgress(Math.max(0, Math.min(300, Math.round((cfg.liftOffsetCells - 0.60f) * 100f))));
        updateSliderTexts(cfg);

        swHoldLock.setChecked(cfg.holdLockFirstMove);
        swAutoCorrect.setChecked(cfg.autoCorrectOffset);
        swShowArrows.setChecked(cfg.showArrowsInAuto);

        // Diagnostics tab
        StringBuilder sb = new StringBuilder();
        sb.append("Status TAS      : ").append(TasStateBus.statusText).append('\n');
        sb.append("Overlay         : ").append(TasStateBus.overlayActive ? "ATIVO" : "Inativo").append('\n');
        sb.append("Acessibilidade  : ").append(hasAcc ? "CONECTADA" : "Desconectada").append('\n');
        sb.append("Captura (Visão) : ").append(hasCap ? "ATIVA (" + TasStateBus.capturedScreenW + "×" + TasStateBus.capturedScreenH + ")" : "Inativa").append('\n');
        sb.append("Grade 8×8       : ").append(String.format(Locale.US, "L=%.3f T=%.3f W=%.3f",
                cfg.boardLeftFrac, cfg.boardTopFrac, cfg.boardWidthFrac)).append('\n');
        sb.append("Bandeja 3 Peças : ").append(String.format(Locale.US, "T=%.3f..%.3f (scale %.2f)",
                cfg.trayTopFrac, cfg.trayBottomFrac, cfg.trayScale)).append('\n');
        sb.append("Cinemática Dedo : ").append(String.format(Locale.US, "lift=%.2fc  hFac=%.2f  dx=%.2fc",
                cfg.liftOffsetCells, cfg.heightLiftFactor, cfg.dragOffsetXCells)).append('\n');
        sb.append("Jogadas / Linhas: ").append(TasStateBus.totalMovesExecuted)
                .append(" / ").append(TasStateBus.totalLinesCleared).append('\n');
        sb.append("Combo Est. (Máx): ").append(TasStateBus.estimatedCombo)
                .append("x (").append(TasStateBus.maxEstimatedCombo).append("x)\n");
        sb.append("Auto-Correções  : ").append(TasStateBus.autoCorrectionsCount).append('\n');
        sb.append("Solver Último   : ").append(String.format(Locale.US, "%.2f ms", TasStateBus.lastSolveMs)).append('\n');
        sb.append("Confiança Visão : ").append(String.format(Locale.US, "%.0f%%", TasStateBus.avgVisionConfidence * 100f));
        diagMetricsTxt.setText(sb.toString());
        diagLogsTxt.setText(TasStateBus.getLogsText());
    }

    private void updateSliderTexts(TasConfig cfg) {
        txtDragVal.setText("Duração do Arraste: " + cfg.dragDurationMs + " ms (menor = mais rápido)");
        txtSettleVal.setText("Espera Pós-Lance: " + cfg.settleDelayMs + " ms");
        txtLiftVal.setText(String.format(Locale.US, "Offset Vertical do Dedo: %.2f células (auto-calibrável)", cfg.liftOffsetCells));
    }

    private void refreshArenaSpeedBtns() {
        int lv = arenaView.getSpeedLevel();
        for (int i = 0; i < 4; i++) styleChip(arenaSpeedBtns[i], i == lv, 0xFFFFD600);
    }

    private void refreshArenaPlayBtn() {
        if (arenaView.isRunning()) {
            btnArenaPlay.setText("⏸ PAUSAR ARENA");
            btnArenaPlay.setTextColor(0xFFFFFFFF);
            btnArenaPlay.setBackground(makeRounded(0xFFE53935, 0xFFFF6F60, 12));
        } else {
            btnArenaPlay.setText("▶ RODAR TAS NA ARENA");
            btnArenaPlay.setTextColor(0xFF03140A);
            btnArenaPlay.setBackground(makeRounded(0xFF00E676, 0xFF69F0AE, 12));
        }
    }

    // =========================================================================
    // UI Component Helpers
    // =========================================================================
    private LinearLayout makeCard(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(makeRounded(0xFF0C142B, 0xFF1D2E5C, 16));
        card.setPadding(px(14), px(12), px(14), px(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(12);
        card.setLayoutParams(lp);

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(0xFF00E5FF);
        tv.setTextSize(13.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = px(8);
        tv.setLayoutParams(tLp);
        card.addView(tv);
        return card;
    }

    private TextView addPermRow(LinearLayout parent, String title, String desc, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(10), px(9), px(10), px(9));
        row.setBackground(makeRounded(0xFF121D3C, 0xFF213466, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(7);
        row.setLayoutParams(lp);
        row.setOnClickListener(click);

        LinearLayout txtCol = new LinearLayout(this);
        txtCol.setOrientation(LinearLayout.VERTICAL);
        txtCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextColor(0xFFFFFFFF);
        t1.setTextSize(13f);
        t1.setTypeface(Typeface.DEFAULT_BOLD);

        TextView t2 = new TextView(this);
        t2.setText(desc);
        t2.setTextColor(0xFF8CA4CE);
        t2.setTextSize(11f);

        txtCol.addView(t1);
        txtCol.addView(t2);

        TextView badge = new TextView(this);
        badge.setTextSize(10.5f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setPadding(px(10), px(5), px(10), px(5));

        row.addView(txtCol);
        row.addView(badge);
        parent.addView(row);
        return badge;
    }

    private void setPermBadge(TextView tv, boolean active, String onTxt, String offTxt) {
        tv.setText(active ? "✓ " + onTxt : offTxt);
        tv.setTextColor(active ? 0xFF03140A : 0xFFFFD600);
        tv.setBackground(makeRounded(active ? 0xFF00E676 : 0xFF2B2242,
                active ? 0xFF69F0AE : 0xFFFFD600, 10));
    }

    private TextView makeChip(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(px(6), px(9), px(6), px(9));
        return tv;
    }

    private void styleChip(TextView tv, boolean active, int accent) {
        tv.setTextColor(active ? 0xFF050A14 : 0xFFAAC0E6);
        tv.setBackground(makeRounded(active ? accent : 0xFF152040,
                active ? accent : 0xFF283C70, 10));
    }

    private TextView addSliderLabel(LinearLayout parent) {
        TextView tv = new TextView(this);
        tv.setTextColor(0xFFBFD2F2);
        tv.setTextSize(11.5f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(8);
        tv.setLayoutParams(lp);
        parent.addView(tv);
        return tv;
    }

    private interface IntConsumer {
        void accept(int val);
    }

    private SeekBar addSeekBar(LinearLayout parent, int max, IntConsumer onChange) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) onChange.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        parent.addView(sb);
        return sb;
    }

    private Switch addToggleRow(LinearLayout parent, String label, Switch.OnCheckedChangeListener listener) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextColor(0xFFD6E4FF);
        sw.setTextSize(12f);
        sw.setPadding(0, px(8), 0, px(4));
        sw.setOnCheckedChangeListener(listener);
        parent.addView(sw);
        return sw;
    }

    private TextView addStatBox(LinearLayout row, String label, String initVal) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(px(4), px(7), px(4), px(7));
        box.setBackground(makeRounded(0xFF0D1631, 0xFF1F3266, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = px(6);
        box.setLayoutParams(lp);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(0xFF7B98CA);
        l.setTextSize(9.5f);
        l.setTypeface(Typeface.DEFAULT_BOLD);

        TextView v = new TextView(this);
        v.setText(initVal);
        v.setTextColor(0xFF00E5FF);
        v.setTextSize(13.5f);
        v.setTypeface(Typeface.DEFAULT_BOLD);

        box.addView(l);
        box.addView(v);
        row.addView(box);
        return v;
    }

    private GradientDrawable makeRounded(int fill, int stroke, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setStroke(px(1.2f), stroke);
        gd.setCornerRadius(px(radiusDp));
        return gd;
    }

    private int px(float d) {
        return Math.round(d * dp);
    }
}
