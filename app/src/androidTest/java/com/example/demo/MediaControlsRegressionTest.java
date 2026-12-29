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
    public void galleryMatchesMicAndCameraStylingInEveryState() {
        try (ActivityScenario<MeetingRoomActivity> scenario = ActivityScenario.launch(MeetingRoomActivity.class)) {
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
                    assertEquals("Remote · camera on", ((TextView) activity.findViewById(R.id.tv_focused_sub)).getText().toString());
                }
            });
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
                }
            });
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

    private Intent focusIntent(boolean self) {
        return new Intent(context, MeetingFocusedActivity.class)
                .putExtra(MeetingFocusedActivity.EXTRA_IS_SELF, self)
                .putExtra(MeetingFocusedActivity.EXTRA_PEER_ID, self ? "self" : "remote")
                .putExtra(MeetingFocusedActivity.EXTRA_FOCUS_NAME, self ? "You (Test)" : "Remote");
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
