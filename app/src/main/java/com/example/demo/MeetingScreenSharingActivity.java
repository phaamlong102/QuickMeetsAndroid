package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class MeetingScreenSharingActivity extends AppCompatActivity {

    private String meetingCode = "K7MPQX";
    private boolean isHost = true;
    private boolean isMicOn = true;
    private boolean isCamOn = true;

    private TextView tvMeetingCode;
    private LinearLayout btnStopSharing;
    private LinearLayout btnToggleMic;
    private ImageView ivMicIcon;
    private TextView tvMicLabel;
    private LinearLayout btnToggleCam;
    private ImageView ivCamIcon;
    private TextView tvCamLabel;
    private LinearLayout btnPresent;
    private LinearLayout btnChat;
    private LinearLayout btnMore;
    private LinearLayout btnLeave;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_meeting_screen_sharing);

        if (getIntent() != null) {
            String code = getIntent().getStringExtra(MeetingRoomActivity.EXTRA_MEETING_CODE);
            if (code != null && !code.isEmpty()) {
                meetingCode = code;
            }
            isHost = getIntent().getBooleanExtra(MeetingRoomActivity.EXTRA_IS_HOST, true);
        }

        initViews();
        setupEvents();
    }

    private void initViews() {
        tvMeetingCode = findViewById(R.id.tvMeetingCode);
        tvMeetingCode.setText(meetingCode);

        View btnStopSharingView = findViewById(R.id.btnStopSharing);
        btnToggleMic = findViewById(R.id.btnToggleMic);
        ivMicIcon = findViewById(R.id.ivMicIcon);
        tvMicLabel = findViewById(R.id.tvMicLabel);

        btnToggleCam = findViewById(R.id.btnToggleCam);
        ivCamIcon = findViewById(R.id.ivCamIcon);
        tvCamLabel = findViewById(R.id.tvCamLabel);

        btnPresent = findViewById(R.id.btnPresent);
        btnChat = findViewById(R.id.btnChat);
        btnMore = findViewById(R.id.btnMore);
        btnLeave = findViewById(R.id.btnLeave);

        findViewById(R.id.btnMeetingInfo).setOnClickListener(v ->
                MeetingDialogs.showMeetingInfoDialog(this, meetingCode)
        );

        findViewById(R.id.btnParticipantsChip).setOnClickListener(v ->
                MeetingDialogs.showParticipantsDialog(this, meetingCode, isHost ? "Host" : "Linh", 4, isMicOn, isCamOn)
        );

        btnStopSharingView.setOnClickListener(v -> {
            Toast.makeText(this, "Screen sharing stopped", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void setupEvents() {
        btnToggleMic.setOnClickListener(v -> {
            isMicOn = !isMicOn;
            if (isMicOn) {
                ivMicIcon.setImageResource(R.drawable.ic_mic);
                ivMicIcon.setBackgroundResource(R.drawable.bg_control_circle);
                tvMicLabel.setText("Mic on");
            } else {
                ivMicIcon.setImageResource(R.drawable.ic_mic_off);
                ivMicIcon.setBackgroundResource(R.drawable.bg_control_circle_active);
                tvMicLabel.setText("Mic off");
            }
        });

        btnToggleCam.setOnClickListener(v -> {
            isCamOn = !isCamOn;
            if (isCamOn) {
                ivCamIcon.setImageResource(R.drawable.ic_camera);
                ivCamIcon.setBackgroundResource(R.drawable.bg_control_circle);
                tvCamLabel.setText("Cam on");
            } else {
                ivCamIcon.setImageResource(R.drawable.ic_camera_off);
                ivCamIcon.setBackgroundResource(R.drawable.bg_control_circle_active);
                tvCamLabel.setText("Cam off");
            }
        });

        btnPresent.setOnClickListener(v -> {
            Toast.makeText(this, "You are currently sharing your screen", Toast.LENGTH_SHORT).show();
        });

        btnChat.setOnClickListener(v ->
                MeetingDialogs.showChatDialog(this)
        );

        btnMore.setOnClickListener(v ->
                MeetingDialogs.showMoreDialog(this, isHost)
        );

        btnLeave.setOnClickListener(v -> {
            if (isHost) {
                MeetingDialogs.showHostLeaveOrEndDialog(this, meetingCode, "Host");
            } else {
                MeetingDialogs.showGuestLeaveDialog(this, meetingCode, "Linh");
            }
        });
    }
}
