package com.example.demo.network;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.demo.BuildConfig;
import com.example.demo.model.FileMeta;

import org.json.JSONArray;
import org.json.JSONObject;
import org.webrtc.PeerConnection;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class ApiClient {
    private static final String TAG = "ApiClient";
    public static final long MAX_FILE_SIZE_BYTES = 20L * 1024 * 1024;

    public interface ResultCallback<T> {
        void onSuccess(T result);
        void onError(String code, String message);
    }

    private final String baseUrl;
    private final OkHttpClient client;
    private final OkHttpClient wakeupClient;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public ApiClient() {
        this.baseUrl = BuildConfig.SIGNALING_URL.replaceAll("/+$", "");
        this.client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build();
        this.wakeupClient = new OkHttpClient.Builder()
                .connectTimeout(60, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build();
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    /**
     * Call GET /health silently on app startup to wake Render Free tier.
     */
    public void wakeUpServer() {
        Request request = new Request.Builder()
                .url(baseUrl + "/health")
                .get()
                .build();
        wakeupClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                Log.d(TAG, "Health check failed (server may be waking): " + e.getMessage());
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                Log.d(TAG, "Health check OK: HTTP " + response.code());
                response.close();
            }
        });
    }

    /**
     * Fetch STUN/TURN servers from GET /api/ice-servers.
     * Handles both String and JSONArray for "urls" field, and optional username/credential.
     * Falls back to Google STUN on any error.
     */
    public void fetchIceServers(ResultCallback<List<PeerConnection.IceServer>> callback) {
        Request request = new Request.Builder()
                .url(baseUrl + "/api/ice-servers")
                .get()
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                Log.w(TAG, "ICE servers fetch failed, falling back to Google STUN", e);
                postSuccess(callback, defaultStunServers());
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (ResponseBody body = response.body()) {
                    if (!response.isSuccessful() || body == null) {
                        postSuccess(callback, defaultStunServers());
                        return;
                    }
                    JSONObject json = new JSONObject(body.string());
                    JSONArray arr = json.optJSONArray("iceServers");
                    if (arr == null || arr.length() == 0) {
                        postSuccess(callback, defaultStunServers());
                        return;
                    }

                    List<PeerConnection.IceServer> servers = new ArrayList<>();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject item = arr.optJSONObject(i);
                        if (item == null) continue;

                        List<String> urls = new ArrayList<>();
                        Object rawUrls = item.opt("urls");
                        if (rawUrls instanceof String) {
                            String u = ((String) rawUrls).trim();
                            if (!u.isEmpty()) urls.add(u);
                        } else if (rawUrls instanceof JSONArray) {
                            JSONArray urlArr = (JSONArray) rawUrls;
                            for (int j = 0; j < urlArr.length(); j++) {
                                String u = urlArr.optString(j, "").trim();
                                if (!u.isEmpty()) urls.add(u);
                            }
                        }
                        if (urls.isEmpty()) continue;

                        PeerConnection.IceServer.Builder builder = PeerConnection.IceServer.builder(urls);
                        if (item.has("username") && !item.isNull("username")) {
                            builder.setUsername(item.optString("username", ""));
                        }
                        if (item.has("credential") && !item.isNull("credential")) {
                            builder.setPassword(item.optString("credential", ""));
                        }
                        servers.add(builder.createIceServer());
                    }

                    if (servers.isEmpty()) {
                        servers.addAll(defaultStunServers());
                    }
                    Log.d(TAG, "Loaded " + servers.size() + " ICE server entries (provider=" + json.optString("provider") + ")");
                    postSuccess(callback, servers);
                } catch (Exception e) {
                    Log.w(TAG, "Failed to parse ICE servers, falling back to Google STUN", e);
                    postSuccess(callback, defaultStunServers());
                }
            }
        });
    }

    public List<PeerConnection.IceServer> defaultStunServers() {
        List<PeerConnection.IceServer> list = new ArrayList<>();
        list.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        list.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        return list;
    }

    public void listFiles(String roomId, String peerId, ResultCallback<List<FileMeta>> callback) {
        Request request = new Request.Builder()
                .url(baseUrl + "/api/rooms/" + roomId + "/files")
                .header("x-peer-id", peerId)
                .get()
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                postError(callback, "NETWORK_ERROR", "Không thể tải danh sách file: " + e.getMessage());
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (ResponseBody body = response.body()) {
                    String raw = body != null ? body.string() : "{}";
                    JSONObject json = new JSONObject(raw);
                    if (!response.isSuccessful() || !json.optBoolean("ok", false)) {
                        JSONObject err = json.optJSONObject("error");
                        postError(callback,
                                err != null ? err.optString("code", "ERROR") : "HTTP_" + response.code(),
                                err != null ? err.optString("message", "Lỗi tải danh sách file.") : "Lỗi HTTP " + response.code());
                        return;
                    }
                    JSONArray arr = json.optJSONArray("files");
                    List<FileMeta> result = new ArrayList<>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            FileMeta meta = FileMeta.fromJson(arr.optJSONObject(i));
                            if (meta != null) result.add(meta);
                        }
                    }
                    postSuccess(callback, result);
                } catch (Exception e) {
                    postError(callback, "PARSE_ERROR", "Dữ liệu danh sách file không hợp lệ.");
                }
            }
        });
    }

    public void uploadFile(Context context, String roomId, String peerId, Uri uri,
                           ResultCallback<FileMeta> callback) {
        Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                ContentResolver resolver = appContext.getContentResolver();
                String fileName = queryFileName(resolver, uri);
                long fileSize = queryFileSize(resolver, uri);
                String mimeType = resolver.getType(uri);
                if (mimeType == null || mimeType.isEmpty()) {
                    mimeType = "application/octet-stream";
                }

                if (fileSize > MAX_FILE_SIZE_BYTES) {
                    postError(callback, "FILE_TOO_LARGE", "Tệp vượt quá giới hạn tối đa 20 MB.");
                    return;
                }

                byte[] bytes;
                try (InputStream is = resolver.openInputStream(uri)) {
                    if (is == null) {
                        postError(callback, "INVALID_INPUT", "Không thể đọc tệp đã chọn.");
                        return;
                    }
                    bytes = readBytesWithLimit(is, MAX_FILE_SIZE_BYTES);
                    if (bytes == null) {
                        postError(callback, "FILE_TOO_LARGE", "Tệp vượt quá giới hạn tối đa 20 MB.");
                        return;
                    }
                }

                MediaType mediaType = MediaType.parse(mimeType);
                RequestBody fileBody = RequestBody.create(bytes, mediaType);
                MultipartBody multipartBody = new MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("file", fileName, fileBody)
                        .build();

                Request request = new Request.Builder()
                        .url(baseUrl + "/api/rooms/" + roomId + "/files")
                        .header("x-peer-id", peerId)
                        .post(multipartBody)
                        .build();

                try (Response response = client.newCall(request).execute()) {
                    String raw = response.body() != null ? response.body().string() : "{}";
                    JSONObject json = new JSONObject(raw);
                    if (!response.isSuccessful() || !json.optBoolean("ok", false)) {
                        JSONObject err = json.optJSONObject("error");
                        postError(callback,
                                err != null ? err.optString("code", "UPLOAD_FAILED") : "HTTP_" + response.code(),
                                err != null ? err.optString("message", "Upload thất bại.") : "Lỗi HTTP " + response.code());
                        return;
                    }
                    FileMeta meta = FileMeta.fromJson(json.optJSONObject("file"));
                    if (meta == null) {
                        postError(callback, "PARSE_ERROR", "Phản hồi upload không hợp lệ.");
                        return;
                    }
                    postSuccess(callback, meta);
                }
            } catch (Exception e) {
                Log.e(TAG, "Upload error", e);
                postError(callback, "NETWORK_ERROR", "Lỗi gửi file: " + e.getMessage());
            }
        }, "qm-upload").start();
    }

    public void downloadFile(Context context, String roomId, String peerId, FileMeta fileMeta,
                             ResultCallback<String> callback) {
        Context appContext = context.getApplicationContext();
        String url = baseUrl + "/api/rooms/" + roomId + "/files/" + fileMeta.fileId;
        Request request = new Request.Builder()
                .url(url)
                .header("x-peer-id", peerId)
                .get()
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                postError(callback, "NETWORK_ERROR", "Không thể tải file: " + e.getMessage());
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (ResponseBody body = response.body()) {
                    if (!response.isSuccessful() || body == null) {
                        String code = "HTTP_" + response.code();
                        String msg = "Tải file thất bại (HTTP " + response.code() + ").";
                        if (body != null) {
                            try {
                                JSONObject json = new JSONObject(body.string());
                                JSONObject err = json.optJSONObject("error");
                                if (err != null) {
                                    code = err.optString("code", code);
                                    msg = err.optString("message", msg);
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        postError(callback, code, msg);
                        return;
                    }

                    ContentResolver resolver = appContext.getContentResolver();
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, fileMeta.name);
                    values.put(MediaStore.Downloads.MIME_TYPE,
                            fileMeta.mimeType != null && !fileMeta.mimeType.isEmpty()
                                    ? fileMeta.mimeType : "application/octet-stream");
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/QuickMeets");
                    values.put(MediaStore.Downloads.IS_PENDING, 1);

                    Uri destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (destUri == null) {
                        postError(callback, "STORAGE_ERROR", "Không thể tạo file trong thư mục Downloads.");
                        return;
                    }

                    try (InputStream is = body.byteStream();
                         OutputStream os = resolver.openOutputStream(destUri)) {
                        if (os == null) {
                            resolver.delete(destUri, null, null);
                            postError(callback, "STORAGE_ERROR", "Không thể ghi file vào Downloads.");
                            return;
                        }
                        byte[] buf = new byte[8192];
                        int read;
                        while ((read = is.read(buf)) != -1) {
                            os.write(buf, 0, read);
                        }
                        os.flush();
                    } catch (IOException ioEx) {
                        resolver.delete(destUri, null, null);
                        throw ioEx;
                    }

                    ContentValues done = new ContentValues();
                    done.put(MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(destUri, done, null, null);

                    postSuccess(callback, "Downloads/QuickMeets/" + fileMeta.name);
                } catch (Exception e) {
                    Log.e(TAG, "Download error", e);
                    postError(callback, "DOWNLOAD_ERROR", "Lỗi lưu file: " + e.getMessage());
                }
            }
        });
    }

    private String queryFileName(ContentResolver resolver, Uri uri) {
        String name = "file_" + System.currentTimeMillis();
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    String candidate = cursor.getString(idx);
                    if (candidate != null && !candidate.trim().isEmpty()) {
                        name = candidate.trim();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return name;
    }

    private long queryFileSize(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx);
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private byte[] readBytesWithLimit(InputStream is, long maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int read;
        while ((read = is.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                return null;
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private <T> void postSuccess(ResultCallback<T> cb, T value) {
        if (cb == null) return;
        mainHandler.post(() -> cb.onSuccess(value));
    }

    private <T> void postError(ResultCallback<T> cb, String code, String msg) {
        if (cb == null) return;
        mainHandler.post(() -> cb.onError(code, msg));
    }

    public static List<PeerConnection.IceServer> emptyIceList() {
        return Collections.emptyList();
    }
}
