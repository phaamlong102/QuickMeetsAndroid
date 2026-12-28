package com.example.demo.model;

import org.json.JSONObject;

public class PeerInfo {
    public final String peerId;
    public String displayName;
    public MediaState mediaState;

    public PeerInfo(String peerId, String displayName, MediaState mediaState) {
        this.peerId = peerId;
        this.displayName = displayName != null ? displayName : "Participant";
        this.mediaState = mediaState != null ? mediaState : new MediaState(false, false, false, false, false);
    }

    public static PeerInfo fromJson(JSONObject obj) {
        if (obj == null) return null;
        String peerId = obj.optString("peerId", "");
        if (peerId.isEmpty()) return null;
        String name = obj.optString("displayName", "Participant");
        MediaState state = MediaState.fromJson(obj.optJSONObject("mediaState"));
        return new PeerInfo(peerId, name, state);
    }
}
