package com.example.demo.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;
import android.util.Size;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Enumerates the REAL camera devices exposed by the Android device and resolves
 * the user's saved preference to a real camera id usable by WebRTC's Camera2Enumerator.
 */
public final class CameraDeviceCatalog {
    private static final String TAG = "CameraDeviceCatalog";

    public static final class CameraOption {
        public final String id;
        public final int facing;
        public final String title;
        public final String subtitle;

        public CameraOption(String id, int facing, String title, String subtitle) {
            this.id = id;
            this.facing = facing;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private CameraDeviceCatalog() {
    }

    /**
     * Lists every camera id returned by the platform camera service with a readable
     * facing/resolution label (Android does not expose marketing camera names to apps).
     */
    public static List<CameraOption> list(Context context) {
        Context app = context.getApplicationContext();
        List<CameraOption> result = new ArrayList<>();
        CameraManager cm = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) return result;

        String[] ids;
        try {
            ids = cm.getCameraIdList();
        } catch (Exception e) {
            Log.w(TAG, "getCameraIdList failed: " + e.getMessage());
            return result;
        }
        if (ids == null || ids.length == 0) return result;

        try {
            Map<Integer, Integer> totals = new HashMap<>();
            Map<String, CameraCharacteristics> charsById = new HashMap<>();
            for (String id : ids) {
                CameraCharacteristics chars = cm.getCameraCharacteristics(id);
                charsById.put(id, chars);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                int key = facing != null ? facing : -1;
                Integer count = totals.get(key);
                totals.put(key, count != null ? count + 1 : 1);
            }

            Map<Integer, Integer> seen = new HashMap<>();
            for (String id : ids) {
                CameraCharacteristics chars = charsById.get(id);
                if (chars == null) continue;
                Integer facingObj = chars.get(CameraCharacteristics.LENS_FACING);
                int facing = facingObj != null ? facingObj : -1;
                Integer seenCount = seen.get(facing);
                int index = (seenCount != null ? seenCount : 0) + 1;
                seen.put(facing, index);

                String baseTitle = facingTitle(facing);
                Integer total = totals.get(facing);
                String title = (total != null && total > 1) ? (baseTitle + " " + index) : baseTitle;

                StringBuilder subtitle = new StringBuilder();
                subtitle.append("Camera ID ").append(id);
                Size pixelSize = null;
                try {
                    pixelSize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
                } catch (Exception ignored) {
                }
                if (pixelSize != null && pixelSize.getWidth() > 0 && pixelSize.getHeight() > 0) {
                    double mp = (pixelSize.getWidth() * (double) pixelSize.getHeight()) / 1_000_000.0;
                    subtitle.append(String.format(Locale.US, " · %.1f MP", mp));
                }
                try {
                    float[] focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                    if (focal != null && focal.length > 0) {
                        subtitle.append(String.format(Locale.US, " · %.1f mm", focal[0]));
                    }
                } catch (Exception ignored) {
                }

                result.add(new CameraOption(id, facing, title, subtitle.toString()));
            }
        } catch (Exception e) {
            Log.w(TAG, "Reading camera characteristics failed: " + e.getMessage());
        }
        return result;
    }

    /**
     * Returns the preferred camera id:
     * 1) saved real camera id if still present,
     * 2) legacy "front"/"back" preference,
     * 3) first available camera.
     */
    public static String resolveCameraId(Context context) {
        Context app = context.getApplicationContext();
        List<CameraOption> options = list(app);
        if (options.isEmpty()) return null;

        SharedPreferences prefs = MediaPrefs.get(app);
        String savedId = prefs.getString(MediaPrefs.KEY_CAMERA_ID, "");
        if (!TextUtils.isEmpty(savedId)) {
            for (CameraOption option : options) {
                if (option.id.equals(savedId)) return option.id;
            }
        }

        String legacy = prefs.getString(MediaPrefs.KEY_CAMERA_LEGACY, "front");
        int wantedFacing = "back".equalsIgnoreCase(legacy)
                ? CameraCharacteristics.LENS_FACING_BACK
                : CameraCharacteristics.LENS_FACING_FRONT;
        for (CameraOption option : options) {
            if (option.facing == wantedFacing) return option.id;
        }
        return options.get(0).id;
    }

    public static String facingTitle(int facing) {
        if (facing == CameraCharacteristics.LENS_FACING_FRONT) return "Front camera";
        if (facing == CameraCharacteristics.LENS_FACING_BACK) return "Back camera";
        if (facing == CameraCharacteristics.LENS_FACING_EXTERNAL) return "External camera";
        return "Camera";
    }

    public static String legacyFacingValue(int facing) {
        return facing == CameraCharacteristics.LENS_FACING_BACK ? "back" : "front";
    }
}
