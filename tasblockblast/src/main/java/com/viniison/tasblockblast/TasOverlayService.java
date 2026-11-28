package com.viniison.tasblockblast;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * Floating TAS Block Blast Control Pill, Live Visual Solver + Inventory Scanner HUD,
 * and Zero-Offset Interactive 8x8 + 3-Slot Calibration Overlay.
 */
public final class TasOverlayService extends Service implements TasStateBus.Listener {

    public static final String ACTION_START = "com.viniison.tasblockblast.OVERLAY_START";
    public static final String ACTION_STOP  = "com.viniison.tasblockblast.OVERLAY_STOP";
    public static final String ACTION_TOGGLE_CAL = "com.viniison.tasblockblast.OVERLAY_CAL";

    private static final String CHANNEL_ID = "tas_overlay_channel";
    private static final int NOTIF_ID = 4202;

    private WindowManager wm;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int screenW = 1080;
    private int screenH = 2400;

    private TasEngineController engine;

    private GuideOverlayView guideView;
    private View pillRoot;
    private WindowManager.LayoutParams pillParams;
    private CalibrationOverlayView calView;
    private View calToolbar;

    private TextView txtStatus;
    private TextView txtStats;
    private TextView btnPlay;
    private TextView btnSpeed;
    private TextView btnMode;
    private TextView txtLiftVal;

    private boolean showingCalibration = false;
    private boolean showVisionDebugDots = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        updateScreenBounds();
        startOverlayForeground();

        engine = new TasEngineController(this, new TasEngineController.OverlayHook() {
            @Override
            public void setVisualOverlaysVisible(boolean visible) {
                mainHandler.post(() -> {
                    int vis = visible ? View.VISIBLE : View.INVISIBLE;
                    if (guideView != null) guideView.setVisibility(vis);
                    if (calView != null) calView.setVisibility(vis);
                });
            }

            @Override
            public void requestOverlayRedraw() {
                mainHandler.post(() -> {
                    if (guideView != null) guideView.invalidate();
                    if (calView != null) {
                        calView.reloadFromConfig();
                        calView.invalidate();
                    }
                    refreshPillUi();
                });
            }
        });

        createGuideWindow();
        createControlPill();
        TasStateBus.addListener(this);
        TasStateBus.overlayActive = true;
        TasStateBus.log("Overlay TAS ativado (" + screenW + "×" + screenH + ").");
        TasStateBus.notifyChanged();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            if (ACTION_STOP.equals(intent.getAction())) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (ACTION_TOGGLE_CAL.equals(intent.getAction())) {
                toggleCalibration();
            }
        }
        return START_STICKY;
    }

    private void startOverlayForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Controle Flutuante TAS", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Mantém a barra flutuante e o guia visual do TAS Block Blast ativos.");
            nm.createNotificationChannel(ch);
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 1, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notif = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("TAS Block Blast")
                .setContentText("Controle flutuante pronto sobre o Block Blast")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notif);
        }
    }

    private void updateScreenBounds() {
        if (wm == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics m = wm.getMaximumWindowMetrics();
            screenW = m.getBounds().width();
            screenH = m.getBounds().height();
        } else {
            DisplayMetrics dm = new DisplayMetrics();
            @SuppressWarnings("deprecation")
            android.view.Display d = wm.getDefaultDisplay();
            if (d != null) {
                d.getRealMetrics(dm);
                screenW = dm.widthPixels;
                screenH = dm.heightPixels;
            }
        }
    }

    /**
     * Fullscreen physical-display-aligned overlay LayoutParams.
     * CRITICAL Android 11-15 fix: setFitInsetsTypes(0) prevents the system from pushing the
     * overlay below the status bar (which otherwise causes ~96px vertical misalignment!).
     */
    private WindowManager.LayoutParams makeFullscreenParams(boolean touchable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if (!touchable) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                screenW, screenH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = 0;
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            lp.setFitInsetsTypes(0);
            lp.setFitInsetsIgnoringVisibility(true);
        }
        return lp;
    }

    private void createGuideWindow() {
        guideView = new GuideOverlayView(this);
        wm.addView(guideView, makeFullscreenParams(false));
    }

    private void createControlPill() {
        float d = getResources().getDisplayMetrics().density;

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEB091126);
        bg.setCornerRadius(18f * d);
        bg.setStroke((int) (1.5f * d), 0xFF00E5FF);
        container.setBackground(bg);
        int padH = (int) (10 * d);
        int padV = (int) (7 * d);
        container.setPadding(padH, padV, padH, padV);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        txtStatus = new TextView(this);
        txtStatus.setText("⚡ TAS PRONTO");
        txtStatus.setTextColor(0xFF00E5FF);
        txtStatus.setTextSize(11.5f);
        txtStatus.setTypeface(Typeface.DEFAULT_BOLD);

        txtStats = new TextView(this);
        txtStats.setText("  0 jog • 0x");
        txtStats.setTextColor(0xFFB8C7E8);
        txtStats.setTextSize(10.5f);

        topRow.addView(txtStatus);
        topRow.addView(txtStats);
        container.addView(topRow);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = (int) (5 * d);
        btnRow.setLayoutParams(rowLp);

        btnPlay = makePillButton("▶ PLAY", 0xFF00E676, 0xFF04140A);
        btnPlay.setOnClickListener(v -> onPlayPauseClicked());

        TextView btnCal = makePillButton("🎯 CAL", 0xFF1D2C56, 0xFF00E5FF);
        btnCal.setOnClickListener(v -> toggleCalibration());

        TextView btnScan = makePillButton("🔍 VER", 0xFF1A334A, 0xFF69F0AE);
        btnScan.setOnClickListener(v -> runQuickVisionCheck());

        btnSpeed = makePillButton("LASER", 0xFF2B1B4D, 0xFFFFD600);
        btnSpeed.setOnClickListener(v -> cycleSpeed());

        btnMode = makePillButton("🤖 AUTO", 0xFF1A2847, 0xFFFF66B2);
        btnMode.setOnClickListener(v -> toggleExecMode());

        TextView btnClose = makePillButton("✕", 0xFF421828, 0xFFFF5252);
        btnClose.setOnClickListener(v -> {
            engine.stop();
            stopSelf();
        });

        btnRow.addView(btnPlay);
        btnRow.addView(btnCal);
        btnRow.addView(btnScan);
        btnRow.addView(btnSpeed);
        btnRow.addView(btnMode);
        btnRow.addView(btnClose);
        container.addView(btnRow);

        pillRoot = container;
        pillParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        pillParams.gravity = Gravity.TOP | Gravity.START;
        pillParams.x = (int) (10 * d);
        pillParams.y = (int) (36 * d);

        topRow.setOnTouchListener(new View.OnTouchListener() {
            int initX, initY;
            float downX, downY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    initX = pillParams.x;
                    initY = pillParams.y;
                    downX = e.getRawX();
                    downY = e.getRawY();
                    return true;
                } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    pillParams.x = initX + Math.round(e.getRawX() - downX);
                    pillParams.y = initY + Math.round(e.getRawY() - downY);
                    try { wm.updateViewLayout(pillRoot, pillParams); } catch (Throwable ignored) {}
                    return true;
                }
                return false;
            }
        });

        wm.addView(pillRoot, pillParams);
        refreshPillUi();
    }

    private TextView makePillButton(String label, int bgColor, int txtColor) {
        float d = getResources().getDisplayMetrics().density;
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(txtColor);
        tv.setTextSize(10f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding((int) (7 * d), (int) (5 * d), (int) (7 * d), (int) (5 * d));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(10f * d);
        tv.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) (4 * d);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void runQuickVisionCheck() {
        if (!TasCaptureService.isRunning()) {
            Intent i = new Intent(this, ProjectionConsentActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        }
        showVisionDebugDots = true;
        engine.runSingleVisionPreview((ok, conf, msg) -> mainHandler.post(() -> {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            if (guideView != null) guideView.invalidate();
        }));
    }

    private void onPlayPauseClicked() {
        if (engine.isRunning()) {
            engine.stop();
            refreshPillUi();
            return;
        }
        if (showingCalibration) {
            hideCalibration();
        }
        if (!TasCaptureService.isRunning()) {
            Intent i = new Intent(this, ProjectionConsentActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            Toast.makeText(this, "Autorize a Captura de Tela e clique em PLAY novamente.", Toast.LENGTH_SHORT).show();
            return;
        }
        TasConfig cfg = TasConfig.load(this);
        if (cfg.execMode == TasConfig.EXEC_AUTO_TAS && !TasAccessibilityService.isConnected()) {
            Toast.makeText(this, "Ative a Acessibilidade TAS Block Blast nas Configurações primeiro!", Toast.LENGTH_LONG).show();
            return;
        }
        showVisionDebugDots = cfg.showVisionHud;
        engine.start();
        refreshPillUi();
    }

    private void cycleSpeed() {
        TasConfig cfg = TasConfig.load(this);
        // Cycle: MIRA LASER (2) -> TURBO (1) -> LUDICROUS (0) -> MIRA LASER (2)
        int next = (cfg.speedPreset == TasConfig.SPEED_LASER) ? TasConfig.SPEED_TURBO
                : (cfg.speedPreset == TasConfig.SPEED_TURBO ? TasConfig.SPEED_LUDICROUS : TasConfig.SPEED_LASER);
        cfg.applySpeedPreset(next);
        cfg.save(this);
        TasStateBus.log("Modo velocidade: " + cfg.speedLabel() + " (" + cfg.dragDurationMs + "ms)");
        refreshPillUi();
    }

    private void toggleExecMode() {
        TasConfig cfg = TasConfig.load(this);
        cfg.execMode = (cfg.execMode == TasConfig.EXEC_AUTO_TAS)
                ? TasConfig.EXEC_VISUAL_GUIDE : TasConfig.EXEC_AUTO_TAS;
        cfg.save(this);
        if (cfg.execMode == TasConfig.EXEC_VISUAL_GUIDE) showVisionDebugDots = true;
        TasStateBus.log("Modo execução: " + (cfg.execMode == TasConfig.EXEC_AUTO_TAS ? "AUTO TAS" : "GUIA VISUAL"));
        refreshPillUi();
    }

    private void toggleCalibration() {
        if (showingCalibration) hideCalibration();
        else showCalibration();
    }

    private void showCalibration() {
        if (showingCalibration) return;
        if (engine.isRunning()) engine.stop();
        showingCalibration = true;
        TasStateBus.calibrating = true;
        showVisionDebugDots = true;

        calView = new CalibrationOverlayView(this);
        wm.addView(calView, makeFullscreenParams(true));

        float d = getResources().getDisplayMetrics().density;
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2081022);
        bg.setCornerRadius(16f * d);
        bg.setStroke((int) (1.5f * d), 0xFF00E5FF);
        bar.setBackground(bg);
        bar.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));

        TextView hint = new TextView(this);
        hint.setText("Alinhe grade 8×8 (ciano) e bandeja (magenta) ACIMA do banner de anúncio");
        hint.setTextColor(0xFFD9E6FF);
        hint.setTextSize(10.5f);
        bar.addView(hint);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r1Lp.topMargin = (int) (6 * d);
        row1.setLayoutParams(r1Lp);

        TextView btnAuto = makePillButton("✨ AUTO-DETECTAR", 0xFF00B8D4, 0xFF031018);
        btnAuto.setOnClickListener(v -> {
            if (!TasCaptureService.isRunning()) {
                Intent i = new Intent(this, ProjectionConsentActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            }
            engine.runAutoDetect((ok, conf, msg) -> mainHandler.post(() -> {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                if (calView != null) {
                    calView.reloadFromConfig();
                    calView.invalidate();
                }
                if (ok) {
                    engine.runSingleVisionPreview(null);
                }
            }));
        });

        TextView btnTest = makePillButton("🔍 TESTAR VISÃO", 0xFF283566, 0xFFFFD600);
        btnTest.setOnClickListener(v -> {
            if (calView != null) calView.saveToConfig();
            engine.runSingleVisionPreview((ok, conf, msg) -> mainHandler.post(() -> {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                if (guideView != null) guideView.invalidate();
            }));
        });

        TextView btnSave = makePillButton("✓ SALVAR", 0xFF00E676, 0xFF04140A);
        btnSave.setOnClickListener(v -> {
            if (calView != null) calView.saveToConfig();
            engine.resetCalibrationLock();
            hideCalibration();
            Toast.makeText(this, "Calibração salva!", Toast.LENGTH_SHORT).show();
        });

        row1.addView(btnAuto);
        row1.addView(btnTest);
        row1.addView(btnSave);
        bar.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = (int) (6 * d);
        row2.setLayoutParams(r2Lp);

        TextView lblLift = new TextView(this);
        lblLift.setText("Offset Base: ");
        lblLift.setTextColor(0xFFA8B9DC);
        lblLift.setTextSize(10.5f);

        TextView btnLiftMinus = makePillButton(" -0.1 ", 0xFF1F2B4D, 0xFFFFFFFF);
        txtLiftVal = new TextView(this);
        txtLiftVal.setTextColor(0xFF00E5FF);
        txtLiftVal.setTextSize(11f);
        txtLiftVal.setTypeface(Typeface.DEFAULT_BOLD);
        txtLiftVal.setPadding((int) (6 * d), 0, (int) (6 * d), 0);
        TextView btnLiftPlus = makePillButton(" +0.1 ", 0xFF1F2B4D, 0xFFFFFFFF);

        updateLiftLabel();
        btnLiftMinus.setOnClickListener(v -> adjustLift(-0.1f));
        btnLiftPlus.setOnClickListener(v -> adjustLift(0.1f));

        row2.addView(lblLift);
        row2.addView(btnLiftMinus);
        row2.addView(txtLiftVal);
        row2.addView(btnLiftPlus);
        bar.addView(row2);

        calToolbar = bar;
        WindowManager.LayoutParams tp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        tp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        tp.y = (int) (18 * d);
        wm.addView(calToolbar, tp);

        try {
            wm.removeView(pillRoot);
            wm.addView(pillRoot, pillParams);
        } catch (Throwable ignored) {}
    }

    private void adjustLift(float delta) {
        TasConfig cfg = TasConfig.load(this);
        cfg.liftOffsetCells = Math.max(0.4f, Math.min(3.8f, cfg.liftOffsetCells + delta));
        cfg.save(this);
        updateLiftLabel();
    }

    private void updateLiftLabel() {
        if (txtLiftVal != null) {
            TasConfig cfg = TasConfig.load(this);
            txtLiftVal.setText(String.format(Locale.US, "%.2fc", cfg.liftOffsetCells));
        }
    }

    private void hideCalibration() {
        if (!showingCalibration) return;
        showingCalibration = false;
        TasStateBus.calibrating = false;
        if (calView != null) {
            try { wm.removeView(calView); } catch (Throwable ignored) {}
            calView = null;
        }
        if (calToolbar != null) {
            try { wm.removeView(calToolbar); } catch (Throwable ignored) {}
            calToolbar = null;
        }
        if (guideView != null) guideView.invalidate();
    }

    private void refreshPillUi() {
        if (btnPlay == null) return;
        TasConfig cfg = TasConfig.load(this);
        boolean run = engine != null && engine.isRunning();
        btnPlay.setText(run ? "⏸ PARAR" : "▶ PLAY");
        GradientDrawable playBg = (GradientDrawable) btnPlay.getBackground();
        playBg.setColor(run ? 0xFFFF3D57 : 0xFF00E676);
        btnPlay.setTextColor(run ? 0xFFFFFFFF : 0xFF03140A);

        btnSpeed.setText(cfg.speedLabel());
        btnMode.setText(cfg.execMode == TasConfig.EXEC_AUTO_TAS ? "🤖 AUTO" : "👁 GUIA");

        txtStatus.setText("⚡ " + TasStateBus.statusText);
        txtStats.setText(String.format(Locale.US, "  %d jog • %dx",
                TasStateBus.totalMovesExecuted, TasStateBus.estimatedCombo));
        updateLiftLabel();
    }

    @Override
    public void onTasStateChanged() {
        mainHandler.post(() -> {
            refreshPillUi();
            if (guideView != null) guideView.invalidate();
        });
    }

    @Override
    public void onDestroy() {
        TasStateBus.removeListener(this);
        if (engine != null) engine.stop();
        hideCalibration();
        if (pillRoot != null) {
            try { wm.removeView(pillRoot); } catch (Throwable ignored) {}
            pillRoot = null;
        }
        if (guideView != null) {
            try { wm.removeView(guideView); } catch (Throwable ignored) {}
            guideView = null;
        }
        TasStateBus.overlayActive = false;
        TasStateBus.notifyChanged();
        super.onDestroy();
    }

    // =========================================================================
    // Zero-Offset Transparent Visual Guide & Live Inventory Scanner HUD
    // =========================================================================
    private final class GuideOverlayView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] winLoc = new int[2];

        private final int[] stepColors = { 0xFF00E5FF, 0xFFFF2E93, 0xFFFFD600 };

        GuideOverlayView(Context ctx) {
            super(ctx);
            strokePaint.setStyle(Paint.Style.STROKE);
            arrowPaint.setStyle(Paint.Style.STROKE);
            arrowPaint.setStrokeCap(Paint.Cap.ROUND);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            // Convert physical screen coordinates to view-local coordinates (eliminates any OEM statusbar inset!)
            getLocationOnScreen(winLoc);
            canvas.save();
            canvas.translate(-winLoc[0], -winLoc[1]);

            TasConfig cfg = TasConfig.load(getContext());
            BoardVisionParser.RegionRect board = cfg.getBoardRectPx(screenW, screenH);
            BoardVisionParser.RegionRect tray = cfg.getTrayRectPx(screenW, screenH);
            float cell = board.width() / 8f;

            boolean drawDebug = showVisionDebugDots || cfg.showVisionHud || cfg.execMode == TasConfig.EXEC_VISUAL_GUIDE;
            if (drawDebug && (TasStateBus.tasRunning || showingCalibration || TasStateBus.lastPlan != null)) {
                // 1. Draw crisp dots on detected occupied cells during calibration or guide mode
                if (showingCalibration || showVisionDebugDots) {
                    long mask = TasStateBus.lastBoardMask;
                    fillPaint.setStyle(Paint.Style.FILL);
                    for (int r = 0; r < 8; r++) {
                        for (int c = 0; c < 8; c++) {
                            boolean occ = ((mask >>> (r * 8 + c)) & 1L) != 0L;
                            float cx = board.left + (c + 0.5f) * cell;
                            float cy = board.top + (r + 0.5f) * cell;
                            fillPaint.setColor(occ ? 0xBB00E676 : 0x33FFFFFF);
                            canvas.drawCircle(cx, cy, occ ? cell * 0.16f : cell * 0.06f, fillPaint);
                        }
                    }
                }

                // 2. Draw miniature LIVE INVENTORY PREVIEW cards above each of the 3 tray slots!
                float slotW = tray.width() / 3f;
                for (int s = 0; s < 3; s++) {
                    BlockShape sh = TasStateBus.lastTrayShapes[s];
                    float sx = tray.left + (s + 0.5f) * slotW;
                    float cardBottom = tray.top - 6f;
                    float cardTop = cardBottom - 62f;
                    float halfW = Math.min(96f, slotW * 0.46f);

                    badgeBg.setColor(0xD8060D20);
                    RectF card = new RectF(sx - halfW, cardTop, sx + halfW, cardBottom);
                    canvas.drawRoundRect(card, 12f, 12f, badgeBg);
                    strokePaint.setColor(sh == null ? 0x66506690 : 0xFF00E5FF);
                    strokePaint.setStrokeWidth(2.5f);
                    canvas.drawRoundRect(card, 12f, 12f, strokePaint);

                    if (sh == null) {
                        textPaint.setTextSize(22f);
                        textPaint.setColor(0xFF7B8FB8);
                        canvas.drawText("VAZIO", sx, cardTop + 39f, textPaint);
                    } else {
                        // Draw mini block icon on left + name on right!
                        float miniSz = Math.min(10f, 38f / Math.max(sh.width, sh.height));
                        float iconW = sh.width * miniSz;
                        float iconH = sh.height * miniSz;
                        float ox = card.left + 14f + (36f - iconW) * 0.5f;
                        float oy = cardTop + (62f - iconH) * 0.5f;
                        fillPaint.setStyle(Paint.Style.FILL);
                        fillPaint.setColor(sh.colorArgb);
                        for (int[] rc : sh.cells) {
                            float bx = ox + rc[1] * miniSz;
                            float by = oy + rc[0] * miniSz;
                            canvas.drawRect(bx + 1f, by + 1f, bx + miniSz - 1f, by + miniSz - 1f, fillPaint);
                        }
                        textPaint.setTextSize(23f);
                        textPaint.setColor(0xFF00E5FF);
                        canvas.drawText(sh.name, card.left + 58f + (card.width() - 62f) * 0.5f,
                                cardTop + 39f, textPaint);
                    }
                }
            }

            BitboardSolver.SolvePlan plan = TasStateBus.lastPlan;
            if (plan != null && !plan.moves.isEmpty()
                    && (cfg.execMode == TasConfig.EXEC_VISUAL_GUIDE || cfg.showArrowsInAuto || showVisionDebugDots)) {
                List<BitboardSolver.PlannedMove> moves = plan.moves;
                for (int i = 0; i < moves.size(); i++) {
                    BitboardSolver.PlannedMove mv = moves.get(i);
                    int col = stepColors[i % stepColors.length];

                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor((col & 0x00FFFFFF) | 0x42000000);
                    strokePaint.setColor(col);
                    strokePaint.setStrokeWidth(5f);

                    for (int[] rc : mv.shape.cells) {
                        int br = mv.row + rc[0];
                        int bc = mv.col + rc[1];
                        float l = board.left + bc * cell + 4f;
                        float t = board.top + br * cell + 4f;
                        RectF rf = new RectF(l, t, l + cell - 8f, t + cell - 8f);
                        canvas.drawRoundRect(rf, 10f, 10f, fillPaint);
                        canvas.drawRoundRect(rf, 10f, 10f, strokePaint);
                    }

                    float tx = board.left + (mv.col + mv.shape.width * 0.5f) * cell;
                    float ty = board.top  + (mv.row + mv.shape.height * 0.5f) * cell;

                    float sx = TasStateBus.lastSlotCentersX[mv.slotIndex];
                    float sy = TasStateBus.lastSlotCentersY[mv.slotIndex];
                    if (sx > 1f && sy > 1f) {
                        arrowPaint.setColor((col & 0x00FFFFFF) | 0xBB000000);
                        arrowPaint.setStrokeWidth(6f);
                        Path p = new Path();
                        p.moveTo(sx, sy);
                        p.quadTo((sx + tx) * 0.5f, Math.min(sy, ty) - 40f, tx, ty);
                        canvas.drawPath(p, arrowPaint);
                    }

                    badgeBg.setColor(0xE8060D20);
                    canvas.drawCircle(tx, ty, 24f, badgeBg);
                    strokePaint.setStrokeWidth(4f);
                    canvas.drawCircle(tx, ty, 24f, strokePaint);
                    textPaint.setColor(col);
                    textPaint.setTextSize(28f);
                    canvas.drawText(String.valueOf(i + 1), tx, ty + 10f, textPaint);
                }
            }

            canvas.restore();
        }
    }

    // =========================================================================
    // Zero-Offset Interactive 8x8 Board + 3-Slot Tray Calibration View
    // =========================================================================
    private final class CalibrationOverlayView extends View {
        private final Paint dimPaint = new Paint();
        private final Paint boardStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trayStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] winLoc = new int[2];

        // Stored strictly in PHYSICAL SCREEN COORDINATES (0..screenW, 0..screenH)!
        private final RectF boardRect = new RectF();
        private final RectF trayRect = new RectF();

        private static final int DRAG_NONE = 0;
        private static final int DRAG_BOARD_MOVE = 1;
        private static final int DRAG_BOARD_RESIZE_BR = 2;
        private static final int DRAG_BOARD_RESIZE_TL = 3;
        private static final int DRAG_TRAY_MOVE = 4;
        private static final int DRAG_TRAY_RESIZE_BR = 5;
        private static final int DRAG_TRAY_RESIZE_TL = 6;

        private int dragMode = DRAG_NONE;
        private float lastRawX, lastRawY;

        CalibrationOverlayView(Context ctx) {
            super(ctx);
            dimPaint.setColor(0x48000000);

            boardStroke.setStyle(Paint.Style.STROKE);
            boardStroke.setColor(0xFF00E5FF);
            boardStroke.setStrokeWidth(6f);

            gridPaint.setStyle(Paint.Style.STROKE);
            gridPaint.setColor(0xAA00E5FF);
            gridPaint.setStrokeWidth(2.5f);
            gridPaint.setPathEffect(new DashPathEffect(new float[]{10f, 8f}, 0f));

            trayStroke.setStyle(Paint.Style.STROKE);
            trayStroke.setColor(0xFFFF2E93);
            trayStroke.setStrokeWidth(5f);

            handlePaint.setStyle(Paint.Style.FILL);
            handlePaint.setColor(0xFFFFD600);

            labelPaint.setColor(0xFFFFFFFF);
            labelPaint.setTextSize(28f);
            labelPaint.setTypeface(Typeface.DEFAULT_BOLD);

            reloadFromConfig();
        }

        void reloadFromConfig() {
            TasConfig cfg = TasConfig.load(getContext());
            BoardVisionParser.RegionRect b = cfg.getBoardRectPx(screenW, screenH);
            BoardVisionParser.RegionRect t = cfg.getTrayRectPx(screenW, screenH);
            boardRect.set(b.left, b.top, b.right, b.bottom);
            trayRect.set(t.left, t.top, t.right, t.bottom);
        }

        void saveToConfig() {
            TasConfig cfg = TasConfig.load(getContext());
            cfg.setFromPixelRects(
                    new BoardVisionParser.RegionRect(boardRect.left, boardRect.top, boardRect.right, boardRect.bottom),
                    new BoardVisionParser.RegionRect(trayRect.left, trayRect.top, trayRect.right, trayRect.bottom),
                    screenW, screenH);
            cfg.save(getContext());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            getLocationOnScreen(winLoc);
            canvas.save();
            canvas.translate(-winLoc[0], -winLoc[1]);

            canvas.drawRect(0, 0, screenW, screenH, dimPaint);

            // 8x8 board square
            canvas.drawRect(boardRect, boardStroke);
            float cell = boardRect.width() / 8f;
            for (int i = 1; i < 8; i++) {
                float x = boardRect.left + i * cell;
                float y = boardRect.top + i * cell;
                canvas.drawLine(x, boardRect.top, x, boardRect.bottom, gridPaint);
                canvas.drawLine(boardRect.left, y, boardRect.right, y, gridPaint);
            }
            labelPaint.setColor(0xFF00E5FF);
            canvas.drawText("GRADE 8×8 (bolinhas amarelas = cantos)", boardRect.left + 8f, boardRect.top - 12f, labelPaint);
            canvas.drawCircle(boardRect.left, boardRect.top, 22f, handlePaint);
            canvas.drawCircle(boardRect.right, boardRect.bottom, 24f, handlePaint);

            // 3-slot tray box
            canvas.drawRect(trayRect, trayStroke);
            float slotW = trayRect.width() / 3f;
            canvas.drawLine(trayRect.left + slotW, trayRect.top, trayRect.left + slotW, trayRect.bottom, trayStroke);
            canvas.drawLine(trayRect.left + slotW * 2f, trayRect.top, trayRect.left + slotW * 2f, trayRect.bottom, trayStroke);
            labelPaint.setColor(0xFFFF2E93);
            canvas.drawText("BANDEJA 3 PEÇAS (evite cobrir anúncios)", trayRect.left + 8f, trayRect.top - 10f, labelPaint);
            canvas.drawCircle(trayRect.left, trayRect.top, 20f, handlePaint);
            canvas.drawCircle(trayRect.right, trayRect.bottom, 22f, handlePaint);

            canvas.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            // Use RAW physical screen coordinates so touch matches MediaProjection 1:1!
            float x = e.getRawX();
            float y = e.getRawY();
            int act = e.getAction();

            if (act == MotionEvent.ACTION_DOWN) {
                lastRawX = x;
                lastRawY = y;
                if (dist(x, y, boardRect.right, boardRect.bottom) < 65f) {
                    dragMode = DRAG_BOARD_RESIZE_BR;
                } else if (dist(x, y, boardRect.left, boardRect.top) < 65f) {
                    dragMode = DRAG_BOARD_RESIZE_TL;
                } else if (dist(x, y, trayRect.right, trayRect.bottom) < 65f) {
                    dragMode = DRAG_TRAY_RESIZE_BR;
                } else if (dist(x, y, trayRect.left, trayRect.top) < 65f) {
                    dragMode = DRAG_TRAY_RESIZE_TL;
                } else if (boardRect.contains(x, y)) {
                    dragMode = DRAG_BOARD_MOVE;
                } else if (trayRect.contains(x, y)) {
                    dragMode = DRAG_TRAY_MOVE;
                } else {
                    dragMode = DRAG_NONE;
                }
                return dragMode != DRAG_NONE;
            } else if (act == MotionEvent.ACTION_MOVE) {
                float dx = x - lastRawX;
                float dy = y - lastRawY;
                lastRawX = x;
                lastRawY = y;
                if (dragMode == DRAG_BOARD_MOVE) {
                    float w = boardRect.width();
                    float nl = clamp(boardRect.left + dx, 0f, screenW - w);
                    float nt = clamp(boardRect.top + dy, 30f, screenH - w - 100f);
                    boardRect.set(nl, nt, nl + w, nt + w);
                } else if (dragMode == DRAG_BOARD_RESIZE_BR) {
                    float delta = (Math.abs(dx) > Math.abs(dy)) ? dx : dy;
                    float nSize = clamp(boardRect.width() + delta, screenW * 0.50f, screenW - boardRect.left);
                    if (boardRect.top + nSize > screenH - 100f) nSize = screenH - 100f - boardRect.top;
                    boardRect.right = boardRect.left + nSize;
                    boardRect.bottom = boardRect.top + nSize;
                } else if (dragMode == DRAG_BOARD_RESIZE_TL) {
                    float delta = (Math.abs(dx) > Math.abs(dy)) ? -dx : -dy;
                    float nSize = clamp(boardRect.width() + delta, screenW * 0.50f, Math.min(boardRect.right, boardRect.bottom - 30f));
                    boardRect.left = boardRect.right - nSize;
                    boardRect.top = boardRect.bottom - nSize;
                } else if (dragMode == DRAG_TRAY_MOVE) {
                    float w = trayRect.width();
                    float h = trayRect.height();
                    float nl = clamp(trayRect.left + dx, 0f, screenW - w);
                    float nt = clamp(trayRect.top + dy, boardRect.bottom - 20f, screenH - h);
                    trayRect.set(nl, nt, nl + w, nt + h);
                } else if (dragMode == DRAG_TRAY_RESIZE_BR) {
                    trayRect.right = clamp(trayRect.right + dx, trayRect.left + screenW * 0.55f, screenW);
                    trayRect.bottom = clamp(trayRect.bottom + dy, trayRect.top + 100f, screenH);
                } else if (dragMode == DRAG_TRAY_RESIZE_TL) {
                    trayRect.left = clamp(trayRect.left + dx, 0f, trayRect.right - screenW * 0.55f);
                    trayRect.top = clamp(trayRect.top + dy, boardRect.bottom - 20f, trayRect.bottom - 100f);
                }
                invalidate();
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                if (dragMode != DRAG_NONE) {
                    saveToConfig();
                    if (guideView != null) guideView.invalidate();
                }
                dragMode = DRAG_NONE;
                return true;
            }
            return false;
        }

        private float dist(float x1, float y1, float x2, float y2) {
            return (float) Math.hypot(x1 - x2, y1 - y2);
        }

        private float clamp(float v, float lo, float hi) {
            return Math.max(lo, Math.min(hi, v));
        }
    }
}
