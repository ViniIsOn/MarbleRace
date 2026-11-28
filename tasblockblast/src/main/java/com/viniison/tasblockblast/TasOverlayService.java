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
import android.graphics.Color;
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
 * Floating TAS Block Blast Control Pill, Live Visual Solver HUD, and Interactive 8x8 Calibration Overlay.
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

    // Floating windows
    private GuideOverlayView guideView;
    private View pillRoot;
    private WindowManager.LayoutParams pillParams;
    private CalibrationOverlayView calView;
    private View calToolbar;

    // Pill widgets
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
        TasStateBus.log("Overlay TAS ativado sobre a tela.");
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
        bg.setColor(0xE80A1228);
        bg.setCornerRadius(18f * d);
        bg.setStroke((int) (1.5f * d), 0xFF00E5FF);
        container.setBackground(bg);
        int padH = (int) (10 * d);
        int padV = (int) (7 * d);
        container.setPadding(padH, padV, padH, padV);

        // Top info / drag bar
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

        // Action buttons row
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = (int) (5 * d);
        btnRow.setLayoutParams(rowLp);

        btnPlay = makePillButton("▶ PLAY", 0xFF00C853, 0xFF04140A);
        btnPlay.setOnClickListener(v -> onPlayPauseClicked());

        TextView btnCal = makePillButton("🎯 CAL", 0xFF1D2C56, 0xFF00E5FF);
        btnCal.setOnClickListener(v -> toggleCalibration());

        btnSpeed = makePillButton("TURBO", 0xFF2B1B4D, 0xFFFFD600);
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
        pillParams.x = (int) (14 * d);
        pillParams.y = (int) (42 * d);

        // Make topRow draggable to reposition the HUD anywhere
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
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding((int) (8 * d), (int) (5 * d), (int) (8 * d), (int) (5 * d));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(10f * d);
        tv.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) (5 * d);
        tv.setLayoutParams(lp);
        return tv;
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
        showVisionDebugDots = false;
        engine.start();
        refreshPillUi();
    }

    private void cycleSpeed() {
        TasConfig cfg = TasConfig.load(this);
        int next = (cfg.speedPreset + 1) % 3;
        cfg.applySpeedPreset(next);
        cfg.save(this);
        TasStateBus.log("Velocidade alterada: " + cfg.speedLabel() + " (" + cfg.dragDurationMs + "ms)");
        refreshPillUi();
    }

    private void toggleExecMode() {
        TasConfig cfg = TasConfig.load(this);
        cfg.execMode = (cfg.execMode == TasConfig.EXEC_AUTO_TAS)
                ? TasConfig.EXEC_VISUAL_GUIDE : TasConfig.EXEC_AUTO_TAS;
        cfg.save(this);
        TasStateBus.log("Modo alterado: " + (cfg.execMode == TasConfig.EXEC_AUTO_TAS ? "AUTO TAS" : "GUIA VISUAL"));
        refreshPillUi();
    }

    private void toggleCalibration() {
        if (showingCalibration) {
            hideCalibration();
        } else {
            showCalibration();
        }
    }

    private void showCalibration() {
        if (showingCalibration) return;
        if (engine.isRunning()) engine.stop();
        showingCalibration = true;
        TasStateBus.calibrating = true;
        showVisionDebugDots = true;

        calView = new CalibrationOverlayView(this);
        wm.addView(calView, makeFullscreenParams(true));

        // Floating calibration toolbar pinned near bottom
        float d = getResources().getDisplayMetrics().density;
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0091124);
        bg.setCornerRadius(16f * d);
        bg.setStroke((int) (1.5f * d), 0xFF00E5FF);
        bar.setBackground(bg);
        bar.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));

        TextView hint = new TextView(this);
        hint.setText("Arraste a grade 8×8 (ciano) e bandeja (magenta) sobre o Block Blast");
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

        TextView btnSave = makePillButton("✓ SALVAR", 0xFF00C853, 0xFF04140A);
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

        // Lift-offset quick adjuster row
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = (int) (6 * d);
        row2.setLayoutParams(r2Lp);

        TextView lblLift = new TextView(this);
        lblLift.setText("Offset Dedo: ");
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
        tp.y = (int) (26 * d);
        wm.addView(calToolbar, tp);

        // Keep pill on top
        try {
            wm.removeView(pillRoot);
            wm.addView(pillRoot, pillParams);
        } catch (Throwable ignored) {}
    }

    private void adjustLift(float delta) {
        TasConfig cfg = TasConfig.load(this);
        cfg.liftOffsetCells = Math.max(0.4f, Math.min(4.2f, cfg.liftOffsetCells + delta));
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
        showVisionDebugDots = false;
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
    // Transparent Non-Touchable Visual Guide & Live Vision Verification Canvas
    // =========================================================================
    private final class GuideOverlayView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeBg = new Paint(Paint.ANTI_ALIAS_FLAG);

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
            TasConfig cfg = TasConfig.load(getContext());
            BoardVisionParser.RegionRect board = cfg.getBoardRectPx(screenW, screenH);
            float cell = board.width() / 8f;

            // Optional vision-test debug markers (shows exactly which cells & tray pieces were read)
            if (showVisionDebugDots) {
                long mask = TasStateBus.lastBoardMask;
                fillPaint.setStyle(Paint.Style.FILL);
                for (int r = 0; r < 8; r++) {
                    for (int c = 0; c < 8; c++) {
                        boolean occ = ((mask >>> (r * 8 + c)) & 1L) != 0L;
                        float cx = board.left + (c + 0.5f) * cell;
                        float cy = board.top + (r + 0.5f) * cell;
                        fillPaint.setColor(occ ? 0xAA00E676 : 0x44FFFFFF);
                        canvas.drawCircle(cx, cy, occ ? cell * 0.22f : cell * 0.08f, fillPaint);
                    }
                }
                // Show recognized piece labels over tray slots
                BoardVisionParser.RegionRect tray = cfg.getTrayRectPx(screenW, screenH);
                float slotW = tray.width() / 3f;
                textPaint.setTextSize(32f);
                for (int s = 0; s < 3; s++) {
                    BlockShape sh = TasStateBus.lastTrayShapes[s];
                    String lbl = (sh == null) ? "VAZIO" : sh.name;
                    float sx = tray.left + (s + 0.5f) * slotW;
                    float sy = tray.top - 14f;
                    badgeBg.setColor(0xCC060C1D);
                    canvas.drawRoundRect(sx - 92f, sy - 34f, sx + 92f, sy + 10f, 12f, 12f, badgeBg);
                    textPaint.setColor(sh == null ? 0xFF8899BB : 0xFF00E5FF);
                    canvas.drawText(lbl, sx, sy - 4f, textPaint);
                }
            }

            BitboardSolver.SolvePlan plan = TasStateBus.lastPlan;
            if (plan == null || plan.moves.isEmpty()) return;
            if (cfg.execMode == TasConfig.EXEC_AUTO_TAS && !cfg.showArrowsInAuto && !showVisionDebugDots) return;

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

                // Target center badge (#1, #2, #3)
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
                canvas.drawCircle(tx, ty, 26f, badgeBg);
                strokePaint.setStrokeWidth(4f);
                canvas.drawCircle(tx, ty, 26f, strokePaint);
                textPaint.setColor(col);
                textPaint.setTextSize(30f);
                canvas.drawText(String.valueOf(i + 1), tx, ty + 11f, textPaint);
            }
        }
    }

    // =========================================================================
    // Interactive Draggable/Resizable 8x8 Board + 3-Slot Tray Calibration View
    // =========================================================================
    private final class CalibrationOverlayView extends View {
        private final Paint dimPaint = new Paint();
        private final Paint boardStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trayStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF boardRect = new RectF();
        private final RectF trayRect = new RectF();

        private static final int DRAG_NONE = 0;
        private static final int DRAG_BOARD_MOVE = 1;
        private static final int DRAG_BOARD_RESIZE = 2;
        private static final int DRAG_TRAY_MOVE = 3;
        private static final int DRAG_TRAY_RESIZE = 4;

        private int dragMode = DRAG_NONE;
        private float lastX, lastY;

        CalibrationOverlayView(Context ctx) {
            super(ctx);
            dimPaint.setColor(0x55000000);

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
            labelPaint.setTextSize(30f);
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
            canvas.drawRect(0, 0, getWidth(), getHeight(), dimPaint);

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
            canvas.drawText("GRADE 8×8 (arraste / canto amarelo = tamanho)", boardRect.left + 8f, boardRect.top - 12f, labelPaint);
            canvas.drawCircle(boardRect.right, boardRect.bottom, 26f, handlePaint);

            // 3-slot tray box
            canvas.drawRect(trayRect, trayStroke);
            float slotW = trayRect.width() / 3f;
            canvas.drawLine(trayRect.left + slotW, trayRect.top, trayRect.left + slotW, trayRect.bottom, trayStroke);
            canvas.drawLine(trayRect.left + slotW * 2f, trayRect.top, trayRect.left + slotW * 2f, trayRect.bottom, trayStroke);
            labelPaint.setColor(0xFFFF2E93);
            canvas.drawText("BANDEJA 3 PEÇAS", trayRect.left + 8f, trayRect.top - 10f, labelPaint);
            canvas.drawCircle(trayRect.right, trayRect.bottom, 24f, handlePaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX();
            float y = e.getY();
            int act = e.getAction();

            if (act == MotionEvent.ACTION_DOWN) {
                lastX = x;
                lastY = y;
                if (dist(x, y, boardRect.right, boardRect.bottom) < 62f) {
                    dragMode = DRAG_BOARD_RESIZE;
                } else if (dist(x, y, trayRect.right, trayRect.bottom) < 62f) {
                    dragMode = DRAG_TRAY_RESIZE;
                } else if (boardRect.contains(x, y)) {
                    dragMode = DRAG_BOARD_MOVE;
                } else if (trayRect.contains(x, y)) {
                    dragMode = DRAG_TRAY_MOVE;
                } else {
                    dragMode = DRAG_NONE;
                }
                return dragMode != DRAG_NONE;
            } else if (act == MotionEvent.ACTION_MOVE) {
                float dx = x - lastX;
                float dy = y - lastY;
                lastX = x;
                lastY = y;
                if (dragMode == DRAG_BOARD_MOVE) {
                    float w = boardRect.width();
                    float nl = clamp(boardRect.left + dx, 0f, screenW - w);
                    float nt = clamp(boardRect.top + dy, 40f, screenH - w - 120f);
                    boardRect.set(nl, nt, nl + w, nt + w);
                } else if (dragMode == DRAG_BOARD_RESIZE) {
                    float delta = (Math.abs(dx) > Math.abs(dy)) ? dx : dy;
                    float nSize = clamp(boardRect.width() + delta, screenW * 0.50f, screenW - boardRect.left);
                    if (boardRect.top + nSize > screenH - 120f) nSize = screenH - 120f - boardRect.top;
                    boardRect.right = boardRect.left + nSize;
                    boardRect.bottom = boardRect.top + nSize;
                } else if (dragMode == DRAG_TRAY_MOVE) {
                    float w = trayRect.width();
                    float h = trayRect.height();
                    float nl = clamp(trayRect.left + dx, 0f, screenW - w);
                    float nt = clamp(trayRect.top + dy, boardRect.bottom, screenH - h);
                    trayRect.set(nl, nt, nl + w, nt + h);
                } else if (dragMode == DRAG_TRAY_RESIZE) {
                    trayRect.right = clamp(trayRect.right + dx, trayRect.left + screenW * 0.55f, screenW);
                    trayRect.bottom = clamp(trayRect.bottom + dy, trayRect.top + 120f, screenH);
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
