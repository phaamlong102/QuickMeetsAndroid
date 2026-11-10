package com.example.demo;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class MeetingRoomActivity extends AppCompatActivity {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_SHOW_INVITE_DIALOG = "extra_show_invite_dialog";
    public static final String EXTRA_INITIAL_CAMERA_ON = "extra_initial_camera_on";
    public static final String EXTRA_INITIAL_MIC_MUTED = "extra_initial_mic_muted";
    public static final String EXTRA_IS_HOST = "extra_is_host";

    private boolean isHost = false;
    private boolean isRecording = false;
    private boolean isMicMuted = true;
    private boolean isCameraOn = true;

    private TextView tvMeetingCode;
    private TextView tvDuration;
    private View layoutRecIndicator;
    private TextView tvUserNameTile;
    private ImageView ivMeetingAvatar;
    private View layoutMeetingCameraOff;
    private TextView tvAvatarInitialsMeeting;
    private ImageView ivTileMicStatus;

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

        // Dark theme: white status bar & navigation bar icons
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        setContentView(R.layout.activity_meeting_room);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.meeting_room_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Initialize views
        tvMeetingCode = findViewById(R.id.tv_meeting_code);
        tvDuration = findViewById(R.id.tv_duration);
        layoutRecIndicator = findViewById(R.id.layout_rec_indicator);
        tvUserNameTile = findViewById(R.id.tv_user_name_tile);
        ivMeetingAvatar = findViewById(R.id.iv_meeting_avatar);
        layoutMeetingCameraOff = findViewById(R.id.layout_meeting_camera_off);
        tvAvatarInitialsMeeting = findViewById(R.id.tv_avatar_initials_meeting);
        ivTileMicStatus = findViewById(R.id.iv_tile_mic_status);

        frameMicBg = findViewById(R.id.frame_mic_bg);
        ivToolbarMic = findViewById(R.id.iv_toolbar_mic);
        tvToolbarMic = findViewById(R.id.tv_toolbar_mic);
        frameCamBg = findViewById(R.id.frame_cam_bg);
        ivToolbarCam = findViewById(R.id.iv_toolbar_cam);
        tvToolbarCam = findViewById(R.id.tv_toolbar_cam);

        // Get intent extras if provided
        String code = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        if (code != null && !code.isEmpty()) {
            tvMeetingCode.setText(code);
        }

        String name = getIntent().getStringExtra(EXTRA_USER_NAME);
        if (name != null && !name.isEmpty()) {
            tvUserNameTile.setText("You (" + name + ")");
            tvAvatarInitialsMeeting.setText(getInitials(name));
        }

        // Host vs Guest mode
        isHost = getIntent().getBooleanExtra(EXTRA_IS_HOST, false);
        View tvBadgeHost = findViewById(R.id.tv_badge_host);
        View layoutInviteCard = findViewById(R.id.layout_invite_card);
        TextView tvScreenTitle = findViewById(R.id.tv_screen_title);
        TextView tvScreenSub = findViewById(R.id.tv_screen_sub);

        if (!isHost) {
            if (tvBadgeHost != null) tvBadgeHost.setVisibility(View.GONE);
            if (layoutInviteCard != null) layoutInviteCard.setVisibility(View.GONE);
            if (tvScreenTitle != null) tvScreenTitle.setText("In meeting");
            if (tvScreenSub != null) tvScreenSub.setText("Connected · " + (code != null ? code : ""));
        }

        isCameraOn = getIntent().getBooleanExtra(EXTRA_INITIAL_CAMERA_ON, true);
        isMicMuted = getIntent().getBooleanExtra(EXTRA_INITIAL_MIC_MUTED, true);
        updateCameraState();
        updateMicState();

        // Copy code button in card
        findViewById(R.id.btn_copy_code).setOnClickListener(v -> copyMeetingCode());

        // Meeting info icon / code click opens the dialog
        findViewById(R.id.layout_meeting_code_info).setOnClickListener(v -> showMeetingCreatedDialog());

        // Share button
        findViewById(R.id.btn_share).setOnClickListener(v -> shareMeetingCode());

        // Participants button -> View Dynamic Gallery
        findViewById(R.id.btn_participants).setOnClickListener(v -> {
            Intent galleryIntent = new Intent(this, MeetingGalleryActivity.class);
            galleryIntent.putExtra(MeetingGalleryActivity.EXTRA_MEETING_CODE, tvMeetingCode.getText().toString());
            galleryIntent.putExtra(MeetingGalleryActivity.EXTRA_USER_NAME, name != null ? name : "Linh");
            galleryIntent.putExtra(MeetingGalleryActivity.EXTRA_INITIAL_CAM_ON, isCameraOn);
            galleryIntent.putExtra(MeetingGalleryActivity.EXTRA_INITIAL_MIC_ON, !isMicMuted);
            startActivity(galleryIntent);
        });

        // Toggle Recording state (Switches between Node 135:18160 and Node 168:8438)
        View.OnClickListener toggleRecordingListener = v -> {
            isRecording = !isRecording;
            if (isRecording) {
                layoutRecIndicator.setVisibility(View.VISIBLE);
                tvDuration.setVisibility(View.GONE);
                Toast.makeText(this, "Recording started (REC)", Toast.LENGTH_SHORT).show();
            } else {
                layoutRecIndicator.setVisibility(View.GONE);
                tvDuration.setVisibility(View.VISIBLE);
                Toast.makeText(this, "Recording stopped", Toast.LENGTH_SHORT).show();
            }
        };
        tvDuration.setOnClickListener(toggleRecordingListener);
        layoutRecIndicator.setOnClickListener(toggleRecordingListener);

        // Toolbar: Mic
        findViewById(R.id.toolbar_btn_mic).setOnClickListener(v -> {
            isMicMuted = !isMicMuted;
            updateMicState();
            Toast.makeText(this, isMicMuted ? "Microphone muted" : "Microphone active", Toast.LENGTH_SHORT).show();
        });

        // Toolbar: Camera
        findViewById(R.id.toolbar_btn_cam).setOnClickListener(v -> {
            isCameraOn = !isCameraOn;
            updateCameraState();
            Toast.makeText(this, isCameraOn ? "Camera on" : "Camera off", Toast.LENGTH_SHORT).show();
        });

        // Toolbar: Present
        findViewById(R.id.toolbar_btn_present).setOnClickListener(v -> {
            MeetingDialogs.showScreenShareConsentDialog(this, tvMeetingCode.getText().toString(), isHost);
        });

        // Toolbar: Chat
        findViewById(R.id.toolbar_btn_chat).setOnClickListener(v -> {
            MeetingDialogs.showChatDialog(this, name != null ? name : "Linh");
        });

        // Toolbar: More
        findViewById(R.id.toolbar_btn_more).setOnClickListener(v -> {
            MeetingDialogs.showMoreDialog(this, isHost);
        });

        // Toolbar: Leave
        findViewById(R.id.toolbar_btn_leave).setOnClickListener(v -> {
            if (isHost) {
                MeetingDialogs.showHostLeaveOrEndDialog(this, tvMeetingCode.getText().toString(), name != null ? name : "Host");
            } else {
                MeetingDialogs.showGuestLeaveDialog(this, tvMeetingCode.getText().toString(), name != null ? name : "Linh");
            }
        });

        // Automatically show the "Meeting created" dialog ONLY if host requested
        boolean showDialog = getIntent().getBooleanExtra(EXTRA_SHOW_INVITE_DIALOG, false);
        if (showDialog && isHost) {
            findViewById(R.id.meeting_room_root).post(this::showMeetingCreatedDialog);
        }
    }

    public void showMeetingCreatedDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_meeting_created);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
            // Scrim dim amount: 0.6 matches rgba(0,0,0,0.6) from Figma!
            window.setDimAmount(0.6f);
        }

        TextView tvCode = dialog.findViewById(R.id.dialog_tv_meeting_code);
        if (tvCode != null) {
            tvCode.setText(tvMeetingCode.getText());
        }

        View btnClose = dialog.findViewById(R.id.dialog_btn_close);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        View btnCopy = dialog.findViewById(R.id.dialog_btn_copy_code);
        if (btnCopy != null) {
            btnCopy.setOnClickListener(v -> {
                copyMeetingCode();
            });
        }

        View btnShare = dialog.findViewById(R.id.dialog_btn_share);
        if (btnShare != null) {
            btnShare.setOnClickListener(v -> {
                shareMeetingCode();
            });
        }

        View layoutCode = dialog.findViewById(R.id.dialog_layout_code);
        if (layoutCode != null) {
            layoutCode.setOnClickListener(v -> copyMeetingCode());
        }

        dialog.show();
    }

    private void copyMeetingCode() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("Meeting Code", tvMeetingCode.getText());
        if (clipboard != null) {
            clipboard.setPrimaryClip(clip);
        }
        Toast.makeText(this, "Code copied: " + tvMeetingCode.getText(), Toast.LENGTH_SHORT).show();
    }

    private void updateMicState() {
        if (isMicMuted) {
            tvToolbarMic.setText("Mic off");
            frameMicBg.setBackgroundResource(R.drawable.bg_circle_toolbar_mic);
            ivToolbarMic.setImageResource(R.drawable.ic_mic_off);
            ivTileMicStatus.setVisibility(View.VISIBLE);
        } else {
            tvToolbarMic.setText("Mic on");
            frameMicBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
            ivToolbarMic.setImageResource(R.drawable.ic_mic_on);
            ivTileMicStatus.setVisibility(View.GONE);
        }
    }

    private void updateCameraState() {
        if (isCameraOn) {
            tvToolbarCam.setText("Cam on");
            frameCamBg.setBackgroundResource(R.drawable.bg_circle_toolbar_cam);
            ivToolbarCam.setImageResource(R.drawable.ic_camera_outline);
            ivMeetingAvatar.setVisibility(View.VISIBLE);
            layoutMeetingCameraOff.setVisibility(View.GONE);
        } else {
            tvToolbarCam.setText("Cam off");
            frameCamBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
            ivToolbarCam.setImageResource(R.drawable.ic_camera_off);
            ivMeetingAvatar.setVisibility(View.GONE);
            layoutMeetingCameraOff.setVisibility(View.VISIBLE);
        }
    }

    private String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "LN";
        }
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        } else {
            return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
        }
    }

    private void shareMeetingCode() {
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, "QuickMeets Meeting Code");
        shareIntent.putExtra(Intent.EXTRA_TEXT, "Join my QuickMeets call with code: " + tvMeetingCode.getText());
        startActivity(Intent.createChooser(shareIntent, "Share meeting code via"));
    }
}
