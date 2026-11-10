package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class JoinConnectingActivity extends AppCompatActivity {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_MIC_MUTED = "extra_mic_muted";
    public static final String EXTRA_CAMERA_ON = "extra_camera_on";

    private String meetingCode = "K7MPQX";
    private String userName = "Linh Nguyen";
    private boolean isMicMuted = true;
    private boolean isCameraOn = true;

    private Handler handler;
    private Runnable connectRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);

        setContentView(R.layout.activity_join_connecting);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.join_connecting_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Intent extras
        String codeExtra = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        if (!TextUtils.isEmpty(codeExtra)) {
            meetingCode = codeExtra.toUpperCase();
        }
        String nameExtra = getIntent().getStringExtra(EXTRA_USER_NAME);
        if (!TextUtils.isEmpty(nameExtra)) {
            userName = nameExtra;
        }
        isMicMuted = getIntent().getBooleanExtra(EXTRA_MIC_MUTED, true);
        isCameraOn = getIntent().getBooleanExtra(EXTRA_CAMERA_ON, true);

        // Bind Views
        TextView tvCode = findViewById(R.id.tv_connecting_code_display);
        TextView tvUserNamePreview = findViewById(R.id.tv_preview_user_connecting);
        TextView tvUserNameDisplay = findViewById(R.id.tv_name_display_connecting);
        TextView tvAvatarInitials = findViewById(R.id.tv_avatar_initials_connecting);
        View layoutCameraOffAvatar = findViewById(R.id.layout_camera_off_avatar_connecting);
        ImageView ivCameraIllustration = findViewById(R.id.iv_camera_illustration_connecting);
        ImageView ivPreviewCamIndicator = findViewById(R.id.iv_preview_cam_indicator_connecting);
        ImageView ivMic = findViewById(R.id.iv_mic_connecting);
        TextView tvMicLabel = findViewById(R.id.tv_mic_label_connecting);
        ImageView ivCamera = findViewById(R.id.iv_camera_connecting);
        TextView tvCameraLabel = findViewById(R.id.tv_camera_label_connecting);

        tvCode.setText(meetingCode);
        tvUserNamePreview.setText("You · " + userName);
        tvUserNameDisplay.setText(userName);
        tvAvatarInitials.setText(getInitials(userName));

        // Camera state
        if (isCameraOn) {
            ivCameraIllustration.setVisibility(View.VISIBLE);
            ivPreviewCamIndicator.setVisibility(View.VISIBLE);
            layoutCameraOffAvatar.setVisibility(View.GONE);
            ivCamera.setImageResource(R.drawable.ic_camera_outline);
            tvCameraLabel.setText("Camera on");
        } else {
            ivCameraIllustration.setVisibility(View.GONE);
            ivPreviewCamIndicator.setVisibility(View.GONE);
            layoutCameraOffAvatar.setVisibility(View.VISIBLE);
            ivCamera.setImageResource(R.drawable.ic_camera_off);
            tvCameraLabel.setText("Camera off");
        }

        // Mic state
        if (isMicMuted) {
            ivMic.setImageResource(R.drawable.ic_mic_off);
            tvMicLabel.setText("Mic off");
        } else {
            ivMic.setImageResource(R.drawable.ic_mic_on);
            tvMicLabel.setText("Mic on");
        }

        // Cancel via back button & back gesture
        findViewById(R.id.btn_back_connecting).setOnClickListener(v -> cancelConnection());
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                cancelConnection();
            }
        });

        // Simulate connecting handshake (1.8s)
        handler = new Handler(Looper.getMainLooper());
        connectRunnable = () -> {
            if (meetingCode.equalsIgnoreCase("NOTFOUND") || meetingCode.equalsIgnoreCase("404")) {
                Intent errorIntent = new Intent(this, JoinErrorActivity.class);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_ERROR_TYPE, JoinErrorActivity.TYPE_NOT_FOUND);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_MEETING_CODE, meetingCode);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_USER_NAME, userName);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_MIC_MUTED, isMicMuted);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_CAMERA_ON, isCameraOn);
                startActivity(errorIntent);
                finish();
                return;
            } else if (meetingCode.equalsIgnoreCase("FULL")) {
                Intent errorIntent = new Intent(this, JoinErrorActivity.class);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_ERROR_TYPE, JoinErrorActivity.TYPE_MEETING_FULL);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_MEETING_CODE, meetingCode);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_USER_NAME, userName);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_MIC_MUTED, isMicMuted);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_CAMERA_ON, isCameraOn);
                startActivity(errorIntent);
                finish();
                return;
            } else if (meetingCode.equalsIgnoreCase("FAIL") || meetingCode.equalsIgnoreCase("ERROR")) {
                Intent errorIntent = new Intent(this, JoinErrorActivity.class);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_ERROR_TYPE, JoinErrorActivity.TYPE_CONNECTION_FAILED);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_MEETING_CODE, meetingCode);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_USER_NAME, userName);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_MIC_MUTED, isMicMuted);
                errorIntent.putExtra(JoinErrorActivity.EXTRA_CAMERA_ON, isCameraOn);
                startActivity(errorIntent);
                finish();
                return;
            }

            Intent intent = new Intent(this, MeetingGalleryActivity.class);
            intent.putExtra(MeetingGalleryActivity.EXTRA_MEETING_CODE, meetingCode);
            intent.putExtra(MeetingGalleryActivity.EXTRA_USER_NAME, userName);
            intent.putExtra(MeetingGalleryActivity.EXTRA_IS_HOST, false);
            intent.putExtra(MeetingGalleryActivity.EXTRA_INITIAL_CAM_ON, isCameraOn);
            intent.putExtra(MeetingGalleryActivity.EXTRA_INITIAL_MIC_ON, !isMicMuted);
            startActivity(intent);
            finish();
        };
        handler.postDelayed(connectRunnable, 1800);
    }

    private void cancelConnection() {
        if (handler != null && connectRunnable != null) {
            handler.removeCallbacks(connectRunnable);
        }
        finish();
    }

    private String getInitials(String name) {
        if (TextUtils.isEmpty(name)) return "G";
        String[] parts = name.trim().split("\\s+");
        if (parts.length >= 2) {
            return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
        } else if (parts[0].length() >= 2) {
            return parts[0].substring(0, 2).toUpperCase();
        }
        return parts[0].substring(0, 1).toUpperCase();
    }
}
