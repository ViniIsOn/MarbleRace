package com.viniison.tasblockblast;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Translucent Activity that requests MediaProjection screen-capture consent cleanly
 * (can be invoked from MainActivity or directly from the floating TAS overlay HUD).
 */
public final class ProjectionConsentActivity extends Activity {

    private static final int REQ_MEDIA_PROJECTION = 9091;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null) {
            Toast.makeText(this, "Captura de tela indisponível neste dispositivo.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_MEDIA_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                Intent svc = new Intent(this, TasCaptureService.class);
                svc.putExtra(TasCaptureService.EXTRA_RESULT_CODE, resultCode);
                svc.putExtra(TasCaptureService.EXTRA_RESULT_DATA, data);
                startForegroundService(svc);
                Toast.makeText(this, "Visão TAS ativada!", Toast.LENGTH_SHORT).show();
            } else {
                TasStateBus.log("Permissão de captura de tela recusada pelo usuário.");
                Toast.makeText(this, "Captura de tela cancelada.", Toast.LENGTH_SHORT).show();
            }
        }
        finish();
    }
}
