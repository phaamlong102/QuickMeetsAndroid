package com.example.demo;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.demo.model.MediaState;
import com.example.demo.session.MeetingSessionManager;

public class MeetingScreenSharingActivity extends AppCompatActivity implements MeetingSessionManager.SessionListener {

    private MeetingSessionManager session;
    private String meetingCode = "";

    private TextView tvMeetingCode;
    private TextView tvParticipantCount;
    private ImageView ivMicIcon;
    private TextView tvMicLabel;
    private ImageView ivCamIcon;
    private TextView tvCamLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_meeting_screen_sharing);

        session = MeetingSessionManager.getInstance();
        String code = getIntent().getStringExtra(MeetingRoomActivity.EXTRA_MEETING_CODE);
        meetingCode = session.getRoomId() != null ? session.getRoomId() : (code != null ? code : "");

        tvMeetingCode = findViewById(R.id.tvMeetingCode);
        tvMeetingCode.setText(meetingCode);
        tvParticipantCount = findViewById(R.id.tvParticipantCount);

        View btnStopSharingView = findViewById(R.id.btnStopSharing);
        LinearLayout btnToggleMic = findViewById(R.id.btnToggleMic);
        ivMicIcon = findViewById(R.id.ivMicIcon);
        tvMicLabel = findViewById(R.id.tvMicLabel);
        LinearLayout btnToggleCam = findViewById(R.id.btnToggleCam);
        ivCamIcon = findViewById(R.id.ivCamIcon);
        tvCamLabel = findViewById(R.id.tvCamLabel);

        findViewById(R.id.btnMeetingInfo).setOnClickListener(v ->
                MeetingDialogs.showMeetingInfoDialog(this, meetingCode, session.getTotalParticipantCount()));

        findViewById(R.id.btnParticipantsChip).setOnClickListener(v ->
                MeetingDialogs.showParticipantsDialog(this));

        btnStopSharingView.setOnClickListener(v -> session.stopScreenShare(new MeetingSessionManager.SimpleCallback() {
            @Override
            public void onSuccess() {
                Toast.makeText(MeetingScreenSharingActivity.this, "Screen sharing stopped", Toast.LENGTH_SHORT).show();
                finish();
            }

            @Override
            public void onError(String code, String message) {
                finish();
            }
        }));

        btnToggleMic.setOnClickListener(v -> {
            session.toggleMic();
            updateControls();
        });

        btnToggleCam.setOnClickListener(v -> {
            session.toggleCamera();
            updateControls();
        });

        findViewById(R.id.btnPresent).setOnClickListener(v ->
                Toast.makeText(this, "You are currently sharing your screen", Toast.LENGTH_SHORT).show());
        findViewById(R.id.btnChat).setOnClickListener(v -> MeetingDialogs.showChatDialog(this, null));
        findViewById(R.id.btnMore).setOnClickListener(v -> MeetingDialogs.showMoreDialog(this));
        findViewById(R.id.btnLeave).setOnClickListener(v ->
                MeetingDialogs.showLeaveDialog(this, meetingCode, session.getDisplayName()));

        updateControls();
    }

    @Override
    protected void onStart() {
        super.onStart();
        session.addListener(this);
        updateControls();
    }

    @Override
    protected void onStop() {
        session.removeListener(this);
        super.onStop();
    }

    private void updateControls() {
        if (tvParticipantCount != null) {
            tvParticipantCount.setText(String.valueOf(session.getTotalParticipantCount()));
        }
        MediaState self = session.getSelfMediaState();
        if (self.micEnabled) {
            ivMicIcon.setImageResource(R.drawable.ic_mic);
            ivMicIcon.setBackgroundResource(R.drawable.bg_control_circle);
            tvMicLabel.setText("Mic on");
        } else {
            ivMicIcon.setImageResource(R.drawable.ic_mic_off);
            ivMicIcon.setBackgroundResource(R.drawable.bg_control_circle_active);
            tvMicLabel.setText("Mic off");
        }

        if (self.cameraEnabled) {
            ivCamIcon.setImageResource(R.drawable.ic_camera);
            ivCamIcon.setBackgroundResource(R.drawable.bg_control_circle);
            tvCamLabel.setText("Cam on");
        } else {
            ivCamIcon.setImageResource(R.drawable.ic_camera_off);
            ivCamIcon.setBackgroundResource(R.drawable.bg_control_circle_active);
            tvCamLabel.setText("Cam off");
        }
    }

    @Override
    public void onParticipantsChanged() {
        updateControls();
    }

    @Override
    public void onSessionDisconnected(String reason) {
        finish();
    }
}
