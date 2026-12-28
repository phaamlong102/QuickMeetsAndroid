package com.example.demo;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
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

import com.example.demo.session.MeetingSessionManager;

import java.util.ArrayList;
import java.util.List;

public class PrepareActivity extends AppCompatActivity {

    private boolean isCreatingMeeting = false;
    private boolean isMicMuted = true;
    private boolean isCameraOn = true;

    private TextView tvPageTitle;
    private View btnActionMeeting;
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

        setContentView(R.layout.activity_prepare);

        NestedScrollView scrollView = findViewById(R.id.prepare_root);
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

        // Views
        tvPageTitle = findViewById(R.id.tv_page_title);
        btnActionMeeting = findViewById(R.id.btn_action_meeting);
        tvActionText = findViewById(R.id.tv_action_text);
        ivActionIcon = findViewById(R.id.iv_action_icon);
        tvPreviewUser = findViewById(R.id.tv_preview_user);
        etName = findViewById(R.id.et_name);
        tvMicLabel = findViewById(R.id.tv_mic_label);
        ivMicIcon = findViewById(R.id.iv_mic_icon);
        tvCameraLabel = findViewById(R.id.tv_camera_label);
        layoutCameraOffAvatar = findViewById(R.id.layout_camera_off_avatar);
        tvAvatarInitials = findViewById(R.id.tv_avatar_initials_prepare);
        ivPreviewCameraIndicator = findViewById(R.id.iv_preview_camera_indicator);
        ivCameraIllustration = findViewById(R.id.iv_camera_illustration);
        ivCameraIcon = findViewById(R.id.iv_camera_icon);
        layoutInputName = findViewById(R.id.layout_input_name);
        tvNameError = findViewById(R.id.tv_name_error);

        // Back button
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        // Name input synchronization with preview
        etName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String name = s.toString().trim();
                tvPreviewUser.setText("You · " + (name.isEmpty() ? "Guest" : name));
                tvAvatarInitials.setText(getInitials(name));

                // Clear error state if user types
                if (!name.isEmpty()) {
                    setNameErrorState(false);
                } else {
                    setNameErrorState(true);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        // Focus name input when row is clicked
        findViewById(R.id.layout_input_name).setOnClickListener(v -> etName.requestFocus());

        // Mic button toggle
        findViewById(R.id.btn_mic).setOnClickListener(v -> {
            isMicMuted = !isMicMuted;
            updateMicState();
            Toast.makeText(this, isMicMuted ? "Microphone muted" : "Microphone unmuted", Toast.LENGTH_SHORT).show();
        });

        // Camera button toggle
        findViewById(R.id.btn_camera).setOnClickListener(v -> {
            isCameraOn = !isCameraOn;
            updateCameraState();
            Toast.makeText(this, isCameraOn ? "Camera enabled" : "Camera disabled", Toast.LENGTH_SHORT).show();
        });

        // Toolbar settings button
        findViewById(R.id.btn_toolbar_settings).setOnClickListener(v -> {
            Intent intent = new Intent(this, SettingsActivity.class);
            intent.putExtra(SettingsActivity.EXTRA_DARK_THEME, false);
            startActivity(intent);
        });

        // Action button (Create & join meeting via real backend)
        btnActionMeeting.setOnClickListener(v -> {
            if (isCreatingMeeting) return;

            String name = etName.getText() != null ? etName.getText().toString().trim() : "";
            if (name.isEmpty()) {
                setNameErrorState(true);
                return;
            }
            pendingName = name;
            ensureMediaPermissionsAndCreate();
        });
    }

    private String pendingName = "";
    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean camGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                        == PackageManager.PERMISSION_GRANTED;
                boolean micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED;
                if (!camGranted) {
                    isCameraOn = false;
                    updateCameraState();
                }
                if (!micGranted) {
                    isMicMuted = true;
                    updateMicState();
                }
                createMeetingOnBackend(pendingName);
            });

    private void ensureMediaPermissionsAndCreate() {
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
            createMeetingOnBackend(pendingName);
        } else {
            permissionLauncher.launch(needed.toArray(new String[0]));
        }
    }

    private void createMeetingOnBackend(String name) {
        setCreatingState(true);
        MeetingSessionManager.getInstance().createAndJoin(
                this,
                name,
                !isMicMuted,
                isCameraOn,
                new MeetingSessionManager.RoomActionCallback() {
                    @Override
                    public void onSuccess(String roomId) {
                        if (isFinishing() || isDestroyed()) return;
                        setCreatingState(false);
                        Intent intent = new Intent(PrepareActivity.this, MeetingRoomActivity.class);
                        intent.putExtra(MeetingRoomActivity.EXTRA_MEETING_CODE, roomId);
                        intent.putExtra(MeetingRoomActivity.EXTRA_USER_NAME, name);
                        intent.putExtra(MeetingRoomActivity.EXTRA_SHOW_INVITE_DIALOG, false);
                        startActivity(intent);
                        finish();
                    }

                    @Override
                    public void onError(String code, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        setCreatingState(false);
                        Toast.makeText(PrepareActivity.this, message, Toast.LENGTH_LONG).show();
                        Intent errorIntent = new Intent(PrepareActivity.this, ConnectionFailureActivity.class);
                        errorIntent.putExtra(ConnectionFailureActivity.EXTRA_USER_NAME, name);
                        errorIntent.putExtra(ConnectionFailureActivity.EXTRA_MIC_MUTED, isMicMuted);
                        errorIntent.putExtra(ConnectionFailureActivity.EXTRA_CAMERA_ON, isCameraOn);
                        startActivity(errorIntent);
                    }
                }
        );
    }

    private void setNameErrorState(boolean hasError) {
        if (hasError) {
            layoutInputName.setBackgroundResource(R.drawable.bg_input_field_error);
            tvNameError.setVisibility(View.VISIBLE);
            btnActionMeeting.setAlpha(0.45f);
        } else {
            layoutInputName.setBackgroundResource(R.drawable.bg_input_field);
            tvNameError.setVisibility(View.GONE);
            btnActionMeeting.setAlpha(1.0f);
        }
    }

    private void updateMicState() {
        if (isMicMuted) {
            tvMicLabel.setText("Mic off");
            ivMicIcon.setImageResource(R.drawable.ic_mic_off);
        } else {
            tvMicLabel.setText("Mic on");
            ivMicIcon.setImageResource(R.drawable.ic_mic_on);
        }
    }

    private void updateCameraState() {
        if (isCameraOn) {
            tvCameraLabel.setText("Camera on");
            ivCameraIcon.setImageResource(R.drawable.ic_camera_outline);
            ivCameraIllustration.setVisibility(View.VISIBLE);
            layoutCameraOffAvatar.setVisibility(View.GONE);
            ivPreviewCameraIndicator.setVisibility(View.VISIBLE);
        } else {
            tvCameraLabel.setText("Camera off");
            ivCameraIcon.setImageResource(R.drawable.ic_camera_off);
            ivCameraIllustration.setVisibility(View.GONE);
            layoutCameraOffAvatar.setVisibility(View.VISIBLE);
            ivPreviewCameraIndicator.setVisibility(View.GONE);
        }
    }

    private String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "LN";
        }
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        } else {
            return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void setCreatingState(boolean creating) {
        this.isCreatingMeeting = creating;
        if (creating) {
            tvPageTitle.setText("Creating meeting…");
            tvActionText.setText("Creating meeting…");
            btnActionMeeting.setAlpha(0.55f);
            btnActionMeeting.setEnabled(false);
        } else {
            tvPageTitle.setText("Ready to meet?");
            tvActionText.setText("Create & join meeting");
            btnActionMeeting.setAlpha(1.0f);
            btnActionMeeting.setEnabled(true);
        }
    }
}
