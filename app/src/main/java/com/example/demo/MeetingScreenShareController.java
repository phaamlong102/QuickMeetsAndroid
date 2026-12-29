package com.example.demo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.demo.session.MeetingSessionManager;

/** Reuses the same session and consent/start/stop flow from either meeting screen. */
final class MeetingScreenShareController {
    private final AppCompatActivity activity;
    private final MeetingSessionManager session;
    private final Runnable refreshUi;
    private final ActivityResultLauncher<Intent> captureLauncher;
    private boolean pending;

    MeetingScreenShareController(AppCompatActivity activity, MeetingSessionManager session, Runnable refreshUi) {
        this.activity = activity;
        this.session = session;
        this.refreshUi = refreshUi;
        captureLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        session.startScreenShare(result.getData(), callback("Screen sharing started"));
                    } else {
                        pending = false;
                        refreshIfActive();
                    }
                });
    }

    void present() {
        if (pending) return;
        if (session.isSelfSharing()) {
            stop();
        } else if (session.isOtherSharing()) {
            showMessage(session.getSharerDisplayName() + " is currently sharing screen");
        } else {
            MeetingDialogs.showScreenShareConsentDialog(activity, () -> {
                MediaProjectionManager manager = (MediaProjectionManager)
                        activity.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                if (manager == null) {
                    showMessage("Screen sharing is unavailable");
                    return;
                }
                pending = true;
                try {
                    captureLauncher.launch(manager.createScreenCaptureIntent());
                } catch (RuntimeException e) {
                    pending = false;
                    showMessage("Unable to open screen sharing permission");
                }
            });
        }
    }

    void stop() {
        if (pending) return;
        pending = true;
        session.stopScreenShare(callback("Screen sharing stopped"));
    }

    private MeetingSessionManager.SimpleCallback callback(String successMessage) {
        return new MeetingSessionManager.SimpleCallback() {
            @Override public void onSuccess() {
                pending = false;
                showMessage(successMessage);
                refreshIfActive();
            }
            @Override public void onError(String code, String message) {
                pending = false;
                showMessage(message);
                refreshIfActive();
            }
        };
    }

    private void refreshIfActive() {
        if (!activity.isFinishing() && !activity.isDestroyed()) refreshUi.run();
    }

    private void showMessage(String message) {
        if (!activity.isFinishing() && !activity.isDestroyed()) {
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
        }
    }
}
