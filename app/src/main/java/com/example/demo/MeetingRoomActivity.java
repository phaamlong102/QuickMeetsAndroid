package com.example.demo;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.demo.model.FileMeta;
import com.example.demo.model.MediaState;
import com.example.demo.model.PeerInfo;
import com.example.demo.model.ShareState;
import com.example.demo.network.ApiClient;
import com.example.demo.session.MeetingSessionManager;
import com.example.demo.webrtc.WebRtcManager;

import org.webrtc.EglBase;
import org.webrtc.RendererCommon;
import org.webrtc.SurfaceViewRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Primary meeting room screen (equal-peer model, replaces MeetingGalleryActivity):
 * - When alone (1 participant): shows the 1-person video tile + Invite card (Copy/Share).
 * - When 2+ participants: switches to live WebRTC RecyclerView grid.
 * - When anyone is sharing screen: shows spotlight card with live screen stream.
 */
public class MeetingRoomActivity extends AppCompatActivity implements MeetingSessionManager.SessionListener {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_SHOW_INVITE_DIALOG = "extra_show_invite_dialog";
    public static final String EXTRA_INITIAL_CAMERA_ON = "extra_initial_camera_on";
    public static final String EXTRA_INITIAL_MIC_MUTED = "extra_initial_mic_muted";

    private static final int[] TILE_COLORS = {
            Color.parseColor("#1A2035"),
            Color.parseColor("#1D2A2E"),
            Color.parseColor("#2D2338"),
            Color.parseColor("#202D24"),
            Color.parseColor("#342028"),
            Color.parseColor("#202737"),
            Color.parseColor("#322720"),
            Color.parseColor("#1C2A30"),
            Color.parseColor("#2E1E34"),
            Color.parseColor("#20233B")
    };

    private MeetingSessionManager session;
    private String meetingCode = "";
    private String userName = "Guest";
    private Dialog connectionLostDialog;

    private TextView tvMeetingCode;
    private TextView tvParticipantsCount;
    private TextView tvDuration;
    private TextView tvScreenTitle;
    private TextView tvScreenSub;

    // 1-person views
    private View cardVideoTile;
    private SurfaceViewRenderer localVideoRenderer;
    private boolean localRendererInitialized = false;
    private ImageView ivMeetingAvatar;
    private View layoutMeetingCameraOff;
    private TextView tvAvatarInitialsMeeting;
    private TextView tvUserNameTile;
    private ImageView ivTileMicStatus;
    private View layoutInviteCard;

    // Screen share spotlight views
    private View cardScreenShareSpotlight;
    private SurfaceViewRenderer remoteScreenRenderer;
    private boolean screenRendererInitialized = false;
    private String boundScreenOwnerId = null;
    private TextView tvScreenShareLabel;
    private View btnStopShareInline;

    // Multi-peer grid
    private RecyclerView rvParticipants;
    private ParticipantGridAdapter gridAdapter;
    private final List<ParticipantGridAdapter.ParticipantItem> gridItems = new ArrayList<>();

    // Toolbar views
    private View frameMicBg;
    private ImageView ivToolbarMic;
    private TextView tvToolbarMic;
    private View frameCamBg;
    private ImageView ivToolbarCam;
    private TextView tvToolbarCam;
    private View framePresentBg;
    private TextView tvToolbarPresent;
    private TextView tvChatUnreadBadge;

    // Timer
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            updateTimerText();
            timerHandler.postDelayed(this, 1000L);
        }
    };

    // File picker for chat attachments
    private final ActivityResultLauncher<String[]> filePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    uploadSelectedFile(uri);
                }
            });

    // MediaProjection consent launcher for screen sharing
    private final ActivityResultLauncher<Intent> screenCaptureLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    session.startScreenShare(result.getData(), new MeetingSessionManager.SimpleCallback() {
                        @Override
                        public void onSuccess() {
                            Toast.makeText(MeetingRoomActivity.this, "Screen sharing started", Toast.LENGTH_SHORT).show();
                            refreshAllUi();
                        }

                        @Override
                        public void onError(String code, String message) {
                            Toast.makeText(MeetingRoomActivity.this, message, Toast.LENGTH_LONG).show();
                            refreshAllUi();
                        }
                    });
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        setContentView(R.layout.activity_meeting_room);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.meeting_room_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        session = MeetingSessionManager.getInstance();
        session.init(this);

        String codeExtra = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        String nameExtra = getIntent().getStringExtra(EXTRA_USER_NAME);
        meetingCode = session.getRoomId() != null ? session.getRoomId() : (codeExtra != null ? codeExtra : "");
        userName = !session.getDisplayName().isEmpty() ? session.getDisplayName() : (nameExtra != null ? nameExtra : "Guest");

        bindViews();
        setupGrid();
        setupEvents();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                MeetingDialogs.showLeaveDialog(MeetingRoomActivity.this, meetingCode, userName);
            }
        });

        boolean showDialog = getIntent().getBooleanExtra(EXTRA_SHOW_INVITE_DIALOG, false);
        if (showDialog && session.getTotalParticipantCount() == 1) {
            findViewById(R.id.meeting_room_root).post(this::showMeetingCreatedDialog);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        session.addListener(this);
        session.applyAudioSettings();
        refreshAllUi();
        timerHandler.post(timerRunnable);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (session != null && session.isInRoom()) {
            // Coming back from background / Settings: re-request audio focus, re-apply
            // MODE_IN_COMMUNICATION + selected output, and recover camera if the system closed it.
            session.applyAudioSettings();
            WebRtcManager rtc = session.getWebRtcManager();
            if (rtc != null && session.getSelfMediaState().cameraEnabled) {
                rtc.restartCameraCaptureIfNeeded();
            }
            refreshAllUi();
        }
    }

    @Override
    protected void onStop() {
        timerHandler.removeCallbacks(timerRunnable);
        session.removeListener(this);
        unbindLocalAndScreenRenderers();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        dismissConnectionLostDialog();
        unbindLocalAndScreenRenderers();
        if (localRendererInitialized && localVideoRenderer != null) {
            try { localVideoRenderer.release(); } catch (Exception ignored) {}
            localRendererInitialized = false;
        }
        if (screenRendererInitialized && remoteScreenRenderer != null) {
            try { remoteScreenRenderer.release(); } catch (Exception ignored) {}
            screenRendererInitialized = false;
        }
        super.onDestroy();
    }

    private void bindViews() {
        tvMeetingCode = findViewById(R.id.tv_meeting_code);
        tvParticipantsCount = findViewById(R.id.tv_participants_count);
        tvDuration = findViewById(R.id.tv_duration);
        tvScreenTitle = findViewById(R.id.tv_screen_title);
        tvScreenSub = findViewById(R.id.tv_screen_sub);

        cardVideoTile = findViewById(R.id.card_video_tile);
        localVideoRenderer = findViewById(R.id.local_video_renderer);
        ivMeetingAvatar = findViewById(R.id.iv_meeting_avatar);
        layoutMeetingCameraOff = findViewById(R.id.layout_meeting_camera_off);
        tvAvatarInitialsMeeting = findViewById(R.id.tv_avatar_initials_meeting);
        tvUserNameTile = findViewById(R.id.tv_user_name_tile);
        ivTileMicStatus = findViewById(R.id.iv_tile_mic_status);
        layoutInviteCard = findViewById(R.id.layout_invite_card);

        View tvBadgeHost = findViewById(R.id.tv_badge_host);
        if (tvBadgeHost != null) tvBadgeHost.setVisibility(View.GONE);
        View recIndicator = findViewById(R.id.layout_rec_indicator);
        if (recIndicator != null) recIndicator.setVisibility(View.GONE);

        cardScreenShareSpotlight = findViewById(R.id.card_screen_share_spotlight);
        remoteScreenRenderer = findViewById(R.id.remote_screen_renderer);
        tvScreenShareLabel = findViewById(R.id.tv_screen_share_label);
        btnStopShareInline = findViewById(R.id.btn_stop_share_inline);

        rvParticipants = findViewById(R.id.rv_room_participants);

        frameMicBg = findViewById(R.id.frame_mic_bg);
        ivToolbarMic = findViewById(R.id.iv_toolbar_mic);
        tvToolbarMic = findViewById(R.id.tv_toolbar_mic);
        frameCamBg = findViewById(R.id.frame_cam_bg);
        ivToolbarCam = findViewById(R.id.iv_toolbar_cam);
        tvToolbarCam = findViewById(R.id.tv_toolbar_cam);
        framePresentBg = findViewById(R.id.frame_present_bg);
        tvToolbarPresent = findViewById(R.id.tv_toolbar_present);
        tvChatUnreadBadge = findViewById(R.id.tv_chat_unread_badge);

        tvMeetingCode.setText(meetingCode);
        tvUserNameTile.setText("You (" + userName + ")");
        tvAvatarInitialsMeeting.setText(MeetingDialogs.getInitials(userName));
    }

    private void setupGrid() {
        gridAdapter = new ParticipantGridAdapter(this);
        gridAdapter.setOnParticipantClickListener(item -> {
            Intent intent = new Intent(this, MeetingFocusedActivity.class);
            intent.putExtra(MeetingFocusedActivity.EXTRA_MEETING_CODE, meetingCode);
            intent.putExtra(MeetingFocusedActivity.EXTRA_PEER_ID, item.id);
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_NAME, item.name);
            intent.putExtra(MeetingFocusedActivity.EXTRA_IS_SELF, item.isSelf);
            startActivity(intent);
        });

        GridLayoutManager layoutManager = new GridLayoutManager(this, 2);
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                int total = gridItems.size();
                if (total <= 1) return 2;
                if (total % 2 != 0 && position == total - 1) return 2;
                return 1;
            }
        });
        rvParticipants.setLayoutManager(layoutManager);
        rvParticipants.setAdapter(gridAdapter);

        final int gap = Math.round(8 * getResources().getDisplayMetrics().density);
        rvParticipants.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                                       @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int pos = parent.getChildAdapterPosition(view);
                int total = gridItems.size();
                if (total <= 1 || (total % 2 != 0 && pos == total - 1)) {
                    outRect.set(0, pos > 0 ? gap : 0, 0, 0);
                } else {
                    int col = pos % 2;
                    outRect.left = col == 0 ? 0 : gap / 2;
                    outRect.right = col == 0 ? gap / 2 : 0;
                    outRect.top = pos >= 2 ? gap : 0;
                    outRect.bottom = 0;
                }
            }
        });
    }

    private void setupEvents() {
        findViewById(R.id.btn_copy_code).setOnClickListener(v -> copyMeetingCode());
        findViewById(R.id.btn_share).setOnClickListener(v -> shareMeetingCode());
        findViewById(R.id.layout_meeting_code_info).setOnClickListener(v ->
                MeetingDialogs.showMeetingInfoDialog(this, meetingCode, session.getTotalParticipantCount()));
        findViewById(R.id.btn_participants).setOnClickListener(v ->
                MeetingDialogs.showParticipantsDialog(this));

        findViewById(R.id.toolbar_btn_mic).setOnClickListener(v -> {
            if (!session.getSelfMediaState().micAvailable) {
                Toast.makeText(this, "Microphone permission not granted", Toast.LENGTH_SHORT).show();
                return;
            }
            session.toggleMic();
            updateToolbarState();
        });

        findViewById(R.id.toolbar_btn_cam).setOnClickListener(v -> {
            if (!session.getSelfMediaState().cameraAvailable) {
                Toast.makeText(this, "Camera permission not granted", Toast.LENGTH_SHORT).show();
                return;
            }
            session.toggleCamera();
            refreshAllUi();
        });

        findViewById(R.id.toolbar_btn_present).setOnClickListener(v -> handlePresentClick());
        btnStopShareInline.setOnClickListener(v -> stopSharing());

        findViewById(R.id.toolbar_btn_chat).setOnClickListener(v ->
                MeetingDialogs.showChatDialog(this, () -> filePickerLauncher.launch(new String[]{"*/*"})));

        findViewById(R.id.toolbar_btn_more).setOnClickListener(v ->
                MeetingDialogs.showMoreDialog(this));

        findViewById(R.id.toolbar_btn_leave).setOnClickListener(v ->
                MeetingDialogs.showLeaveDialog(this, meetingCode, userName));

        // Tap single-person tile to open focused view
        cardVideoTile.setOnClickListener(v -> {
            Intent intent = new Intent(this, MeetingFocusedActivity.class);
            intent.putExtra(MeetingFocusedActivity.EXTRA_MEETING_CODE, meetingCode);
            intent.putExtra(MeetingFocusedActivity.EXTRA_PEER_ID, session.getSelfId());
            intent.putExtra(MeetingFocusedActivity.EXTRA_FOCUS_NAME, "You (" + userName + ")");
            intent.putExtra(MeetingFocusedActivity.EXTRA_IS_SELF, true);
            startActivity(intent);
        });
    }

    private void handlePresentClick() {
        if (session.isSelfSharing()) {
            stopSharing();
            return;
        }
        if (session.isOtherSharing()) {
            Toast.makeText(this, session.getSharerDisplayName() + " is currently sharing screen", Toast.LENGTH_SHORT).show();
            return;
        }
        MeetingDialogs.showScreenShareConsentDialog(this, () -> {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mpm != null) {
                screenCaptureLauncher.launch(mpm.createScreenCaptureIntent());
            }
        });
    }

    private void stopSharing() {
        session.stopScreenShare(new MeetingSessionManager.SimpleCallback() {
            @Override
            public void onSuccess() {
                Toast.makeText(MeetingRoomActivity.this, "Screen sharing stopped", Toast.LENGTH_SHORT).show();
                refreshAllUi();
            }

            @Override
            public void onError(String code, String message) {
                refreshAllUi();
            }
        });
    }

    private void uploadSelectedFile(Uri uri) {
        Toast.makeText(this, "Uploading file...", Toast.LENGTH_SHORT).show();
        session.uploadFile(this, uri, new ApiClient.ResultCallback<FileMeta>() {
            @Override
            public void onSuccess(FileMeta result) {
                Toast.makeText(MeetingRoomActivity.this, "Sent: " + result.name, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String code, String message) {
                Toast.makeText(MeetingRoomActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void refreshAllUi() {
        if (session.getRoomId() != null) {
            meetingCode = session.getRoomId();
            tvMeetingCode.setText(meetingCode);
        }
        int total = session.getTotalParticipantCount();
        if (tvParticipantsCount != null) {
            tvParticipantsCount.setText(String.valueOf(total));
        }

        updateToolbarState();
        updateUnreadBadge(session.getUnreadChatCount());
        updateScreenShareSpotlight();

        MediaState selfState = session.getSelfMediaState();
        if (total <= 1) {
            // Single-person MeetingRoom view (with Invite card)
            tvScreenTitle.setText("Your meeting is ready");
            tvScreenSub.setText("You can invite up to 9 more people");
            cardVideoTile.setVisibility(View.VISIBLE);
            layoutInviteCard.setVisibility(View.VISIBLE);
            rvParticipants.setVisibility(View.GONE);

            updateSinglePersonTile(selfState);
        } else {
            // Multi-peer live grid
            tvScreenTitle.setText("In meeting");
            tvScreenSub.setText(total + " people · tap a tile to focus");
            cardVideoTile.setVisibility(View.GONE);
            layoutInviteCard.setVisibility(View.GONE);
            rvParticipants.setVisibility(View.VISIBLE);

            unbindLocalRendererOnly();
            rebuildGrid(selfState);
        }
    }

    private void updateSinglePersonTile(MediaState selfState) {
        ivTileMicStatus.setVisibility(selfState.micEnabled ? View.GONE : View.VISIBLE);
        WebRtcManager rtc = session.getWebRtcManager();
        EglBase.Context eglCtx = session.getEglBaseContext();
        if (selfState.cameraEnabled && rtc != null && eglCtx != null) {
            ensureLocalRenderer(eglCtx);
            localVideoRenderer.setVisibility(View.VISIBLE);
            ivMeetingAvatar.setVisibility(View.GONE);
            layoutMeetingCameraOff.setVisibility(View.GONE);
            rtc.bindLocalCameraSink(localVideoRenderer);
        } else {
            unbindLocalRendererOnly();
            localVideoRenderer.setVisibility(View.GONE);
            ivMeetingAvatar.setVisibility(View.GONE);
            layoutMeetingCameraOff.setVisibility(View.VISIBLE);
        }
    }

    private void rebuildGrid(MediaState selfState) {
        gridItems.clear();
        gridItems.add(new ParticipantGridAdapter.ParticipantItem(
                session.getSelfId() != null ? session.getSelfId() : "self",
                "You (" + userName + ")",
                MeetingDialogs.getInitials(userName),
                true,
                selfState.micEnabled,
                selfState.cameraEnabled,
                TILE_COLORS[0]
        ));

        int idx = 1;
        for (PeerInfo p : session.getRemotePeers()) {
            gridItems.add(new ParticipantGridAdapter.ParticipantItem(
                    p.peerId,
                    p.displayName,
                    MeetingDialogs.getInitials(p.displayName),
                    false,
                    p.mediaState != null && p.mediaState.micEnabled,
                    p.mediaState != null && p.mediaState.cameraEnabled,
                    TILE_COLORS[idx % TILE_COLORS.length]
            ));
            idx++;
        }

        rvParticipants.post(() -> {
            if (gridAdapter != null) {
                gridAdapter.updateData(gridItems, rvParticipants.getWidth());
            }
        });
    }

    private void updateScreenShareSpotlight() {
        ShareState shareState = session.getShareState();
        WebRtcManager rtc = session.getWebRtcManager();
        EglBase.Context eglCtx = session.getEglBaseContext();

        if (!shareState.isAnyoneSharing() || rtc == null || eglCtx == null) {
            unbindScreenRendererOnly();
            cardScreenShareSpotlight.setVisibility(View.GONE);
            return;
        }

        cardScreenShareSpotlight.setVisibility(View.VISIBLE);
        ensureScreenRenderer(eglCtx);

        if (session.isSelfSharing()) {
            if (boundScreenOwnerId != null) {
                rtc.unbindRemoteScreenSink(boundScreenOwnerId, remoteScreenRenderer);
                boundScreenOwnerId = null;
            }
            remoteScreenRenderer.setMirror(false);
            rtc.bindLocalScreenSink(remoteScreenRenderer);
            tvScreenShareLabel.setText("You are sharing your screen");
            btnStopShareInline.setVisibility(View.VISIBLE);
        } else {
            rtc.unbindLocalScreenSink(remoteScreenRenderer);
            String owner = shareState.ownerId;
            if (boundScreenOwnerId != null && !boundScreenOwnerId.equals(owner)) {
                rtc.unbindRemoteScreenSink(boundScreenOwnerId, remoteScreenRenderer);
            }
            boundScreenOwnerId = owner;
            remoteScreenRenderer.setMirror(false);
            rtc.bindRemoteScreenSink(owner, remoteScreenRenderer);
            tvScreenShareLabel.setText(session.getSharerDisplayName() + " is sharing");
            btnStopShareInline.setVisibility(View.GONE);
        }
    }

    private void updateToolbarState() {
        MediaState self = session.getSelfMediaState();
        if (!self.micEnabled) {
            tvToolbarMic.setText("Mic off");
            frameMicBg.setBackgroundResource(R.drawable.bg_circle_toolbar_mic);
            ivToolbarMic.setImageResource(R.drawable.ic_mic_off);
        } else {
            tvToolbarMic.setText("Mic on");
            frameMicBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
            ivToolbarMic.setImageResource(R.drawable.ic_mic_on);
        }

        if (self.cameraEnabled) {
            tvToolbarCam.setText("Cam on");
            frameCamBg.setBackgroundResource(R.drawable.bg_circle_toolbar_cam);
            ivToolbarCam.setImageResource(R.drawable.ic_camera_outline);
        } else {
            tvToolbarCam.setText("Cam off");
            frameCamBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
            ivToolbarCam.setImageResource(R.drawable.ic_camera_off);
        }

        if (session.isSelfSharing()) {
            tvToolbarPresent.setText("Sharing");
            tvToolbarPresent.setTextColor(ContextCompat.getColor(this, R.color.primary));
            framePresentBg.setBackgroundResource(R.drawable.bg_circle_toolbar_cam);
        } else if (session.isOtherSharing()) {
            tvToolbarPresent.setText("Busy");
            tvToolbarPresent.setTextColor(ContextCompat.getColor(this, R.color.dark_muted));
            framePresentBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
        } else {
            tvToolbarPresent.setText("Present");
            tvToolbarPresent.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            framePresentBg.setBackgroundResource(R.drawable.bg_circle_toolbar_dark);
        }
    }

    private void updateUnreadBadge(int count) {
        if (tvChatUnreadBadge == null) return;
        if (count > 0) {
            tvChatUnreadBadge.setVisibility(View.VISIBLE);
            tvChatUnreadBadge.setText(count > 99 ? "99+" : String.valueOf(count));
        } else {
            tvChatUnreadBadge.setVisibility(View.GONE);
        }
    }

    private void updateTimerText() {
        long start = session.getMeetingStartTimeMs();
        if (start <= 0L) {
            tvDuration.setText("00:00");
            return;
        }
        long elapsedSec = Math.max(0L, (System.currentTimeMillis() - start) / 1000L);
        long mins = elapsedSec / 60L;
        long secs = elapsedSec % 60L;
        tvDuration.setText(String.format(Locale.US, "%02d:%02d", mins, secs));
    }

    private void ensureLocalRenderer(EglBase.Context eglCtx) {
        if (localRendererInitialized || localVideoRenderer == null || eglCtx == null) return;
        localVideoRenderer.init(eglCtx, null);
        localVideoRenderer.setMirror(true);
        localVideoRenderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
        localVideoRenderer.setEnableHardwareScaler(true);
        localRendererInitialized = true;
    }

    private void ensureScreenRenderer(EglBase.Context eglCtx) {
        if (screenRendererInitialized || remoteScreenRenderer == null || eglCtx == null) return;
        remoteScreenRenderer.init(eglCtx, null);
        remoteScreenRenderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT);
        remoteScreenRenderer.setEnableHardwareScaler(true);
        screenRendererInitialized = true;
    }

    private void unbindLocalRendererOnly() {
        WebRtcManager rtc = session.getWebRtcManager();
        if (rtc != null && localVideoRenderer != null) {
            rtc.unbindLocalCameraSink(localVideoRenderer);
        }
    }

    private void unbindScreenRendererOnly() {
        WebRtcManager rtc = session.getWebRtcManager();
        if (rtc != null && remoteScreenRenderer != null) {
            rtc.unbindLocalScreenSink(remoteScreenRenderer);
            if (boundScreenOwnerId != null) {
                rtc.unbindRemoteScreenSink(boundScreenOwnerId, remoteScreenRenderer);
            }
        }
        boundScreenOwnerId = null;
    }

    private void unbindLocalAndScreenRenderers() {
        unbindLocalRendererOnly();
        unbindScreenRendererOnly();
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
            window.setDimAmount(0.6f);
        }

        TextView tvCode = dialog.findViewById(R.id.dialog_tv_meeting_code);
        if (tvCode != null) tvCode.setText(meetingCode);

        View btnClose = dialog.findViewById(R.id.dialog_btn_close);
        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());

        View btnCopy = dialog.findViewById(R.id.dialog_btn_copy_code);
        if (btnCopy != null) btnCopy.setOnClickListener(v -> copyMeetingCode());

        View btnShare = dialog.findViewById(R.id.dialog_btn_share);
        if (btnShare != null) btnShare.setOnClickListener(v -> shareMeetingCode());

        View layoutCode = dialog.findViewById(R.id.dialog_layout_code);
        if (layoutCode != null) layoutCode.setOnClickListener(v -> copyMeetingCode());

        dialog.show();
    }

    private void copyMeetingCode() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Meeting Code", meetingCode));
        }
        Toast.makeText(this, "Code copied: " + meetingCode, Toast.LENGTH_SHORT).show();
    }

    private void shareMeetingCode() {
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, "QuickMeets Meeting Code");
        shareIntent.putExtra(Intent.EXTRA_TEXT, "Join my QuickMeets call with code: " + meetingCode);
        startActivity(Intent.createChooser(shareIntent, "Share meeting code via"));
    }

    // ---- MeetingSessionManager.SessionListener ----

    @Override
    public void onParticipantsChanged() {
        refreshAllUi();
    }

    @Override
    public void onShareStateChanged(ShareState shareState) {
        updateToolbarState();
        updateScreenShareSpotlight();
    }

    @Override
    public void onRemoteVideoChanged(String peerId, String source, boolean active) {
        if ("screen".equals(source)) {
            updateScreenShareSpotlight();
        } else if (session.getTotalParticipantCount() > 1 && gridAdapter != null) {
            gridAdapter.notifyDataSetChanged();
        }
    }

    @Override
    public void onUnreadCountChanged(int unreadCount) {
        updateUnreadBadge(unreadCount);
    }

    @Override
    public void onSessionDisconnected(String reason) {
        dismissConnectionLostDialog();
        Toast.makeText(this, "Disconnected from meeting: " + reason, Toast.LENGTH_LONG).show();
        Intent intent = new Intent(this, MeetingExitActivity.class);
        intent.putExtra(MeetingExitActivity.EXTRA_EXIT_TYPE, MeetingExitActivity.TYPE_LEFT);
        intent.putExtra(MeetingExitActivity.EXTRA_MEETING_CODE, meetingCode);
        intent.putExtra(MeetingExitActivity.EXTRA_USER_NAME, userName);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    public void onReconnecting() {
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this, "Mất kết nối. Đang thử kết nối lại...", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRejoined() {
        dismissConnectionLostDialog();
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this, "Đã kết nối lại phòng họp", Toast.LENGTH_SHORT).show();
        refreshAllUi();
    }

    @Override
    public void onRejoinFailed(String message) {
        showConnectionLostDialog(message);
    }

    private void dismissConnectionLostDialog() {
        if (connectionLostDialog != null) {
            try {
                if (connectionLostDialog.isShowing()) connectionLostDialog.dismiss();
            } catch (Exception ignored) {
            }
            connectionLostDialog = null;
        }
    }

    private void showConnectionLostDialog(String message) {
        if (isFinishing() || isDestroyed()) return;
        if (!session.isInRoom()) return;
        if (connectionLostDialog != null && connectionLostDialog.isShowing()) return;

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_connection_lost);
        dialog.setCancelable(false);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
            window.setDimAmount(0.6f);
        }

        TextView tvDesc = dialog.findViewById(R.id.tvConnectionLostDesc);
        View btnRejoin = dialog.findViewById(R.id.btnRejoinRoom);
        View btnLeave = dialog.findViewById(R.id.btnLeaveFromLost);
        final String baseMessage = (message != null && !message.trim().isEmpty())
                ? message.trim()
                : "Mất kết nối tới máy chủ.";
        if (tvDesc != null) {
            tvDesc.setText(baseMessage + "\nBạn có muốn vào lại phòng họp không?");
        }

        if (btnRejoin != null) {
            btnRejoin.setOnClickListener(v -> {
                btnRejoin.setEnabled(false);
                if (tvDesc != null) tvDesc.setText("Đang vào lại phòng họp...");
                session.rejoinNow(new MeetingSessionManager.SimpleCallback() {
                    @Override
                    public void onSuccess() {
                        dismissConnectionLostDialog();
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(MeetingRoomActivity.this, "Đã vào lại phòng họp", Toast.LENGTH_SHORT).show();
                        refreshAllUi();
                    }

                    @Override
                    public void onError(String code, String msg) {
                        btnRejoin.setEnabled(true);
                        if (tvDesc != null && connectionLostDialog == dialog) {
                            tvDesc.setText((msg != null && !msg.trim().isEmpty() ? msg.trim() : "Không thể vào lại phòng họp.")
                                    + "\nBạn có muốn thử lại không?");
                        }
                    }
                });
            });
        }

        if (btnLeave != null) {
            btnLeave.setOnClickListener(v -> {
                if (btnLeave.isEnabled()) {
                    btnLeave.setEnabled(false);
                    session.leaveMeeting(() -> {
                        dismissConnectionLostDialog();
                        Intent intent = new Intent(MeetingRoomActivity.this, MeetingExitActivity.class);
                        intent.putExtra(MeetingExitActivity.EXTRA_EXIT_TYPE, MeetingExitActivity.TYPE_LEFT);
                        intent.putExtra(MeetingExitActivity.EXTRA_MEETING_CODE, meetingCode);
                        intent.putExtra(MeetingExitActivity.EXTRA_USER_NAME, userName);
                        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                        finish();
                    });
                }
            });
        }

        connectionLostDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (connectionLostDialog == dialog) connectionLostDialog = null;
        });
        try {
            dialog.show();
        } catch (Exception e) {
            connectionLostDialog = null;
        }
    }
}
