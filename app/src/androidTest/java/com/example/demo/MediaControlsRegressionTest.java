package com.example.demo;

import android.Manifest;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.EditText;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.demo.model.MediaState;
import com.example.demo.model.PeerInfo;
import com.example.demo.model.ShareState;
import com.example.demo.session.MeetingSessionManager;
import com.example.demo.webrtc.WebRtcManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.webrtc.SurfaceViewRenderer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** Exercises actual Android views and local camera capture without creating a backend room. */
@RunWith(AndroidJUnit4.class)
public class MediaControlsRegressionTest {
    private Context context;
    private MeetingSessionManager session;
    private Object previousSession;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        AccessibilityServiceInfo info = automation.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        automation.setServiceInfo(info);
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(), Manifest.permission.CAMERA);
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(), Manifest.permission.RECORD_AUDIO);
        Field instance = field("instance");
        previousSession = instance.get(null);
        instance.set(null, null);
        session = MeetingSessionManager.getInstance();
        session.init(context);
    }

    @After
    public void tearDown() throws Exception {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            if (session.getWebRtcManager() != null) session.getWebRtcManager().dispose();
        });
        field("instance").set(null, previousSession);
    }

    @Test
    public void focusedTimerTicksAndKeepsTheGallerySessionStartAcrossLifecycleChanges() throws Exception {
        long start = System.currentTimeMillis() - 65000L;
        field("meetingStartTimeMs").setLong(session, start);
        try (ActivityScenario<MeetingFocusedActivity> focused = ActivityScenario.launch(focusIntent(true))) {
            AtomicReference<Long> first = new AtomicReference<>();
            focused.onActivity(activity -> {
                TextView duration = activity.findViewById(R.id.tv_duration_focused);
                assertSessionDuration(duration, start);
                first.set(durationSeconds(duration));
            });
            SystemClock.sleep(2200L);
            focused.onActivity(activity -> {
                TextView duration = activity.findViewById(R.id.tv_duration_focused);
                assertTrue("Focused timer must advance", durationSeconds(duration) > first.get());
                assertSessionDuration(duration, start);
            });
            focused.moveToState(Lifecycle.State.CREATED);
            SystemClock.sleep(1200L);
            focused.moveToState(Lifecycle.State.RESUMED);
            focused.onActivity(activity -> assertSessionDuration(activity.findViewById(R.id.tv_duration_focused), start));
            focused.recreate();
            focused.onActivity(activity -> assertSessionDuration(activity.findViewById(R.id.tv_duration_focused), start));
        }
        // A second ActivityScenario.launch clears the task. Navigate through the app
        // instead so Back really returns to the same gallery instance.
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        android.app.Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(
                MeetingFocusedActivity.class.getName(), null, false);
        try (ActivityScenario<MeetingRoomActivity> gallery = ActivityScenario.launch(MeetingRoomActivity.class)) {
            gallery.onActivity(activity -> {
                assertSessionDuration(activity.findViewById(R.id.tv_duration), start);
                activity.startActivity(focusIntent(true));
            });
            android.app.Activity focus = instrumentation.waitForMonitorWithTimeout(monitor, 5000L);
            assertNotNull("Gallery must open focused view", focus);
            instrumentation.waitForIdleSync();
            instrumentation.runOnMainSync(() -> {
                assertSessionDuration(focus.findViewById(R.id.tv_duration_focused), start);
                focus.findViewById(R.id.btn_back_to_gallery).performClick();
            });
            instrumentation.waitForIdleSync();
            gallery.onActivity(activity -> assertSessionDuration(activity.findViewById(R.id.tv_duration), start));
        } finally {
            instrumentation.removeMonitor(monitor);
        }
        assertEquals("Navigation must keep the existing session clock", start, session.getMeetingStartTimeMs());
    }

    @Test
    public void freshCreateAndJoinStartWithAnEmptyNameAndHint() {
        try (ActivityScenario<PrepareActivity> create = ActivityScenario.launch(PrepareActivity.class)) {
            create.onActivity(activity -> assertFreshNameForm(activity, R.id.btn_action_meeting));
        }
        Intent intent = new Intent(context, JoinPrepareActivity.class)
                .putExtra(JoinPrepareActivity.EXTRA_MEETING_CODE, "ABC123");
        try (ActivityScenario<JoinPrepareActivity> join = ActivityScenario.launch(intent)) {
            join.onActivity(activity -> assertFreshNameForm(activity, R.id.btn_action_join));
        }
        assertFalse("Blank names must not create/join a room", session.isInRoom());
    }

    @Test
    public void enteredNamesAndExplicitRejoinNameSurviveRecreation() {
        try (ActivityScenario<PrepareActivity> create = ActivityScenario.launch(PrepareActivity.class)) {
            create.onActivity(activity -> ((EditText) activity.findViewById(R.id.et_name)).setText("My Name"));
            create.recreate();
            create.onActivity(activity -> assertName(activity, "My Name"));
        }
        Intent intent = new Intent(context, JoinPrepareActivity.class)
                .putExtra(JoinPrepareActivity.EXTRA_MEETING_CODE, "ABC123")
                .putExtra(JoinPrepareActivity.EXTRA_USER_NAME, "Rejoin Name");
        try (ActivityScenario<JoinPrepareActivity> join = ActivityScenario.launch(intent)) {
            join.onActivity(activity -> {
                assertName(activity, "Rejoin Name");
                ((EditText) activity.findViewById(R.id.et_name)).setText("Edited Name");
            });
            join.recreate();
            join.onActivity(activity -> assertName(activity, "Edited Name"));
        }
    }

    private void assertFreshNameForm(android.app.Activity activity, int actionId) {
        EditText name = activity.findViewById(R.id.et_name);
        assertEquals("", name.getText().toString());
        assertEquals("Enter your name", name.getHint().toString());
        assertEquals("You · Guest", ((TextView) activity.findViewById(R.id.tv_preview_user)).getText().toString());
        activity.findViewById(actionId).performClick();
        assertEquals(View.VISIBLE, activity.findViewById(R.id.tv_name_error).getVisibility());
        assertFalse(activity.isFinishing());
    }

    private void assertName(android.app.Activity activity, String expected) {
        assertEquals(expected, ((EditText) activity.findViewById(R.id.et_name)).getText().toString());
        assertEquals("You · " + expected,
                ((TextView) activity.findViewById(R.id.tv_preview_user)).getText().toString());
    }

    private long durationSeconds(TextView view) {
        String[] parts = view.getText().toString().split(":");
        return Long.parseLong(parts[0]) * 60L + Long.parseLong(parts[1]);
    }

    private void assertSessionDuration(TextView view, long start) {
        long expected = (System.currentTimeMillis() - start) / 1000L;
        assertTrue("Duration differs from the session: " + view.getText(),
                Math.abs(durationSeconds(view) - expected) <= 1L);
    }

    @Test
    public void galleryMatchesMicAndCameraStylingInEveryState() throws Exception {
        Intent intent = new Intent(context, MeetingRoomActivity.class)
                .putExtra(MeetingRoomActivity.EXTRA_MEETING_CODE, "ABC123")
                .putExtra(MeetingRoomActivity.EXTRA_USER_NAME, "Test");
        try (ActivityScenario<MeetingRoomActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> {
                for (boolean mic : new boolean[]{false, true}) {
                    for (boolean cam : new boolean[]{false, true}) {
                        setMedia(mic, cam);
                        activity.onParticipantsChanged();
                        assertControl(activity.findViewById(R.id.frame_mic_bg),
                                activity.findViewById(R.id.tv_toolbar_mic), mic, "Mic");
                        assertControl(activity.findViewById(R.id.frame_cam_bg),
                                activity.findViewById(R.id.tv_toolbar_cam), cam, "Cam");
                        ImageView micIcon = activity.findViewById(R.id.iv_toolbar_mic);
                        ImageView camIcon = activity.findViewById(R.id.iv_toolbar_cam);
                        assertEquals(camIcon.getImageTintList().getDefaultColor(), micIcon.getImageTintList().getDefaultColor());
                    }
                }
            });
            if (screenshotsRequested()) {
                scenario.onActivity(activity -> {
                    setMedia(false, false);
                    activity.onParticipantsChanged();
                });
                captureUiIfRequested(scenario, "compact-solo");
                @SuppressWarnings("unchecked")
                Map<String, PeerInfo> peers = (Map<String, PeerInfo>) field("peers").get(session);
                peers.put("remote", new PeerInfo("remote", "Remote", new MediaState(false, false, true, true, false)));
                scenario.onActivity(MeetingRoomActivity::onParticipantsChanged);
                captureUiIfRequested(scenario, "compact-two");
                // Layout fixture only: display the spotlight without starting screen capture/signaling.
                scenario.onActivity(activity -> {
                    activity.findViewById(R.id.card_screen_share_spotlight).setVisibility(View.VISIBLE);
                    ((TextView) activity.findViewById(R.id.tv_screen_share_label)).setText("Remote is sharing");
                });
                captureUiIfRequested(scenario, "compact-two-spotlight-layout");
            }
        }
    }

    @Test
    public void focusedControlsFollowLocalStateWhileFocusingAnotherPeer() throws Exception {
        @SuppressWarnings("unchecked")
        Map<String, PeerInfo> peers = (Map<String, PeerInfo>) field("peers").get(session);
        peers.put("remote", new PeerInfo("remote", "Remote", new MediaState(false, true, true, true, false)));
        try (ActivityScenario<MeetingFocusedActivity> scenario = ActivityScenario.launch(focusIntent(false))) {
            scenario.onActivity(activity -> {
                for (boolean enabled : new boolean[]{true, false, true}) {
                    setMedia(enabled, enabled);
                    activity.onParticipantsChanged();
                    assertControl(activity.findViewById(R.id.frame_mic_bg_focused),
                            activity.findViewById(R.id.tv_toolbar_mic_focused), enabled, "Mic");
                    assertControl(activity.findViewById(R.id.frame_cam_bg_focused),
                            activity.findViewById(R.id.tv_toolbar_cam_focused), enabled, "Cam");
                    assertParticipantMic(activity.findViewById(R.id.iv_focused_status_icon), false);
                }
                for (boolean remoteMic : new boolean[]{true, false, true}) {
                    peers.get("remote").mediaState.micEnabled = remoteMic;
                    activity.onParticipantsChanged();
                    assertParticipantMic(activity.findViewById(R.id.iv_focused_status_icon), remoteMic);
                    assertTrue("Local camera toggles must preserve the remote camera state",
                            peers.get("remote").mediaState.cameraEnabled);
                }
            });
            if (screenshotsRequested()) {
                scenario.onActivity(activity -> {
                    peers.get("remote").mediaState.micEnabled = false;
                    setMedia(true, false);
                    activity.onParticipantsChanged();
                });
                captureUiIfRequested(scenario, "compact-focus-remote-muted-local-on");
            }
        }
    }

    @Test
    public void focusedButtonsToggleRealLocalMediaAndRefreshTheirLabels() {
        try (ActivityScenario<MeetingFocusedActivity> scenario = ActivityScenario.launch(focusIntent(true))) {
            scenario.onActivity(activity -> {
                try {
                    Method ensure = MeetingSessionManager.class.getDeclaredMethod("ensureWebRtc", Context.class);
                    ensure.setAccessible(true);
                    ensure.invoke(session, activity);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                WebRtcManager rtc = session.getWebRtcManager();
                rtc.prepareLocalMedia(true, true);
                assertTrue(rtc.isMicAvailable());
                assertTrue(rtc.isCamAvailable());
                setMedia(true, true);
                activity.onParticipantsChanged();
                for (boolean enabled : new boolean[]{false, true, false}) {
                    activity.findViewById(R.id.toolbar_btn_mic_focused).performClick();
                    activity.findViewById(R.id.toolbar_btn_cam_focused).performClick();
                    assertEquals(enabled, rtc.isMicEnabled());
                    assertEquals(enabled, rtc.isCamEnabled());
                    assertControl(activity.findViewById(R.id.frame_mic_bg_focused),
                            activity.findViewById(R.id.tv_toolbar_mic_focused), enabled, "Mic");
                    assertControl(activity.findViewById(R.id.frame_cam_bg_focused),
                            activity.findViewById(R.id.tv_toolbar_cam_focused), enabled, "Cam");
                    assertParticipantMic(activity.findViewById(R.id.iv_focused_status_icon), enabled);
                }
            });
            captureUiIfRequested(scenario, "compact-focus-self-muted");
        }
    }

    @Test
    public void focusedPresentOpensConsentAndCancellationKeepsFocus() {
        try (ActivityScenario<MeetingFocusedActivity> scenario = ActivityScenario.launch(focusIntent(true))) {
            waitForFocusedResume(scenario);
            scenario.onActivity(activity -> activity.findViewById(R.id.toolbar_btn_present_focused).performClick());
            assertNotNull(waitForNode("Share your screen", false));
            clickNode("com.example.demo:id/btnCancelShare");
            waitForFocusedResume(scenario);
            scenario.onActivity(activity -> assertTrue(activity.findViewById(R.id.focused_root).isShown()));
            assertFalse(session.isSelfSharing());
            // A cancelled prompt must not leave the controller permanently pending.
            scenario.onActivity(activity -> activity.findViewById(R.id.toolbar_btn_present_focused).performClick());
            clickNode("com.example.demo:id/btnContinueShare");
            cancelAndroidCaptureConsent();
            waitForFocusedResume(scenario);
            scenario.onActivity(activity -> assertTrue(activity.findViewById(R.id.focused_root).isShown()));
            assertFalse(session.isSelfSharing());
            scenario.onActivity(activity -> activity.findViewById(R.id.toolbar_btn_present_focused).performClick());
            clickNode("com.example.demo:id/btnCloseSharePrompt");
        }
    }

    @Test
    public void focusedPresentationRefreshesOwnerAndCanStopLocalSharing() throws Exception {
        field("selfId").set(session, "self");
        try (ActivityScenario<MeetingFocusedActivity> scenario = ActivityScenario.launch(focusIntent(true))) {
            scenario.onActivity(activity -> {
                try {
                    field("shareState").set(session, new ShareState(1, "remote"));
                    activity.onShareStateChanged(session.getShareState());
                    assertEquals("Busy", ((TextView) activity.findViewById(R.id.tv_toolbar_present_focused)).getText().toString());
                    field("shareState").set(session, new ShareState(2, "self"));
                    field("shareToken").set(session, "local-test-token");
                    activity.onShareStateChanged(session.getShareState());
                    assertEquals("Sharing", ((TextView) activity.findViewById(R.id.tv_toolbar_present_focused)).getText().toString());
                    activity.findViewById(R.id.toolbar_btn_present_focused).performClick();
                    assertFalse(session.isSelfSharing());
                    assertEquals("Present", ((TextView) activity.findViewById(R.id.tv_toolbar_present_focused)).getText().toString());
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    @Test
    public void createPreviewRendersCameraFramesAndRecoversAfterPauseAndToggle() throws Exception {
        try (ActivityScenario<PrepareActivity> scenario = ActivityScenario.launch(PrepareActivity.class)) {
            assertLiveFrame(scenario);
            assertFalse("Preview must not create a meeting", session.isInRoom());
            scenario.onActivity(activity -> activity.findViewById(R.id.btn_camera).performClick());
            scenario.onActivity(activity -> assertEquals("Camera off", ((TextView) activity.findViewById(R.id.tv_camera_label)).getText().toString()));
            scenario.onActivity(activity -> activity.findViewById(R.id.btn_camera).performClick());
            assertLiveFrame(scenario);
            scenario.moveToState(Lifecycle.State.CREATED);
            scenario.moveToState(Lifecycle.State.RESUMED);
            assertLiveFrame(scenario);
            scenario.recreate();
            assertLiveFrame(scenario);
        }
    }

    @Test
    public void joinAndRejoinPreparationRenderCameraFramesWithoutJoining() throws Exception {
        Intent intent = new Intent(context, JoinPrepareActivity.class)
                .putExtra(JoinPrepareActivity.EXTRA_MEETING_CODE, "ABC123")
                .putExtra(JoinPrepareActivity.EXTRA_USER_NAME, "Preview Test");
        try (ActivityScenario<JoinPrepareActivity> scenario = ActivityScenario.launch(intent)) {
            assertLiveFrame(scenario);
            assertFalse(session.isInRoom());
            scenario.onActivity(activity -> activity.findViewById(R.id.btn_camera).performClick());
            scenario.recreate();
            scenario.onActivity(activity -> assertEquals("Camera off", ((TextView) activity.findViewById(R.id.tv_camera_label)).getText().toString()));
            scenario.onActivity(activity -> activity.findViewById(R.id.btn_camera).performClick());
            assertLiveFrame(scenario);
        }
    }

    private <A extends androidx.appcompat.app.AppCompatActivity> void assertLiveFrame(ActivityScenario<A> scenario)
            throws InterruptedException {
        CountDownLatch frameReady = new CountDownLatch(1);
        AtomicReference<Bitmap> image = new AtomicReference<>();
        scenario.onActivity(activity -> {
            SurfaceViewRenderer renderer = activity.findViewById(R.id.camera_preview_renderer);
            assertNotNull(renderer);
            renderer.addFrameListener(bitmap -> {
                image.set(bitmap);
                frameReady.countDown();
            }, 0.25f);
        });
        assertTrue("Live camera did not deliver a rendered frame", frameReady.await(15, TimeUnit.SECONDS));
        Bitmap bitmap = image.get();
        assertNotNull(bitmap);
        assertTrue(bitmap.getWidth() > 0 && bitmap.getHeight() > 0);
        bitmap.recycle();
        scenario.onActivity(activity -> assertEquals(View.GONE,
                activity.findViewById(R.id.layout_camera_off_avatar).getVisibility()));
    }

    @Test
    public void focusedChromeTouchBackResizeAndRecreationKeepSessionRunning() throws Exception {
        long start = System.currentTimeMillis() - 65000L;
        field("meetingStartTimeMs").setLong(session, start);
        setMedia(false, false);
        try (ActivityScenario<MeetingFocusedActivity> screen = ActivityScenario.launch(focusIntent(true))) {
            SystemClock.sleep(300);
            AtomicReference<Integer> height = new AtomicReference<>();
            screen.onActivity(a -> height.set(a.findViewById(R.id.card_tile_focused).getHeight()));
            captureUiIfRequested(screen, "chrome-focus-visible");
            tapEmptyMargin(screen, R.id.card_tile_focused);
            screen.onActivity(a -> {
                assertChrome(a, R.id.layout_bottom_toolbar_focused, true);
                assertTrue(a.findViewById(R.id.card_tile_focused).getHeight() > height.get());
                assertEquals(a.findViewById(R.id.card_tile_focused).getHeight() - dp(32),
                        a.findViewById(R.id.layout_camera_off_focused).getHeight());
            });
            captureUiIfRequested(screen, "chrome-focus-hidden");
            screen.recreate();
            SystemClock.sleep(300);
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar_focused, true));
            screen.onActivity(a -> a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            SystemClock.sleep(500);
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar_focused, true));
            screen.onActivity(a -> a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            SystemClock.sleep(500);
            screen.moveToState(Lifecycle.State.CREATED);
            SystemClock.sleep(1200);
            screen.moveToState(Lifecycle.State.RESUMED);
            screen.onActivity(a -> {
                assertChrome(a, R.id.layout_bottom_toolbar_focused, true);
                assertSessionDuration(a.findViewById(R.id.tv_duration_focused), start);
            });
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            SystemClock.sleep(300);
            screen.onActivity(a -> {
                assertChrome(a, R.id.layout_bottom_toolbar_focused, false);
                assertEquals((int) height.get(), a.findViewById(R.id.card_tile_focused).getHeight());
            });
            // A drag is scrolling, never a tap-to-hide.
            dragMargin(screen, R.id.card_tile_focused);
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar_focused, false));
        }
    }

    @Test
    public void galleryChromeRestoringTileTapDoesNotOpenFocusAndButtonsKeepTheirClicks() throws Exception {
        setMedia(false, false);
        try (ActivityScenario<MeetingRoomActivity> screen = ActivityScenario.launch(MeetingRoomActivity.class)) {
            screen.onActivity(a -> {
                try {
                    Method ensure = MeetingSessionManager.class.getDeclaredMethod("ensureWebRtc", Context.class);
                    ensure.setAccessible(true); ensure.invoke(session, a);
                } catch (Exception e) { throw new AssertionError(e); }
                session.getWebRtcManager().prepareLocalMedia(false, false);
                setMedia(false, false); a.onParticipantsChanged();
            });
            SystemClock.sleep(300);
            AtomicReference<Integer> height = new AtomicReference<>();
            screen.onActivity(a -> height.set(a.findViewById(R.id.card_video_tile).getHeight()));
            captureUiIfRequested(screen, "chrome-solo-visible");
            tapEmptyMargin(screen, R.id.card_video_tile);
            screen.onActivity(a -> {
                assertChrome(a, R.id.layout_bottom_toolbar, true);
                assertTrue(a.findViewById(R.id.card_video_tile).getHeight() > height.get());
                assertEquals(a.findViewById(R.id.card_video_tile).getHeight() - dp(34),
                        a.findViewById(R.id.layout_meeting_camera_off).getHeight());
                assertEquals(View.VISIBLE, a.findViewById(R.id.layout_invite_card).getVisibility());
            });
            captureUiIfRequested(screen, "chrome-solo-hidden");
            android.app.Instrumentation.ActivityMonitor monitor = InstrumentationRegistry.getInstrumentation()
                    .addMonitor(MeetingFocusedActivity.class.getName(), null, false);
            try {
                touchView(screen, R.id.card_video_tile);
                assertEquals(0, monitor.getHits());
                screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar, false));
                touchView(screen, R.id.toolbar_btn_mic);
                screen.onActivity(a -> {
                    assertChrome(a, R.id.layout_bottom_toolbar, false);
                    assertTrue(session.getSelfMediaState().micEnabled);
                });
                tapEmptyMargin(screen, R.id.card_video_tile);
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                SystemClock.sleep(300);
                screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar, false));
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                waitForNode("Leave the meeting?", false);
                clickNode("com.example.demo:id/btnCancelGuestLeave");
                touchView(screen, R.id.card_video_tile);
                android.app.Activity focus = monitor.waitForActivityWithTimeout(3000);
                assertNotNull("Visible tile must still open focus", focus);
                InstrumentationRegistry.getInstrumentation().runOnMainSync(focus::finish);
            } finally { InstrumentationRegistry.getInstrumentation().removeMonitor(monitor); }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void multiPersonGridExpandsAndParticipantsStayCompactAndLive() throws Exception {
        Map<String, PeerInfo> peers = (Map<String, PeerInfo>) field("peers").get(session);
        peers.put("remote", new PeerInfo("remote", "Remote", new MediaState(false, false, true, true, false)));
        setMedia(false, false);
        try (ActivityScenario<MeetingRoomActivity> screen = ActivityScenario.launch(MeetingRoomActivity.class)) {
            SystemClock.sleep(400);
            AtomicReference<Integer> height = new AtomicReference<>();
            screen.onActivity(a -> height.set(a.findViewById(R.id.card_participant_tile).getHeight()));
            captureUiIfRequested(screen, "chrome-grid-visible");
            tapEmptyMargin(screen, R.id.rv_room_participants);
            screen.onActivity(a -> {
                assertChrome(a, R.id.layout_bottom_toolbar, true);
                assertTrue(a.findViewById(R.id.card_participant_tile).getHeight() > height.get());
            });
            captureUiIfRequested(screen, "chrome-grid-hidden");
            touchView(screen, R.id.card_participant_tile);
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar, false));
            tapEmptyMargin(screen, R.id.rv_room_participants);
            // Layout/click fixture only; no screen capture or remote signaling is started.
            java.util.concurrent.atomic.AtomicBoolean stopped = new java.util.concurrent.atomic.AtomicBoolean();
            screen.onActivity(a -> {
                a.findViewById(R.id.card_screen_share_spotlight).setVisibility(View.VISIBLE);
                ((TextView) a.findViewById(R.id.tv_screen_share_label)).setText("Remote is sharing");
                a.findViewById(R.id.btn_stop_share_inline).setVisibility(View.VISIBLE);
                a.findViewById(R.id.btn_stop_share_inline).setOnClickListener(v -> stopped.set(true));
            });
            SystemClock.sleep(300);
            captureUiIfRequested(screen, "chrome-grid-hidden-spotlight-fixture");
            touchView(screen, R.id.btn_stop_share_inline);
            assertTrue("Inline share actions must keep receiving taps with chrome hidden", stopped.get());
            screen.onActivity(a -> {
                assertChrome(a, R.id.layout_bottom_toolbar, true);
                a.findViewById(R.id.card_screen_share_spotlight).setVisibility(View.GONE);
            });
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            SystemClock.sleep(300);
            touchView(screen, R.id.btn_participants);
            waitForNode("Participants", false);
            captureUiIfRequested(screen, "participants-compact");
            // Add enough peers while the dialog is open to exercise live rows and scrolling.
            screen.onActivity(a -> {
                for (int i = 2; i < 10; i++) session.onPeerJoined(new PeerInfo("peer" + i,
                        "Person " + i, new MediaState(false, false, true, true, false)));
            });
            SystemClock.sleep(300);
            AccessibilityNodeInfo scroll = waitForNode("com.example.demo:id/scroll_participants", true);
            assertTrue("Long Participants list must scroll", scroll.isScrollable());
            android.graphics.Rect listBounds = new android.graphics.Rect();
            scroll.getBoundsInScreen(listBounds);
            assertTrue("Live list must use the available sheet height after joins",
                    listBounds.height() >= context.getResources().getDisplayMetrics().heightPixels * 0.5f);
            scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            SystemClock.sleep(200);
            waitForNode("Person 9", false);
            captureUiIfRequested(screen, "participants-long-list");
            clickNode("com.example.demo:id/btn_close_participants_dialog");
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar, false));
            tapEmptyMargin(screen, R.id.rv_room_participants);
            dragMargin(screen, R.id.rv_room_participants);
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar, true));
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            SystemClock.sleep(300);
            screen.onActivity(a -> {
                android.graphics.Rect bounds = new android.graphics.Rect();
                assertTrue("Revealed header must stay visible after scrolling many tiles",
                        a.findViewById(R.id.btn_participants).getGlobalVisibleRect(bounds));
                assertChrome(a, R.id.layout_bottom_toolbar, false);
            });
        }
    }

    @Test
    public void homeLogoUsesRoundedNativeShape() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                com.google.android.material.imageview.ShapeableImageView logo = a.findViewById(R.id.iv_brand_logo);
                assertEquals(dp(12), logo.getShapeAppearanceModel().getTopLeftCornerSize()
                        .getCornerSize(new android.graphics.RectF(0, 0, dp(48), dp(48))), 0.1f);
            });
            captureUiIfRequested(screen, "home-rounded-logo");
        }
    }

    @Test
    public void rapidChromeTapsSettleAndCameraFramesContinueAcrossResize() throws Exception {
        try (ActivityScenario<MeetingFocusedActivity> screen = ActivityScenario.launch(focusIntent(true))) {
            screen.onActivity(a -> {
                try {
                    Method ensure = MeetingSessionManager.class.getDeclaredMethod("ensureWebRtc", Context.class);
                    ensure.setAccessible(true); ensure.invoke(session, a);
                } catch (Exception e) { throw new AssertionError(e); }
                session.getWebRtcManager().prepareLocalMedia(true, true);
                setMedia(true, true); a.onParticipantsChanged();
            });
            WebRtcManager original = session.getWebRtcManager();
            awaitFocusedFrame(screen);
            // A visible focus tile is content, not an empty-space tap target.
            touchView(screen, R.id.card_tile_focused);
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar_focused, false));
            UiAutomation ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
            java.util.concurrent.atomic.AtomicBoolean sawFade = new java.util.concurrent.atomic.AtomicBoolean();
            AtomicReference<android.view.ViewTreeObserver.OnPreDrawListener> observer = new AtomicReference<>();
            screen.onActivity(a -> {
                View toolbar = a.findViewById(R.id.layout_bottom_toolbar_focused);
                observer.set(() -> {
                    if (toolbar.getAlpha() > 0f && toolbar.getAlpha() < 1f) sawFade.set(true);
                    return true;
                });
                toolbar.getViewTreeObserver().addOnPreDrawListener(observer.get());
            });
            long firstTap = SystemClock.uptimeMillis();
            injectEvent(ui, firstTap, android.view.MotionEvent.ACTION_DOWN, dp(4), dp(240));
            injectEvent(ui, firstTap, android.view.MotionEvent.ACTION_UP, dp(4), dp(240));
            SystemClock.sleep(300);
            screen.onActivity(a -> a.findViewById(R.id.layout_bottom_toolbar_focused)
                    .getViewTreeObserver().removeOnPreDrawListener(observer.get()));
            if (android.animation.ValueAnimator.areAnimatorsEnabled())
                assertTrue("Enabled animation must draw an intermediate fade", sawFade.get());
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            SystemClock.sleep(300);
            for (int i = 0; i < 3; i++) {
                long down = SystemClock.uptimeMillis();
                injectEvent(ui, down, android.view.MotionEvent.ACTION_DOWN, dp(4), dp(240));
                injectEvent(ui, down, android.view.MotionEvent.ACTION_UP, dp(4), dp(240));
                SystemClock.sleep(25);
            }
            SystemClock.sleep(400);
            screen.onActivity(a -> {
                assertChrome(a, R.id.layout_bottom_toolbar_focused, true);
                assertSame(original, session.getWebRtcManager());
                assertTrue(original.isCamEnabled()); assertTrue(original.isMicEnabled());
            });
            awaitFocusedFrame(screen);
            touchView(screen, R.id.card_tile_focused);
            screen.onActivity(a -> assertChrome(a, R.id.layout_bottom_toolbar_focused, false));
            awaitFocusedFrame(screen);
        }
    }

    private void awaitFocusedFrame(ActivityScenario<MeetingFocusedActivity> screen) throws Exception {
        CountDownLatch frame = new CountDownLatch(1);
        screen.onActivity(a -> ((SurfaceViewRenderer) a.findViewById(R.id.surface_focused_video))
                .addFrameListener(bitmap -> { bitmap.recycle(); frame.countDown(); }, 0.1f));
        assertTrue("Camera frames must continue after chrome resize", frame.await(12, TimeUnit.SECONDS));
    }

    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    private void assertChrome(android.app.Activity a, int toolbar, boolean hidden) {
        assertEquals(hidden ? View.GONE : View.VISIBLE,
                a.findViewById(R.id.meeting_controls_header).getVisibility());
        assertEquals(hidden ? 0 : 1, a.findViewById(toolbar).getAlpha(), 0.01f);
        if (hidden) {
            assertEquals(View.GONE, a.findViewById(toolbar).getVisibility());
            View scroll = a.findViewById(toolbar == R.id.layout_bottom_toolbar
                    ? R.id.scroll_content : R.id.scroll_focused);
            assertTrue("Hidden toolbar must release the viewport", scroll.getHeight() > 0);
        }
    }

    private <A extends android.app.Activity> void tapEmptyMargin(ActivityScenario<A> screen, int reference) {
        AtomicReference<float[]> point = new AtomicReference<>();
        screen.onActivity(a -> {
            int[] xy = new int[2]; a.findViewById(reference).getLocationOnScreen(xy);
            point.set(new float[]{dp(4), xy[1] + dp(24)});
        });
        injectTouch(point.get()[0], point.get()[1], point.get()[0], point.get()[1]);
    }

    private <A extends android.app.Activity> void dragMargin(ActivityScenario<A> screen, int reference) {
        AtomicReference<float[]> point = new AtomicReference<>();
        screen.onActivity(a -> {
            int[] xy = new int[2]; a.findViewById(reference).getLocationOnScreen(xy);
            point.set(new float[]{dp(4), xy[1] + dp(180)});
        });
        injectTouch(point.get()[0], point.get()[1], point.get()[0], point.get()[1] - dp(100));
    }

    private <A extends android.app.Activity> void touchView(ActivityScenario<A> screen, int id) {
        AtomicReference<float[]> point = new AtomicReference<>();
        screen.onActivity(a -> {
            View v = a.findViewById(id); android.graphics.Rect r = new android.graphics.Rect();
            assertTrue(v.getGlobalVisibleRect(r));
            point.set(new float[]{r.exactCenterX(), r.exactCenterY()});
        });
        injectTouch(point.get()[0], point.get()[1], point.get()[0], point.get()[1]);
    }

    private void injectTouch(float x, float y, float endX, float endY) {
        UiAutomation ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long down = SystemClock.uptimeMillis();
        injectEvent(ui, down, android.view.MotionEvent.ACTION_DOWN, x, y);
        if (endX != x || endY != y) {
            for (int step = 1; step <= 8; step++) {
                SystemClock.sleep(20);
                injectEvent(ui, down, android.view.MotionEvent.ACTION_MOVE,
                        x + (endX - x) * step / 8, y + (endY - y) * step / 8);
            }
        }
        SystemClock.sleep(30);
        injectEvent(ui, down, android.view.MotionEvent.ACTION_UP, endX, endY);
        SystemClock.sleep(300);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private void injectEvent(UiAutomation ui, long down, int action, float x, float y) {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        assertTrue(ui.injectInputEvent(event, true));
        event.recycle();
    }

    private Intent focusIntent(boolean self) {
        return new Intent(context, MeetingFocusedActivity.class)
                .putExtra(MeetingFocusedActivity.EXTRA_MEETING_CODE, "ABC123")
                .putExtra(MeetingFocusedActivity.EXTRA_IS_SELF, self)
                .putExtra(MeetingFocusedActivity.EXTRA_PEER_ID, self ? "self" : "remote")
                .putExtra(MeetingFocusedActivity.EXTRA_FOCUS_NAME, self ? "You (Test)" : "Remote");
    }

    private boolean screenshotsRequested() {
        return "true".equals(InstrumentationRegistry.getArguments().getString("qaScreenshots"));
    }

    private <A extends android.app.Activity> void captureUiIfRequested(ActivityScenario<A> scenario, String name) {
        if (!screenshotsRequested()) return;
        // Wait for a committed frame, not only an idle main queue: RecyclerView
        // layout and icon changes can otherwise still be absent from the screenshot.
        CountDownLatch frameReady = new CountDownLatch(1);
        scenario.onActivity(activity -> {
            View decor = activity.getWindow().getDecorView();
            decor.postOnAnimation(() -> decor.postOnAnimation(frameReady::countDown));
        });
        try {
            assertTrue("UI frame did not advance", frameReady.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull("Android screenshot unavailable", screenshot);
        File directory = new File(context.getExternalFilesDir(null), "qa");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        try (FileOutputStream output = new FileOutputStream(new File(directory, name + ".png"))) {
            assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, output));
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            screenshot.recycle();
        }
    }

    private AccessibilityNodeInfo waitForNode(String value, boolean byId) {
        UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long deadline = SystemClock.uptimeMillis() + 10000;
        String lastVisible = "";
        while (SystemClock.uptimeMillis() < deadline) {
            java.util.ArrayDeque<AccessibilityNodeInfo> queue = new java.util.ArrayDeque<>();
            AccessibilityNodeInfo active = automation.getRootInActiveWindow();
            if (active != null) queue.add(active);
            for (android.view.accessibility.AccessibilityWindowInfo window : automation.getWindows()) {
                AccessibilityNodeInfo root = window.getRoot();
                if (root != null) queue.add(root);
            }
            StringBuilder visible = new StringBuilder();
            while (!queue.isEmpty()) {
                AccessibilityNodeInfo node = queue.remove();
                CharSequence text = node.getText();
                if (text != null) visible.append(text).append("; ");
                if (byId ? value.equals(node.getViewIdResourceName()) : value.contentEquals(text == null ? "" : text)) {
                    return node;
                }
                for (int child = 0; child < node.getChildCount(); child++) {
                    AccessibilityNodeInfo next = node.getChild(child);
                    if (next != null) queue.add(next);
                }
            }
            lastVisible = visible.toString();
            SystemClock.sleep(100);
        }
        throw new AssertionError("View not visible: " + value + "; windows: " + lastVisible);
    }

    private void waitForFocusedResume(ActivityScenario<MeetingFocusedActivity> scenario) {
        long deadline = SystemClock.uptimeMillis() + 10000;
        java.util.concurrent.atomic.AtomicBoolean ready = new java.util.concurrent.atomic.AtomicBoolean();
        while (SystemClock.uptimeMillis() < deadline) {
            if (scenario.getState() == Lifecycle.State.RESUMED) {
                scenario.onActivity(activity -> ready.set(activity.hasWindowFocus()));
                if (ready.get()) return;
            }
            SystemClock.sleep(100);
        }
        fail("Focused activity did not regain its window after consent cancellation");
    }

    private void clickNode(String id) {
        assertTrue("Could not click " + id,
                waitForNode(id, true).performAction(AccessibilityNodeInfo.ACTION_CLICK));
    }

    private void cancelAndroidCaptureConsent() {
        UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (SystemClock.uptimeMillis() < deadline) {
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            if (root != null && root.getPackageName() != null && !context.getPackageName().contentEquals(root.getPackageName())) {
                for (AccessibilityNodeInfo cancel : root.findAccessibilityNodeInfosByText("Cancel")) {
                    if (cancel.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
                }
            }
            SystemClock.sleep(100);
        }
        fail("Android screen-capture consent did not open");
    }

    private void setMedia(boolean mic, boolean cam) {
        try {
            field("selfMediaState").set(session, new MediaState(mic, cam, true, true, false));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private void assertParticipantMic(ImageView icon, boolean enabled) {
        assertEquals(View.VISIBLE, icon.getVisibility());
        assertEquals(enabled ? "Microphone on" : "Microphone muted", icon.getContentDescription());
        assertEquals(context.getColor(enabled ? R.color.primary : R.color.dark_muted),
                icon.getImageTintList().getDefaultColor());
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = MeetingSessionManager.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private void assertControl(View background, TextView label, boolean enabled, String kind) {
        GradientDrawable shape = (GradientDrawable) ((LayerDrawable) background.getBackground()).getDrawable(0);
        int expected = context.getColor(enabled ? R.color.primary : R.color.dark_button);
        assertEquals(expected, shape.getColor().getDefaultColor());
        assertEquals(kind + (enabled ? " on" : " off"), label.getText().toString());
    }
}
