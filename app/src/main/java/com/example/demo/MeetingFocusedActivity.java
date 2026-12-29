package com.example.demo;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.MotionEvent;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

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

import java.util.Locale;

public class MeetingFocusedActivity extends AppCompatActivity implements MeetingSessionManager.SessionListener {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_PEER_ID = "extra_peer_id";
    public static final String EXTRA_FOCUS_NAME = "extra_focus_name";
    public static final String EXTRA_IS_SELF = "extra_is_self";

    private MeetingControlsVisibilityController controlsVisibility;
    private MeetingSessionManager session;
    private MeetingScreenShareController screenSharing;
    private String meetingCode = "";
    private String focusPeerId;
    private String focusName = "Participant";
    private boolean isSelf = false;

    private SurfaceViewRenderer surfaceVideo;
    private boolean surfaceInitialized = false;
    private ImageView ivAvatar;
    private View layoutCamOff;
    private TextView tvInitials;
    private TextView tvParticipantCount;
    private TextView tvChatBadge;
    private TextView tvDuration;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            updateTimerText();
            timerHandler.postDelayed(this, 1000L);
        }
    };

    private final ActivityResultLauncher<String[]> filePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    session.uploadFile(this, uri, new ApiClient.ResultCallback<FileMeta>() {
                        @Override
                        public void onSuccess(FileMeta result) {
                            Toast.makeText(MeetingFocusedActivity.this, "Sent: " + result.name, Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(String code, String message) {
                            Toast.makeText(MeetingFocusedActivity.this, message, Toast.LENGTH_SHORT).show();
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

        setContentView(R.layout.activity_meeting_focused);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.focused_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        session = MeetingSessionManager.getInstance();
        screenSharing = new MeetingScreenShareController(this, session, this::refreshUi);

        String codeExtra = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        if (!TextUtils.isEmpty(codeExtra)) meetingCode = codeExtra.toUpperCase();
        focusPeerId = getIntent().getStringExtra(EXTRA_PEER_ID);
        String focusExtra = getIntent().getStringExtra(EXTRA_FOCUS_NAME);
        if (!TextUtils.isEmpty(focusExtra)) focusName = focusExtra;
        isSelf = getIntent().getBooleanExtra(EXTRA_IS_SELF, false);

        TextView tvCode = findViewById(R.id.tv_meeting_code_focused);
        tvCode.setText(meetingCode);

        TextView tvNameStrip = findViewById(R.id.tv_focused_name_strip);
        tvNameStrip.setText(focusName);

        tvParticipantCount = findViewById(R.id.tv_focused_participant_count);
        tvChatBadge = findViewById(R.id.tv_focused_chat_badge);
        tvDuration = findViewById(R.id.tv_duration_focused);

        View badgeHost = findViewById(R.id.tv_host_badge_focused);
        if (badgeHost != null) badgeHost.setVisibility(View.GONE);

        surfaceVideo = findViewById(R.id.surface_focused_video);
        ivAvatar = findViewById(R.id.iv_avatar_focused);
        layoutCamOff = findViewById(R.id.layout_camera_off_focused);
        tvInitials = findViewById(R.id.tv_initials_focused);
        tvInitials.setText(MeetingDialogs.getInitials(focusName));

        findViewById(R.id.btn_back_to_gallery).setOnClickListener(v -> finish());
        findViewById(R.id.layout_meeting_info_focused).setOnClickListener(v ->
                MeetingDialogs.showMeetingInfoDialog(this, meetingCode, session.getTotalParticipantCount()));
        findViewById(R.id.btn_participants_focused).setOnClickListener(v ->
                MeetingDialogs.showParticipantsDialog(this));
        findViewById(R.id.toolbar_btn_mic_focused).setOnClickListener(v -> {
            if (!session.getSelfMediaState().micAvailable) {
                Toast.makeText(this, "Microphone permission not granted", Toast.LENGTH_SHORT).show();
                return;
            }
            session.toggleMic();
            refreshUi();
        });
        findViewById(R.id.toolbar_btn_cam_focused).setOnClickListener(v -> {
            if (!session.getSelfMediaState().cameraAvailable) {
                Toast.makeText(this, "Camera permission not granted", Toast.LENGTH_SHORT).show();
                return;
            }
            session.toggleCamera();
            refreshUi();
        });
        findViewById(R.id.toolbar_btn_present_focused).setOnClickListener(v -> screenSharing.present());
        findViewById(R.id.toolbar_btn_chat_focused).setOnClickListener(v ->
                MeetingDialogs.showChatDialog(this, () -> filePickerLauncher.launch(new String[]{"*/*"})));
        findViewById(R.id.toolbar_btn_more_focused).setOnClickListener(v ->
                MeetingDialogs.showMoreDialog(this));
        findViewById(R.id.toolbar_btn_leave_focused).setOnClickListener(v ->
                MeetingDialogs.showLeaveDialog(this, meetingCode, session.getDisplayName()));
        controlsVisibility = new MeetingControlsVisibilityController(findViewById(R.id.focused_root),
                findViewById(R.id.meeting_controls_header), findViewById(R.id.layout_bottom_toolbar_focused),
                savedInstanceState, released -> resizeTile(findViewById(R.id.card_tile_focused), 338, released));
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (!controlsVisibility.revealForBack()) finish();
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (controlsVisibility != null && controlsVisibility.dispatchTouchEvent(event)) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (controlsVisibility != null) controlsVisibility.save(state);
        super.onSaveInstanceState(state);
    }

    private void resizeTile(View tile, int baseDp, int released) {
        View root = findViewById(R.id.focused_root);
        int available = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom()
                - findViewById(R.id.meeting_controls_header).getLayoutParams().height
                - findViewById(R.id.layout_bottom_toolbar_focused).getLayoutParams().height
                - Math.round(40 * getResources().getDisplayMetrics().density);
        int base = Math.round(baseDp * getResources().getDisplayMetrics().density);
        int height = Math.max(base, Math.min(base + released, available));
        android.view.ViewGroup.LayoutParams lp = tile.getLayoutParams();
        if (lp.height != height) { lp.height = height; tile.setLayoutParams(lp); }
    }

    @Override
    protected void onStart() {
        super.onStart();
        session.addListener(this);
        refreshUi();
        timerRunnable.run();
    }

    @Override
    protected void onStop() {
        timerHandler.removeCallbacks(timerRunnable);
        session.removeListener(this);
        unbindVideo();
        if (controlsVisibility != null) controlsVisibility.settle();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        unbindVideo();
        if (surfaceInitialized && surfaceVideo != null) {
            try { surfaceVideo.release(); } catch (Exception ignored) {}
            surfaceInitialized = false;
        }
        super.onDestroy();
    }

    private void refreshUi() {
        MediaState local = session.getSelfMediaState();
        MeetingToolbar.renderMic(findViewById(R.id.frame_mic_bg_focused),
                findViewById(R.id.iv_toolbar_mic_focused), findViewById(R.id.tv_toolbar_mic_focused),
                local.micEnabled);
        MeetingToolbar.renderCamera(findViewById(R.id.frame_cam_bg_focused),
                findViewById(R.id.iv_toolbar_cam_focused), findViewById(R.id.tv_toolbar_cam_focused),
                local.cameraEnabled);
        MeetingToolbar.renderPresent(findViewById(R.id.frame_present_bg_focused),
                findViewById(R.id.tv_toolbar_present_focused), session);
        if (tvParticipantCount != null) {
            tvParticipantCount.setText(String.valueOf(session.getTotalParticipantCount()));
        }
        updateBadge(session.getUnreadChatCount());

        boolean camOn;
        boolean micOn;
        if (isSelf) {
            camOn = local.cameraEnabled;
            micOn = local.micEnabled;
        } else {
            PeerInfo peer = session.getPeer(focusPeerId);
            if (peer == null) {
                finish();
                return;
            }
            camOn = peer.mediaState != null && peer.mediaState.cameraEnabled;
            micOn = peer.mediaState != null && peer.mediaState.micEnabled;
        }

        MeetingToolbar.renderParticipantMic(findViewById(R.id.iv_focused_status_icon), micOn);

        WebRtcManager rtc = session.getWebRtcManager();
        EglBase.Context eglCtx = session.getEglBaseContext();
        boolean canShowVideo = camOn && rtc != null && eglCtx != null
                && (isSelf || rtc.hasActiveRemoteCamera(focusPeerId));

        if (canShowVideo) {
            ensureSurface(eglCtx);
            surfaceVideo.setMirror(isSelf);
            surfaceVideo.setVisibility(View.VISIBLE);
            ivAvatar.setVisibility(View.GONE);
            layoutCamOff.setVisibility(View.GONE);
            if (isSelf) {
                rtc.bindLocalCameraSink(surfaceVideo);
            } else {
                rtc.bindRemoteCameraSink(focusPeerId, surfaceVideo);
            }
        } else {
            unbindVideo();
            surfaceVideo.setVisibility(View.GONE);
            ivAvatar.setVisibility(View.GONE);
            layoutCamOff.setVisibility(View.VISIBLE);
        }
    }

    private void ensureSurface(EglBase.Context eglCtx) {
        if (surfaceInitialized || surfaceVideo == null || eglCtx == null) return;
        surfaceVideo.init(eglCtx, null);
        surfaceVideo.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT);
        surfaceVideo.setEnableHardwareScaler(true);
        surfaceInitialized = true;
    }

    private void unbindVideo() {
        WebRtcManager rtc = session.getWebRtcManager();
        if (rtc == null || surfaceVideo == null) return;
        if (isSelf) {
            rtc.unbindLocalCameraSink(surfaceVideo);
        } else if (focusPeerId != null) {
            rtc.unbindRemoteCameraSink(focusPeerId, surfaceVideo);
        }
    }

    private void updateBadge(int count) {
        if (tvChatBadge == null) return;
        if (count > 0) {
            tvChatBadge.setVisibility(View.VISIBLE);
            tvChatBadge.setText(count > 99 ? "99+" : String.valueOf(count));
        } else {
            tvChatBadge.setVisibility(View.GONE);
        }
    }

    private void updateTimerText() {
        // Use the gallery's session clock; navigation must never start a new counter.
        long start = session.getMeetingStartTimeMs();
        long elapsedSec = start <= 0L ? 0L
                : Math.max(0L, (System.currentTimeMillis() - start) / 1000L);
        tvDuration.setText(String.format(Locale.US, "%02d:%02d", elapsedSec / 60L, elapsedSec % 60L));
    }

    @Override
    public void onParticipantsChanged() {
        refreshUi();
    }

    @Override
    public void onRemoteVideoChanged(String peerId, String source, boolean active) {
        if ("camera".equals(source) && peerId.equals(focusPeerId)) {
            refreshUi();
        }
    }

    @Override
    public void onShareStateChanged(ShareState shareState) {
        refreshUi();
    }

    @Override
    public void onRejoined() {
        refreshUi();
        updateTimerText();
    }

    @Override
    public void onUnreadCountChanged(int unreadCount) {
        updateBadge(unreadCount);
    }

    @Override
    public void onSessionDisconnected(String reason) {
        finish();
    }
}
