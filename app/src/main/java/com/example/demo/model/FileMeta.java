package com.example.demo.model;

import org.json.JSONObject;

public class FileMeta {
    public final String fileId;
    public final String name;
    public final long size;
    public final String mimeType;
    public final String downloadUrl;
    public final String senderId;
    public final String senderName;
    public final long uploadedAt;

    public FileMeta(String fileId, String name, long size, String mimeType,
                    String downloadUrl, String senderId, String senderName, long uploadedAt) {
        this.fileId = fileId;
        this.name = name;
        this.size = size;
        this.mimeType = mimeType;
        this.downloadUrl = downloadUrl;
        this.senderId = senderId;
        this.senderName = senderName;
        this.uploadedAt = uploadedAt;
    }

    public static FileMeta fromJson(JSONObject obj) {
        if (obj == null) return null;
        String fileId = obj.optString("fileId", "");
        if (fileId.isEmpty()) return null;
        return new FileMeta(
                fileId,
                obj.optString("name", "file"),
                obj.optLong("size", 0),
                obj.optString("mimeType", "application/octet-stream"),
                obj.optString("downloadUrl", ""),
                obj.optString("senderId", ""),
                obj.optString("senderName", "Participant"),
                obj.optLong("uploadedAt", System.currentTimeMillis())
        );
    }

    public String getFormattedSize() {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        return String.format("%.1f MB", size / (1024.0 * 1024.0));
    }
}
