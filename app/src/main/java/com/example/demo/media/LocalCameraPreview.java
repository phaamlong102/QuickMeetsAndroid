package com.example.demo.media;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.webrtc.Camera1Enumerator;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraEnumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.CapturerObserver;
import org.webrtc.EglBase;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RendererCommon;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoFrame;

import java.util.concurrent.atomic.AtomicBoolean;

/** Local-only preview: no peer connection, microphone, signaling or meeting session. */
public final class LocalCameraPreview {
    public interface Listener {
        void onFirstFrame();
        void onError(String message);
    }

    private static final String TAG = "LocalCameraPreview";
    private final Context appContext;
    private final SurfaceViewRenderer renderer;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private EglBase eglBase;
    private SurfaceTextureHelper textureHelper;
    private CameraVideoCapturer capturer;
    private boolean rendererInitialized;
    // Capture callbacks may arrive after stop or after another preview has started.
    private volatile int generation;

    public LocalCameraPreview(Context context, SurfaceViewRenderer renderer, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.renderer = renderer;
        this.listener = listener;
    }

    /** Called on the main thread, after CAMERA permission has been granted. */
    public void start() {
        if (capturer != null) return;
        final int captureGeneration = ++generation;
        if (appContext.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            fail(captureGeneration, "Camera permission not granted");
            return;
        }
        try {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions
                    .builder(appContext).createInitializationOptions());
            CameraEnumerator enumerator = Camera2Enumerator.isSupported(appContext)
                    ? new Camera2Enumerator(appContext) : new Camera1Enumerator(true);
            String cameraId = CameraDeviceCatalog.resolveCameraId(appContext);
            String[] devices = enumerator.getDeviceNames();
            String selected = null;
            for (String device : devices) {
                if (device.equals(cameraId)) selected = device;
            }
            if (selected == null) {
                for (String device : devices) {
                    if (enumerator.isFrontFacing(device)) {
                        selected = device;
                        break;
                    }
                }
            }
            if (selected == null && devices.length > 0) selected = devices[0];
            if (selected == null) throw new IllegalStateException("No camera available");

            eglBase = EglBase.create();
            renderer.init(eglBase.getEglBaseContext(), null);
            rendererInitialized = true;
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
            renderer.setEnableHardwareScaler(true);
            renderer.setMirror(enumerator.isFrontFacing(selected));
            textureHelper = SurfaceTextureHelper.create("qm-local-preview", eglBase.getEglBaseContext());
            capturer = enumerator.createCapturer(selected, new CameraVideoCapturer.CameraEventsHandler() {
                @Override public void onCameraError(String error) { fail(captureGeneration, error); }
                @Override public void onCameraDisconnected() { fail(captureGeneration, "Camera disconnected"); }
                @Override public void onCameraFreezed(String error) { fail(captureGeneration, error); }
                @Override public void onCameraOpening(String name) { }
                @Override public void onFirstFrameAvailable() { }
                @Override public void onCameraClosed() { }
            });
            if (capturer == null || textureHelper == null) {
                throw new IllegalStateException("Unable to open camera preview");
            }
            AtomicBoolean firstFrame = new AtomicBoolean();
            capturer.initialize(textureHelper, appContext, new CapturerObserver() {
                @Override public void onCapturerStarted(boolean success) {
                    if (!success) fail(captureGeneration, "Unable to start camera preview");
                }
                @Override public void onCapturerStopped() { }
                @Override public void onFrameCaptured(VideoFrame frame) {
                    if (generation != captureGeneration) return;
                    renderer.onFrame(frame);
                    if (firstFrame.compareAndSet(false, true)) {
                        mainHandler.post(() -> {
                            if (generation == captureGeneration) listener.onFirstFrame();
                        });
                    }
                }
            });
            capturer.startCapture(640, 480, 30);
        } catch (RuntimeException e) {
            Log.e(TAG, "Unable to start preview", e);
            fail(captureGeneration, "Unable to start camera preview");
        }
    }

    private void fail(int failedGeneration, String message) {
        mainHandler.post(() -> {
            if (generation != failedGeneration) return;
            stop();
            listener.onError(message);
        });
    }

    /** Release capture synchronously before a meeting is allowed to acquire the camera. */
    public void stop() {
        ++generation;
        if (capturer != null) {
            try {
                capturer.stopCapture();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                capturer.dispose();
                capturer = null;
            }
        }
        if (textureHelper != null) {
            textureHelper.dispose();
            textureHelper = null;
        }
        if (rendererInitialized) {
            renderer.clearImage();
            renderer.release();
            rendererInitialized = false;
        }
        if (eglBase != null) {
            eglBase.release();
            eglBase = null;
        }
    }
}
