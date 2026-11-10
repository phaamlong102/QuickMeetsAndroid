package com.example.demo;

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

public class MeetingFocusedActivity extends AppCompatActivity {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_FOCUS_NAME = "extra_focus_name";
    public static final String EXTRA_FOCUS_IS_HOST = "extra_focus_is_host";
    public static final String EXTRA_FOCUS_CAM_ON = "extra_focus_cam_on";

    private String meetingCode = "K7MPQX";
    private String userName = "Linh";
    private String focusName = "Maya Chen";
    private boolean isHost = true;
    private boolean isCamOn = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        setContentView(R.layout.activity_meeting_focused);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.focused_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Intent extras
        String codeExtra = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        if (!TextUtils.isEmpty(codeExtra)) meetingCode = codeExtra.toUpperCase();

        String nameExtra = getIntent().getStringExtra(EXTRA_USER_NAME);
        if (!TextUtils.isEmpty(nameExtra)) userName = nameExtra;

        String focusExtra = getIntent().getStringExtra(EXTRA_FOCUS_NAME);
        if (!TextUtils.isEmpty(focusExtra)) focusName = focusExtra;

        isHost = getIntent().getBooleanExtra(EXTRA_FOCUS_IS_HOST, false);
        isCamOn = getIntent().getBooleanExtra(EXTRA_FOCUS_CAM_ON, true);

        // Bind header
        TextView tvCode = findViewById(R.id.tv_meeting_code_focused);
        tvCode.setText(meetingCode);

        // Subtitle & Name
        TextView tvSub = findViewById(R.id.tv_focused_sub);
        tvSub.setText(focusName + (isCamOn ? " · camera on" : " · camera off"));

        TextView tvNameStrip = findViewById(R.id.tv_focused_name_strip);
        tvNameStrip.setText(focusName);

        // Host badge
        View badgeHost = findViewById(R.id.tv_host_badge_focused);
        badgeHost.setVisibility(isHost ? View.VISIBLE : View.GONE);

        // Camera on/off state
        ImageView ivAvatar = findViewById(R.id.iv_avatar_focused);
        View layoutCamOff = findViewById(R.id.layout_camera_off_focused);
        TextView tvInitials = findViewById(R.id.tv_initials_focused);

        if (focusName.contains("Maya")) {
            ivAvatar.setImageResource(R.drawable.ic_avatar_maya);
        } else if (focusName.contains("Alex")) {
            ivAvatar.setImageResource(R.drawable.ic_avatar_alex);
        } else if (focusName.contains("Priya")) {
            ivAvatar.setImageResource(R.drawable.ic_avatar_priya);
        } else {
            ivAvatar.setImageResource(R.drawable.ic_avatar_meeting);
        }

        if (isCamOn) {
            ivAvatar.setVisibility(View.VISIBLE);
            layoutCamOff.setVisibility(View.GONE);
        } else {
            ivAvatar.setVisibility(View.GONE);
            layoutCamOff.setVisibility(View.VISIBLE);
            tvInitials.setText(getInitials(focusName));
        }

        // Back to gallery button
        findViewById(R.id.btn_back_to_gallery).setOnClickListener(v -> finish());

        // Header info click
        findViewById(R.id.layout_meeting_info_focused).setOnClickListener(v -> {
            MeetingDialogs.showMeetingInfoDialog(this, meetingCode, 4);
        });

        // Participants pill
        findViewById(R.id.btn_participants_focused).setOnClickListener(v -> {
            MeetingDialogs.showParticipantsDialog(this, meetingCode, userName, 4, true, isCamOn);
        });

        // Toolbar: Chat
        findViewById(R.id.toolbar_btn_chat_focused).setOnClickListener(v -> {
            MeetingDialogs.showChatDialog(this, userName);
        });

        // Toolbar: More
        findViewById(R.id.toolbar_btn_more_focused).setOnClickListener(v -> {
            MeetingDialogs.showMoreDialog(this);
        });

        // Toolbar: Leave
        findViewById(R.id.toolbar_btn_leave_focused).setOnClickListener(v -> {
            MeetingDialogs.showGuestLeaveDialog(this, meetingCode, userName);
        });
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
