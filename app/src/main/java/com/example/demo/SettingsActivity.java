package com.example.demo;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

public class SettingsActivity extends AppCompatActivity {

    public static final String EXTRA_DARK_THEME = "extra_dark_theme";
    public static final String EXTRA_INITIAL_TAB = "extra_initial_tab"; // "video" or "audio"

    public static final String PREF_CAMERA = "pref_camera"; // "front" or "back"
    public static final String PREF_AUDIO = "pref_audio"; // "speaker", "earpiece", "bluetooth"

    private boolean isDarkTheme = false;
    private boolean isVideoTab = true;

    private String selectedCamera = "front";
    private String selectedAudio = "speaker";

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
    private LinearLayout cardOptionFrontCam;
    private TextView tvFrontCamTitle;
    private ImageView radioFrontCam;
    private LinearLayout cardOptionBackCam;
    private TextView tvBackCamTitle;
    private ImageView radioBackCam;

    // Audio Section
    private LinearLayout layoutAudioSection;
    private TextView tvAudioSectionTitle;
    private LinearLayout cardOptionSpeaker;
    private TextView tvSpeakerTitle;
    private ImageView radioSpeaker;
    private LinearLayout cardOptionEarpiece;
    private TextView tvEarpieceTitle;
    private ImageView radioEarpiece;
    private LinearLayout cardOptionBluetooth;
    private TextView tvBluetoothTitle;
    private ImageView radioBluetooth;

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

        loadPreferences();
        initViews();
        applyTheme();
        setupTabs();
        setupOptions();
    }

    private void loadPreferences() {
        SharedPreferences prefs = getSharedPreferences("quickmeets_settings", MODE_PRIVATE);
        selectedCamera = prefs.getString(PREF_CAMERA, "front");
        selectedAudio = prefs.getString(PREF_AUDIO, "speaker");
    }

    private void savePreferences() {
        SharedPreferences.Editor editor = getSharedPreferences("quickmeets_settings", MODE_PRIVATE).edit();
        editor.putString(PREF_CAMERA, selectedCamera);
        editor.putString(PREF_AUDIO, selectedAudio);
        editor.apply();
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
        cardOptionFrontCam = findViewById(R.id.cardOptionFrontCam);
        tvFrontCamTitle = findViewById(R.id.tvFrontCamTitle);
        radioFrontCam = findViewById(R.id.radioFrontCam);
        cardOptionBackCam = findViewById(R.id.cardOptionBackCam);
        tvBackCamTitle = findViewById(R.id.tvBackCamTitle);
        radioBackCam = findViewById(R.id.radioBackCam);

        layoutAudioSection = findViewById(R.id.layoutAudioSection);
        tvAudioSectionTitle = findViewById(R.id.tvAudioSectionTitle);
        cardOptionSpeaker = findViewById(R.id.cardOptionSpeaker);
        tvSpeakerTitle = findViewById(R.id.tvSpeakerTitle);
        radioSpeaker = findViewById(R.id.radioSpeaker);
        cardOptionEarpiece = findViewById(R.id.cardOptionEarpiece);
        tvEarpieceTitle = findViewById(R.id.tvEarpieceTitle);
        radioEarpiece = findViewById(R.id.radioEarpiece);
        cardOptionBluetooth = findViewById(R.id.cardOptionBluetooth);
        tvBluetoothTitle = findViewById(R.id.tvBluetoothTitle);
        radioBluetooth = findViewById(R.id.radioBluetooth);

        findViewById(R.id.btnDoneSettings).setOnClickListener(v -> {
            savePreferences();
            Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void applyTheme() {
        if (isDarkTheme) {
            settingsRoot.setBackgroundColor(ContextCompat.getColor(this, R.color.dark_background));
            tvSettingsTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tabContainer.setBackgroundResource(R.drawable.bg_settings_tab_container_dark);

            tvCameraSectionTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tvFrontCamTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tvBackCamTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));

            tvAudioSectionTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tvSpeakerTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tvEarpieceTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
            tvBluetoothTitle.setTextColor(ContextCompat.getColor(this, R.color.dark_text));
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

    private void setupOptions() {
        updateCameraOptionsUI();
        updateAudioOptionsUI();

        cardOptionFrontCam.setOnClickListener(v -> {
            selectedCamera = "front";
            updateCameraOptionsUI();
        });

        cardOptionBackCam.setOnClickListener(v -> {
            selectedCamera = "back";
            updateCameraOptionsUI();
        });

        cardOptionSpeaker.setOnClickListener(v -> {
            selectedAudio = "speaker";
            updateAudioOptionsUI();
        });

        cardOptionEarpiece.setOnClickListener(v -> {
            selectedAudio = "earpiece";
            updateAudioOptionsUI();
        });

        cardOptionBluetooth.setOnClickListener(v -> {
            selectedAudio = "bluetooth";
            updateAudioOptionsUI();
        });
    }

    private void updateCameraOptionsUI() {
        boolean isFront = "front".equalsIgnoreCase(selectedCamera);

        int selectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_selected_dark : R.drawable.bg_settings_option_card_selected;
        int unselectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_dark : R.drawable.bg_settings_option_card;

        cardOptionFrontCam.setBackgroundResource(isFront ? selectedBg : unselectedBg);
        radioFrontCam.setImageResource(isFront ? R.drawable.ic_radio_checked : R.drawable.ic_radio_unchecked);

        cardOptionBackCam.setBackgroundResource(!isFront ? selectedBg : unselectedBg);
        radioBackCam.setImageResource(!isFront ? R.drawable.ic_radio_checked : R.drawable.ic_radio_unchecked);
    }

    private void updateAudioOptionsUI() {
        boolean isSpeaker = "speaker".equalsIgnoreCase(selectedAudio);
        boolean isEarpiece = "earpiece".equalsIgnoreCase(selectedAudio);
        boolean isBluetooth = "bluetooth".equalsIgnoreCase(selectedAudio);

        int selectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_selected_dark : R.drawable.bg_settings_option_card_selected;
        int unselectedBg = isDarkTheme ? R.drawable.bg_settings_option_card_dark : R.drawable.bg_settings_option_card;

        cardOptionSpeaker.setBackgroundResource(isSpeaker ? selectedBg : unselectedBg);
        radioSpeaker.setImageResource(isSpeaker ? R.drawable.ic_radio_checked : R.drawable.ic_radio_unchecked);

        cardOptionEarpiece.setBackgroundResource(isEarpiece ? selectedBg : unselectedBg);
        radioEarpiece.setImageResource(isEarpiece ? R.drawable.ic_radio_checked : R.drawable.ic_radio_unchecked);

        cardOptionBluetooth.setBackgroundResource(isBluetooth ? selectedBg : unselectedBg);
        radioBluetooth.setImageResource(isBluetooth ? R.drawable.ic_radio_checked : R.drawable.ic_radio_unchecked);
    }
}
