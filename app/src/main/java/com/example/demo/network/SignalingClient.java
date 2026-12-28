package com.example.demo.network;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.demo.BuildConfig;
import com.example.demo.model.ChatMessageItem;
import com.example.demo.model.FileMeta;
import com.example.demo.model.MediaState;
import com.example.demo.model.PeerInfo;
import com.example.demo.model.ShareState;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.socket.client.Ack;
import io.socket.client.IO;
import io.socket.client.Manager;
import io.socket.client.Socket;

/**
 * Socket.IO v4 signaling client using io.socket:socket.io-client 2.1.x.
 * All callbacks are dispatched on the Android main thread.
 */
public class SignalingClient {
    private static final String TAG = "SignalingClient";
    public static final long CONNECT_TIMEOUT_MS = 30_000L;
    public static final long ACK_TIMEOUT_MS = 8_000L;

    public interface ConnectCallback {
        void onConnected(String socketId);
        void onError(String message);
    }

    public interface AckCallback {
        void onResult(JSONObject response);
        void onError(String code, String message);
    }

    public interface EventListener {
        void onPeerJoined(PeerInfo peer);
        void onPeerLeft(String peerId);
        void onWebRtcSignal(String fromPeerId, JSONObject payload);
        void onSignalError(String code, String message);
        void onPresenceUpdated(String peerId, MediaState mediaState);
        void onShareStateChanged(ShareState shareState);
        void onChatMessage(ChatMessageItem message);
        void onChatFile(ChatMessageItem fileMessage);
        void onDisconnected(String reason);

        /** Socket.IO lost its transport (will auto-reconnect); the room on the server may forget us. */
        default void onConnectionLost(String reason) {}

        /** Socket.IO reconnected with a new socket.id; the room must be re-joined. */
        default void onReconnected(String socketId) {}
    }

    private Socket socket;
    private EventListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final String serverUrl;

    public SignalingClient() {
        this.serverUrl = BuildConfig.SIGNALING_URL.replaceAll("/+$", "");
    }

    public void setEventListener(EventListener listener) {
        this.listener = listener;
    }

    public boolean isConnected() {
        return socket != null && socket.connected();
    }

    public String getSocketId() {
        return socket != null ? socket.id() : null;
    }

    public void connect(ConnectCallback callback) {
        if (socket != null && socket.connected() && socket.id() != null) {
            mainHandler.post(() -> callback.onConnected(socket.id()));
            return;
        }
        disconnectInternal();

        try {
            IO.Options options = new IO.Options();
            options.forceNew = true;
            // Rooms are keyed by ephemeral socket.id, so after a reconnect a new socket.id is
            // created and MeetingSessionManager has to emit room:join again (auto-rejoin).
            options.reconnection = true;
            options.reconnectionAttempts = Integer.MAX_VALUE;
            options.reconnectionDelay = 1000L;
            options.reconnectionDelayMax = 5000L;
            options.randomizationFactor = 0.5;
            options.timeout = CONNECT_TIMEOUT_MS;
            options.transports = new String[]{"polling", "websocket"};

            Log.d(TAG, "Connecting to " + serverUrl + " ...");
            socket = IO.socket(URI.create(serverUrl), options);
        } catch (Exception e) {
            mainHandler.post(() -> callback.onError("URL backend không hợp lệ: " + e.getMessage()));
            return;
        }

        AtomicBoolean settled = new AtomicBoolean(false);
        Runnable timeoutRunnable = () -> {
            if (settled.compareAndSet(false, true)) {
                disconnectInternal();
                callback.onError("Kết nối tới máy chủ quá thời gian (timeout). Server Render có thể đang khởi động, vui lòng thử lại.");
            }
        };
        mainHandler.postDelayed(timeoutRunnable, CONNECT_TIMEOUT_MS + 2000L);

        socket.on(Socket.EVENT_CONNECT, args -> {
            mainHandler.removeCallbacks(timeoutRunnable);
            String id = socket != null ? socket.id() : null;
            Log.d(TAG, "Connected socket.id=" + id);
            if (settled.compareAndSet(false, true)) {
                mainHandler.post(() -> callback.onConnected(id));
            } else {
                // Reconnected after a transport drop: Socket.IO reuses this same socket listener.
                Log.d(TAG, "Reconnected socket.id=" + id);
                if (listener != null) {
                    mainHandler.post(() -> listener.onReconnected(id));
                }
            }
        });

        socket.on(Socket.EVENT_CONNECT_ERROR, args -> {
            mainHandler.removeCallbacks(timeoutRunnable);
            String err = (args != null && args.length > 0 && args[0] != null) ? args[0].toString() : "Không thể kết nối máy chủ.";
            Log.w(TAG, "Connect error: " + err);
            if (settled.compareAndSet(false, true)) {
                disconnectInternal();
                mainHandler.post(() -> callback.onError(err));
            }
        });

        socket.on(Socket.EVENT_DISCONNECT, args -> {
            String reason = (args != null && args.length > 0 && args[0] != null) ? args[0].toString() : "disconnected";
            Log.d(TAG, "Disconnected: " + reason);
            if (listener != null) {
                mainHandler.post(() -> listener.onConnectionLost(reason));
            }
            if ("io server disconnect".equals(reason)) {
                // Socket.IO does not auto-reconnect when the server closed the namespace;
                // schedule a manual reconnect so the session can recover by itself.
                final Socket disconnectedSocket = socket;
                mainHandler.postDelayed(() -> {
                    if (disconnectedSocket != null && disconnectedSocket == socket && !disconnectedSocket.connected()) {
                        try {
                            Log.d(TAG, "Manual reconnect after io server disconnect");
                            disconnectedSocket.connect();
                        } catch (Exception e) {
                            Log.w(TAG, "Manual reconnect failed: " + e.getMessage());
                        }
                    }
                }, 1500L);
            }
        });

        // Log Socket.IO manager reconnect attempts for easier debugging.
        try {
            Manager manager = socket.io();
            if (manager != null) {
                manager.on(Manager.EVENT_RECONNECT_ATTEMPT, args -> {
                    String attempt = (args != null && args.length > 0 && args[0] != null) ? args[0].toString() : "?";
                    Log.d(TAG, "Socket.IO reconnect attempt #" + attempt);
                });
                manager.on(Manager.EVENT_RECONNECT_ERROR, args -> {
                    String err = (args != null && args.length > 0 && args[0] != null) ? args[0].toString() : "?";
                    Log.w(TAG, "Socket.IO reconnect error: " + err);
                });
            }
        } catch (Exception ignored) {
        }

        registerRoomEvents(socket);
        socket.connect();
    }

    private void registerRoomEvents(Socket s) {
        s.on("peer:joined", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            PeerInfo peer = PeerInfo.fromJson((JSONObject) args[0]);
            if (peer != null) {
                Log.d(TAG, "peer:joined peerId=" + peer.peerId + " name=" + peer.displayName);
                mainHandler.post(() -> listener.onPeerJoined(peer));
            }
        });

        s.on("peer:left", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            String peerId = ((JSONObject) args[0]).optString("peerId", "");
            if (!peerId.isEmpty()) {
                Log.d(TAG, "peer:left peerId=" + peerId);
                mainHandler.post(() -> listener.onPeerLeft(peerId));
            }
        });

        s.on("webrtc:signal", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            JSONObject data = (JSONObject) args[0];
            String from = data.optString("from", "");
            JSONObject payload = data.optJSONObject("payload");
            if (!from.isEmpty() && payload != null) {
                String kind = payload.has("description") ? ("desc:" + payload.optJSONObject("description").optString("type"))
                        : payload.has("candidate") ? "candidate"
                        : payload.has("media") ? "media" : "unknown";
                Log.d(TAG, "<- webrtc:signal from=" + from + " kind=" + kind);
                mainHandler.post(() -> listener.onWebRtcSignal(from, payload));
            }
        });

        s.on("signal:error", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            JSONObject data = (JSONObject) args[0];
            String code = data.optString("code", "SIGNAL_ERROR");
            String msg = data.optString("message", "Lỗi tín hiệu WebRTC.");
            Log.w(TAG, "signal:error " + code + ": " + msg);
            mainHandler.post(() -> listener.onSignalError(code, msg));
        });

        s.on("presence:updated", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            JSONObject data = (JSONObject) args[0];
            String peerId = data.optString("peerId", "");
            MediaState state = MediaState.fromJson(data.optJSONObject("mediaState"));
            if (!peerId.isEmpty()) {
                mainHandler.post(() -> listener.onPresenceUpdated(peerId, state));
            }
        });

        s.on("share:state", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            ShareState state = ShareState.fromJson((JSONObject) args[0]);
            mainHandler.post(() -> listener.onShareStateChanged(state));
        });

        s.on("chat:message", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            JSONObject data = (JSONObject) args[0];
            ChatMessageItem msg = ChatMessageItem.text(
                    data.optString("id", ""),
                    data.optString("senderId", ""),
                    data.optString("senderName", "Participant"),
                    data.optString("text", ""),
                    data.optLong("timestamp", System.currentTimeMillis())
            );
            mainHandler.post(() -> listener.onChatMessage(msg));
        });

        s.on("chat:file", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject) || listener == null) return;
            JSONObject data = (JSONObject) args[0];
            FileMeta file = FileMeta.fromJson(data.optJSONObject("file"));
            if (file != null) {
                ChatMessageItem msg = ChatMessageItem.file(
                        data.optString("id", file.fileId),
                        data.optString("senderId", file.senderId),
                        data.optString("senderName", file.senderName),
                        file,
                        data.optLong("timestamp", file.uploadedAt)
                );
                mainHandler.post(() -> listener.onChatFile(msg));
            }
        });
    }

    public void createRoom(String displayName, MediaState mediaState, AckCallback callback) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("displayName", displayName);
            payload.put("mediaState", mediaState.toJson());
        } catch (JSONException ignored) {
        }
        emitWithAck("room:create", payload, callback);
    }

    public void joinRoom(String roomId, String displayName, MediaState mediaState, AckCallback callback) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("roomId", roomId);
            payload.put("displayName", displayName);
            payload.put("mediaState", mediaState.toJson());
        } catch (JSONException ignored) {
        }
        emitWithAck("room:join", payload, callback);
    }

    public void leaveRoom(String roomId, AckCallback callback) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("roomId", roomId);
        } catch (JSONException ignored) {
        }
        emitWithAck("room:leave", payload, callback);
    }

    public void sendSignal(String roomId, String toPeerId, JSONObject signalPayload) {
        if (socket == null || !socket.connected()) return;
        JSONObject data = new JSONObject();
        try {
            data.put("roomId", roomId);
            data.put("to", toPeerId);
            data.put("payload", signalPayload);
            String kind = signalPayload.has("description") ? ("desc:" + signalPayload.optJSONObject("description").optString("type"))
                    : signalPayload.has("candidate") ? "candidate"
                    : signalPayload.has("media") ? "media" : "unknown";
            Log.d(TAG, "-> webrtc:signal to=" + toPeerId + " kind=" + kind);
            socket.emit("webrtc:signal", data);
        } catch (JSONException ignored) {
        }
    }

    public void updatePresence(String roomId, MediaState mediaState) {
        if (socket == null || !socket.connected()) return;
        JSONObject data = new JSONObject();
        try {
            data.put("roomId", roomId);
            data.put("mediaState", mediaState.toJson());
            socket.emit("presence:update", data);
        } catch (JSONException ignored) {
        }
    }

    public void requestShare(String roomId, AckCallback callback) {
        JSONObject data = new JSONObject();
        try {
            data.put("roomId", roomId);
        } catch (JSONException ignored) {
        }
        emitWithAck("share:request", data, callback);
    }

    public void releaseShare(String roomId, String token, AckCallback callback) {
        JSONObject data = new JSONObject();
        try {
            data.put("roomId", roomId);
            data.put("token", token != null ? token : "");
        } catch (JSONException ignored) {
        }
        emitWithAck("share:release", data, callback);
    }

    public void sendChat(String roomId, String text, AckCallback callback) {
        JSONObject data = new JSONObject();
        try {
            data.put("roomId", roomId);
            data.put("text", text);
        } catch (JSONException ignored) {
        }
        emitWithAck("chat:send", data, callback);
    }

    private void emitWithAck(String event, JSONObject payload, AckCallback callback) {
        if (socket == null || !socket.connected()) {
            if (callback != null) {
                mainHandler.post(() -> callback.onError("DISCONNECTED", "Chưa kết nối tới máy chủ."));
            }
            return;
        }

        AtomicBoolean settled = new AtomicBoolean(false);
        Runnable timeoutRunnable = () -> {
            if (settled.compareAndSet(false, true) && callback != null) {
                callback.onError("TIMEOUT", "Hết thời gian chờ phản hồi từ máy chủ (" + event + ").");
            }
        };
        mainHandler.postDelayed(timeoutRunnable, ACK_TIMEOUT_MS);

        socket.emit(event, payload, (Ack) args -> {
            mainHandler.removeCallbacks(timeoutRunnable);
            if (!settled.compareAndSet(false, true) || callback == null) return;

            if (args == null || args.length == 0 || !(args[0] instanceof JSONObject)) {
                Log.w(TAG, "ACK invalid for " + event);
                mainHandler.post(() -> callback.onError("INVALID_RESPONSE", "Phản hồi server không hợp lệ."));
                return;
            }
            JSONObject res = (JSONObject) args[0];
            if (res.optBoolean("ok", false)) {
                Log.d(TAG, "ACK OK for " + event + (res.has("roomId") ? " roomId=" + res.optString("roomId") : ""));
                mainHandler.post(() -> callback.onResult(res));
            } else {
                JSONObject err = res.optJSONObject("error");
                String code = err != null ? err.optString("code", "ERROR") : "ERROR";
                String msg = err != null ? err.optString("message", "Thao tác thất bại.") : "Thao tác thất bại.";
                Log.w(TAG, "ACK ERROR for " + event + ": " + code + " - " + msg);
                mainHandler.post(() -> callback.onError(code, msg));
            }
        });
    }

    public void disconnect() {
        disconnectInternal();
    }

    private void disconnectInternal() {
        if (socket != null) {
            try {
                socket.off();
                socket.disconnect();
                socket.close();
            } catch (Exception ignored) {
            }
            socket = null;
        }
    }

    public static List<PeerInfo> parsePeers(JSONArray arr) {
        List<PeerInfo> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            PeerInfo peer = PeerInfo.fromJson(arr.optJSONObject(i));
            if (peer != null) list.add(peer);
        }
        return list;
    }
}
