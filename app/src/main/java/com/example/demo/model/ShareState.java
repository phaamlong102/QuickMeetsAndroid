package com.example.demo.model;

import org.json.JSONObject;

public class ShareState {
    public int revision;
    public String ownerId; // nullable

    public ShareState(int revision, String ownerId) {
        this.revision = revision;
        this.ownerId = (ownerId == null || ownerId.isEmpty() || "null".equals(ownerId)) ? null : ownerId;
    }

    public static ShareState fromJson(JSONObject obj) {
        if (obj == null) return new ShareState(0, null);
        int rev = obj.optInt("revision", 0);
        String owner = obj.isNull("ownerId") ? null : obj.optString("ownerId", null);
        return new ShareState(rev, owner);
    }

    public boolean isAnyoneSharing() {
        return ownerId != null && !ownerId.isEmpty();
    }
}
