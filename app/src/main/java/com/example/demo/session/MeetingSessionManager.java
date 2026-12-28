package com.example.demo.session;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.demo.model.ChatMessageItem;
import com.example.demo.model.FileMeta;
import com.example.demo.model.MediaState;
import com.example.demo.model.PeerInfo;
import com.example.demo.model.ShareState;
import com.example.demo.network.ApiClient;
import com.example.demo.network.SignalingClient;
import com.example.demo.service.MeetingForegroundService;
import com.example.demo.webrtc.WebRtcManager;

import org.json.JSONObject;
import org.webrtc.EglBase;
import org.webrtc.PeerConnection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Application-wide session manager holding the live Socket.IO connection,
 * WebRTC mesh, presence, exclusive screen share token, chat messages, and files
 * across Activity transitions (MeetingRoomActivity <-> MeetingFocusedActivity <-> MeetingScreenSharingActivity).
 */
public class MeetingSessionManager implements SignalingClient.EventListener, WebRtcManager.MediaEventListener {
    private static final String TAG = "MeetingSessionManager";
    private static volatile MeetingSessionManager instance;

    public interface SessionListener {
        default void onParticipantsChanged() {}
        default void onShareStateChanged(ShareState shareState) {}
        default void onChatMessageAdded(ChatMessageItem item) {}
        default void onRemoteVideoChanged(String peerId, String source, boolean active) {}
        default void onUnreadCountChanged(int unreadCount) {}
        default void onSessionDisconnected(String reason) {}
        default void onError(String message) {}
        /** Socket.IO transport dropped; auto-reconnect + auto-rejoin is in progress. */
        default void onReconnecting() {}
        /** Auto/manual rejoin succeeded; room peers and WebRTC were rebuilt. */
        default void onRejoined() {}
        /** Could not auto-rejoin (or server forgot the room); show "Vào lại phòng" dialog. */
        default void onRejoinFailed(String message) {}
    }

    public interface RoomActionCallback {
        void onSuccess(String roomId);
        void onError(String code, String message);
    }

    public interface SimpleCallback {
        void onSuccess();
        void onError(String code, String message);
    }

    private final ApiClient apiClient = new ApiClient();
    private final SignalingClient signalingClient = new SignalingClient();
    private WebRtcManager webRtcManager;
    private Context appContext;

    private String roomId;
    private String selfId;
    private String displayName = "";
    private MediaState selfMediaState = new MediaState(false, false, false, false, false);
    private ShareState shareState = new ShareState(0, null);
    private String shareToken;
    private long meetingStartTimeMs = 0L;
    private boolean inRoom = false;
    private boolean chatVisible = false;
    private int unreadChatCount = 0;

    private static final long REJOIN_DIALOG_DELAY_MS = 6000L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean rejoining = false;
    private boolean connectionLost = false;
    private Runnable connectionLostTimeoutRunnable;
    private SimpleCallback pendingRejoinCallback;

    private final Map<String, PeerInfo> peers = new LinkedHashMap<>();
    private final List<ChatMessageItem> messages = new ArrayList<>();
    private final Set<String> seenMessageIds = new HashSet<>();
    private final Set<String> seenFileIds = new HashSet<>();
    private final CopyOnWriteArrayList<SessionListener> listeners = new CopyOnWriteArrayList<>();

    private MeetingSessionManager() {
        signalingClient.setEventListener(this);
    }

    public static MeetingSessionManager getInstance() {
        if (instance == null) {
            synchronized (MeetingSessionManager.class) {
                if (instance == null) {
                    instance = new MeetingSessionManager();
                }
            }
        }
        return instance;
    }

    public void init(Context context) {
        if (appContext == null) {
            appContext = context.getApplicationContext();
        }
    }

    public ApiClient getApiClient() {
        return apiClient;
    }

    public WebRtcManager getWebRtcManager() {
        return webRtcManager;
    }

    public EglBase.Context getEglBaseContext() {
        return webRtcManager != null ? webRtcManager.getEglBaseContext() : null;
    }

    public void addListener(SessionListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(SessionListener listener) {
        listeners.remove(listener);
    }

    public boolean isInRoom() {
        return inRoom && roomId != null;
    }

    public String getRoomId() {
        return roomId;
    }

    public String getSelfId() {
        return selfId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public MediaState getSelfMediaState() {
        return selfMediaState.copy();
    }

    public ShareState getShareState() {
        return shareState;
    }

    public boolean isSelfSharing() {
        return shareToken != null && selfId != null && selfId.equals(shareState.ownerId);
    }

    public boolean isOtherSharing() {
        return shareState.isAnyoneSharing() && (selfId == null || !selfId.equals(shareState.ownerId));
    }

    public String getSharerDisplayName() {
        if (!shareState.isAnyoneSharing()) return "";
        if (selfId != null && selfId.equals(shareState.ownerId)) return displayName;
        PeerInfo peer = peers.get(shareState.ownerId);
        return peer != null ? peer.displayName : "Someone";
    }

    public long getMeetingStartTimeMs() {
        return meetingStartTimeMs;
    }

    public List<PeerInfo> getRemotePeers() {
        return new ArrayList<>(peers.values());
    }

    public PeerInfo getPeer(String peerId) {
        return peers.get(peerId);
    }

    public int getTotalParticipantCount() {
        return 1 + peers.size();
    }

    public List<ChatMessageItem> getMessages() {
        return new ArrayList<>(messages);
    }

    public int getUnreadChatCount() {
        return unreadChatCount;
    }

    public void setChatVisible(boolean visible) {
        this.chatVisible = visible;
        if (visible && unreadChatCount != 0) {
            unreadChatCount = 0;
            for (SessionListener l : listeners) l.onUnreadCountChanged(0);
        }
    }

    private void ensureWebRtc(Context context) {
        init(context);
        if (webRtcManager == null) {
            webRtcManager = new WebRtcManager(
                    appContext,
                    (toPeerId, payload) -> {
                        if (roomId != null) {
                            signalingClient.sendSignal(roomId, toPeerId, payload);
                        }
                    },
                    this
            );
        }
    }

    public void createAndJoin(Context context, String name, boolean wantMic, boolean wantCam,
                              RoomActionCallback callback) {
        resetStateOnly();
        ensureWebRtc(context);
        webRtcManager.prepareLocalMedia(wantMic, wantCam);
        selfMediaState = new MediaState(
                webRtcManager.isMicEnabled(),
                webRtcManager.isCamEnabled(),
                webRtcManager.isMicAvailable(),
                webRtcManager.isCamAvailable(),
                false
        );
        displayName = name.trim();

        apiClient.fetchIceServers(new ApiClient.ResultCallback<List<PeerConnection.IceServer>>() {
            @Override
            public void onSuccess(List<PeerConnection.IceServer> iceServers) {
                if (webRtcManager != null) webRtcManager.setIceServers(iceServers);
                signalingClient.connect(new SignalingClient.ConnectCallback() {
                    @Override
                    public void onConnected(String socketId) {
                        signalingClient.createRoom(displayName, selfMediaState, new SignalingClient.AckCallback() {
                            @Override
                            public void onResult(JSONObject res) {
                                handleEnteredRoom(res, callback);
                            }

                            @Override
                            public void onError(String code, String message) {
                                cleanupOnJoinFailure();
                                callback.onError(code, message);
                            }
                        });
                    }

                    @Override
                    public void onError(String message) {
                        cleanupOnJoinFailure();
                        callback.onError("NETWORK_ERROR", message);
                    }
                });
            }

            @Override
            public void onError(String code, String message) {
                // fetchIceServers always falls back to STUN
                cleanupOnJoinFailure();
                callback.onError(code, message);
            }
        });
    }

    public void joinExisting(Context context, String targetRoomId, String name,
                             boolean wantMic, boolean wantCam, RoomActionCallback callback) {
        resetStateOnly();
        ensureWebRtc(context);
        webRtcManager.prepareLocalMedia(wantMic, wantCam);
        selfMediaState = new MediaState(
                webRtcManager.isMicEnabled(),
                webRtcManager.isCamEnabled(),
                webRtcManager.isMicAvailable(),
                webRtcManager.isCamAvailable(),
                false
        );
        displayName = name.trim();
        String normalizedCode = targetRoomId.trim().toUpperCase();

        apiClient.fetchIceServers(new ApiClient.ResultCallback<List<PeerConnection.IceServer>>() {
            @Override
            public void onSuccess(List<PeerConnection.IceServer> iceServers) {
                if (webRtcManager != null) webRtcManager.setIceServers(iceServers);
                signalingClient.connect(new SignalingClient.ConnectCallback() {
                    @Override
                    public void onConnected(String socketId) {
                        signalingClient.joinRoom(normalizedCode, displayName, selfMediaState,
                                new SignalingClient.AckCallback() {
                                    @Override
                                    public void onResult(JSONObject res) {
                                        handleEnteredRoom(res, callback);
                                    }

                                    @Override
                                    public void onError(String code, String message) {
                                        cleanupOnJoinFailure();
                                        callback.onError(code, message);
                                    }
                                });
                    }

                    @Override
                    public void onError(String message) {
                        cleanupOnJoinFailure();
                        callback.onError("NETWORK_ERROR", message);
                    }
                });
            }

            @Override
            public void onError(String code, String message) {
                cleanupOnJoinFailure();
                callback.onError(code, message);
            }
        });
    }

    private void handleEnteredRoom(JSONObject res, RoomActionCallback callback) {
        roomId = res.optString("roomId", "");
        selfId = res.optString("selfId", signalingClient.getSocketId());
        shareState = ShareState.fromJson(res.optJSONObject("shareState"));
        meetingStartTimeMs = System.currentTimeMillis();
        inRoom = true;
        connectionLost = false;
        rejoining = false;
        cancelConnectionLostTimeout();

        // One persistent foreground service (CAMERA | MICROPHONE) for the whole meeting.
        if (appContext != null && !MeetingForegroundService.isRunning()) {
            MeetingForegroundService.startMeeting(appContext);
        }

        peers.clear();
        List<PeerInfo> initialPeers = SignalingClient.parsePeers(res.optJSONArray("peers"));
        for (PeerInfo p : initialPeers) {
            peers.put(p.peerId, p);
        }

        if (webRtcManager != null) {
            webRtcManager.setSelfId(selfId);
            for (PeerInfo p : initialPeers) {
                webRtcManager.connectToPeer(p.peerId);
            }
        }

        // Load existing active files in room (late join / rejoin within 60s)
        fetchExistingFiles();

        for (SessionListener l : listeners) {
            l.onParticipantsChanged();
            l.onShareStateChanged(shareState);
        }
        callback.onSuccess(roomId);
    }

    private void fetchExistingFiles() {
        if (roomId == null || selfId == null) return;
        apiClient.listFiles(roomId, selfId, new ApiClient.ResultCallback<List<FileMeta>>() {
            @Override
            public void onSuccess(List<FileMeta> result) {
                for (FileMeta meta : result) {
                    if (seenFileIds.add(meta.fileId)) {
                        ChatMessageItem item = ChatMessageItem.file(
                                "file-" + meta.fileId,
                                meta.senderId,
                                meta.senderName,
                                meta,
                                meta.uploadedAt
                        );
                        messages.add(item);
                        for (SessionListener l : listeners) l.onChatMessageAdded(item);
                    }
                }
            }

            @Override
            public void onError(String code, String message) {
                Log.d(TAG, "listFiles skipped: " + code + " " + message);
            }
        });
    }

    public boolean toggleMic() {
        if (webRtcManager == null || !webRtcManager.isMicAvailable()) {
            return false;
        }
        boolean next = !selfMediaState.micEnabled;
        try {
            webRtcManager.setMicEnabled(next);
        } catch (Exception e) {
            Log.e(TAG, "toggleMic failed", e);
            return selfMediaState.micEnabled;
        }
        selfMediaState.micEnabled = next;
        emitPresence();
        for (SessionListener l : listeners) l.onParticipantsChanged();
        return next;
    }

    public boolean toggleCamera() {
        if (webRtcManager == null || !webRtcManager.isCamAvailable()) {
            return false;
        }
        boolean next = !selfMediaState.cameraEnabled;
        try {
            webRtcManager.setCamEnabled(next);
        } catch (Exception e) {
            Log.e(TAG, "toggleCamera failed", e);
            return selfMediaState.cameraEnabled;
        }
        selfMediaState.cameraEnabled = next;
        emitPresence();
        for (SessionListener l : listeners) l.onParticipantsChanged();
        return next;
    }

    public void applyAudioSettings() {
        if (webRtcManager != null) {
            webRtcManager.applyAudioSettingsFromPrefs();
        }
    }

    /** Live camera switch from Settings while a meeting is active. */
    public void applyCameraSelection(String cameraId) {
        if (webRtcManager != null && cameraId != null) {
            webRtcManager.switchCamera(cameraId);
        }
    }

    public boolean isRejoining() {
        return rejoining;
    }

    public boolean isConnectionLost() {
        return connectionLost;
    }

    private void cancelConnectionLostTimeout() {
        if (connectionLostTimeoutRunnable != null) {
            mainHandler.removeCallbacks(connectionLostTimeoutRunnable);
            connectionLostTimeoutRunnable = null;
        }
    }

    private void scheduleConnectionLostTimeout() {
        cancelConnectionLostTimeout();
        connectionLostTimeoutRunnable = () -> {
            connectionLostTimeoutRunnable = null;
            if (inRoom && connectionLost && !signalingClient.isConnected()) {
                notifyRejoinFailed("Mất kết nối tới máy chủ. Vui lòng kiểm tra mạng và thử lại.");
            }
        };
        mainHandler.postDelayed(connectionLostTimeoutRunnable, REJOIN_DIALOG_DELAY_MS);
    }

    private void notifyRejoinFailed(String message) {
        for (SessionListener l : listeners) {
            l.onRejoinFailed(message != null && !message.isEmpty()
                    ? message : "Không thể kết nối lại phòng họp.");
        }
    }

    /**
     * Manual rejoin (from the "Kết nối phòng họp bị gián đoạn" dialog / "Vào lại phòng" button).
     * Reconnects Socket.IO if needed, then emits room:join again with the same roomId.
     */
    public void rejoinNow(SimpleCallback callback) {
        if (!inRoom || roomId == null) {
            if (callback != null) callback.onError("NOT_IN_ROOM", "Bạn chưa ở trong phòng họp.");
            return;
        }
        if (rejoining) {
            pendingRejoinCallback = callback;
            return;
        }
        if (signalingClient.isConnected()) {
            performRejoin(callback);
            return;
        }
        if (callback != null) {
            // Reconnect notifications are delivered through the SessionListener callbacks.
            pendingRejoinCallback = callback;
        }
        connectionLost = true;
        for (SessionListener l : listeners) l.onReconnecting();
        scheduleConnectionLostTimeout();
        signalingClient.connect(new SignalingClient.ConnectCallback() {
            @Override
            public void onConnected(String socketId) {
                if (!inRoom || roomId == null) return;
                connectionLost = false;
                cancelConnectionLostTimeout();
                performRejoin(null);
            }

            @Override
            public void onError(String message) {
                SimpleCallback pending = pendingRejoinCallback;
                pendingRejoinCallback = null;
                if (callback != null) callback.onError("NETWORK_ERROR", message);
                if (pending != null && pending != callback) pending.onError("NETWORK_ERROR", message);
                for (SessionListener l : listeners) l.onRejoinFailed(message);
            }
        });
    }

    private void performRejoin(SimpleCallback callback) {
        if (!inRoom || roomId == null) {
            if (callback != null) callback.onError("NOT_IN_ROOM", "Bạn chưa ở trong phòng họp.");
            return;
        }
        if (rejoining) {
            if (callback != null) pendingRejoinCallback = callback;
            return;
        }
        rejoining = true;
        connectionLost = false;
        cancelConnectionLostTimeout();

        final String targetRoom = roomId;
        final boolean wasSharingLocal = webRtcManager != null && webRtcManager.isSharingScreen();
        MediaState joinState = selfMediaState.copy();
        joinState.sharing = false;
        Log.d(TAG, "Rejoining room " + targetRoom + " via room:join");
        signalingClient.joinRoom(targetRoom, displayName, joinState, new SignalingClient.AckCallback() {
            @Override
            public void onResult(JSONObject res) {
                if (!inRoom || roomId == null) {
                    rejoining = false;
                    pendingRejoinCallback = null;
                    return;
                }
                handleRejoinedRoom(res, wasSharingLocal);
                SimpleCallback pending = pendingRejoinCallback;
                pendingRejoinCallback = null;
                if (callback != null) callback.onSuccess();
                if (pending != null && pending != callback) pending.onSuccess();
            }

            @Override
            public void onError(String code, String message) {
                rejoining = false;
                if (!inRoom) {
                    pendingRejoinCallback = null;
                    return;
                }
                Log.w(TAG, "Rejoin failed: " + code + " - " + message);
                if ("DISCONNECTED".equals(code) || "TIMEOUT".equals(code)) {
                    if (!signalingClient.isConnected()) {
                        connectionLost = true;
                        scheduleConnectionLostTimeout();
                    }
                }
                SimpleCallback pending = pendingRejoinCallback;
                pendingRejoinCallback = null;
                if (callback != null) callback.onError(code, message);
                if (pending != null && pending != callback) pending.onError(code, message);
                if (callback == null) {
                    notifyRejoinFailed(message);
                }
            }
        });
    }

    private void handleRejoinedRoom(JSONObject res, boolean wasSharingLocal) {
        rejoining = false;
        connectionLost = false;
        cancelConnectionLostTimeout();

        String newSelfId = res.optString("selfId", signalingClient.getSocketId());
        if (newSelfId != null && !newSelfId.isEmpty()) selfId = newSelfId;
        String returnedRoomId = res.optString("roomId", "");
        if (!returnedRoomId.isEmpty()) roomId = returnedRoomId;

        shareState = ShareState.fromJson(res.optJSONObject("shareState"));
        shareToken = null;
        selfMediaState.sharing = false;

        // Old socket.id peers are stale: tear down WebRTC sessions and rebuild from server members.
        if (webRtcManager != null) {
            webRtcManager.closeAllPeers();
            webRtcManager.setSelfId(selfId);
        }
        peers.clear();
        List<PeerInfo> initialPeers = SignalingClient.parsePeers(res.optJSONArray("peers"));
        for (PeerInfo p : initialPeers) {
            peers.put(p.peerId, p);
        }
        if (webRtcManager != null) {
            for (PeerInfo p : initialPeers) {
                webRtcManager.connectToPeer(p.peerId);
            }
            webRtcManager.applyAudioSettingsFromPrefs();
        }

        fetchExistingFiles();
        Log.d(TAG, "Rejoined room " + roomId + " selfId=" + selfId + " peers=" + initialPeers.size());

        for (SessionListener l : listeners) {
            l.onParticipantsChanged();
            l.onShareStateChanged(shareState);
            l.onRejoined();
        }
        rejoinShareIfNeeded(wasSharingLocal);
    }

    private void rejoinShareIfNeeded(boolean wasSharingLocal) {
        if (!wasSharingLocal || webRtcManager == null || !webRtcManager.isSharingScreen() || roomId == null) return;
        String currentRoom = roomId;
        if (shareState.isAnyoneSharing() && (selfId == null || !selfId.equals(shareState.ownerId))) {
            // Someone else already owns the share token after reconnect: stop local capture.
            webRtcManager.stopScreenCapture();
            emitPresence();
            for (SessionListener l : listeners) {
                l.onShareStateChanged(shareState);
                l.onParticipantsChanged();
            }
            return;
        }
        signalingClient.requestShare(currentRoom, new SignalingClient.AckCallback() {
            @Override
            public void onResult(JSONObject res) {
                if (!inRoom || roomId == null) return;
                shareToken = res.optString("token", null);
                shareState = ShareState.fromJson(res.optJSONObject("shareState"));
                selfMediaState.sharing = shareToken != null;
                if (webRtcManager != null) {
                    webRtcManager.publishScreenTrackToPeers();
                }
                emitPresence();
                for (SessionListener l : listeners) {
                    l.onShareStateChanged(shareState);
                    l.onParticipantsChanged();
                }
            }

            @Override
            public void onError(String code, String message) {
                selfMediaState.sharing = false;
                if (webRtcManager != null) {
                    webRtcManager.stopScreenCapture();
                }
                emitPresence();
                for (SessionListener l : listeners) {
                    l.onShareStateChanged(shareState);
                    l.onParticipantsChanged();
                }
            }
        });
    }

    private void emitPresence() {
        if (inRoom && roomId != null) {
            signalingClient.updatePresence(roomId, selfMediaState);
        }
    }

    /**
     * Request exclusive share token after MediaProjection consent is granted.
     * If server returns SHARE_BUSY, immediately stops local screen capture.
     */
    public void startScreenShare(Intent mediaProjectionData, SimpleCallback callback) {
        if (!inRoom || roomId == null || webRtcManager == null) {
            callback.onError("NOT_IN_ROOM", "Bạn chưa ở trong phòng họp.");
            return;
        }
        if (isOtherSharing()) {
            callback.onError("SHARE_BUSY", getSharerDisplayName() + " đang chia sẻ màn hình.");
            return;
        }

        webRtcManager.startScreenCapture(mediaProjectionData, () -> {
            if (!inRoom || roomId == null) {
                if (webRtcManager != null) webRtcManager.stopScreenCapture();
                callback.onError("NOT_IN_ROOM", "Bạn đã rời phòng họp.");
                return;
            }
            signalingClient.requestShare(roomId, new SignalingClient.AckCallback() {
                @Override
                public void onResult(JSONObject res) {
                    shareToken = res.optString("token", null);
                    shareState = ShareState.fromJson(res.optJSONObject("shareState"));
                    selfMediaState.sharing = true;
                    if (webRtcManager != null) {
                        webRtcManager.publishScreenTrackToPeers();
                    }
                    for (SessionListener l : listeners) {
                        l.onShareStateChanged(shareState);
                        l.onParticipantsChanged();
                    }
                    callback.onSuccess();
                }

                @Override
                public void onError(String code, String message) {
                    if (webRtcManager != null) {
                        webRtcManager.stopScreenCapture();
                    }
                    callback.onError(code, message);
                }
            });
        }, () -> callback.onError("CAPTURE_FAILED", "Không thể khởi động chia sẻ màn hình."));
    }

    public void stopScreenShare(SimpleCallback callback) {
        String tokenToRelease = shareToken;
        String currentRoom = roomId;
        shareToken = null;
        selfMediaState.sharing = false;

        if (webRtcManager != null) {
            webRtcManager.stopScreenCapture();
        }

        if (inRoom && currentRoom != null && tokenToRelease != null) {
            signalingClient.releaseShare(currentRoom, tokenToRelease, new SignalingClient.AckCallback() {
                @Override
                public void onResult(JSONObject res) {
                    shareState = ShareState.fromJson(res.optJSONObject("shareState"));
                    for (SessionListener l : listeners) {
                        l.onShareStateChanged(shareState);
                        l.onParticipantsChanged();
                    }
                    if (callback != null) callback.onSuccess();
                }

                @Override
                public void onError(String code, String message) {
                    if (callback != null) callback.onSuccess(); // local capture already stopped
                }
            });
        } else {
            for (SessionListener l : listeners) {
                l.onShareStateChanged(shareState);
                l.onParticipantsChanged();
            }
            if (callback != null) callback.onSuccess();
        }
    }

    public void sendChatMessage(String text, SimpleCallback callback) {
        if (!inRoom || roomId == null) {
            if (callback != null) callback.onError("NOT_IN_ROOM", "Chưa vào phòng họp.");
            return;
        }
        String trimmed = text != null ? text.trim() : "";
        if (trimmed.isEmpty()) {
            if (callback != null) callback.onError("INVALID_INPUT", "Tin nhắn trống.");
            return;
        }
        signalingClient.sendChat(roomId, trimmed, new SignalingClient.AckCallback() {
            @Override
            public void onResult(JSONObject res) {
                JSONObject msgObj = res.optJSONObject("message");
                if (msgObj != null) {
                    ChatMessageItem item = ChatMessageItem.text(
                            msgObj.optString("id", ""),
                            msgObj.optString("senderId", selfId),
                            msgObj.optString("senderName", displayName),
                            msgObj.optString("text", trimmed),
                            msgObj.optLong("timestamp", System.currentTimeMillis())
                    );
                    addMessageDeduplicated(item);
                }
                if (callback != null) callback.onSuccess();
            }

            @Override
            public void onError(String code, String message) {
                if (callback != null) callback.onError(code, message);
            }
        });
    }

    public void uploadFile(Context context, Uri uri, ApiClient.ResultCallback<FileMeta> callback) {
        if (!inRoom || roomId == null || selfId == null) {
            callback.onError("NOT_IN_ROOM", "Chưa vào phòng họp.");
            return;
        }
        apiClient.uploadFile(context, roomId, selfId, uri, callback);
    }

    public void downloadFile(Context context, FileMeta fileMeta, ApiClient.ResultCallback<String> callback) {
        if (!inRoom || roomId == null || selfId == null) {
            callback.onError("NOT_IN_ROOM", "Chưa vào phòng họp.");
            return;
        }
        apiClient.downloadFile(context, roomId, selfId, fileMeta, callback);
    }

    public void leaveMeeting(Runnable onDone) {
        String currentRoom = roomId;
        boolean wasInRoom = inRoom;
        inRoom = false;
        rejoining = false;
        connectionLost = false;
        pendingRejoinCallback = null;
        cancelConnectionLostTimeout();

        if (shareToken != null && wasInRoom && currentRoom != null) {
            signalingClient.releaseShare(currentRoom, shareToken, null);
        }
        shareToken = null;

        if (webRtcManager != null) {
            webRtcManager.dispose();
            webRtcManager = null;
        }

        if (wasInRoom && currentRoom != null && signalingClient.isConnected()) {
            signalingClient.leaveRoom(currentRoom, new SignalingClient.AckCallback() {
                @Override
                public void onResult(JSONObject response) {
                    finishLeaveCleanup();
                    if (onDone != null) onDone.run();
                }

                @Override
                public void onError(String code, String message) {
                    finishLeaveCleanup();
                    if (onDone != null) onDone.run();
                }
            });
        } else {
            finishLeaveCleanup();
            if (onDone != null) onDone.run();
        }
    }

    private void finishLeaveCleanup() {
        signalingClient.disconnect();
        // Leaving the room is the only place where the meeting foreground service is stopped.
        if (appContext != null) {
            MeetingForegroundService.stopMeeting(appContext);
        }
        resetStateOnly();
    }

    private void cleanupOnJoinFailure() {
        signalingClient.disconnect();
        if (appContext != null) {
            MeetingForegroundService.stopMeeting(appContext);
        }
        if (webRtcManager != null) {
            webRtcManager.dispose();
            webRtcManager = null;
        }
        resetStateOnly();
    }

    private void resetStateOnly() {
        roomId = null;
        selfId = null;
        shareToken = null;
        shareState = new ShareState(0, null);
        meetingStartTimeMs = 0L;
        inRoom = false;
        chatVisible = false;
        unreadChatCount = 0;
        rejoining = false;
        connectionLost = false;
        pendingRejoinCallback = null;
        cancelConnectionLostTimeout();
        peers.clear();
        messages.clear();
        seenMessageIds.clear();
        seenFileIds.clear();
    }

    private void addMessageDeduplicated(ChatMessageItem item) {
        if (item == null) return;
        if (item.isFile()) {
            if (!seenFileIds.add(item.file.fileId)) return;
        } else if (item.id != null && !item.id.isEmpty()) {
            if (!seenMessageIds.add(item.id)) return;
        }
        messages.add(item);
        if (!chatVisible && (selfId == null || !selfId.equals(item.senderId))) {
            unreadChatCount++;
            for (SessionListener l : listeners) l.onUnreadCountChanged(unreadChatCount);
        }
        for (SessionListener l : listeners) l.onChatMessageAdded(item);
    }

    // ---- SignalingClient.EventListener ----

    @Override
    public void onPeerJoined(PeerInfo peer) {
        peers.put(peer.peerId, peer);
        if (webRtcManager != null) {
            webRtcManager.connectToPeer(peer.peerId);
        }
        for (SessionListener l : listeners) l.onParticipantsChanged();
    }

    @Override
    public void onPeerLeft(String peerId) {
        peers.remove(peerId);
        if (webRtcManager != null) {
            webRtcManager.removePeer(peerId);
        }
        for (SessionListener l : listeners) l.onParticipantsChanged();
    }

    @Override
    public void onWebRtcSignal(String fromPeerId, JSONObject payload) {
        if (webRtcManager != null) {
            webRtcManager.handleSignal(fromPeerId, payload);
        }
    }

    @Override
    public void onSignalError(String code, String message) {
        Log.w(TAG, "Signal error: " + code + " - " + message);
    }

    @Override
    public void onPresenceUpdated(String peerId, MediaState mediaState) {
        if (selfId != null && selfId.equals(peerId)) {
            selfMediaState = mediaState;
        } else {
            PeerInfo peer = peers.get(peerId);
            if (peer != null) {
                peer.mediaState = mediaState;
            }
        }
        for (SessionListener l : listeners) l.onParticipantsChanged();
    }

    @Override
    public void onShareStateChanged(ShareState newShareState) {
        shareState = newShareState;
        boolean selfStillSharer = selfId != null && selfId.equals(newShareState.ownerId);
        selfMediaState.sharing = selfStillSharer;
        if (!selfStillSharer && shareToken != null) {
            shareToken = null;
            if (webRtcManager != null && webRtcManager.isSharingScreen()) {
                webRtcManager.stopScreenCapture();
            }
        }
        for (SessionListener l : listeners) {
            l.onShareStateChanged(shareState);
            l.onParticipantsChanged();
        }
    }

    @Override
    public void onChatMessage(ChatMessageItem message) {
        addMessageDeduplicated(message);
    }

    @Override
    public void onChatFile(ChatMessageItem fileMessage) {
        addMessageDeduplicated(fileMessage);
    }

    @Override
    public void onConnectionLost(String reason) {
        if (!inRoom || roomId == null) {
            pendingRejoinCallback = null;
            return;
        }
        connectionLost = true;
        Log.w(TAG, "Signaling transport lost while in room: " + reason + " -> waiting for auto-reconnect");
        for (SessionListener l : listeners) {
            l.onReconnecting();
        }
        scheduleConnectionLostTimeout();
    }

    @Override
    public void onReconnected(String socketId) {
        if (!inRoom || roomId == null) {
            pendingRejoinCallback = null;
            return;
        }
        Log.d(TAG, "Socket.IO reconnected socket.id=" + socketId + " -> auto rejoining room " + roomId);
        connectionLost = false;
        cancelConnectionLostTimeout();
        performRejoin(null);
    }

    @Override
    public void onDisconnected(String reason) {
        if (!inRoom) return;
        Log.w(TAG, "Session disconnected while in room: " + reason);
        inRoom = false;
        rejoining = false;
        connectionLost = false;
        pendingRejoinCallback = null;
        cancelConnectionLostTimeout();
        shareToken = null;
        if (webRtcManager != null) {
            webRtcManager.dispose();
            webRtcManager = null;
        }
        if (appContext != null) {
            MeetingForegroundService.stopMeeting(appContext);
        }
        for (SessionListener l : listeners) {
            l.onSessionDisconnected(reason);
        }
    }

    // ---- WebRtcManager.MediaEventListener ----

    @Override
    public void onRemoteVideoChanged(String peerId, String source, boolean active) {
        for (SessionListener l : listeners) {
            l.onRemoteVideoChanged(peerId, source, active);
        }
    }

    @Override
    public void onScreenShareStoppedBySystem() {
        stopScreenShare(null);
    }

    public static List<PeerInfo> emptyPeers() {
        return Collections.emptyList();
    }
}
