package com.example.demo.webrtc;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import androidx.core.content.ContextCompat;

import com.example.demo.media.AudioDeviceCatalog;
import com.example.demo.media.CameraDeviceCatalog;
import com.example.demo.media.MediaPrefs;
import com.example.demo.service.MeetingForegroundService;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera1Enumerator;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraEnumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.MediaStreamTrack;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.RtpSender;
import org.webrtc.RtpTransceiver;
import org.webrtc.ScreenCapturerAndroid;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoCapturer;
import org.webrtc.VideoSink;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Full-mesh WebRTC manager strictly aligned with Quick-Meet WebRTC Core v0.4/v0.5:
 * - 4 fixed sendrecv transceivers in order: microphone, camera, screen, tabAudio
 * - Perfect Negotiation (selfId < peerId => impolite)
 * - Exact metadata payload: { description, media: { revision, sources: [...] } }
 * - ICE candidate payload: { candidate: { candidate, sdpMid, sdpMLineIndex } }
 */
public class WebRtcManager {
    private static final String TAG = "WebRtcManager";

    private static final String[] SOURCE_NAMES = {"microphone", "camera", "screen", "tabAudio"};
    private static final MediaStreamTrack.MediaType[] SOURCE_KINDS = {
            MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
            MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO
    };

    public interface SignalEmitter {
        void emitSignal(String toPeerId, JSONObject payload);
    }

    public interface MediaEventListener {
        void onRemoteVideoChanged(String peerId, String source, boolean active);
        void onScreenShareStoppedBySystem();
    }

    private final Context appContext;
    private final SignalEmitter signalEmitter;
    private final MediaEventListener eventListener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private EglBase eglBase;
    private PeerConnectionFactory factory;
    private List<PeerConnection.IceServer> iceServers = new ArrayList<>();
    private String selfId;

    private AudioSource localAudioSource;
    private AudioTrack localAudioTrack;
    private static final int CAMERA_CAPTURE_WIDTH = 640;
    private static final int CAMERA_CAPTURE_HEIGHT = 480;
    private static final int CAMERA_CAPTURE_FPS = 24;

    private VideoSource localCameraSource;
    private VideoTrack localCameraTrack;
    private VideoCapturer cameraCapturer;
    private SurfaceTextureHelper cameraTextureHelper;
    private String currentCameraId;
    private volatile boolean cameraNeedsRestart = false;
    private boolean switchingCamera = false;

    private VideoSource localScreenSource;
    private VideoTrack localScreenTrack;
    private ScreenCapturerAndroid screenCapturer;
    private SurfaceTextureHelper screenTextureHelper;

    private boolean micAvailable = false;
    private boolean camAvailable = false;
    private boolean micEnabled = false;
    private boolean camEnabled = false;
    private boolean isSharingScreen = false;

    private VideoSink localCameraSink;
    private VideoSink localScreenSink;

    private final Map<String, PeerSession> peers = new ConcurrentHashMap<>();
    private final Map<String, VideoTrack> remoteCameraTracks = new ConcurrentHashMap<>();
    private final Map<String, VideoTrack> remoteScreenTracks = new ConcurrentHashMap<>();
    private final Map<String, VideoSink> remoteCameraSinks = new ConcurrentHashMap<>();
    private final Map<String, VideoSink> remoteScreenSinks = new ConcurrentHashMap<>();

    private Integer savedAudioMode = null;
    private Boolean savedSpeakerOn = null;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private AudioManager.OnAudioFocusChangeListener audioFocusListener;
    private boolean audioFocusHeld = false;
    private AudioDeviceCallback audioDeviceCallback;
    private boolean audioDeviceCallbackRegistered = false;
    private boolean disposed = false;

    /** Camera callbacks: Android revokes Camera2 access while backgrounded unless a camera FGS is running. */
    private final CameraVideoCapturer.CameraEventsHandler cameraEventsHandler =
            new CameraVideoCapturer.CameraEventsHandler() {
                @Override
                public void onCameraOpening(String cameraName) {
                    Log.d(TAG, "Camera opening: " + cameraName);
                }

                @Override
                public void onFirstFrameAvailable() {
                    cameraNeedsRestart = false;
                    Log.d(TAG, "Camera first frame available");
                }

                @Override
                public void onCameraClosed() {
                    Log.d(TAG, "Camera closed");
                    // Closed by the system (not by our own dispose/switch) => capture is dead.
                    if (!disposed && !switchingCamera && cameraCapturer != null) {
                        cameraNeedsRestart = true;
                    }
                }

                @Override
                public void onCameraDisconnected() {
                    if (!disposed) {
                        cameraNeedsRestart = true;
                        Log.w(TAG, "Camera disconnected by system -> will restart on resume");
                    }
                }

                @Override
                public void onCameraError(String errorDescription) {
                    if (!disposed) {
                        cameraNeedsRestart = true;
                        Log.w(TAG, "Camera error: " + errorDescription + " -> will restart on resume");
                    }
                }

                @Override
                public void onCameraFreezed(String errorDescription) {
                    if (!disposed) {
                        cameraNeedsRestart = true;
                        Log.w(TAG, "Camera frozen: " + errorDescription);
                    }
                }
            };

    public WebRtcManager(Context context, SignalEmitter signalEmitter, MediaEventListener eventListener) {
        this.appContext = context.getApplicationContext();
        this.signalEmitter = signalEmitter;
        this.eventListener = eventListener;
        initFactory();
    }

    private void initFactory() {
        eglBase = EglBase.create();
        PeerConnectionFactory.InitializationOptions initOpts =
                PeerConnectionFactory.InitializationOptions.builder(appContext)
                        .setEnableInternalTracer(false)
                        .createInitializationOptions();
        PeerConnectionFactory.initialize(initOpts);

        DefaultVideoEncoderFactory encoderFactory =
                new DefaultVideoEncoderFactory(eglBase.getEglBaseContext(), true, true);
        DefaultVideoDecoderFactory decoderFactory =
                new DefaultVideoDecoderFactory(eglBase.getEglBaseContext());

        factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory();
    }

    public EglBase.Context getEglBaseContext() {
        return eglBase != null ? eglBase.getEglBaseContext() : null;
    }

    public boolean isMicAvailable() {
        return micAvailable;
    }

    public boolean isCamAvailable() {
        return camAvailable;
    }

    public boolean isMicEnabled() {
        return micAvailable && micEnabled;
    }

    public boolean isCamEnabled() {
        return camAvailable && camEnabled;
    }

    public boolean isSharingScreen() {
        return isSharingScreen;
    }

    public void setSelfId(String selfId) {
        this.selfId = selfId;
    }

    public void setIceServers(List<PeerConnection.IceServer> servers) {
        this.iceServers = servers != null ? new ArrayList<>(servers) : new ArrayList<>();
    }

    /**
     * Prepare local microphone and camera respecting runtime permissions and Settings preferences.
     */
    public void prepareLocalMedia(boolean wantMic, boolean wantCam) {
        if (disposed || factory == null) return;
        configureAudioForCall();

        boolean hasMicPerm = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean hasCamPerm = ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;

        // Microphone
        if (hasMicPerm && localAudioTrack == null) {
            try {
                MediaConstraints audioConstraints = new MediaConstraints();
                audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googEchoCancellation", "true"));
                audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googNoiseSuppression", "true"));
                audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googAutoGainControl", "true"));
                localAudioSource = factory.createAudioSource(audioConstraints);
                localAudioTrack = factory.createAudioTrack("local_mic", localAudioSource);
                micAvailable = true;
            } catch (Exception e) {
                Log.w(TAG, "Failed to init local microphone", e);
                micAvailable = false;
            }
        } else if (!hasMicPerm) {
            micAvailable = false;
        }
        micEnabled = micAvailable && wantMic;
        if (localAudioTrack != null) {
            localAudioTrack.setEnabled(micEnabled);
        }

        // Camera
        if (hasCamPerm && localCameraTrack == null) {
            try {
                String wantedCameraId = CameraDeviceCatalog.resolveCameraId(appContext);
                cameraCapturer = createCameraCapturer(wantedCameraId);
                if (cameraCapturer != null) {
                    cameraTextureHelper = SurfaceTextureHelper.create("qm-cam-capture", eglBase.getEglBaseContext());
                    localCameraSource = factory.createVideoSource(cameraCapturer.isScreencast());
                    cameraCapturer.initialize(cameraTextureHelper, appContext, localCameraSource.getCapturerObserver());
                    cameraNeedsRestart = false;
                    cameraCapturer.startCapture(CAMERA_CAPTURE_WIDTH, CAMERA_CAPTURE_HEIGHT, CAMERA_CAPTURE_FPS);
                    localCameraTrack = factory.createVideoTrack("local_cam", localCameraSource);
                    camAvailable = true;
                } else {
                    camAvailable = false;
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to init local camera", e);
                camAvailable = false;
            }
        } else if (!hasCamPerm) {
            camAvailable = false;
        }
        camEnabled = camAvailable && wantCam;
        if (localCameraTrack != null) {
            localCameraTrack.setEnabled(camEnabled);
            if (localCameraSink != null) {
                localCameraTrack.addSink(localCameraSink);
            }
        }
    }

    /**
     * Re-applies mode, audio focus and the selected real output device.
     * Also called from Settings for live switching and from MeetingRoomActivity.onResume().
     */
    public void applyAudioSettingsFromPrefs() {
        configureAudioForCall();
    }

    private void configureAudioForCall() {
        AudioManager am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        audioManager = am;
        if (savedAudioMode == null) savedAudioMode = am.getMode();
        if (savedSpeakerOn == null) savedSpeakerOn = am.isSpeakerphoneOn();

        try {
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        } catch (Exception e) {
            Log.w(TAG, "AudioManager setMode failed: " + e.getMessage());
        }
        requestCallAudioFocus(am);
        applySelectedAudioOutput(am);
        registerAudioDeviceCallback(am);
    }

    private void requestCallAudioFocus(AudioManager am) {
        try {
            if (audioFocusListener == null) {
                audioFocusListener = focusChange -> {
                    Log.d(TAG, "Audio focus changed: " + focusChange);
                    if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                            || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                            || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                        // Allow the next apply (e.g. MeetingRoomActivity.onResume) to re-request focus.
                        audioFocusHeld = false;
                    }
                };
            }
            if (audioFocusRequest == null) {
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(false)
                        .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                        .build();
            }
            if (!audioFocusHeld) {
                int result = am.requestAudioFocus(audioFocusRequest);
                audioFocusHeld = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
                Log.d(TAG, "requestAudioFocus result=" + result);
            }
        } catch (Exception e) {
            Log.w(TAG, "requestAudioFocus failed: " + e.getMessage());
        }
    }

    /**
     * Routes call audio to the real output device saved in Settings (Android 12+
     * AudioManager.setCommunicationDevice). Falls back to the legacy speakerphone flag.
     */
    public void applySelectedAudioOutput() {
        AudioManager am = audioManager;
        if (am == null) {
            am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
            audioManager = am;
        }
        if (am == null) return;
        if (am.getMode() != AudioManager.MODE_IN_COMMUNICATION) {
            try { am.setMode(AudioManager.MODE_IN_COMMUNICATION); } catch (Exception ignored) {}
        }
        applySelectedAudioOutput(am);
    }

    private void applySelectedAudioOutput(AudioManager am) {
        AudioDeviceInfo preferred = AudioDeviceCatalog.findPreferredOutput(appContext, am);
        boolean routed = false;
        if (preferred != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            try {
                routed = am.setCommunicationDevice(preferred);
                Log.d(TAG, "setCommunicationDevice type=" + preferred.getType()
                        + " name=" + preferred.getProductName() + " -> " + routed);
            } catch (Exception e) {
                Log.w(TAG, "setCommunicationDevice failed: " + e.getMessage());
            }
        }
        if (!routed) {
            try {
                if (preferred == null || preferred.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    am.setSpeakerphoneOn(true);
                } else if (preferred.getType() == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
                    am.setSpeakerphoneOn(false);
                } else if (AudioDeviceCatalog.isBluetoothType(preferred.getType())) {
                    am.setSpeakerphoneOn(true);
                }
            } catch (Exception e) {
                Log.w(TAG, "setSpeakerphoneOn failed: " + e.getMessage());
            }
        }
    }

    private void registerAudioDeviceCallback(AudioManager am) {
        if (audioDeviceCallbackRegistered) return;
        audioDeviceCallback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                mainHandler.post(() -> {
                    if (!disposed) applySelectedAudioOutput();
                });
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                mainHandler.post(() -> {
                    if (!disposed) applySelectedAudioOutput();
                });
            }
        };
        try {
            am.registerAudioDeviceCallback(audioDeviceCallback, mainHandler);
            audioDeviceCallbackRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "registerAudioDeviceCallback failed: " + e.getMessage());
        }
    }

    private void restoreAudioMode() {
        AudioManager am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        if (audioDeviceCallbackRegistered && audioDeviceCallback != null) {
            try { am.unregisterAudioDeviceCallback(audioDeviceCallback); } catch (Exception ignored) {}
            audioDeviceCallbackRegistered = false;
            audioDeviceCallback = null;
        }
        if (audioFocusHeld && audioFocusRequest != null) {
            try { am.abandonAudioFocusRequest(audioFocusRequest); } catch (Exception ignored) {}
        }
        audioFocusHeld = false;
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                am.clearCommunicationDevice();
            }
        } catch (Exception ignored) {
        }
        try {
            if (savedSpeakerOn != null) am.setSpeakerphoneOn(savedSpeakerOn);
            if (savedAudioMode != null) am.setMode(savedAudioMode);
        } catch (Exception ignored) {
        }
        savedAudioMode = null;
        savedSpeakerOn = null;
    }

    /**
     * Creates the WebRTC capturer for a real camera id (from CameraManager). Falls back to
     * the first available camera when the id is missing/unsupported by the enumerator.
     */
    private VideoCapturer createCameraCapturer(String cameraId) {
        CameraEnumerator enumerator = Camera2Enumerator.isSupported(appContext)
                ? new Camera2Enumerator(appContext)
                : new Camera1Enumerator(true);

        String[] names = enumerator.getDeviceNames();
        if (names == null || names.length == 0) {
            Log.w(TAG, "No camera device names available");
            return null;
        }
        if (cameraId != null) {
            for (String name : names) {
                if (cameraId.equals(name)) {
                    VideoCapturer c = enumerator.createCapturer(name, cameraEventsHandler);
                    if (c != null) {
                        currentCameraId = name;
                        Log.d(TAG, "Created camera capturer id=" + name);
                        return c;
                    }
                }
            }
            Log.w(TAG, "Camera id " + cameraId + " not offered by enumerator, falling back");
        }
        for (String name : names) {
            VideoCapturer c = enumerator.createCapturer(name, cameraEventsHandler);
            if (c != null) {
                currentCameraId = name;
                Log.d(TAG, "Created fallback camera capturer id=" + name);
                return c;
            }
        }
        return null;
    }

    public boolean isCameraNeedsRestart() {
        return cameraNeedsRestart;
    }

    /**
     * Restarts the camera when the system revoked it while backgrounded (camera FGS keeps
     * the mic alive, but Camera2 access can still be dropped by the OS/OEM).
     */
    public void restartCameraCaptureIfNeeded() {
        if (!cameraNeedsRestart || disposed || !camAvailable || switchingCamera) return;
        Log.d(TAG, "Restarting camera capture after disconnect");
        switchCameraInternal(currentCameraId, true);
    }

    /**
     * Switches the live camera without leaving the meeting: the VideoSource/VideoTrack and
     * all peer connections stay untouched, only the underlying capturer changes.
     */
    public void switchCamera(String cameraId) {
        if (disposed || factory == null || cameraId == null) return;
        if (cameraId.equals(currentCameraId) && cameraCapturer != null && !cameraNeedsRestart) return;
        switchCameraInternal(cameraId, false);
    }

    private void switchCameraInternal(String cameraId, boolean forceRestart) {
        if (switchingCamera) return;
        if (localCameraSource == null || !camAvailable || factory == null || eglBase == null) {
            // Camera was never initialised (no permission / failure): selection is persisted
            // and will be picked up by prepareLocalMedia() on the next meeting.
            Log.d(TAG, "Camera not initialised; skipping live switch to " + cameraId);
            return;
        }
        switchingCamera = true;
        try {
            String targetId = cameraId != null ? cameraId : currentCameraId;
            if (targetId == null) targetId = CameraDeviceCatalog.resolveCameraId(appContext);
            VideoCapturer newCapturer = createCameraCapturer(targetId);
            if (newCapturer == null) {
                Log.w(TAG, "Unable to create capturer for camera " + targetId);
                cameraNeedsRestart = true;
                return;
            }

            VideoCapturer oldCapturer = cameraCapturer;
            SurfaceTextureHelper oldHelper = cameraTextureHelper;
            cameraCapturer = null;
            cameraTextureHelper = null;
            if (oldCapturer != null) {
                try { oldCapturer.stopCapture(); } catch (Exception ignored) {}
                try { oldCapturer.dispose(); } catch (Exception ignored) {}
            }
            if (oldHelper != null) {
                try { oldHelper.dispose(); } catch (Exception ignored) {}
            }

            cameraTextureHelper = SurfaceTextureHelper.create("qm-cam-capture", eglBase.getEglBaseContext());
            newCapturer.initialize(cameraTextureHelper, appContext, localCameraSource.getCapturerObserver());
            cameraCapturer = newCapturer;
            cameraNeedsRestart = false;
            newCapturer.startCapture(CAMERA_CAPTURE_WIDTH, CAMERA_CAPTURE_HEIGHT, CAMERA_CAPTURE_FPS);
            if (localCameraTrack != null) {
                localCameraTrack.setEnabled(camEnabled);
                if (localCameraSink != null) {
                    try { localCameraTrack.removeSink(localCameraSink); } catch (Exception ignored) {}
                    try { localCameraTrack.addSink(localCameraSink); } catch (Exception ignored) {}
                }
            }
            Log.d(TAG, "Camera switched to id=" + currentCameraId + " (forceRestart=" + forceRestart + ")");
        } catch (Exception e) {
            cameraNeedsRestart = true;
            Log.e(TAG, "Failed to switch/restart camera", e);
        } finally {
            switchingCamera = false;
        }
    }

    public void setMicEnabled(boolean enabled) {
        if (!micAvailable) return;
        this.micEnabled = enabled;
        if (localAudioTrack != null) {
            try {
                localAudioTrack.setEnabled(enabled);
            } catch (Exception e) {
                Log.e(TAG, "Failed to toggle local microphone track", e);
            }
        }
        notifyAllPeersSourcesChanged();
    }

    public void setCamEnabled(boolean enabled) {
        if (!camAvailable) return;
        this.camEnabled = enabled;
        if (localCameraTrack != null) {
            try {
                localCameraTrack.setEnabled(enabled);
            } catch (Exception e) {
                Log.e(TAG, "Failed to toggle local camera track", e);
            }
        }
        if (enabled && cameraNeedsRestart) {
            restartCameraCaptureIfNeeded();
        }
        notifyAllPeersSourcesChanged();
    }

    /**
     * Start capturing screen with MediaProjection intent.
     * The meeting foreground service is upgraded with the mediaProjection type BEFORE
     * MediaProjection is obtained (required by Android 14+/API 35).
     */
    public void startScreenCapture(Intent permissionData, Runnable onStarted, Runnable onFailed) {
        if (disposed || factory == null || permissionData == null) {
            if (onFailed != null) onFailed.run();
            return;
        }
        stopScreenCaptureInternal();

        MeetingForegroundService.startScreenShare(appContext, () -> {
            if (disposed || factory == null) {
                if (onFailed != null) onFailed.run();
                return;
            }
            try {
                screenCapturer = new ScreenCapturerAndroid(permissionData, new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        mainHandler.post(() -> {
                            if (isSharingScreen) {
                                stopScreenCapture();
                                if (eventListener != null) {
                                    eventListener.onScreenShareStoppedBySystem();
                                }
                            }
                        });
                    }
                });

                screenTextureHelper = SurfaceTextureHelper.create("qm-screen-capture", eglBase.getEglBaseContext());
                localScreenSource = factory.createVideoSource(true);
                screenCapturer.initialize(screenTextureHelper, appContext, localScreenSource.getCapturerObserver());

                DisplayMetrics dm = new DisplayMetrics();
                WindowManager wm = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
                int width = 720;
                int height = 1280;
                if (wm != null) {
                    wm.getDefaultDisplay().getRealMetrics(dm);
                    int maxDim = 1280;
                    if (dm.widthPixels > dm.heightPixels) {
                        width = Math.min(dm.widthPixels, maxDim);
                        height = Math.max(240, (int) ((long) dm.heightPixels * width / Math.max(1, dm.widthPixels)));
                    } else {
                        height = Math.min(dm.heightPixels, maxDim);
                        width = Math.max(240, (int) ((long) dm.widthPixels * height / Math.max(1, dm.widthPixels)));
                    }
                }
                screenCapturer.startCapture(width, height, 15);
                localScreenTrack = factory.createVideoTrack("local_screen", localScreenSource);
                localScreenTrack.setEnabled(true);
                if (localScreenSink != null) {
                    localScreenTrack.addSink(localScreenSink);
                }
                isSharingScreen = true;
                if (onStarted != null) onStarted.run();
            } catch (Exception e) {
                Log.e(TAG, "Failed to start screen capture", e);
                stopScreenCaptureInternal();
                if (onFailed != null) onFailed.run();
            }
        }, () -> {
            if (onFailed != null) onFailed.run();
        });
    }

    /**
     * Push screen track to all active peer connections (call ONLY after server grants share token).
     */
    public void publishScreenTrackToPeers() {
        notifyAllPeersSourcesChanged();
    }

    public void stopScreenCapture() {
        stopScreenCaptureInternal();
        notifyAllPeersSourcesChanged();
    }

    private void stopScreenCaptureInternal() {
        isSharingScreen = false;
        if (localScreenTrack != null && localScreenSink != null) {
            try { localScreenTrack.removeSink(localScreenSink); } catch (Exception ignored) {}
        }
        if (screenCapturer != null) {
            try { screenCapturer.stopCapture(); } catch (Exception ignored) {}
            try { screenCapturer.dispose(); } catch (Exception ignored) {}
            screenCapturer = null;
        }
        if (localScreenTrack != null) {
            try { localScreenTrack.dispose(); } catch (Exception ignored) {}
            localScreenTrack = null;
        }
        if (localScreenSource != null) {
            try { localScreenSource.dispose(); } catch (Exception ignored) {}
            localScreenSource = null;
        }
        if (screenTextureHelper != null) {
            try { screenTextureHelper.dispose(); } catch (Exception ignored) {}
            screenTextureHelper = null;
        }
        // Only downgrade the foreground service type; the meeting service keeps running
        // with CAMERA | MICROPHONE until the user leaves the room.
        if (MeetingForegroundService.isScreenShareTypeActive()) {
            MeetingForegroundService.stopScreenShare(appContext);
        }
    }

    public void bindLocalCameraSink(VideoSink sink) {
        if (localCameraTrack != null && localCameraSink != null && localCameraSink != sink) {
            try { localCameraTrack.removeSink(localCameraSink); } catch (Exception ignored) {}
        }
        localCameraSink = sink;
        if (localCameraTrack != null && sink != null) {
            try { localCameraTrack.addSink(sink); } catch (Exception ignored) {}
        }
    }

    public void unbindLocalCameraSink(VideoSink sink) {
        if (localCameraTrack != null && sink != null) {
            try { localCameraTrack.removeSink(sink); } catch (Exception ignored) {}
        }
        if (localCameraSink == sink) localCameraSink = null;
    }

    public void bindLocalScreenSink(VideoSink sink) {
        if (localScreenTrack != null && localScreenSink != null && localScreenSink != sink) {
            try { localScreenTrack.removeSink(localScreenSink); } catch (Exception ignored) {}
        }
        localScreenSink = sink;
        if (localScreenTrack != null && sink != null) {
            try { localScreenTrack.addSink(sink); } catch (Exception ignored) {}
        }
    }

    public void unbindLocalScreenSink(VideoSink sink) {
        if (localScreenTrack != null && sink != null) {
            try { localScreenTrack.removeSink(sink); } catch (Exception ignored) {}
        }
        if (localScreenSink == sink) localScreenSink = null;
    }

    public void bindRemoteCameraSink(String peerId, VideoSink sink) {
        if (peerId == null) return;
        VideoTrack track = remoteCameraTracks.get(peerId);
        VideoSink prev = remoteCameraSinks.get(peerId);
        if (track != null && prev != null && prev != sink) {
            try { track.removeSink(prev); } catch (Exception ignored) {}
        }
        if (sink == null) {
            remoteCameraSinks.remove(peerId);
        } else {
            remoteCameraSinks.put(peerId, sink);
            if (track != null) {
                try { track.addSink(sink); } catch (Exception ignored) {}
            }
        }
    }

    public void unbindRemoteCameraSink(String peerId, VideoSink sink) {
        if (peerId == null || sink == null) return;
        VideoTrack track = remoteCameraTracks.get(peerId);
        if (track != null) {
            try { track.removeSink(sink); } catch (Exception ignored) {}
        }
        if (remoteCameraSinks.get(peerId) == sink) {
            remoteCameraSinks.remove(peerId);
        }
    }

    public void bindRemoteScreenSink(String peerId, VideoSink sink) {
        if (peerId == null) return;
        VideoTrack track = remoteScreenTracks.get(peerId);
        VideoSink prev = remoteScreenSinks.get(peerId);
        if (track != null && prev != null && prev != sink) {
            try { track.removeSink(prev); } catch (Exception ignored) {}
        }
        if (sink == null) {
            remoteScreenSinks.remove(peerId);
        } else {
            remoteScreenSinks.put(peerId, sink);
            if (track != null) {
                try { track.addSink(sink); } catch (Exception ignored) {}
            }
        }
    }

    public void unbindRemoteScreenSink(String peerId, VideoSink sink) {
        if (peerId == null || sink == null) return;
        VideoTrack track = remoteScreenTracks.get(peerId);
        if (track != null) {
            try { track.removeSink(sink); } catch (Exception ignored) {}
        }
        if (remoteScreenSinks.get(peerId) == sink) {
            remoteScreenSinks.remove(peerId);
        }
    }

    public boolean hasActiveRemoteCamera(String peerId) {
        PeerSession session = peers.get(peerId);
        return session != null && session.isRemoteSourceActive("camera") && remoteCameraTracks.containsKey(peerId);
    }

    public boolean hasActiveRemoteScreen(String peerId) {
        PeerSession session = peers.get(peerId);
        return session != null && session.isRemoteSourceActive("screen") && remoteScreenTracks.containsKey(peerId);
    }

    public void connectToPeer(String peerId) {
        if (disposed || factory == null || selfId == null || peerId == null || peerId.equals(selfId)) return;
        if (peers.containsKey(peerId)) return;
        boolean polite = selfId.compareTo(peerId) > 0; // selfId < peerId => impolite
        PeerSession session = new PeerSession(peerId, polite);
        peers.put(peerId, session);
        session.init();
    }

    public void handleSignal(String fromPeerId, JSONObject payload) {
        if (disposed || fromPeerId == null || payload == null) return;
        PeerSession session = peers.get(fromPeerId);
        if (session == null) {
            connectToPeer(fromPeerId);
            session = peers.get(fromPeerId);
        }
        if (session != null) {
            session.handleSignal(payload);
        }
    }

    public void removePeer(String peerId) {
        // Detach remote sinks BEFORE closing the PeerSession: pc.dispose() disposes the remote
        // track wrappers owned by its transceivers, after which removeSink() would throw.
        VideoTrack cam = remoteCameraTracks.remove(peerId);
        VideoSink camSink = remoteCameraSinks.remove(peerId);
        if (cam != null && camSink != null) {
            try { cam.removeSink(camSink); } catch (Exception ignored) {}
        }
        VideoTrack scr = remoteScreenTracks.remove(peerId);
        VideoSink scrSink = remoteScreenSinks.remove(peerId);
        if (scr != null && scrSink != null) {
            try { scr.removeSink(scrSink); } catch (Exception ignored) {}
        }
        PeerSession session = peers.remove(peerId);
        if (session != null) {
            session.close();
        }
    }

    private void notifyAllPeersSourcesChanged() {
        for (PeerSession session : peers.values()) {
            try {
                session.syncLocalSourcesAndSendMetadata();
            } catch (Exception e) {
                Log.w(TAG, "Unable to sync sources for peer " + session.peerId + ": " + e.getMessage());
            }
        }
    }

    public void closeAllPeers() {
        for (String peerId : new ArrayList<>(peers.keySet())) {
            removePeer(peerId);
        }
    }

    public void dispose() {
        if (disposed) return;
        disposed = true;
        closeAllPeers();
        stopScreenCaptureInternal();

        if (localCameraTrack != null && localCameraSink != null) {
            try { localCameraTrack.removeSink(localCameraSink); } catch (Exception ignored) {}
        }
        if (cameraCapturer != null) {
            try { cameraCapturer.stopCapture(); } catch (Exception ignored) {}
            try { cameraCapturer.dispose(); } catch (Exception ignored) {}
            cameraCapturer = null;
        }
        if (localCameraTrack != null) {
            try { localCameraTrack.dispose(); } catch (Exception ignored) {}
            localCameraTrack = null;
        }
        if (localCameraSource != null) {
            try { localCameraSource.dispose(); } catch (Exception ignored) {}
            localCameraSource = null;
        }
        if (cameraTextureHelper != null) {
            try { cameraTextureHelper.dispose(); } catch (Exception ignored) {}
            cameraTextureHelper = null;
        }
        if (localAudioTrack != null) {
            try { localAudioTrack.dispose(); } catch (Exception ignored) {}
            localAudioTrack = null;
        }
        if (localAudioSource != null) {
            try { localAudioSource.dispose(); } catch (Exception ignored) {}
            localAudioSource = null;
        }
        if (factory != null) {
            try { factory.dispose(); } catch (Exception ignored) {}
            factory = null;
        }
        if (eglBase != null) {
            try { eglBase.release(); } catch (Exception ignored) {}
            eglBase = null;
        }
        restoreAudioMode();
    }

    private MediaStreamTrack getLocalTrackForSource(String source) {
        switch (source) {
            case "microphone":
                return localAudioTrack;
            case "camera":
                return localCameraTrack;
            case "screen":
                return isSharingScreen ? localScreenTrack : null;
            case "tabAudio":
            default:
                return null;
        }
    }

    private boolean isLocalSourceActive(String source) {
        switch (source) {
            case "microphone":
                return localAudioTrack != null && micEnabled;
            case "camera":
                return localCameraTrack != null && camEnabled;
            case "screen":
                return isSharingScreen && localScreenTrack != null;
            case "tabAudio":
            default:
                return false;
        }
    }

    private class PeerSession {
        final String peerId;
        final boolean polite;
        PeerConnection pc;
        final Map<String, RtpTransceiver> slots = new HashMap<>();
        final Map<String, String> midToSource = new HashMap<>();
        final Map<String, Boolean> remoteSourceActive = new HashMap<>();
        final List<IceCandidate> pendingCandidates = new ArrayList<>();
        final Deque<Runnable> taskQueue = new ArrayDeque<>();
        boolean taskRunning = false;
        int localRevision = 0;
        int remoteRevision = -1;
        boolean makingOffer = false;
        boolean ignoreOffer = false;
        boolean isSettingRemoteAnswerPending = false;
        boolean closed = false;

        PeerSession(String peerId, boolean polite) {
            this.peerId = peerId;
            this.polite = polite;
        }

        private synchronized void enqueue(Runnable task) {
            if (closed) return;
            taskQueue.addLast(task);
            if (!taskRunning) {
                runNextTask();
            }
        }

        private synchronized void runNextTask() {
            if (closed) {
                taskQueue.clear();
                taskRunning = false;
                return;
            }
            Runnable next = taskQueue.pollFirst();
            if (next == null) {
                taskRunning = false;
                return;
            }
            taskRunning = true;
            mainHandler.post(next);
        }

        private void completeTask() {
            runNextTask();
        }

        void init() {
            PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(
                    iceServers.isEmpty() ? Collections.emptyList() : iceServers);
            config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
            config.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;

            Log.d(TAG, "Init PeerSession peerId=" + peerId + " polite=" + polite + " iceServers=" + iceServers.size());

            pc = factory.createPeerConnection(config, new PeerConnection.Observer() {
                @Override
                public void onSignalingChange(PeerConnection.SignalingState state) {
                    Log.d(TAG, "Peer " + peerId + " signalingState=" + state);
                }

                @Override
                public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
                    Log.d(TAG, "Peer " + peerId + " iceConnectionState=" + state);
                }

                @Override
                public void onIceConnectionReceivingChange(boolean receiving) {}

                @Override
                public void onIceGatheringChange(PeerConnection.IceGatheringState state) {
                    Log.d(TAG, "Peer " + peerId + " iceGatheringState=" + state);
                }

                @Override
                public void onIceCandidate(IceCandidate candidate) {
                    if (closed || candidate == null) return;
                    try {
                        JSONObject c = new JSONObject();
                        c.put("candidate", candidate.sdp);
                        c.put("sdpMid", candidate.sdpMid);
                        c.put("sdpMLineIndex", candidate.sdpMLineIndex);
                        JSONObject payload = new JSONObject();
                        payload.put("candidate", c);
                        signalEmitter.emitSignal(peerId, payload);
                    } catch (JSONException ignored) {}
                }

                @Override
                public void onIceCandidatesRemoved(IceCandidate[] candidates) {}

                @Override
                public void onAddStream(MediaStream stream) {}

                @Override
                public void onRemoveStream(MediaStream stream) {}

                @Override
                public void onDataChannel(DataChannel dataChannel) {}

                @Override
                public void onRenegotiationNeeded() {
                    Log.d(TAG, "Peer " + peerId + " onRenegotiationNeeded polite=" + polite);
                    if (closed || polite || pc == null) return;
                    enqueue(() -> createAndSendOffer(true));
                }

                @Override
                public void onAddTrack(RtpReceiver receiver, MediaStream[] mediaStreams) {}

                @Override
                public void onTrack(RtpTransceiver transceiver) {
                    // The callback may arrive on WebRTC's signaling thread, and the wrapper passed
                    // here is not one of our cached slot wrappers. Never touch state off the main
                    // thread: re-evaluate our own stable slot wrappers on the main thread instead.
                    if (closed) return;
                    mainHandler.post(() -> {
                        if (closed || pc == null || slots.isEmpty()) return;
                        Log.d(TAG, "Peer " + peerId + " onTrack -> evaluating " + slots.size() + " slots");
                        evaluateRemoteTracksFromSlots();
                    });
                }
            });

            if (pc == null) {
                Log.e(TAG, "Failed to create PeerConnection for " + peerId);
                return;
            }

            if (!polite) {
                // Only impolite side creates the 4 fixed sendrecv transceivers and initial offer
                RtpTransceiver.RtpTransceiverInit init =
                        new RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV);
                try {
                    for (int i = 0; i < SOURCE_NAMES.length; i++) {
                        MediaStreamTrack track = getLocalTrackForSource(SOURCE_NAMES[i]);
                        RtpTransceiver t = (track != null)
                                ? pc.addTransceiver(track, init)
                                : pc.addTransceiver(SOURCE_KINDS[i], init);
                        if (t == null) {
                            Log.w(TAG, "Peer " + peerId + " addTransceiver returned null for " + SOURCE_NAMES[i]);
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Peer " + peerId + " failed to add transceivers", e);
                }
                // addTransceiver() wrappers are invalidated by the next getTransceivers() call,
                // so take one stable snapshot now and never call pc.getTransceivers() again.
                bindTransceiverSlotsFromPeerConnection();
                enqueue(() -> createAndSendOffer(true));
            }
        }

        private void createAndSendOffer(boolean fromQueue) {
            if (closed || pc == null || pc.signalingState() != PeerConnection.SignalingState.STABLE) {
                if (fromQueue) completeTask();
                return;
            }
            makingOffer = true;
            pc.createOffer(new SimpleSdpObserver() {
                @Override
                public void onCreateSuccess(SessionDescription sdp) {
                    if (closed || pc == null) {
                        makingOffer = false;
                        if (fromQueue) completeTask();
                        return;
                    }
                    pc.setLocalDescription(new SimpleSdpObserver() {
                        @Override
                        public void onSetSuccess() {
                            makingOffer = false;
                            if (!closed) {
                                Log.d(TAG, "Peer " + peerId + " setLocalDescription(offer) OK");
                                sendDescriptionPayload(pc.getLocalDescription());
                            }
                            if (fromQueue) completeTask();
                        }

                        @Override
                        public void onSetFailure(String s) {
                            makingOffer = false;
                            Log.e(TAG, "Peer " + peerId + " setLocalDescription(offer) FAILED: " + s);
                            if (fromQueue) completeTask();
                        }
                    }, sdp);
                }

                @Override
                public void onCreateFailure(String s) {
                    makingOffer = false;
                    Log.e(TAG, "Peer " + peerId + " createOffer FAILED: " + s);
                    if (fromQueue) completeTask();
                }
            }, new MediaConstraints());
        }

        void handleSignal(JSONObject payload) {
            enqueue(() -> processSignalSerialized(payload));
        }

        private void processSignalSerialized(JSONObject payload) {
            if (closed || pc == null) {
                completeTask();
                return;
            }

            JSONObject descObj = payload.optJSONObject("description");
            JSONObject candObj = payload.optJSONObject("candidate");
            JSONObject mediaObj = payload.optJSONObject("media");

            if (descObj != null) {
                String typeStr = descObj.optString("type", "");
                String sdpStr = descObj.optString("sdp", "");
                if (sdpStr.isEmpty() || (!"offer".equals(typeStr) && !"answer".equals(typeStr))) {
                    completeTask();
                    return;
                }

                SessionDescription.Type type = "offer".equals(typeStr)
                        ? SessionDescription.Type.OFFER
                        : SessionDescription.Type.ANSWER;
                boolean readyForOffer = !makingOffer
                        && (pc.signalingState() == PeerConnection.SignalingState.STABLE || isSettingRemoteAnswerPending);
                ignoreOffer = !polite && type == SessionDescription.Type.OFFER && !readyForOffer;
                if (ignoreOffer) {
                    Log.w(TAG, "Peer " + peerId + " ignoring offer collision (impolite)");
                    pendingCandidates.clear();
                    completeTask();
                    return;
                }

                isSettingRemoteAnswerPending = (type == SessionDescription.Type.ANSWER);
                SessionDescription sdp = new SessionDescription(type, sdpStr);
                Log.d(TAG, "Peer " + peerId + " setRemoteDescription(" + typeStr + ") state=" + pc.signalingState());
                pc.setRemoteDescription(new SimpleSdpObserver() {
                    @Override
                    public void onSetSuccess() {
                        isSettingRemoteAnswerPending = false;
                        if (closed || pc == null) {
                            completeTask();
                            return;
                        }
                        Log.d(TAG, "Peer " + peerId + " setRemoteDescription(" + typeStr + ") OK");
                        acceptMetadata(mediaObj);

                        if (type == SessionDescription.Type.OFFER) {
                            bindOfferedSlots();
                            pc.createAnswer(new SimpleSdpObserver() {
                                @Override
                                public void onCreateSuccess(SessionDescription answerSdp) {
                                    if (closed || pc == null) {
                                        completeTask();
                                        return;
                                    }
                                    pc.setLocalDescription(new SimpleSdpObserver() {
                                        @Override
                                        public void onSetSuccess() {
                                            Log.d(TAG, "Peer " + peerId + " setLocalDescription(answer) OK");
                                            if (!closed) {
                                                sendDescriptionPayload(pc.getLocalDescription());
                                            }
                                            flushPendingCandidates();
                                            completeTask();
                                        }

                                        @Override
                                        public void onSetFailure(String s) {
                                            Log.e(TAG, "Peer " + peerId + " setLocalDescription(answer) FAILED: " + s);
                                            completeTask();
                                        }
                                    }, answerSdp);
                                }

                                @Override
                                public void onCreateFailure(String s) {
                                    Log.e(TAG, "Peer " + peerId + " createAnswer FAILED: " + s);
                                    completeTask();
                                }
                            }, new MediaConstraints());
                        } else {
                            flushPendingCandidates();
                            completeTask();
                        }
                    }

                    @Override
                    public void onSetFailure(String s) {
                        isSettingRemoteAnswerPending = false;
                        Log.e(TAG, "Peer " + peerId + " setRemoteDescription(" + typeStr + ") FAILED: " + s);
                        completeTask();
                    }
                }, sdp);
            } else if (candObj != null) {
                if (ignoreOffer) {
                    completeTask();
                    return;
                }
                String sdp = candObj.optString("candidate", "");
                String sdpMid = candObj.isNull("sdpMid") ? null : candObj.optString("sdpMid", null);
                int sdpMLineIndex = candObj.optInt("sdpMLineIndex", 0);
                if (sdp.isEmpty()) {
                    completeTask();
                    return;
                }
                IceCandidate candidate = new IceCandidate(sdpMid, sdpMLineIndex, sdp);
                if (pc.getRemoteDescription() == null) {
                    if (pendingCandidates.size() < 256) {
                        pendingCandidates.add(candidate);
                    }
                } else {
                    boolean added = pc.addIceCandidate(candidate);
                    if (!added) {
                        Log.w(TAG, "Peer " + peerId + " addIceCandidate returned false mid=" + sdpMid);
                    }
                }
                completeTask();
            } else if (mediaObj != null) {
                acceptMetadata(mediaObj);
                completeTask();
            } else {
                completeTask();
            }
        }

        private void flushPendingCandidates() {
            if (closed || pc == null) return;
            if (!pendingCandidates.isEmpty()) {
                Log.d(TAG, "Peer " + peerId + " flushing " + pendingCandidates.size() + " pending ICE candidates");
            }
            for (IceCandidate c : pendingCandidates) {
                boolean added = pc.addIceCandidate(c);
                if (!added) {
                    Log.w(TAG, "Peer " + peerId + " flush addIceCandidate returned false mid=" + c.sdpMid);
                }
            }
            pendingCandidates.clear();
        }

        /**
         * Takes ONE snapshot of the PeerConnection's transceivers and stores those wrapper objects
         * in {@link #slots} for the rest of this PeerSession's lifetime.
         *
         * <p>WebRTC's Java API ({@code PeerConnection.getTransceivers()}) disposes every previously
         * returned RtpTransceiver wrapper (together with its cached RtpSender/RtpReceiver and the
         * receiver's remote MediaStreamTrack wrapper) each time it is called and returns brand-new
         * wrappers. Holding wrappers across a second getTransceivers() call therefore leaves
         * disposed senders in {@link #slots}, which previously crashed with
         * "IllegalStateException: RtpSender has been disposed" whenever a local source was toggled.
         * Never call pc.getTransceivers() anywhere else in PeerSession.
         */
        private boolean bindTransceiverSlotsFromPeerConnection() {
            if (closed || pc == null) return false;
            List<RtpTransceiver> list;
            try {
                list = pc.getTransceivers();
            } catch (Exception e) {
                Log.e(TAG, "Peer " + peerId + " getTransceivers failed", e);
                return false;
            }
            slots.clear();
            if (list == null) return false;
            for (int i = 0; i < SOURCE_NAMES.length && i < list.size(); i++) {
                RtpTransceiver t = list.get(i);
                if (t != null) slots.put(SOURCE_NAMES[i], t);
            }
            if (slots.size() < SOURCE_NAMES.length) {
                Log.w(TAG, "Peer " + peerId + " expected " + SOURCE_NAMES.length
                        + " transceivers but found " + slots.size());
            }
            return slots.size() == SOURCE_NAMES.length;
        }

        private void bindOfferedSlots() {
            if (closed || pc == null) return;
            // Snapshot only once: later renegotiation offers must reuse the same wrapper objects.
            if (slots.isEmpty()) {
                bindTransceiverSlotsFromPeerConnection();
            }
            for (String source : SOURCE_NAMES) {
                RtpTransceiver t = slots.get(source);
                if (t == null) continue;
                try {
                    t.setDirection(RtpTransceiver.RtpTransceiverDirection.SEND_RECV);
                    RtpSender sender = t.getSender();
                    MediaStreamTrack track = getLocalTrackForSource(source);
                    if (sender != null && sender.track() != track) {
                        sender.setTrack(track, false);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Peer " + peerId + " failed to bind offered slot " + source, e);
                }
            }
            // Remote tracks announced via onTrack may have arrived before slots were mapped.
            evaluateRemoteTracksFromSlots();
        }

        private void evaluateRemoteTracksFromSlots() {
            if (closed || pc == null) return;
            for (String source : SOURCE_NAMES) {
                RtpTransceiver t = slots.get(source);
                if (t != null) handleIncomingTransceiverTrack(t);
            }
        }

        private void acceptMetadata(JSONObject mediaObj) {
            if (mediaObj == null) return;
            int rev = mediaObj.optInt("revision", -1);
            if (rev < 0 || rev < remoteRevision) return;
            JSONArray sources = mediaObj.optJSONArray("sources");
            if (sources == null || sources.length() != 4) return;

            Set<String> seenMids = new HashSet<>();
            Map<String, String> newMidToSource = new HashMap<>();
            Map<String, Boolean> newActive = new HashMap<>();
            for (int i = 0; i < 4; i++) {
                JSONObject item = sources.optJSONObject(i);
                if (item == null) return;
                String src = item.optString("source", "");
                String mid = item.optString("mid", "");
                boolean active = item.optBoolean("active", false);
                if (!SOURCE_NAMES[i].equals(src) || mid.isEmpty() || !seenMids.add(mid)) {
                    return;
                }
                newMidToSource.put(mid, src);
                newActive.put(src, active);
            }

            remoteRevision = rev;
            midToSource.clear();
            midToSource.putAll(newMidToSource);
            remoteSourceActive.clear();
            remoteSourceActive.putAll(newActive);
            Log.d(TAG, "Peer " + peerId + " acceptMetadata rev=" + rev + " active=" + newActive);

            // Re-classify already received transceivers using the updated mid map.
            // Iterate our stable slot wrappers (NEVER pc.getTransceivers(), which disposes them).
            evaluateRemoteTracksFromSlots();
        }

        private void handleIncomingTransceiverTrack(RtpTransceiver transceiver) {
            if (closed || transceiver == null) return;
            try {
                RtpReceiver receiver = transceiver.getReceiver();
                if (receiver == null) return;
                MediaStreamTrack track = receiver.track();
                if (track == null) return;
                String mid = transceiver.getMid();
                String source = mid != null ? midToSource.get(mid) : null;
                if (source == null) {
                    for (String candidate : SOURCE_NAMES) {
                        if (slots.get(candidate) == transceiver) {
                            source = candidate;
                            break;
                        }
                    }
                }
                if (source == null) return;

                if ("camera".equals(source) && track instanceof VideoTrack) {
                    VideoTrack vt = (VideoTrack) track;
                    VideoTrack prev = remoteCameraTracks.put(peerId, vt);
                    VideoSink sink = remoteCameraSinks.get(peerId);
                    if (prev != null && prev != vt && sink != null) {
                        try { prev.removeSink(sink); } catch (Exception ignored) {}
                    }
                    if (sink != null) {
                        try { vt.addSink(sink); } catch (Exception ignored) {}
                    }
                    boolean active = isRemoteSourceActive("camera");
                    notifyRemoteVideo(peerId, "camera", active);
                } else if ("screen".equals(source) && track instanceof VideoTrack) {
                    VideoTrack vt = (VideoTrack) track;
                    VideoTrack prev = remoteScreenTracks.put(peerId, vt);
                    VideoSink sink = remoteScreenSinks.get(peerId);
                    if (prev != null && prev != vt && sink != null) {
                        try { prev.removeSink(sink); } catch (Exception ignored) {}
                    }
                    if (sink != null) {
                        try { vt.addSink(sink); } catch (Exception ignored) {}
                    }
                    boolean active = isRemoteSourceActive("screen");
                    notifyRemoteVideo(peerId, "screen", active);
                }
            } catch (Exception e) {
                Log.w(TAG, "Peer " + peerId + " handleIncomingTransceiverTrack failed", e);
            }
        }

        boolean isRemoteSourceActive(String source) {
            Boolean val = remoteSourceActive.get(source);
            return val != null && val;
        }

        void syncLocalSourcesAndSendMetadata() {
            enqueue(() -> {
                if (closed || pc == null) {
                    completeTask();
                    return;
                }
                try {
                    for (String source : SOURCE_NAMES) {
                        RtpTransceiver t = slots.get(source);
                        RtpSender sender = t != null ? t.getSender() : null;
                        if (sender == null) continue;
                        MediaStreamTrack desired = getLocalTrackForSource(source);
                        if (sender.track() != desired) {
                            boolean ok = sender.setTrack(desired, false);
                            if (!ok) {
                                Log.w(TAG, "Peer " + peerId + " setTrack(" + source + ") returned false");
                            }
                        }
                    }
                    localRevision++;
                    if (pc.getLocalDescription() != null) {
                        JSONObject metadata = buildLocalMetadata();
                        if (metadata != null) {
                            try {
                                JSONObject payload = new JSONObject();
                                payload.put("media", metadata);
                                signalEmitter.emitSignal(peerId, payload);
                            } catch (JSONException ignored) {}
                        }
                    }
                } catch (Exception e) {
                    // A disposed wrapper must never take down the UI thread; drop this stale session.
                    Log.e(TAG, "Peer " + peerId + " syncLocalSourcesAndSendMetadata failed; closing stale session", e);
                    WebRtcManager.this.removePeer(peerId);
                    return;
                }
                completeTask();
            });
        }

        private void sendDescriptionPayload(SessionDescription desc) {
            if (closed || desc == null) return;
            try {
                JSONObject descObj = new JSONObject();
                descObj.put("type", desc.type.canonicalForm());
                descObj.put("sdp", desc.description);
                JSONObject payload = new JSONObject();
                payload.put("description", descObj);
                JSONObject metadata = buildLocalMetadata();
                if (metadata != null) {
                    payload.put("media", metadata);
                }
                signalEmitter.emitSignal(peerId, payload);
            } catch (JSONException ignored) {}
        }

        private JSONObject buildLocalMetadata() {
            try {
                JSONArray sources = new JSONArray();
                Set<String> usedMids = new HashSet<>();
                for (String source : SOURCE_NAMES) {
                    RtpTransceiver t = slots.get(source);
                    String mid = null;
                    if (t != null) {
                        try {
                            mid = t.getMid();
                        } catch (Exception e) {
                            Log.w(TAG, "Peer " + peerId + " getMid failed for source=" + source + ": " + e.getMessage());
                        }
                    }
                    if (mid == null || mid.isEmpty()) {
                        Log.w(TAG, "Peer " + peerId + " missing mid for source=" + source + " (skipping metadata)");
                        return null;
                    }
                    if (!usedMids.add(mid)) {
                        Log.w(TAG, "Peer " + peerId + " duplicate mid=" + mid + " (skipping metadata)");
                        return null;
                    }
                    JSONObject item = new JSONObject();
                    item.put("source", source);
                    item.put("mid", mid);
                    item.put("active", isLocalSourceActive(source));
                    sources.put(item);
                }
                JSONObject media = new JSONObject();
                media.put("revision", localRevision);
                media.put("sources", sources);
                return media;
            } catch (JSONException e) {
                return null;
            } catch (Exception e) {
                Log.w(TAG, "Peer " + peerId + " buildLocalMetadata failed: " + e.getMessage());
                return null;
            }
        }

        private void notifyRemoteVideo(String peerId, String source, boolean active) {
            if (eventListener == null) return;
            mainHandler.post(() -> eventListener.onRemoteVideoChanged(peerId, source, active));
        }

        void close() {
            if (closed) return;
            closed = true;
            synchronized (this) {
                taskQueue.clear();
                taskRunning = false;
            }
            pendingCandidates.clear();
            slots.clear();
            midToSource.clear();
            remoteSourceActive.clear();
            if (pc != null) {
                try { pc.close(); } catch (Exception ignored) {}
                try { pc.dispose(); } catch (Exception ignored) {}
                pc = null;
            }
        }
    }

    private abstract static class SimpleSdpObserver implements SdpObserver {
        @Override
        public void onCreateSuccess(SessionDescription sessionDescription) {}

        @Override
        public void onSetSuccess() {}

        @Override
        public void onCreateFailure(String s) {}

        @Override
        public void onSetFailure(String s) {}
    }
}
