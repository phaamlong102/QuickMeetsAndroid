package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.demo.session.MeetingSessionManager;

public class JoinConnectingActivity extends AppCompatActivity {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_MIC_MUTED = "extra_mic_muted";
    public static final String EXTRA_CAMERA_ON = "extra_camera_on";

    private String meetingCode = "";
    private String userName = "Guest";
    private boolean isMicMuted = true;
    private boolean isCameraOn = true;
    private boolean cancelled = false;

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

        String codeExtra = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        if (!TextUtils.isEmpty(codeExtra)) {
            meetingCode = codeExtra.trim().toUpperCase();
        }
        String nameExtra = getIntent().getStringExtra(EXTRA_USER_NAME);
        if (!TextUtils.isEmpty(nameExtra)) {
            userName = nameExtra.trim();
        }
        isMicMuted = getIntent().getBooleanExtra(EXTRA_MIC_MUTED, true);
        isCameraOn = getIntent().getBooleanExtra(EXTRA_CAMERA_ON, true);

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
        tvAvatarInitials.setText(MeetingDialogs.getInitials(userName));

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

        if (isMicMuted) {
            ivMic.setImageResource(R.drawable.ic_mic_off);
            tvMicLabel.setText("Mic off");
        } else {
            ivMic.setImageResource(R.drawable.ic_mic_on);
            tvMicLabel.setText("Mic on");
        }

        findViewById(R.id.btn_back_connecting).setOnClickListener(v -> cancelConnection());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                cancelConnection();
            }
        });

        MeetingSessionManager.getInstance().joinExisting(
                this,
                meetingCode,
                userName,
                !isMicMuted,
                isCameraOn,
                new MeetingSessionManager.RoomActionCallback() {
                    @Override
                    public void onSuccess(String roomId) {
                        if (cancelled || isFinishing() || isDestroyed()) {
                            MeetingSessionManager.getInstance().leaveMeeting(null);
                            return;
                        }
                        Intent intent = new Intent(JoinConnectingActivity.this, MeetingRoomActivity.class);
                        intent.putExtra(MeetingRoomActivity.EXTRA_MEETING_CODE, roomId);
                        intent.putExtra(MeetingRoomActivity.EXTRA_USER_NAME, userName);
                        intent.putExtra(MeetingRoomActivity.EXTRA_SHOW_INVITE_DIALOG, false);
                        startActivity(intent);
                        finish();
                    }

                    @Override
                    public void onError(String code, String message) {
                        if (cancelled || isFinishing() || isDestroyed()) return;
                        Toast.makeText(JoinConnectingActivity.this, message, Toast.LENGTH_LONG).show();
                        int errorType;
                        if ("ROOM_NOT_FOUND".equals(code)) {
                            errorType = JoinErrorActivity.TYPE_NOT_FOUND;
                        } else if ("ROOM_FULL".equals(code)) {
                            errorType = JoinErrorActivity.TYPE_MEETING_FULL;
                        } else {
                            errorType = JoinErrorActivity.TYPE_CONNECTION_FAILED;
                        }
                        Intent errorIntent = new Intent(JoinConnectingActivity.this, JoinErrorActivity.class);
                        errorIntent.putExtra(JoinErrorActivity.EXTRA_ERROR_TYPE, errorType);
                        errorIntent.putExtra(JoinErrorActivity.EXTRA_MEETING_CODE, meetingCode);
                        errorIntent.putExtra(JoinErrorActivity.EXTRA_USER_NAME, userName);
                        errorIntent.putExtra(JoinErrorActivity.EXTRA_MIC_MUTED, isMicMuted);
                        errorIntent.putExtra(JoinErrorActivity.EXTRA_CAMERA_ON, isCameraOn);
                        startActivity(errorIntent);
                        finish();
                    }
                }
        );
    }

    private void cancelConnection() {
        cancelled = true;
        MeetingSessionManager.getInstance().leaveMeeting(null);
        finish();
    }
}
