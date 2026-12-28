package com.example.demo;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.demo.media.AudioDeviceCatalog;
import com.example.demo.media.CameraDeviceCatalog;
import com.example.demo.media.MediaPrefs;
import com.example.demo.session.MeetingSessionManager;
import com.example.demo.webrtc.WebRtcManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings screen listing the REAL camera devices and REAL audio output devices of
 * the Android device (full product/type names). Selecting a device persists it and,
 * while a meeting is active, applies it live without leaving the meeting.
 */
public class SettingsActivity extends AppCompatActivity {

    public static final String EXTRA_DARK_THEME = "extra_dark_theme";
    public static final String EXTRA_INITIAL_TAB = "extra_initial_tab"; // "video" or "audio"

    // Legacy keys kept for compatibility
    public static final String PREF_CAMERA = MediaPrefs.KEY_CAMERA_LEGACY; // "front" | "back"
    public static final String PREF_AUDIO = MediaPrefs.KEY_AUDIO_LEGACY;   // "speaker" | "earpiece" | "bluetooth"

    private static final int COLOR_UNSELECTED_ICON = Color.parseColor("#64748B");

    private boolean isDarkTheme = false;
    private boolean isVideoTab = true;

    private String selectedCameraId = null;
    private int selectedAudioId = -1;
    private int selectedAudioType = -1;
    private String selectedAudioName = "";

    private final List<CameraDeviceCatalog.CameraOption> cameraOptions = new ArrayList<>();
    private final List<AudioDeviceCatalog.AudioOutput> audioOptions = new ArrayList<>();
    private final List<OptionRow> cameraRows = new ArrayList<>();
    private final List<OptionRow> audioRows = new ArrayList<>();

    // View references
    private View settingsRoot;
    private TextView tvSettingsTitle;
    private LinearLayout tabContainer;
    private FrameLayout tabVideo;
    private TextView tvTabVideo;
    private FrameLayout tabAudio;
    private TextView tvTabAudio;

    // Video Section
    private LinearLayout layoutVideoSection;
    private TextView tvCameraSectionTitle;
    private LinearLayout layoutCameraOptions;

    // Audio Section
    private LinearLayout layoutAudioSection;
    private TextView tvAudioSectionTitle;
    private LinearLayout layoutAudioOptions;

    private static final class OptionRow {
        final View root;
        final ImageView icon;
        final TextView title;
        final TextView subtitle;
        final ImageView radio;

        OptionRow(View root) {
            this.root = root;
            this.icon = root.findViewById(R.id.ivDeviceIcon);
            this.title = root.findViewById(R.id.tvDeviceTitle);
            this.subtitle = root.findViewById(R.id.tvDeviceSubtitle);
            this.radio = root.findViewById(R.id.ivDeviceRadio);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        if (getIntent() != null) {
            isDarkTheme = getIntent().getBooleanExtra(EXTRA_DARK_THEME, false);
            String initialTab = getIntent().getStringExtra(EXTRA_INITIAL_TAB);
            if ("audio".equalsIgnoreCase(initialTab)) {
                isVideoTab = false;
            }
        }

        initViews();
        applyTheme();
        setupTabs();
        refreshDeviceLists();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Devices (Bluetooth/wired/USB) may be plugged or unplugged while Settings is open.
        refreshDeviceLists();
    }

    private void loadSelection() {
        selectedCameraId = CameraDeviceCatalog.resolveCameraId(this);

        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        AudioDeviceInfo preferred = AudioDeviceCatalog.findPreferredOutput(this, am);
        if (preferred != null) {
            selectedAudioId = preferred.getId();
            selectedAudioType = preferred.getType();
            CharSequence name = preferred.getProductName();
            selectedAudioName = name != null ? name.toString().trim() : "";
        } else {
            selectedAudioId = -1;
            selectedAudioType = -1;
            selectedAudioName = "";
        }
    }

    private void refreshDeviceLists() {
        loadSelection();
        cameraOptions.clear();
        cameraOptions.addAll(CameraDeviceCatalog.list(this));
        if (selectedCameraId == null && !cameraOptions.isEmpty()) {
            selectedCameraId = cameraOptions.get(0).id;
            persistCameraSelection(cameraOptions.get(0));
        }

        audioOptions.clear();
        audioOptions.addAll(AudioDeviceCatalog.getAvailableOutputs(this));
        boolean audioMatch = false;
        for (AudioDeviceCatalog.AudioOutput output : audioOptions) {
            if (output.id == selectedAudioId) {
                audioMatch = true;
                break;
            }
        }
        if (!audioOptions.isEmpty() && !audioMatch) {
            AudioDeviceCatalog.AudioOutput fallback = audioOptions.get(0);
            selectedAudioId = fallback.id;
            selectedAudioType = fallback.type;
            selectedAudioName = fallback.name;
            persistAudioSelection(fallback);
        }

        rebuildCameraOptions();
        rebuildAudioOptions();
    }

    private void initViews() {
        settingsRoot = findViewById(R.id.settingsRoot);
        tvSettingsTitle = findViewById(R.id.tvSettingsTitle);
        tabContainer = findViewById(R.id.tabContainer);
        tabVideo = findViewById(R.id.tabVideo);
        tvTabVideo = findViewById(R.id.tvTabVideo);
        tabAudio = findViewById(R.id.tabAudio);
        tvTabAudio = findViewById(R.id.tvTabAudio);

        layoutVideoSection = findViewById(R.id.layoutVideoSection);
        tvCameraSectionTitle = findViewById(R.id.tvCameraSectionTitle);
        layoutCameraOptions = findViewById(R.id.layoutCameraOptions);

        layoutAudioSection = findViewById(R.id.layoutAudioSection);
        tvAudioSectionTitle = findViewById(R.id.tvAudioSectionTitle);
        layoutAudioOptions = findViewById(R.id.layoutAudioOptions);

        findViewById(R.id.btnDoneSettings).setOnClickListener(v -> {
            finish();
        });
    }

    private void applyTheme() {
        if (isDarkTheme) {
            settingsRoot.setBackgroundColor(ContextCompat.getColor(this, R.color.dark_background));
            tvSettingsTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tabContainer.setBackgroundResource(R.drawable.bg_settings_tab_container_dark);
            tvCameraSectionTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tvAudioSectionTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
        }
    }

    private void setupTabs() {
        tabVideo.setOnClickListener(v -> {
            isVideoTab = true;
            updateTabUI();
        });

        tabAudio.setOnClickListener(v -> {
            isVideoTab = false;
            updateTabUI();
        });

        updateTabUI();
    }

    private void updateTabUI() {
        if (isVideoTab) {
            tabVideo.setBackgroundResource(R.drawable.bg_btn_primary);
            tvTabVideo.setTextColor(Color.WHITE);

            tabAudio.setBackgroundColor(Color.TRANSPARENT);
            tvTabAudio.setTextColor(isDarkTheme ? ContextCompat.getColor(this, R.color.dark_muted) : Color.parseColor("#64748B"));

            layoutVideoSection.setVisibility(View.VISIBLE);
            layoutAudioSection.setVisibility(View.GONE);
        } else {
            tabAudio.setBackgroundResource(R.drawable.bg_btn_primary);
            tvTabAudio.setTextColor(Color.WHITE);

            tabVideo.setBackgroundColor(Color.TRANSPARENT);
            tvTabVideo.setTextColor(isDarkTheme ? ContextCompat.getColor(this, R.color.dark_muted) : Color.parseColor("#64748B"));

            layoutVideoSection.setVisibility(View.GONE);
            layoutAudioSection.setVisibility(View.VISIBLE);
        }
    }

    // ---- Dynamic real device lists ----

    private void rebuildCameraOptions() {
        layoutCameraOptions.removeAllViews();
        cameraRows.clear();
        if (cameraOptions.isEmpty()) {
            addEmptyState(layoutCameraOptions, "Không tìm thấy camera khả dụng trên thiết bị.");
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(this);
        for (CameraDeviceCatalog.CameraOption option : cameraOptions) {
            View rowView = inflater.inflate(R.layout.item_device_option, layoutCameraOptions, false);
            OptionRow row = new OptionRow(rowView);
            bindRowBase(row, R.drawable.ic_camera_outline, option.title, option.subtitle);
            row.root.setOnClickListener(v -> onCameraSelected(option));
            layoutCameraOptions.addView(rowView);
            cameraRows.add(row);
        }
        updateCameraOptionsUI();
    }

    private void rebuildAudioOptions() {
        layoutAudioOptions.removeAllViews();
        audioRows.clear();
        if (audioOptions.isEmpty()) {
            addEmptyState(layoutAudioOptions, "Không tìm thấy thiết bị âm thanh khả dụng trên thiết bị.");
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(this);
        for (AudioDeviceCatalog.AudioOutput output : audioOptions) {
            View rowView = inflater.inflate(R.layout.item_device_option, layoutAudioOptions, false);
            OptionRow row = new OptionRow(rowView);
            bindRowBase(row, iconForAudioType(output.type), output.title(), output.subtitle());
            row.root.setOnClickListener(v -> onAudioSelected(output));
            layoutAudioOptions.addView(rowView);
            audioRows.add(row);
        }
        updateAudioOptionsUI();
    }

    private void bindRowBase(OptionRow row, int iconRes, String title, String subtitle) {
        int titleColor = isDarkTheme ? ContextCompat.getColor(this, R.color.dark_text) : Color.parseColor("#20283F");
        int subtitleColor = isDarkTheme ? ContextCompat.getColor(this, R.color.dark_muted) : Color.parseColor("#64748B");
        row.icon.setImageResource(iconRes);
        row.title.setText(title);
        row.title.setTextColor(titleColor);
        row.subtitle.setText(subtitle);
        row.subtitle.setTextColor(subtitleColor);
    }

    private void addEmptyState(LinearLayout container, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setTextColor(isDarkTheme ? ContextCompat.getColor(this, R.color.dark_muted) : Color.parseColor("#64748B"));
        int pad = Math.round(8 * getResources().getDisplayMetrics().density);
        tv.setPadding(0, pad, 0, pad);
        container.addView(tv);
    }

    private int iconForAudioType(int type) {
        if (AudioDeviceCatalog.isBluetoothType(type)) return R.drawable.ic_bluetooth;
        if (type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) return R.drawable.ic_phone_earpiece;
        return R.drawable.ic_speaker;
    }

    private void onCameraSelected(CameraDeviceCatalog.CameraOption option) {
        selectedCameraId = option.id;
        persistCameraSelection(option);
        updateCameraOptionsUI();

        // Apply live while in a meeting (no need to leave/re-enter the room).
        MeetingSessionManager session = MeetingSessionManager.getInstance();
        if (session.isInRoom() && session.getWebRtcManager() != null) {
            session.applyCameraSelection(option.id);
        }
    }

    private void onAudioSelected(AudioDeviceCatalog.AudioOutput output) {
        selectedAudioId = output.id;
        selectedAudioType = output.type;
        selectedAudioName = output.name;
        persistAudioSelection(output);
        updateAudioOptionsUI();

        // Apply live while in a meeting: mode + focus + real output route.
        MeetingSessionManager session = MeetingSessionManager.getInstance();
        if (session.isInRoom()) {
            WebRtcManager rtc = session.getWebRtcManager();
            if (rtc != null) {
                rtc.applyAudioSettingsFromPrefs();
            }
        }
    }

    private void persistCameraSelection(CameraDeviceCatalog.CameraOption option) {
        SharedPreferences.Editor editor = MediaPrefs.get(this).edit();
        editor.putString(MediaPrefs.KEY_CAMERA_ID, option.id);
        editor.putString(MediaPrefs.KEY_CAMERA_LEGACY, CameraDeviceCatalog.legacyFacingValue(option.facing));
        editor.apply();
    }

    private void persistAudioSelection(AudioDeviceCatalog.AudioOutput output) {
        SharedPreferences.Editor editor = MediaPrefs.get(this).edit();
        AudioDeviceCatalog.saveSelection(editor, output);
        editor.apply();
    }

    private void updateCameraOptionsUI() {
        int selectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_selected_dark : R.drawable.bg_settings_option_card_selected;
        int unselectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_dark : R.drawable.bg_settings_option_card;
        int selectedTint = ContextCompat.getColor(this, R.color.primary);
        for (int i = 0; i < cameraRows.size() && i < cameraOptions.size(); i++) {
            OptionRow row = cameraRows.get(i);
            boolean selected = cameraOptions.get(i).id.equals(selectedCameraId);
            row.root.setBackgroundResource(selected ? selectedBg : unselectedBg);
            row.radio.setImageResource(selected ? R.drawable.ic_radio_checked : R.drawable.ic_radio_unchecked);
            row.icon.setColorFilter(selected ? selectedTint : COLOR_UNSELECTED_ICON);
        }
    }

    private void updateAudioOptionsUI() {
        int selectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_selected_dark : R.drawable.bg_settings_option_card_selected;
        int unselectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_dark : R.drawable.bg_settings_option_card;
        int selectedTint = ContextCompat.getColor(this, R.color.primary);
        for (int i = 0; i < audioRows.size() && i < audioOptions.size(); i++) {
            OptionRow row = audioRows.get(i);
            boolean selected = audioOptions.get(i).id == selectedAudioId;
            row.root.setBackgroundResource(selected ? selectedBg : unselectedBg);
            row.radio.setImageResource(selected ? R.drawable.ic_radio_checked : R.drawable.ic_radio_unchecked);
            row.icon.setColorFilter(selected ? selectedTint : COLOR_UNSELECTED_ICON);
        }
    }
}
