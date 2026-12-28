package com.example.demo.model;

public class ChatMessageItem {
    public final String id;
    public final String senderId;
    public final String senderName;
    public final String text;       // non-null for text message
    public final FileMeta file;     // non-null for file message
    public final long timestamp;

    public static ChatMessageItem text(String id, String senderId, String senderName, String text, long timestamp) {
        return new ChatMessageItem(id, senderId, senderName, text, null, timestamp);
    }

    public static ChatMessageItem file(String id, String senderId, String senderName, FileMeta file, long timestamp) {
        return new ChatMessageItem(id, senderId, senderName, null, file, timestamp);
    }

    private ChatMessageItem(String id, String senderId, String senderName,
                            String text, FileMeta file, long timestamp) {
        this.id = id;
        this.senderId = senderId;
        this.senderName = senderName != null ? senderName : "Participant";
        this.text = text;
        this.file = file;
        this.timestamp = timestamp;
    }

    public boolean isFile() {
        return file != null;
    }
}
