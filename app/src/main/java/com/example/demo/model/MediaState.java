package com.example.demo.model;

import org.json.JSONException;
import org.json.JSONObject;

public class MediaState {
    public boolean micEnabled;
    public boolean cameraEnabled;
    public boolean micAvailable;
    public boolean cameraAvailable;
    public boolean sharing;

    public MediaState(boolean micEnabled, boolean cameraEnabled,
                      boolean micAvailable, boolean cameraAvailable, boolean sharing) {
        this.micAvailable = micAvailable;
        this.cameraAvailable = cameraAvailable;
        this.micEnabled = micAvailable && micEnabled;
        this.cameraEnabled = cameraAvailable && cameraEnabled;
        this.sharing = sharing;
    }

    public MediaState copy() {
        return new MediaState(micEnabled, cameraEnabled, micAvailable, cameraAvailable, sharing);
    }

    public JSONObject toJson() {
        JSONObject obj = new JSONObject();
        JSONObject avail = new JSONObject();
        try {
            avail.put("microphone", micAvailable);
            avail.put("camera", cameraAvailable);
            obj.put("micEnabled", micAvailable && micEnabled);
            obj.put("cameraEnabled", cameraAvailable && cameraEnabled);
            obj.put("availability", avail);
            obj.put("sharing", sharing);
        } catch (JSONException ignored) {
        }
        return obj;
    }

    public static MediaState fromJson(JSONObject obj) {
        if (obj == null) {
            return new MediaState(false, false, false, false, false);
        }
        JSONObject avail = obj.optJSONObject("availability");
        boolean micAvail = avail != null && avail.optBoolean("microphone", false);
        boolean camAvail = avail != null && avail.optBoolean("camera", false);
        boolean micOn = micAvail && obj.optBoolean("micEnabled", false);
        boolean camOn = camAvail && obj.optBoolean("cameraEnabled", false);
        boolean sharing = obj.optBoolean("sharing", false);
        return new MediaState(micOn, camOn, micAvail, camAvail, sharing);
    }
}
