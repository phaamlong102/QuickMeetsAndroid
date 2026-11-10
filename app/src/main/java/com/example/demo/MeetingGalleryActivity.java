package com.example.demo;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class MeetingGalleryActivity extends AppCompatActivity {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_IS_HOST = "extra_is_host";
    public static final String EXTRA_INITIAL_MIC_ON = "extra_initial_mic_on";
    public static final String EXTRA_INITIAL_CAM_ON = "extra_initial_cam_on";

    private String meetingCode = "K7MPQX";
    private String userName = "Linh";
    private boolean isHost = true;
    private boolean isMicOn = true;
    private boolean isCamOn = true;
    private int currentPage = 1;

    // Header views
    private TextView tvMeetingCode;
    private View btnParticipantsChip;
    private TextView tvParticipantsBadgeCount;
    private TextView tvDuration;
    private View layoutRecIndicator;
    private TextView tvRecText;

    private TextView tvGalleryTitle;
    private TextView tvGallerySubtitle;

    // Footer views (Single page info vs Centered Pagination Bar)
    private TextView tvGalleryBottomInfo;
    private LinearLayout layoutPaginationBar;
    private View btnPrevPage;
    private View btnNextPage;
    private ImageView ivPrevIcon;
    private ImageView ivNextIcon;
    private TextView tvPageIndicator;

    // RecyclerView Grid
    private RecyclerView rvParticipantsGrid;
    private ParticipantGridAdapter adapter;
    private final List<ParticipantGridAdapter.ParticipantItem> currentParticipants = new ArrayList<>();
    private final List<ParticipantGridAdapter.ParticipantItem> displayedParticipants = new ArrayList<>();

    // Bottom Toolbar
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
        androidx.activity.EdgeToEdge.enable(this);

        // Dark theme status bar
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        setContentView(R.layout.activity_meeting_gallery);

        // Handle insets so bottom toolbar and chat input lift above IME
        View root = findViewById(R.id.meeting_gallery_root);
        if (root != null) {
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                androidx.core.graphics.Insets imeInsets =
                        insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime());
                androidx.core.graphics.Insets systemBarInsets =
                        insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());

                int bottomPadding = Math.max(imeInsets.bottom, systemBarInsets.bottom);
                v.setPadding(systemBarInsets.left, systemBarInsets.top, systemBarInsets.right, bottomPadding);
                return insets;
            });
        }

        // Read intent extras
        if (getIntent() != null) {
            String code = getIntent().getStringExtra(EXTRA_MEETING_CODE);
            if (code != null && !code.isEmpty()) meetingCode = code;

            String name = getIntent().getStringExtra(EXTRA_USER_NAME);
            if (name != null && !name.isEmpty()) userName = name;

            isHost = getIntent().getBooleanExtra(EXTRA_IS_HOST, true);
            isMicOn = getIntent().getBooleanExtra(EXTRA_INITIAL_MIC_ON, true);
            isCamOn = getIntent().getBooleanExtra(EXTRA_INITIAL_CAM_ON, true);
        }

        initViews();
        setupRecyclerView();
        setupPaginationEvents();
        setupToolbarEvents();

        // ==========================================
        // [TEST ONLY - XÓA TOÀN BỘ KHỐI NÀY KHI NỐI BACKEND]
        // ==========================================
        setupDebugMockParticipants();
        // ==========================================
        // [END TEST ONLY]
        // ==========================================
    }

    private void initViews() {
        tvMeetingCode = findViewById(R.id.tv_meeting_code);
        if (tvMeetingCode != null) tvMeetingCode.setText(meetingCode);

        btnParticipantsChip = findViewById(R.id.btn_participants_chip);
        tvParticipantsBadgeCount = findViewById(R.id.tv_participants_badge_count);
        tvDuration = findViewById(R.id.tv_duration);
        layoutRecIndicator = findViewById(R.id.layout_rec_indicator);
        tvRecText = findViewById(R.id.tv_rec_text);

        tvGalleryTitle = findViewById(R.id.tv_gallery_title);
        tvGallerySubtitle = findViewById(R.id.tv_gallery_subtitle);

        tvGalleryBottomInfo = findViewById(R.id.tv_gallery_bottom_info);
        layoutPaginationBar = findViewById(R.id.layout_pagination_bar);
        btnPrevPage = findViewById(R.id.btn_prev_page);
        btnNextPage = findViewById(R.id.btn_next_page);
        ivPrevIcon = findViewById(R.id.iv_prev_icon);
        ivNextIcon = findViewById(R.id.iv_next_icon);
        tvPageIndicator = findViewById(R.id.tv_page_indicator);

        rvParticipantsGrid = findViewById(R.id.rv_participants_grid);

        btnToggleMic = findViewById(R.id.btn_toggle_mic);
        ivMicIcon = findViewById(R.id.iv_mic_icon);
        tvMicLabel = findViewById(R.id.tv_mic_label);

        btnToggleCam = findViewById(R.id.btn_toggle_cam);
        ivCamIcon = findViewById(R.id.iv_cam_icon);
        tvCamLabel = findViewById(R.id.tv_cam_label);

        btnPresent = findViewById(R.id.btn_present);
        btnChat = findViewById(R.id.btn_chat);
        btnMore = findViewById(R.id.btn_more);
        btnLeave = findViewById(R.id.btn_leave);

        // Initial toolbar states
        if (ivCamIcon != null && tvCamLabel != null) {
            ivCamIcon.setImageResource(isCamOn ? R.drawable.ic_camera : R.drawable.ic_camera_off);
            tvCamLabel.setText(isCamOn ? "Cam on" : "Cam off");
            ivCamIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, isCamOn ? R.color.primary : R.color.dark_muted)));
        }
        if (ivMicIcon != null && tvMicLabel != null) {
            ivMicIcon.setImageResource(isMicOn ? R.drawable.ic_mic : R.drawable.ic_mic_off);
            tvMicLabel.setText(isMicOn ? "Mic on" : "Mic off");
            ivMicIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, isMicOn ? R.color.primary : R.color.dark_muted)));
        }

        // Header info click -> meeting info dialog
        View layoutInfo = findViewById(R.id.layout_meeting_code_info);
        if (layoutInfo != null) {
            layoutInfo.setOnClickListener(v ->
                    MeetingDialogs.showMeetingInfoDialog(this, meetingCode, currentParticipants.size())
            );
        }
    }

    private void setupRecyclerView() {
        adapter = new ParticipantGridAdapter(this);
        adapter.setOnParticipantClickListener(item -> {
            Intent intent = new Intent(this, MeetingFocusedActivity.class);
            intent.putExtra(MeetingRoomActivity.EXTRA_MEETING_CODE, meetingCode);
            intent.putExtra(MeetingRoomActivity.EXTRA_IS_HOST, isHost);
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_NAME, item.name);
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_CAM_ON, item.isCamOn);
            startActivity(intent);
        });

        GridLayoutManager layoutManager = new GridLayoutManager(this, 2);
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                int total = displayedParticipants.size();
                if (total == 1) {
                    return 2; // 1 person takes full span
                }
                if (total % 2 != 0 && position == total - 1) {
                    return 2; // Odd last item takes 2 columns to center horizontally
                }
                return 1; // Normal 2 columns
            }
        });
        rvParticipantsGrid.setLayoutManager(layoutManager);
        rvParticipantsGrid.setAdapter(adapter);

        // ItemDecoration for spacing
        final int gap = dpToPx(8);
        rvParticipantsGrid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                                       @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int position = parent.getChildAdapterPosition(view);
                int total = displayedParticipants.size();

                if (total <= 1) {
                    outRect.left = 0;
                    outRect.right = 0;
                    outRect.top = 0;
                    outRect.bottom = 0;
                } else if (total % 2 != 0 && position == total - 1) {
                    outRect.left = 0;
                    outRect.right = 0;
                    outRect.top = gap;
                    outRect.bottom = 0;
                } else {
                    int col = position % 2;
                    if (col == 0) {
                        outRect.left = 0;
                        outRect.right = gap / 2;
                    } else {
                        outRect.left = gap / 2;
                        outRect.right = 0;
                    }
                    if (position >= 2) {
                        outRect.top = gap;
                    } else {
                        outRect.top = 0;
                    }
                }
            }
        });
    }

    private void setupPaginationEvents() {
        if (btnPrevPage != null) {
            btnPrevPage.setOnClickListener(v -> {
                if (currentPage > 1) {
                    currentPage--;
                    updateDisplayPage();
                }
            });
        }

        if (btnNextPage != null) {
            btnNextPage.setOnClickListener(v -> {
                if (currentPage < 2) {
                    currentPage++;
                    updateDisplayPage();
                }
            });
        }
    }

    private void updateDisplayPage() {
        int total = currentParticipants.size();
        // Camera ON mode: maximum 6 people per page (splits into 2 pages when > 6 people)
        // Camera OFF mode: all 10 people fit on 1 single screen without pagination
        boolean needsPagination = isCamOn && (total > 6);

        if (needsPagination) {
            if (layoutPaginationBar != null) layoutPaginationBar.setVisibility(View.VISIBLE);
            if (tvGalleryBottomInfo != null) tvGalleryBottomInfo.setVisibility(View.GONE);
            if (tvGalleryTitle != null) tvGalleryTitle.setText("Gallery");
            if (tvGallerySubtitle != null) {
                tvGallerySubtitle.setText(total + " people · swipe or use the page controls");
            }

            if (currentPage < 1) currentPage = 1;
            if (currentPage > 2) currentPage = 2;

            if (tvPageIndicator != null) {
                tvPageIndicator.setText(currentPage + " / 2");
            }

            if (ivPrevIcon != null) {
                ivPrevIcon.setImageTintList(ColorStateList.valueOf(
                        ContextCompat.getColor(this, currentPage == 1 ? R.color.dark_muted : android.R.color.white)));
            }
            if (ivNextIcon != null) {
                ivNextIcon.setImageTintList(ColorStateList.valueOf(
                        ContextCompat.getColor(this, currentPage == 2 ? R.color.dark_muted : android.R.color.white)));
            }

            displayedParticipants.clear();
            if (currentPage == 1) {
                // Page 1: Maximum 6 people
                for (int i = 0; i < Math.min(6, total); i++) {
                    displayedParticipants.add(currentParticipants.get(i));
                }
            } else {
                // Page 2: Remaining people (e.g. 4 people if 10 total)
                for (int i = 6; i < total; i++) {
                    displayedParticipants.add(currentParticipants.get(i));
                }
            }
        } else {
            // Single page: count <= 6, OR isCamOn == false (all 10 people fit on 1 screen)
            currentPage = 1;
            if (layoutPaginationBar != null) layoutPaginationBar.setVisibility(View.GONE);
            if (tvGalleryBottomInfo != null) tvGalleryBottomInfo.setVisibility(View.VISIBLE);

            if (!isCamOn) {
                if (tvGalleryTitle != null) tvGalleryTitle.setText("Everyone in the meeting");
                if (tvGallerySubtitle != null) tvGallerySubtitle.setText("Tap a person to focus their tile");
                if (tvGalleryBottomInfo != null) tvGalleryBottomInfo.setText("Tap a person to focus their tile");
            } else {
                if (tvGalleryTitle != null) tvGalleryTitle.setText("Gallery");
                if (total == 1) {
                    if (tvGallerySubtitle != null) tvGallerySubtitle.setText("1 person · cameras on");
                    if (tvGalleryBottomInfo != null) tvGalleryBottomInfo.setText("1 person · all participants on this page");
                } else {
                    if (tvGallerySubtitle != null) tvGallerySubtitle.setText(total + " people · cameras on");
                    if (tvGalleryBottomInfo != null) tvGalleryBottomInfo.setText(total + " people · all participants on this page");
                }
            }

            displayedParticipants.clear();
            displayedParticipants.addAll(currentParticipants);
        }

        if (tvParticipantsBadgeCount != null) {
            tvParticipantsBadgeCount.setText(String.valueOf(total));
        }

        refreshGridDimensionsAndNotify();
    }

    private void refreshGridDimensionsAndNotify() {
        rvParticipantsGrid.post(() -> {
            int w = rvParticipantsGrid.getWidth();
            int h = rvParticipantsGrid.getHeight();
            adapter.updateData(displayedParticipants, w, h);
        });
    }

    private void setupToolbarEvents() {
        btnToggleMic.setOnClickListener(v -> {
            isMicOn = !isMicOn;
            if (isMicOn) {
                ivMicIcon.setImageResource(R.drawable.ic_mic);
                tvMicLabel.setText("Mic on");
                ivMicIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary)));
            } else {
                ivMicIcon.setImageResource(R.drawable.ic_mic_off);
                tvMicLabel.setText("Mic off");
                ivMicIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.dark_muted)));
            }
            if (!currentParticipants.isEmpty()) {
                currentParticipants.get(0).isMicOn = isMicOn;
            }
            if (!fullMockList.isEmpty()) {
                fullMockList.get(0).isMicOn = isMicOn;
            }
            updateDisplayPage();
            Toast.makeText(this, isMicOn ? "Microphone active" : "Microphone muted", Toast.LENGTH_SHORT).show();
        });

        btnToggleCam.setOnClickListener(v -> {
            isCamOn = !isCamOn;
            if (isCamOn) {
                ivCamIcon.setImageResource(R.drawable.ic_camera);
                tvCamLabel.setText("Cam on");
                ivCamIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary)));
            } else {
                ivCamIcon.setImageResource(R.drawable.ic_camera_off);
                tvCamLabel.setText("Cam off");
                ivCamIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.dark_muted)));
            }
            if (!currentParticipants.isEmpty()) {
                currentParticipants.get(0).isCamOn = isCamOn;
            }
            if (!fullMockList.isEmpty()) {
                fullMockList.get(0).isCamOn = isCamOn;
            }
            if (tvGallerySubtitle != null) {
                tvGallerySubtitle.setText(currentParticipants.size() + " people · " + (isCamOn ? "cameras on" : "camera off"));
            }
            currentPage = 1;
            updateDisplayPage();
            Toast.makeText(this, isCamOn ? "Camera on" : "Camera off", Toast.LENGTH_SHORT).show();
        });

        btnPresent.setOnClickListener(v ->
                MeetingDialogs.showScreenShareConsentDialog(this, meetingCode, isHost)
        );

        btnChat.setOnClickListener(v -> toggleFullChatView(true));
        setupFullChatView();

        btnMore.setOnClickListener(v ->
                MeetingDialogs.showMoreDialog(this, isHost)
        );

        btnLeave.setOnClickListener(v -> {
            if (isHost) {
                MeetingDialogs.showHostLeaveOrEndDialog(this, meetingCode, userName);
            } else {
                MeetingDialogs.showGuestLeaveDialog(this, meetingCode, userName);
            }
        });
    }

    private View layoutInmeetingChatView;
    private View layoutGalleryHeader;
    private View layoutRvGridContainer;
    private EditText etFullChatInput;
    private LinearLayout layoutFullChatMessagesContainer;
    private androidx.core.widget.NestedScrollView scrollFullChatMessages;

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view == null && etFullChatInput != null) {
            view = etFullChatInput;
        }
        if (view != null) {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
            view.clearFocus();
        }
    }

    private void toggleFullChatView(boolean show) {
        if (layoutInmeetingChatView == null) {
            layoutInmeetingChatView = findViewById(R.id.layout_inmeeting_chat_view);
        }
        if (layoutGalleryHeader == null) {
            layoutGalleryHeader = findViewById(R.id.layout_gallery_header);
        }

        if (show) {
            if (layoutGalleryHeader != null) layoutGalleryHeader.setVisibility(View.GONE);
            if (rvParticipantsGrid != null) rvParticipantsGrid.setVisibility(View.GONE);
            if (layoutPaginationBar != null) layoutPaginationBar.setVisibility(View.GONE);
            if (tvGalleryBottomInfo != null) tvGalleryBottomInfo.setVisibility(View.GONE);
            if (layoutInmeetingChatView != null) layoutInmeetingChatView.setVisibility(View.VISIBLE);
        } else {
            hideKeyboard();
            if (layoutInmeetingChatView != null) layoutInmeetingChatView.setVisibility(View.GONE);
            if (layoutGalleryHeader != null) layoutGalleryHeader.setVisibility(View.VISIBLE);
            if (rvParticipantsGrid != null) rvParticipantsGrid.setVisibility(View.VISIBLE);
            updateDisplayPage();
        }
    }

    private void setupFullChatView() {
        layoutInmeetingChatView = findViewById(R.id.layout_inmeeting_chat_view);
        layoutGalleryHeader = findViewById(R.id.layout_gallery_header);
        etFullChatInput = findViewById(R.id.et_full_chat_input);
        layoutFullChatMessagesContainer = findViewById(R.id.layout_full_chat_messages_container);
        scrollFullChatMessages = findViewById(R.id.scroll_full_chat_messages);

        if (etFullChatInput != null) {
            etFullChatInput.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(etFullChatInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            });
            etFullChatInput.setOnClickListener(v -> {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etFullChatInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }

        View closeBtn = findViewById(R.id.btn_close_full_chat);
        if (closeBtn != null) {
            closeBtn.setOnClickListener(v -> toggleFullChatView(false));
        }

        View downloadBtn = findViewById(R.id.btn_full_chat_download_file);
        if (downloadBtn != null) {
            downloadBtn.setOnClickListener(v ->
                    Toast.makeText(this, "Downloading Project brief.pdf (3.2 MB)...", Toast.LENGTH_SHORT).show()
            );
        }

        View attachBtn = findViewById(R.id.btn_full_chat_attach);
        if (attachBtn != null) {
            attachBtn.setOnClickListener(v ->
                    Toast.makeText(this, "File attachment opened", Toast.LENGTH_SHORT).show()
            );
        }

        View sendBtn = findViewById(R.id.btn_full_chat_send);
        if (sendBtn != null) {
            sendBtn.setOnClickListener(v -> {
                String text = etFullChatInput != null && etFullChatInput.getText() != null
                        ? etFullChatInput.getText().toString().trim() : "";
                if (!text.isEmpty()) {
                    LinearLayout wrapper = new LinearLayout(this);
                    wrapper.setOrientation(LinearLayout.VERTICAL);
                    wrapper.setGravity(Gravity.END);
                    LinearLayout.LayoutParams wrapParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    wrapParams.bottomMargin = dpToPx(16);
                    wrapper.setLayoutParams(wrapParams);

                    TextView tvHeader = new TextView(this);
                    tvHeader.setText("You · Just now");
                    tvHeader.setTextColor(ContextCompat.getColor(this, R.color.dark_muted));
                    tvHeader.setTextSize(11);
                    wrapper.addView(tvHeader);

                    TextView newMsg = new TextView(this);
                    newMsg.setText(text);
                    newMsg.setTextColor(Color.WHITE);
                    newMsg.setTextSize(14);
                    newMsg.setPadding(dpToPx(18), dpToPx(14), dpToPx(18), dpToPx(14));
                    newMsg.setBackgroundResource(R.drawable.bg_chat_bubble_you);

                    LinearLayout.LayoutParams msgParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    msgParams.topMargin = dpToPx(6);
                    newMsg.setLayoutParams(msgParams);

                    wrapper.addView(newMsg);
                    if (layoutFullChatMessagesContainer != null) {
                        layoutFullChatMessagesContainer.addView(wrapper);
                        if (scrollFullChatMessages != null) {
                            scrollFullChatMessages.post(() -> scrollFullChatMessages.fullScroll(View.FOCUS_DOWN));
                        }
                    }
                    if (etFullChatInput != null) etFullChatInput.setText("");
                    hideKeyboard();
                }
            });
        }
    }

    // ==========================================
    // [TEST ONLY - XÓA TOÀN BỘ KHỐI NÀY KHI NỐI BACKEND]
    // ==========================================
    private int currentTestCount = 4;
    private final List<ParticipantGridAdapter.ParticipantItem> fullMockList = new ArrayList<>();

    private void setupDebugMockParticipants() {
        fullMockList.clear();
        String youName = (userName != null && !userName.isEmpty()) ? userName : "Linh Nguyen";
        String youInitials = youName.length() >= 2 ? youName.substring(0, 2).toUpperCase() : "LN";

        // 10 Mock participants with distinct names, roles, avatars and colors matching Figma
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p1", "You (" + youName + ")", youInitials, isHost, false, isMicOn, isCamOn,
                R.drawable.ic_avatar_you, Color.parseColor("#1A2035")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p2", "Maya Chen", "MC", !isHost, true, true, true,
                R.drawable.ic_avatar_maya, Color.parseColor("#1D2A2E")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p3", "Alex Morgan", "AM", false, false, false, true,
                R.drawable.ic_avatar_alex, Color.parseColor("#2D2338")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p4", "Priya Shah", "PS", false, false, false, true,
                R.drawable.ic_avatar_priya, Color.parseColor("#202D24")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p5", "Daniel Kim", "DK", false, false, false, true,
                R.drawable.ic_avatar_daniel, Color.parseColor("#342028")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p6", "Sofia Garcia", "SG", false, false, false, true,
                R.drawable.ic_avatar_sofia, Color.parseColor("#202737")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p7", "Noah Williams", "NW", false, false, false, true,
                R.drawable.ic_avatar_noah, Color.parseColor("#322720")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p8", "Aisha Patel", "AP", false, false, false, true,
                R.drawable.ic_avatar_aisha, Color.parseColor("#1C2A30")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p9", "Leo Martin", "LM", false, false, false, true,
                R.drawable.ic_avatar_leo, Color.parseColor("#2E1E34")));
        fullMockList.add(new ParticipantGridAdapter.ParticipantItem(
                "p10", "Emma Wilson", "EW", false, false, false, true,
                R.drawable.ic_avatar_emma, Color.parseColor("#20233B")));

        // Default: 4 people (matching Figma 02 · Gallery · 4 people)
        currentTestCount = 4;
        currentParticipants.clear();
        for (int i = 0; i < currentTestCount; i++) {
            currentParticipants.add(fullMockList.get(i));
        }

        if (tvParticipantsBadgeCount != null) {
            tvParticipantsBadgeCount.setText(String.valueOf(currentTestCount));
        }
        if (tvGallerySubtitle != null) {
            tvGallerySubtitle.setText(currentTestCount + " people · " + (isCamOn ? "cameras on" : "camera off"));
        }

        updateDisplayPage();

        // Click on the Header Participants Badge to open Participants Dialog with real-time sync
        if (btnParticipantsChip != null) {
            btnParticipantsChip.setOnClickListener(v -> {
                MeetingDialogs.showParticipantsDialog(this, meetingCode, youName, currentTestCount, isMicOn, isCamOn, isHost,
                        new MeetingDialogs.OnParticipantStateChangeListener() {
                            @Override
                            public void onCountChanged(int newCount) {
                                currentTestCount = newCount;
                                currentParticipants.clear();
                                for (int i = 0; i < currentTestCount; i++) {
                                    ParticipantGridAdapter.ParticipantItem item = fullMockList.get(i);
                                    if (i == 0) {
                                        item.isCamOn = isCamOn;
                                        item.isMicOn = isMicOn;
                                    }
                                    currentParticipants.add(item);
                                }

                                if (tvParticipantsBadgeCount != null) {
                                    tvParticipantsBadgeCount.setText(String.valueOf(currentTestCount));
                                }
                                if (tvGallerySubtitle != null) {
                                    tvGallerySubtitle.setText(currentTestCount + " people · " + (isCamOn ? "cameras on" : "camera off"));
                                }

                                currentPage = 1;
                                updateDisplayPage();
                            }

                            @Override
                            public void onParticipantMediaChanged(int index, boolean participantMicOn, boolean participantCamOn) {
                                if (index >= 0 && index < fullMockList.size()) {
                                    fullMockList.get(index).isMicOn = participantMicOn;
                                    fullMockList.get(index).isCamOn = participantCamOn;
                                }
                                if (index >= 0 && index < currentParticipants.size()) {
                                    currentParticipants.get(index).isMicOn = participantMicOn;
                                    currentParticipants.get(index).isCamOn = participantCamOn;
                                }
                                // If the Host modified their own status via dialog
                                if (index == 0) {
                                    isMicOn = participantMicOn;
                                    isCamOn = participantCamOn;
                                    if (ivMicIcon != null && tvMicLabel != null) {
                                        ivMicIcon.setImageResource(isMicOn ? R.drawable.ic_mic : R.drawable.ic_mic_off);
                                        tvMicLabel.setText(isMicOn ? "Mic on" : "Mic off");
                                        ivMicIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(MeetingGalleryActivity.this, isMicOn ? R.color.primary : R.color.dark_muted)));
                                    }
                                    if (ivCamIcon != null && tvCamLabel != null) {
                                        ivCamIcon.setImageResource(isCamOn ? R.drawable.ic_camera : R.drawable.ic_camera_off);
                                        tvCamLabel.setText(isCamOn ? "Cam on" : "Cam off");
                                        ivCamIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(MeetingGalleryActivity.this, isCamOn ? R.color.primary : R.color.dark_muted)));
                                    }
                                }
                                updateDisplayPage();
                            }
                        });
            });
        }
    }
    // ==========================================
    // [END TEST ONLY]
    // ==========================================

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }
}
