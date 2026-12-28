package com.example.demo.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.example.demo.R;

/**
 * Single foreground service kept alive for the whole meeting session.
 *
 * Types are upgraded/downgraded instead of stopping the service:
 *  - Join room:                CAMERA | MICROPHONE
 *  - Start screen sharing:     CAMERA | MICROPHONE | MEDIA_PROJECTION
 *  - Stop screen sharing:      back to CAMERA | MICROPHONE (service keeps running)
 *  - Leave room:               stopService()
 *
 * On Android 14+ (API 34) each type needs its matching FOREGROUND_SERVICE_* permission,
 * declared in AndroidManifest.xml.
 */
public class MeetingForegroundService extends Service {
    private static final String TAG = "MeetingFgService";

    public static final String CHANNEL_ID = "quickmeets_meeting";
    public static final int NOTIFICATION_ID = 1001;

    public static final String ACTION_START_MEETING = "com.example.demo.action.START_MEETING";
    public static final String ACTION_START_SCREEN_SHARE = "com.example.demo.action.START_SCREEN_SHARE";
    public static final String ACTION_STOP_SCREEN_SHARE = "com.example.demo.action.STOP_SCREEN_SHARE";
    public static final String ACTION_STOP_MEETING = "com.example.demo.action.STOP_MEETING";

    private static final Object PENDING_LOCK = new Object();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static volatile boolean running = false;
    private static volatile boolean screenShareTypeActive = false;
    private static Runnable pendingReadyCallback;
    private static Runnable pendingFailedCallback;

    public static boolean isRunning() {
        return running;
    }

    public static boolean isScreenShareTypeActive() {
        return screenShareTypeActive;
    }

    /** Start (or refresh) the meeting foreground service with CAMERA | MICROPHONE types. */
    public static void startMeeting(Context context) {
        if (context == null) return;
        try {
            Context app = context.getApplicationContext();
            Intent intent = new Intent(app, MeetingForegroundService.class)
                    .setAction(ACTION_START_MEETING);
            ContextCompat.startForegroundService(app, intent);
        } catch (Exception e) {
            Log.e(TAG, "Unable to start meeting foreground service", e);
        }
    }

    /** Upgrade the running service with the MEDIA_PROJECTION type, then run onReady. */
    public static void startScreenShare(Context context, Runnable onReady, Runnable onFailed) {
        if (context == null) {
            if (onFailed != null) onFailed.run();
            return;
        }
        synchronized (PENDING_LOCK) {
            pendingReadyCallback = onReady;
            pendingFailedCallback = onFailed;
        }
        try {
            Context app = context.getApplicationContext();
            Intent intent = new Intent(app, MeetingForegroundService.class)
                    .setAction(ACTION_START_SCREEN_SHARE);
            ContextCompat.startForegroundService(app, intent);
        } catch (Exception e) {
            Log.e(TAG, "Unable to request screen share foreground type", e);
            notifyPendingFailed();
        }
    }

    /** Downgrade back to CAMERA | MICROPHONE. Never stops the service. */
    public static void stopScreenShare(Context context) {
        if (context == null) return;
        clearPending();
        if (!running) return;
        try {
            Context app = context.getApplicationContext();
            Intent intent = new Intent(app, MeetingForegroundService.class)
                    .setAction(ACTION_STOP_SCREEN_SHARE);
            ContextCompat.startForegroundService(app, intent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to downgrade screen share foreground type: " + e.getMessage());
        }
    }

    /** Stop the foreground service completely; only called when leaving the room. */
    public static void stopMeeting(Context context) {
        if (context == null) return;
        clearPending();
        running = false;
        screenShareTypeActive = false;
        try {
            Context app = context.getApplicationContext();
            app.stopService(new Intent(app, MeetingForegroundService.class));
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIFICATION_ID);
        } catch (Exception e) {
            Log.w(TAG, "stopMeeting failed: " + e.getMessage());
        }
    }

    public static void cancelPendingScreenShare() {
        clearPending();
    }

    private static void clearPending() {
        synchronized (PENDING_LOCK) {
            pendingReadyCallback = null;
            pendingFailedCallback = null;
        }
    }

    private static void notifyPendingFailed() {
        Runnable failed;
        synchronized (PENDING_LOCK) {
            failed = pendingFailedCallback;
            pendingReadyCallback = null;
            pendingFailedCallback = null;
        }
        if (failed != null) MAIN_HANDLER.post(failed);
    }

    private static void notifyPendingReady() {
        Runnable ready;
        synchronized (PENDING_LOCK) {
            ready = pendingReadyCallback;
            pendingReadyCallback = null;
            pendingFailedCallback = null;
        }
        if (ready != null) MAIN_HANDLER.post(ready);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null && intent.getAction() != null
                ? intent.getAction() : ACTION_START_MEETING;

        if (ACTION_STOP_MEETING.equals(action)) {
            clearPending();
            running = false;
            screenShareTypeActive = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        boolean wantProjection = ACTION_START_SCREEN_SHARE.equals(action);
        if (ACTION_STOP_SCREEN_SHARE.equals(action) && !running) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int baseTypes = baseForegroundTypes();
        boolean includeProjection = wantProjection
                || (screenShareTypeActive && !ACTION_STOP_SCREEN_SHARE.equals(action));
        int types = baseTypes;
        if (includeProjection) {
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
        }

        Notification notification = buildNotification(includeProjection);
        boolean started = startForegroundCompat(types, notification);
        if (!started && includeProjection) {
            // MediaProjection type rejected (e.g. consent revoked): keep the meeting protected
            // with camera/microphone types and report the screen-share failure to the caller.
            Log.w(TAG, "Projection foreground type rejected; falling back to camera/microphone");
            boolean baseStarted = startForegroundCompat(baseTypes, buildNotification(false));
            running = baseStarted;
            screenShareTypeActive = false;
            if (wantProjection) notifyPendingFailed();
            if (!baseStarted) stopSelf();
            return START_NOT_STICKY;
        }
        if (!started) {
            Log.e(TAG, "startForeground failed for types=" + types);
            running = false;
            if (wantProjection) {
                screenShareTypeActive = false;
                notifyPendingFailed();
            }
            stopSelf();
            return START_NOT_STICKY;
        }

        running = true;
        if (wantProjection) {
            screenShareTypeActive = true;
            notifyPendingReady();
        } else if (ACTION_STOP_SCREEN_SHARE.equals(action)) {
            screenShareTypeActive = false;
        }
        return START_NOT_STICKY;
    }

    private int baseForegroundTypes() {
        int types = 0;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        }
        return types;
    }

    private boolean startForegroundCompat(int types, Notification notification) {
        try {
            // Always pass an explicit type bitmask. The 2-arg overload would fall back to
            // ALL types declared in the manifest (including mediaProjection), which fails
            // on Android 14+ when no screen-capture consent is active.
            startForeground(NOTIFICATION_ID, notification, types);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "startForeground(types=" + types + ") failed", e);
            return false;
        }
    }

    private Notification buildNotification(boolean sharing) {
        PendingIntent contentIntent = null;
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                contentIntent = PendingIntent.getActivity(
                        this,
                        0,
                        launch,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
            }
        } catch (Exception ignored) {
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("QuickMeets")
                .setContentText(sharing ? "Đang chia sẻ màn hình" : "Đang trong cuộc họp")
                .setSmallIcon(sharing ? R.drawable.ic_screen_share : R.drawable.ic_video)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        if (contentIntent != null) {
            builder.setContentIntent(contentIntent);
        }
        return builder.build();
    }

    @Override
    public void onDestroy() {
        running = false;
        screenShareTypeActive = false;
        // If a screen share request was still waiting for the service, fail it cleanly.
        notifyPendingFailed();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Cuộc họp QuickMeets",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Hiển thị khi bạn đang trong cuộc họp hoặc chia sẻ màn hình");
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }
}
