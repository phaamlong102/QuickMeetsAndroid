package com.example.demo;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.NestedScrollView;

import java.util.ArrayList;
import java.util.List;

public class JoinPrepareActivity extends AppCompatActivity {

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";

    private String meetingCode = "K7MPQX";
    private boolean isConnecting = false;
    private boolean isMicMuted = true;
    private boolean isCameraOn = true;

    private TextView tvMeetingCodeDisplay;
    private View btnActionJoin;
    private TextView tvActionText;
    private ImageView ivActionIcon;
    private TextView tvPreviewUser;
    private EditText etName;

    private TextView tvMicLabel;
    private ImageView ivMicIcon;
    private TextView tvCameraLabel;
    private View layoutCameraOffAvatar;
    private TextView tvAvatarInitials;
    private ImageView ivPreviewCameraIndicator;
    private ImageView ivCameraIllustration;
    private ImageView ivCameraIcon;
    private View layoutInputName;
    private TextView tvNameError;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);

        setContentView(R.layout.activity_join_prepare);

        NestedScrollView scrollView = findViewById(R.id.join_prepare_root);
        ViewCompat.setOnApplyWindowInsetsListener(scrollView, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime());
            int bottomPadding = Math.max(systemBars.bottom, imeInsets.bottom);
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, bottomPadding);
            if (imeInsets.bottom > 0 && etName != null && etName.hasFocus()) {
                v.post(() -> scrollView.smoothScrollTo(0, layoutInputName.getBottom() + dpToPx(60)));
            }
            return insets;
        });

        // Intent extras
        String codeExtra = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        if (!TextUtils.isEmpty(codeExtra)) {
            meetingCode = codeExtra.toUpperCase();
        }
        String nameExtra = getIntent().getStringExtra(EXTRA_USER_NAME);

        // View bindings
        tvMeetingCodeDisplay = findViewById(R.id.tv_meeting_code_display);
        tvMeetingCodeDisplay.setText(meetingCode);

        btnActionJoin = findViewById(R.id.btn_action_join);
        tvActionText = findViewById(R.id.tv_action_text);
        ivActionIcon = findViewById(R.id.iv_action_icon);
        tvPreviewUser = findViewById(R.id.tv_preview_user);
        etName = findViewById(R.id.et_name);
        tvMicLabel = findViewById(R.id.tv_mic_label);
        ivMicIcon = findViewById(R.id.iv_mic_icon);
        tvCameraLabel = findViewById(R.id.tv_camera_label);
        layoutCameraOffAvatar = findViewById(R.id.layout_camera_off_avatar);
        tvAvatarInitials = findViewById(R.id.tv_avatar_initials_join);
        ivPreviewCameraIndicator = findViewById(R.id.iv_preview_camera_indicator);
        ivCameraIllustration = findViewById(R.id.iv_camera_illustration);
        ivCameraIcon = findViewById(R.id.iv_camera_icon);
        layoutInputName = findViewById(R.id.layout_input_name);
        tvNameError = findViewById(R.id.tv_name_error);

        if (!TextUtils.isEmpty(nameExtra)) {
            etName.setText(nameExtra);
        }

        // Back button
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        // Change code button
        findViewById(R.id.btn_change_code).setOnClickListener(v -> finish());

        // Name input synchronization
        etName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String name = s.toString().trim();
                tvPreviewUser.setText("You · " + (name.isEmpty() ? "Guest" : name));
                tvAvatarInitials.setText(getInitials(name));

                if (!name.isEmpty()) {
                    setNameErrorState(false);
                } else {
                    setNameErrorState(true);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        layoutInputName.setOnClickListener(v -> etName.requestFocus());

        // Mic toggle
        findViewById(R.id.btn_mic).setOnClickListener(v -> {
            isMicMuted = !isMicMuted;
            updateMicState();
            Toast.makeText(this, isMicMuted ? "Microphone muted" : "Microphone unmuted", Toast.LENGTH_SHORT).show();
        });

        // Camera toggle
        findViewById(R.id.btn_camera).setOnClickListener(v -> {
            isCameraOn = !isCameraOn;
            updateCameraState();
            Toast.makeText(this, isCameraOn ? "Camera enabled" : "Camera disabled", Toast.LENGTH_SHORT).show();
        });

        // Settings
        findViewById(R.id.btn_toolbar_settings).setOnClickListener(v -> {
            Intent intent = new Intent(this, SettingsActivity.class);
            intent.putExtra(SettingsActivity.EXTRA_DARK_THEME, false);
            startActivity(intent);
        });

        // Join action button
        btnActionJoin.setOnClickListener(v -> {
            if (isConnecting) return;

            String name = etName.getText() != null ? etName.getText().toString().trim() : "";
            if (name.isEmpty()) {
                setNameErrorState(true);
                return;
            }
            pendingJoinName = name;
            ensurePermissionsAndJoin();
        });

        // Initial setup
        updateMicState();
        updateCameraState();
        String initialName = etName.getText() != null ? etName.getText().toString().trim() : "";
        tvPreviewUser.setText("You · " + (initialName.isEmpty() ? "Guest" : initialName));
        tvAvatarInitials.setText(getInitials(initialName));
    }

    private String pendingJoinName = "";
    private final ActivityResultLauncher<String[]> joinPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                        != PackageManager.PERMISSION_GRANTED) {
                    isCameraOn = false;
                    updateCameraState();
                }
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
                    isMicMuted = true;
                    updateMicState();
                }
                launchConnectingActivity(pendingJoinName);
            });

    private void ensurePermissionsAndJoin() {
        List<String> needed = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (needed.isEmpty()) {
            launchConnectingActivity(pendingJoinName);
        } else {
            joinPermissionLauncher.launch(needed.toArray(new String[0]));
        }
    }

    private void launchConnectingActivity(String name) {
        Intent intent = new Intent(this, JoinConnectingActivity.class);
        intent.putExtra(JoinConnectingActivity.EXTRA_MEETING_CODE, meetingCode);
        intent.putExtra(JoinConnectingActivity.EXTRA_USER_NAME, name);
        intent.putExtra(JoinConnectingActivity.EXTRA_MIC_MUTED, isMicMuted);
        intent.putExtra(JoinConnectingActivity.EXTRA_CAMERA_ON, isCameraOn);
        startActivity(intent);
    }

    private void updateMicState() {
        if (isMicMuted) {
            ivMicIcon.setImageResource(R.drawable.ic_mic_off);
            tvMicLabel.setText("Mic off");
        } else {
            ivMicIcon.setImageResource(R.drawable.ic_mic_on);
            tvMicLabel.setText("Mic on");
        }
    }

    private void updateCameraState() {
        if (isCameraOn) {
            ivCameraIcon.setImageResource(R.drawable.ic_camera_outline);
            tvCameraLabel.setText("Camera on");
            ivCameraIllustration.setVisibility(View.VISIBLE);
            ivPreviewCameraIndicator.setVisibility(View.VISIBLE);
            layoutCameraOffAvatar.setVisibility(View.GONE);
        } else {
            ivCameraIcon.setImageResource(R.drawable.ic_camera_off);
            tvCameraLabel.setText("Camera off");
            ivCameraIllustration.setVisibility(View.GONE);
            ivPreviewCameraIndicator.setVisibility(View.GONE);
            layoutCameraOffAvatar.setVisibility(View.VISIBLE);
        }
    }

    private void setNameErrorState(boolean hasError) {
        if (hasError) {
            layoutInputName.setBackgroundResource(R.drawable.bg_input_field_error);
            tvNameError.setVisibility(View.VISIBLE);
        } else {
            layoutInputName.setBackgroundResource(R.drawable.bg_input_field);
            tvNameError.setVisibility(View.GONE);
        }
    }

    private void setConnectingState(boolean connecting) {
        isConnecting = connecting;
        if (connecting) {
            tvActionText.setText("Joining...");
            btnActionJoin.setEnabled(false);
            btnActionJoin.setAlpha(0.7f);
        } else {
            tvActionText.setText("Join meeting");
            btnActionJoin.setEnabled(true);
            btnActionJoin.setAlpha(1.0f);
        }
    }

    private String getInitials(String name) {
        if (TextUtils.isEmpty(name)) return "G";
        String[] parts = name.trim().split("\\s+");
        if (parts.length >= 2) {
            return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
        } else if (parts[0].length() >= 2) {
            return parts[0].substring(0, 2).toUpperCase();
        }
        return parts[0].substring(0, 1).toUpperCase();
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
