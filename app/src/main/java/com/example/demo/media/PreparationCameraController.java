package com.example.demo.media;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.demo.R;

import org.webrtc.SurfaceViewRenderer;

/** Camera permission and preview lifecycle shared by create, join and rejoin preparation. */
public final class PreparationCameraController {
    private static final String STATE_ENABLED = "preparation_camera_enabled";
    private static final String STATE_PERMISSION_PENDING = "preparation_camera_permission_pending";
    private final AppCompatActivity activity;
    private final SurfaceViewRenderer renderer;
    private final View avatar;
    private final ImageView indicator;
    private final ImageView icon;
    private final TextView label;
    private final LocalCameraPreview preview;
    private final ActivityResultLauncher<String> permissionLauncher;
    private boolean enabled;
    private boolean resumed;
    private boolean suspended;
    private boolean firstFrame;
    private boolean permissionPending;

    public PreparationCameraController(AppCompatActivity activity, Bundle savedState) {
        this.activity = activity;
        enabled = savedState == null || savedState.getBoolean(STATE_ENABLED, true);
        permissionPending = savedState != null && savedState.getBoolean(STATE_PERMISSION_PENDING, false);
        renderer = activity.findViewById(R.id.camera_preview_renderer);
        avatar = activity.findViewById(R.id.layout_camera_off_avatar);
        indicator = activity.findViewById(R.id.iv_preview_camera_indicator);
        icon = activity.findViewById(R.id.iv_camera_icon);
        label = activity.findViewById(R.id.tv_camera_label);
        preview = new LocalCameraPreview(activity, renderer, new LocalCameraPreview.Listener() {
            @Override public void onFirstFrame() {
                firstFrame = true;
                render();
            }
            @Override public void onError(String message) {
                enabled = false;
                firstFrame = false;
                render();
                if (resumed) Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
            }
        });
        // This result can only start local preview; it never creates or joins a room.
        permissionLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    permissionPending = false;
                    if (!granted) {
                        setEnabled(false);
                    } else {
                        startIfReady();
                    }
                });
        render();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    public void setEnabled(boolean value) {
        enabled = value;
        if (enabled) {
            startIfReady();
        } else {
            stopPreview();
        }
        render();
    }

    public void onResume() {
        resumed = true;
        suspended = false;
        startIfReady();
    }

    public void onPause() {
        resumed = false;
        stopPreview();
    }

    public void suspendForMeeting() {
        suspended = true;
        stopPreview();
    }

    public void saveState(Bundle state) {
        state.putBoolean(STATE_ENABLED, enabled);
        state.putBoolean(STATE_PERMISSION_PENDING, permissionPending);
    }

    private void startIfReady() {
        if (!enabled || !resumed || suspended) return;
        if (activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (!permissionPending) {
                permissionPending = true;
                permissionLauncher.launch(Manifest.permission.CAMERA);
            }
        } else {
            renderer.setVisibility(View.VISIBLE);
            preview.start();
        }
        render();
    }

    private void stopPreview() {
        preview.stop();
        firstFrame = false;
        render();
    }

    private void render() {
        boolean showingVideo = enabled && resumed && !suspended && firstFrame;
        renderer.setVisibility(enabled && resumed && !suspended ? View.VISIBLE : View.GONE);
        avatar.setVisibility(showingVideo ? View.GONE : View.VISIBLE);
        indicator.setVisibility(showingVideo ? View.VISIBLE : View.GONE);
        icon.setImageResource(enabled ? R.drawable.ic_camera_outline : R.drawable.ic_camera_off);
        label.setText(enabled ? "Camera on" : "Camera off");
    }
}
