package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class MeetingGalleryTwoActivity extends AppCompatActivity {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_INITIAL_CAMERA_ON = "extra_initial_camera_on";
    public static final String EXTRA_INITIAL_MIC_MUTED = "extra_initial_mic_muted";

    private String meetingCode = "K7MPQX";
    private String userName = "Linh";
    private boolean isMicMuted = true;
    private boolean isCameraOn = true;

    // Tile 2 views
    private TextView tvNameYouTile;
    private ImageView ivAvatarYou;
    private View layoutCameraOffYou;
    private TextView tvAvatarInitialsYou;
    private ImageView ivMicStatusYou;

    // Toolbar views
    private View frameMicBg;
    private ImageView ivToolbarMic;
    private TextView tvToolbarMic;
    private View frameCamBg;
    private ImageView ivToolbarCam;
    private TextView tvToolbarCam;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        // Dark theme: white status bar & navigation icons
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        setContentView(R.layout.activity_meeting_gallery_two);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.gallery_two_root), (v, insets) -> {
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
        isCameraOn = getIntent().getBooleanExtra(EXTRA_INITIAL_CAMERA_ON, true);
        isMicMuted = getIntent().getBooleanExtra(EXTRA_INITIAL_MIC_MUTED, true);

        // Bind header
        TextView tvCode = findViewById(R.id.tv_meeting_code_two);
        tvCode.setText(meetingCode);

        // Bind Tile 2 views
        tvNameYouTile = findViewById(R.id.tv_name_you_tile);
        ivAvatarYou = findViewById(R.id.iv_avatar_you_gallery);
        layoutCameraOffYou = findViewById(R.id.layout_camera_off_you);
        tvAvatarInitialsYou = findViewById(R.id.tv_avatar_initials_you);
        ivMicStatusYou = findViewById(R.id.iv_mic_status_you);

        tvNameYouTile.setText("You (" + userName + ")");
        tvAvatarInitialsYou.setText(getInitials(userName));

        // Bind toolbar
        frameMicBg = findViewById(R.id.frame_mic_bg_two);
        ivToolbarMic = findViewById(R.id.iv_toolbar_mic_two);
        tvToolbarMic = findViewById(R.id.tv_toolbar_mic_two);
        frameCamBg = findViewById(R.id.frame_cam_bg_two);
        ivToolbarCam = findViewById(R.id.iv_toolbar_cam_two);
        tvToolbarCam = findViewById(R.id.tv_toolbar_cam_two);

        // Update states
        updateMicState();
        updateCameraState();

        // Tap on Maya Chen tile -> Focus mode interaction
        findViewById(R.id.card_tile_maya).setOnClickListener(v -> {
            Intent intent = new Intent(this, MeetingFocusedActivity.class);
            intent.putExtra(MeetingFocusedActivity.EXTRA_MEETING_CODE, meetingCode);
            intent.putExtra(MeetingFocusedActivity.EXTRA_USER_NAME, userName);
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_NAME, "Maya Chen");
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_IS_HOST, true);
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_CAM_ON, true);
            startActivity(intent);
        });

        // Tap on You tile -> Focus mode interaction
        findViewById(R.id.card_tile_you).setOnClickListener(v -> {
            Intent intent = new Intent(this, MeetingFocusedActivity.class);
            intent.putExtra(MeetingFocusedActivity.EXTRA_MEETING_CODE, meetingCode);
            intent.putExtra(MeetingFocusedActivity.EXTRA_USER_NAME, userName);
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_NAME, "You (" + userName + ")");
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_IS_HOST, false);
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_CAM_ON, isCameraOn);
            startActivity(intent);
        });

        // Meeting Code Info pill
        findViewById(R.id.layout_meeting_info_two).setOnClickListener(v -> {
            MeetingDialogs.showMeetingInfoDialog(this, meetingCode, 2);
        });

        // Participants pill
        findViewById(R.id.btn_participants_two).setOnClickListener(v -> {
            MeetingDialogs.showParticipantsDialog(this, meetingCode, userName, 2, !isMicMuted, isCameraOn);
        });

        // Rec indicator & Duration toggle
        View recIndicatorTwo = findViewById(R.id.layout_rec_indicator_two);
        if (recIndicatorTwo != null) {
            recIndicatorTwo.setOnClickListener(v ->
                MeetingDialogs.showStopRecordingDialog(this, () -> MeetingDialogs.toggleActivityRecording(this))
            );
        }
        View tvDurationTwo = findViewById(R.id.tv_duration_two);
        if (tvDurationTwo != null) {
            tvDurationTwo.setOnClickListener(v ->
                MeetingDialogs.showStartRecordingDialog(this, () -> MeetingDialogs.toggleActivityRecording(this))
            );
        }

        // Toolbar: Mic
        findViewById(R.id.toolbar_btn_mic_two).setOnClickListener(v -> {
            isMicMuted = !isMicMuted;
            updateMicState();
            Toast.makeText(this, isMicMuted ? "Microphone muted" : "Microphone active", Toast.LENGTH_SHORT).show();
        });

        // Toolbar: Cam
        findViewById(R.id.toolbar_btn_cam_two).setOnClickListener(v -> {
            isCameraOn = !isCameraOn;
            updateCameraState();
            Toast.makeText(this, isCameraOn ? "Camera on" : "Camera off", Toast.LENGTH_SHORT).show();
        });

        // Toolbar: Present
        findViewById(R.id.toolbar_btn_present_two).setOnClickListener(v -> {
            MeetingDialogs.showScreenShareConsentDialog(this, meetingCode, false);
        });

        // Toolbar: Chat
        findViewById(R.id.toolbar_btn_chat_two).setOnClickListener(v -> {
            MeetingDialogs.showChatDialog(this, userName);
        });

        // Toolbar: More
        findViewById(R.id.toolbar_btn_more_two).setOnClickListener(v -> {
            MeetingDialogs.showMoreDialog(this, false);
        });

        // Toolbar: Leave
        findViewById(R.id.toolbar_btn_leave_two).setOnClickListener(v -> {
            MeetingDialogs.showGuestLeaveDialog(this, meetingCode, userName);
        });
    }

    private void updateMicState() {
        if (isMicMuted) {
            frameMicBg.setBackgroundResource(R.drawable.bg_circle_toolbar_mic);
            ivToolbarMic.setImageResource(R.drawable.ic_mic_off);
            tvToolbarMic.setText("Mic off");
            ivMicStatusYou.setImageResource(R.drawable.ic_mic_off);
            ivMicStatusYou.setVisibility(View.VISIBLE);
        } else {
            frameMicBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
            ivToolbarMic.setImageResource(R.drawable.ic_mic_on);
            tvToolbarMic.setText("Mic on");
            ivMicStatusYou.setVisibility(View.GONE);
        }
    }

    private void updateCameraState() {
        if (isCameraOn) {
            frameCamBg.setBackgroundResource(R.drawable.bg_circle_toolbar_cam);
            ivToolbarCam.setImageResource(R.drawable.ic_video);
            tvToolbarCam.setText("Cam on");
            ivAvatarYou.setVisibility(View.VISIBLE);
            layoutCameraOffYou.setVisibility(View.GONE);
        } else {
            frameCamBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
            ivToolbarCam.setImageResource(R.drawable.ic_camera_off);
            tvToolbarCam.setText("Cam off");
            ivAvatarYou.setVisibility(View.GONE);
            layoutCameraOffYou.setVisibility(View.VISIBLE);
        }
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
