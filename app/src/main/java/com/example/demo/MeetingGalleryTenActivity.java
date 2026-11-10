package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

public class MeetingGalleryTenActivity extends AppCompatActivity {

    private String meetingCode = "K7MPQX";
    private boolean isHost = true;
    private boolean isMicOn = true;
    private boolean isCamOn = true;
    private int currentPage = 1;

    private TextView tvMeetingCode;
    private TextView tvGalleryTitle;
    private TextView tvGallerySubtitle;
    private TextView tvPageIndicator;
    private View btnPrevPage;
    private View btnNextPage;
    private ImageView ivPrevIcon;
    private ImageView ivNextIcon;
    private LinearLayout pageOneContainer;
    private LinearLayout pageTwoContainer;
    private LinearLayout camerasOffContainer;
    private LinearLayout layoutPaginationBar;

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
        setContentView(R.layout.activity_meeting_gallery_ten);

        if (getIntent() != null) {
            String code = getIntent().getStringExtra(MeetingRoomActivity.EXTRA_MEETING_CODE);
            if (code != null && !code.isEmpty()) {
                meetingCode = code;
            }
            isHost = getIntent().getBooleanExtra(MeetingRoomActivity.EXTRA_IS_HOST, true);
        }

        initViews();
        setupEvents();
        updateViewMode();
    }

    private void initViews() {
        tvMeetingCode = findViewById(R.id.tvMeetingCode);
        if (tvMeetingCode != null) {
            tvMeetingCode.setText(meetingCode);
        }

        tvGalleryTitle = findViewById(R.id.tvGalleryTitle);
        tvGallerySubtitle = findViewById(R.id.tvGallerySubtitle);
        tvPageIndicator = findViewById(R.id.tvPageIndicator);
        btnPrevPage = findViewById(R.id.btnPrevPage);
        btnNextPage = findViewById(R.id.btnNextPage);
        ivPrevIcon = findViewById(R.id.ivPrevIcon);
        ivNextIcon = findViewById(R.id.ivNextIcon);

        pageOneContainer = findViewById(R.id.pageOneContainer);
        pageTwoContainer = findViewById(R.id.pageTwoContainer);
        camerasOffContainer = findViewById(R.id.camerasOffContainer);
        layoutPaginationBar = findViewById(R.id.layoutPaginationBar);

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

        View btnInfo = findViewById(R.id.btnMeetingInfo);
        if (btnInfo != null) {
            btnInfo.setOnClickListener(v ->
                    MeetingDialogs.showMeetingInfoDialog(this, meetingCode, 10)
            );
        }

        View btnParts = findViewById(R.id.btnParticipantsChip);
        if (btnParts != null) {
            btnParts.setOnClickListener(v ->
                    MeetingDialogs.showParticipantsDialog(this, meetingCode, isHost ? "Host" : "Linh", 10, isMicOn, isCamOn)
            );
        }

        // Setup tile click to focus
        View tileMaya = findViewById(R.id.tileMaya);
        if (tileMaya != null) {
            tileMaya.setOnClickListener(v -> openFocusedActivity("Maya Chen"));
        }
        View tileAlex = findViewById(R.id.tileAlex);
        if (tileAlex != null) {
            tileAlex.setOnClickListener(v -> openFocusedActivity("Alex Morgan"));
        }
    }

    private void openFocusedActivity(String speakerName) {
        Intent intent = new Intent(this, MeetingFocusedActivity.class);
        intent.putExtra(MeetingRoomActivity.EXTRA_MEETING_CODE, meetingCode);
        intent.putExtra(MeetingRoomActivity.EXTRA_IS_HOST, isHost);
        startActivity(intent);
    }

    private void setupEvents() {
        if (btnPrevPage != null) {
            btnPrevPage.setOnClickListener(v -> {
                if (currentPage > 1) {
                    currentPage--;
                    updateViewMode();
                }
            });
        }

        if (btnNextPage != null) {
            btnNextPage.setOnClickListener(v -> {
                if (currentPage < 2) {
                    currentPage++;
                    updateViewMode();
                }
            });
        }

        if (btnToggleMic != null) {
            btnToggleMic.setOnClickListener(v -> {
                isMicOn = !isMicOn;
                if (isMicOn) {
                    ivMicIcon.setImageResource(R.drawable.ic_mic);
                    tvMicLabel.setText("Mic on");
                } else {
                    ivMicIcon.setImageResource(R.drawable.ic_mic_off);
                    tvMicLabel.setText("Mic off");
                }
            });
        }

        if (btnToggleCam != null) {
            btnToggleCam.setOnClickListener(v -> {
                isCamOn = !isCamOn;
                updateViewMode();
            });
        }

        if (btnPresent != null) {
            btnPresent.setOnClickListener(v ->
                    MeetingDialogs.showScreenShareConsentDialog(this, meetingCode, isHost)
            );
        }

        if (btnChat != null) {
            btnChat.setOnClickListener(v ->
                    MeetingDialogs.showChatDialog(this)
            );
        }

        if (btnMore != null) {
            btnMore.setOnClickListener(v ->
                    MeetingDialogs.showMoreDialog(this, isHost)
            );
        }

        if (btnLeave != null) {
            btnLeave.setOnClickListener(v -> {
                if (isHost) {
                    MeetingDialogs.showHostLeaveOrEndDialog(this, meetingCode, "Host");
                } else {
                    MeetingDialogs.showGuestLeaveDialog(this, meetingCode, "Linh");
                }
            });
        }
    }

    private void updateViewMode() {
        if (isCamOn) {
            // Cam ON mode:
            // 2 pages: Page 1 has 6 people, Page 2 has 4 people.
            // Pagination bar visible.
            if (camerasOffContainer != null) camerasOffContainer.setVisibility(View.GONE);
            if (layoutPaginationBar != null) layoutPaginationBar.setVisibility(View.VISIBLE);
            if (tvGalleryTitle != null) tvGalleryTitle.setText("Gallery");
            if (tvGallerySubtitle != null) {
                tvGallerySubtitle.setText("10 people · swipe or use the page controls");
            }
            if (tvCamLabel != null) tvCamLabel.setText("Cam on");
            if (ivCamIcon != null) ivCamIcon.setImageResource(R.drawable.ic_camera);

            if (currentPage == 1) {
                if (pageOneContainer != null) pageOneContainer.setVisibility(View.VISIBLE);
                if (pageTwoContainer != null) pageTwoContainer.setVisibility(View.GONE);
                if (tvPageIndicator != null) tvPageIndicator.setText("1 / 2");
                if (ivPrevIcon != null) {
                    ivPrevIcon.setColorFilter(ContextCompat.getColor(this, R.color.dark_muted));
                }
                if (ivNextIcon != null) {
                    ivNextIcon.setColorFilter(ContextCompat.getColor(this, android.R.color.white));
                }
            } else {
                if (pageOneContainer != null) pageOneContainer.setVisibility(View.GONE);
                if (pageTwoContainer != null) pageTwoContainer.setVisibility(View.VISIBLE);
                if (tvPageIndicator != null) tvPageIndicator.setText("2 / 2");
                if (ivPrevIcon != null) {
                    ivPrevIcon.setColorFilter(ContextCompat.getColor(this, android.R.color.white));
                }
                if (ivNextIcon != null) {
                    ivNextIcon.setColorFilter(ContextCompat.getColor(this, R.color.dark_muted));
                }
            }
        } else {
            // Cam OFF mode:
            // All 10 people fit on 1 single screen (2x5 compact tiles).
            // Pagination bar is hidden.
            if (pageOneContainer != null) pageOneContainer.setVisibility(View.GONE);
            if (pageTwoContainer != null) pageTwoContainer.setVisibility(View.GONE);
            if (layoutPaginationBar != null) layoutPaginationBar.setVisibility(View.GONE);
            if (camerasOffContainer != null) camerasOffContainer.setVisibility(View.VISIBLE);

            if (tvGalleryTitle != null) tvGalleryTitle.setText("Everyone in the meeting");
            if (tvGallerySubtitle != null) tvGallerySubtitle.setText("Tap a person to focus their tile");
            if (tvCamLabel != null) tvCamLabel.setText("Cam off");
            if (ivCamIcon != null) ivCamIcon.setImageResource(R.drawable.ic_camera_off);
        }
    }
}
