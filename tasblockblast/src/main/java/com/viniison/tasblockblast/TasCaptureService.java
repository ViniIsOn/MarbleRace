package com.viniison.tasblockblast;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.WindowMetrics;

import java.nio.ByteBuffer;

/**
 * Android 8–15 compliant MediaProjection Foreground Service.
 *
 * Strictly obeys Android 14/15 requirements:
 * 1. Only started after receiving RESULT_OK + consent Intent from MediaProjectionManager.
 * 2. Calls startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) BEFORE getMediaProjection().
 * 3. Registers MediaProjection.Callback BEFORE createVirtualDisplay().
 * 4. Always closes acquired Images in finally{} to prevent buffer exhaustion.
 */
public final class TasCaptureService extends Service {

    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    public static final String ACTION_STOP = "com.viniison.tasblockblast.STOP_CAPTURE";

    private static final String CHANNEL_ID = "tas_capture_channel";
    private static final int NOTIF_ID = 4201;

    public static final class CapturedFrame {
        public final byte[] rgba;
        public final int width;
        public final int height;
        public final int rowStride;
        public final int pixelStride;
        public final int screenWidth;
        public final int screenHeight;
        public final long timestampMs;

        public CapturedFrame(byte[] rgba, int width, int height, int rowStride, int pixelStride,
                             int screenWidth, int screenHeight, long timestampMs) {
            this.rgba = rgba;
            this.width = width;
            this.height = height;
            this.rowStride = rowStride;
            this.pixelStride = pixelStride;
            this.screenWidth = screenWidth;
            this.screenHeight = screenHeight;
            this.timestampMs = timestampMs;
        }

        public BoardVisionParser.PixelSource asPixelSource() {
            return new BoardVisionParser.RgbaBufferSource(rgba, width, height, rowStride, pixelStride);
        }

        public float screenToCapX(float sx) {
            return sx * (width / (float) Math.max(1, screenWidth));
        }

        public float screenToCapY(float sy) {
            return sy * (height / (float) Math.max(1, screenHeight));
        }

        public float capToScreenX(float cx) {
            return cx * (screenWidth / (float) Math.max(1, width));
        }

        public float capToScreenY(float cy) {
            return cy * (screenHeight / (float) Math.max(1, height));
        }
    }

    private static volatile TasCaptureService instance;

    private HandlerThread captureThread;
    private Handler captureHandler;
    private MediaProjection mediaProjection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;

    private int screenW = 1080;
    private int screenH = 2400;
    private int capW = 540;
    private int capH = 1200;

    private final Object frameLock = new Object();
    private byte[] latestRgba;
    private int latestRowStride;
    private int latestPixelStride;
    private long latestTimestampMs = 0L;

    public static TasCaptureService getInstance() {
        return instance;
    }

    public static boolean isRunning() {
        return instance != null && TasStateBus.captureActive;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Integer.MIN_VALUE);
        Intent data;
        if (Build.VERSION.SDK_INT >= 33) {
            data = intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent.class);
        } else {
            @SuppressWarnings("deprecation")
            Intent legacy = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            data = legacy;
        }

        if (data == null || resultCode == Integer.MIN_VALUE) {
            TasStateBus.log("Permissão de captura inválida — encerrando captura.");
            stopSelf();
            return START_NOT_STICKY;
        }

        // CRITICAL: Call startForeground with MEDIA_PROJECTION type BEFORE calling getMediaProjection!
        startCaptureForeground();
        instance = this;
        setupProjection(resultCode, data);
        return START_NOT_STICKY;
    }

    private void startCaptureForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Visão TAS (Captura de Tela)", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Lê o tabuleiro 8×8 e as peças do Block Blast em tempo real.");
            nm.createNotificationChannel(ch);
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notif = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("TAS Block Blast — Visão Ativa")
                .setContentText("Capturando tabuleiro 8×8 em tempo real")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, notif);
        }
    }

    private void setupProjection(int resultCode, Intent data) {
        releaseProjection();

        try {
            computeDisplayMetrics();

            captureThread = new HandlerThread("TasCaptureThread");
            captureThread.start();
            captureHandler = new Handler(captureThread.getLooper());

            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mpm == null) {
                TasStateBus.log("MediaProjectionManager indisponível.");
                stopSelf();
                return;
            }

            mediaProjection = mpm.getMediaProjection(resultCode, data);
            if (mediaProjection == null) {
                TasStateBus.log("Falha ao criar MediaProjection.");
                stopSelf();
                return;
            }

            // Mandatory on Android 14+ BEFORE createVirtualDisplay!
            mediaProjection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    TasStateBus.log("Captura de tela encerrada pelo sistema.");
                    TasStateBus.captureActive = false;
                    TasStateBus.tasRunning = false;
                    TasStateBus.notifyChanged();
                    stopSelf();
                }
            }, captureHandler);

            imageReader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2);
            imageReader.setOnImageAvailableListener(reader -> {
                Image img = null;
                try {
                    img = reader.acquireLatestImage();
                    if (img == null) return;
                    Image.Plane[] planes = img.getPlanes();
                    if (planes == null || planes.length == 0) return;
                    ByteBuffer buf = planes[0].getBuffer();
                    int rowStride = planes[0].getRowStride();
                    int pixelStride = planes[0].getPixelStride();
                    int len = buf.remaining();
                    synchronized (frameLock) {
                        if (latestRgba == null || latestRgba.length != len) {
                            latestRgba = new byte[len];
                        }
                        buf.rewind();
                        buf.get(latestRgba, 0, len);
                        latestRowStride = rowStride;
                        latestPixelStride = pixelStride;
                        latestTimestampMs = System.currentTimeMillis();
                        frameLock.notifyAll();
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (img != null) {
                        try { img.close(); } catch (Throwable ignored) {}
                    }
                }
            }, captureHandler);

            int density = getResources().getDisplayMetrics().densityDpi;
            virtualDisplay = mediaProjection.createVirtualDisplay(
                    "TasBlockBlastVision",
                    capW, capH, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.getSurface(),
                    null, captureHandler);

            TasStateBus.capturedScreenW = screenW;
            TasStateBus.capturedScreenH = screenH;
            TasStateBus.captureActive = true;
            TasStateBus.log("Visão TAS ativa (" + screenW + "×" + screenH + " → leitura " + capW + "×" + capH + ")");
            TasStateBus.notifyChanged();
        } catch (Throwable t) {
            TasStateBus.log("Erro ao iniciar captura: " + t.getMessage());
            TasStateBus.captureActive = false;
            TasStateBus.notifyChanged();
            stopSelf();
        }
    }

    private void computeDisplayMetrics() {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                WindowMetrics metrics = wm.getMaximumWindowMetrics();
                screenW = metrics.getBounds().width();
                screenH = metrics.getBounds().height();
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
        // Downscale gently on high-DPI phones (e.g. 1080x2400 -> 540x1200) for ultra-fast <1ms frame copies
        int div = (screenW > 800) ? 2 : 1;
        capW = Math.max(240, screenW / div);
        capH = Math.max(400, screenH / div);
    }

    /**
     * Returns an immutable thread-safe snapshot of the latest screen frame, or null if none yet.
     */
    public CapturedFrame captureLatestFrame() {
        synchronized (frameLock) {
            if (latestRgba == null || latestTimestampMs == 0L) return null;
            return snapshotLocked();
        }
    }

    /**
     * Waits until a genuinely NEW screen frame (timestamp >= minTimestampMs) arrives from
     * MediaProjection, or until timeoutMs elapses. Prevents reading stale pre-move frames!
     */
    public CapturedFrame waitForFreshFrame(long minTimestampMs, long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(20L, timeoutMs);
        synchronized (frameLock) {
            while (latestTimestampMs < minTimestampMs) {
                long rem = deadline - System.currentTimeMillis();
                if (rem <= 0L) break;
                try {
                    frameLock.wait(rem);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (latestRgba == null || latestTimestampMs == 0L) return null;
            return snapshotLocked();
        }
    }

    private CapturedFrame snapshotLocked() {
        byte[] copy = new byte[latestRgba.length];
        System.arraycopy(latestRgba, 0, copy, 0, latestRgba.length);
        return new CapturedFrame(copy, capW, capH, latestRowStride, latestPixelStride,
                screenW, screenH, latestTimestampMs);
    }

    private void releaseProjection() {
        if (virtualDisplay != null) {
            try { virtualDisplay.release(); } catch (Throwable ignored) {}
            virtualDisplay = null;
        }
        if (imageReader != null) {
            try { imageReader.close(); } catch (Throwable ignored) {}
            imageReader = null;
        }
        if (mediaProjection != null) {
            try { mediaProjection.stop(); } catch (Throwable ignored) {}
            mediaProjection = null;
        }
        if (captureThread != null) {
            try { captureThread.quitSafely(); } catch (Throwable ignored) {}
            captureThread = null;
            captureHandler = null;
        }
    }

    @Override
    public void onDestroy() {
        releaseProjection();
        TasStateBus.captureActive = false;
        if (instance == this) instance = null;
        TasStateBus.notifyChanged();
        super.onDestroy();
    }
}
