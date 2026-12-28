package com.example.demo.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Enumerates the REAL audio output devices currently usable for a call on this
 * Android device (built-in speaker / earpiece, wired headset, Bluetooth headset,
 * USB headset, ...) and resolves the user's saved preference to an actual device.
 */
public final class AudioDeviceCatalog {
    private static final String TAG = "AudioDeviceCatalog";

    public static final class AudioOutput {
        public final int id;
        public final int type;
        public final String name;
        public final String typeLabel;

        public AudioOutput(int id, int type, String name, String typeLabel) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.typeLabel = typeLabel;
        }

        /** Full product name (e.g. "Pixel Buds Pro", "Galaxy Buds3"), or the type label when empty. */
        public String title() {
            return TextUtils.isEmpty(name) ? typeLabel : name;
        }

        /** Human readable device type + system device id, e.g. "Bluetooth headset · ID 12". */
        public String subtitle() {
            return typeLabel + " · ID " + id;
        }
    }

    private AudioDeviceCatalog() {
    }

    /**
     * Returns every real output device that can be selected for communication on this device.
     */
    public static List<AudioOutput> getAvailableOutputs(Context context) {
        Context app = context.getApplicationContext();
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        List<AudioOutput> result = new ArrayList<>();
        if (am == null) return result;

        List<AudioDeviceInfo> devices = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                List<AudioDeviceInfo> commDevices = am.getAvailableCommunicationDevices();
                if (commDevices != null) devices.addAll(commDevices);
            } catch (Exception e) {
                Log.w(TAG, "getAvailableCommunicationDevices failed: " + e.getMessage());
            }
        }
        if (devices.isEmpty()) {
            devices.addAll(getFallbackOutputs(am));
        }

        Set<Integer> seenIds = new HashSet<>();
        for (AudioDeviceInfo device : devices) {
            if (device == null || !seenIds.add(device.getId())) continue;
            String productName = safeProductName(device);
            result.add(new AudioOutput(
                    device.getId(),
                    device.getType(),
                    productName,
                    typeLabel(device.getType())
            ));
        }

        Collections.sort(result, (a, b) -> {
            int ra = typeRank(a.type);
            int rb = typeRank(b.type);
            if (ra != rb) return Integer.compare(ra, rb);
            int nameCmp = a.title().compareToIgnoreCase(b.title());
            if (nameCmp != 0) return nameCmp;
            return Integer.compare(a.id, b.id);
        });
        return result;
    }

    private static List<AudioDeviceInfo> getFallbackOutputs(AudioManager am) {
        List<AudioDeviceInfo> list = new ArrayList<>();
        try {
            AudioDeviceInfo[] outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            if (outputs != null) {
                for (AudioDeviceInfo device : outputs) {
                    if (device != null && device.isSink() && isCallRouteCandidate(device.getType())) {
                        list.add(device);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "getDevices(GET_DEVICES_OUTPUTS) failed: " + e.getMessage());
        }
        return list;
    }

    /**
     * Resolves the saved preference to a real, currently connected {@link AudioDeviceInfo}.
     * Falls back gracefully when the previously selected headset was disconnected.
     */
    public static AudioDeviceInfo findPreferredOutput(Context context, AudioManager am) {
        if (am == null) return null;
        Context app = context.getApplicationContext();
        List<AudioDeviceInfo> available = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                List<AudioDeviceInfo> commDevices = am.getAvailableCommunicationDevices();
                if (commDevices != null) available.addAll(commDevices);
            } catch (Exception e) {
                Log.w(TAG, "getAvailableCommunicationDevices failed: " + e.getMessage());
            }
        }
        if (available.isEmpty()) {
            available.addAll(getFallbackOutputs(am));
        }
        if (available.isEmpty()) return null;

        SharedPreferences prefs = MediaPrefs.get(app);
        int savedId = prefs.getInt(MediaPrefs.KEY_AUDIO_ID, -1);
        int savedType = prefs.getInt(MediaPrefs.KEY_AUDIO_TYPE, -1);
        String savedName = prefs.getString(MediaPrefs.KEY_AUDIO_NAME, "");

        if (savedId != -1) {
            for (AudioDeviceInfo device : available) {
                if (device.getId() == savedId) return device;
            }
        }
        if (savedType != -1) {
            // Same device re-registered with a new id: match type + product name first.
            for (AudioDeviceInfo device : available) {
                if (device.getType() == savedType
                        && safeProductName(device).equalsIgnoreCase(savedName != null ? savedName : "")) {
                    return device;
                }
            }
            for (AudioDeviceInfo device : available) {
                if (device.getType() == savedType) return device;
            }
        }

        // Legacy preference ("speaker" / "earpiece" / "bluetooth")
        String legacy = prefs.getString(MediaPrefs.KEY_AUDIO_LEGACY, "speaker");
        if ("earpiece".equalsIgnoreCase(legacy)) {
            for (AudioDeviceInfo device : available) {
                if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) return device;
            }
        } else if ("bluetooth".equalsIgnoreCase(legacy)) {
            for (AudioDeviceInfo device : available) {
                if (isBluetoothType(device.getType())) return device;
            }
        }
        for (AudioDeviceInfo device : available) {
            if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return device;
        }
        return available.get(0);
    }

    /**
     * Persists the selected real output device so it can be resolved again after id changes.
     */
    public static void saveSelection(SharedPreferences.Editor editor, AudioOutput output) {
        if (editor == null || output == null) return;
        editor.putInt(MediaPrefs.KEY_AUDIO_ID, output.id);
        editor.putString(MediaPrefs.KEY_AUDIO_NAME, output.name);
        editor.putInt(MediaPrefs.KEY_AUDIO_TYPE, output.type);
        if (output.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
            editor.putString(MediaPrefs.KEY_AUDIO_LEGACY, "earpiece");
        } else if (isBluetoothType(output.type)) {
            editor.putString(MediaPrefs.KEY_AUDIO_LEGACY, "bluetooth");
        } else {
            editor.putString(MediaPrefs.KEY_AUDIO_LEGACY, "speaker");
        }
    }

    public static boolean isBluetoothType(int type) {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || type == AudioDeviceInfo.TYPE_BLE_HEADSET
                || type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                || type == AudioDeviceInfo.TYPE_BLE_BROADCAST;
    }

    public static boolean isCallRouteCandidate(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
            case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE:
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
            case AudioDeviceInfo.TYPE_USB_DEVICE:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
            case AudioDeviceInfo.TYPE_USB_ACCESSORY:
            case AudioDeviceInfo.TYPE_TELEPHONY:
            case AudioDeviceInfo.TYPE_AUX_LINE:
            case AudioDeviceInfo.TYPE_LINE_ANALOG:
            case AudioDeviceInfo.TYPE_LINE_DIGITAL:
                return true;
            default:
                return false;
        }
    }

    private static int typeRank(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
                return 0;
            case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE:
                return 1;
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                return 2;
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                return 3;
            case AudioDeviceInfo.TYPE_USB_DEVICE:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
            case AudioDeviceInfo.TYPE_USB_ACCESSORY:
                return 4;
            default:
                return 5;
        }
    }

    private static String safeProductName(AudioDeviceInfo device) {
        CharSequence productName = device.getProductName();
        if (productName == null) return "";
        String value = productName.toString().trim();
        return value;
    }

    /** Human readable label for {@link AudioDeviceInfo} types. */
    public static String typeLabel(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
                return "Built-in speaker";
            case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE:
                return "Built-in earpiece";
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                return "Wired headset";
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                return "Wired headphones";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                return "Bluetooth headset (SCO)";
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                return "Bluetooth audio (A2DP)";
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
                return "Bluetooth LE headset";
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                return "Bluetooth LE speaker";
            case AudioDeviceInfo.TYPE_BLE_BROADCAST:
                return "Bluetooth LE broadcast";
            case AudioDeviceInfo.TYPE_USB_DEVICE:
                return "USB audio device";
            case AudioDeviceInfo.TYPE_USB_HEADSET:
                return "USB headset";
            case AudioDeviceInfo.TYPE_USB_ACCESSORY:
                return "USB audio accessory";
            case AudioDeviceInfo.TYPE_HDMI:
                return "HDMI audio";
            case AudioDeviceInfo.TYPE_HDMI_ARC:
                return "HDMI ARC audio";
            case AudioDeviceInfo.TYPE_HDMI_EARC:
                return "HDMI eARC audio";
            case AudioDeviceInfo.TYPE_TELEPHONY:
                return "Telephony";
            case AudioDeviceInfo.TYPE_AUX_LINE:
                return "Aux line output";
            case AudioDeviceInfo.TYPE_LINE_ANALOG:
                return "Analog line output";
            case AudioDeviceInfo.TYPE_LINE_DIGITAL:
                return "Digital line output";
            case AudioDeviceInfo.TYPE_IP:
                return "Network audio";
            case AudioDeviceInfo.TYPE_BUS:
                return "System bus audio";
            case AudioDeviceInfo.TYPE_DOCK:
                return "Dock audio";
            case AudioDeviceInfo.TYPE_FM:
                return "FM audio";
            default:
                return "Audio output (type " + type + ")";
        }
    }
}
