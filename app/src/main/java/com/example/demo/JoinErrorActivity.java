package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class JoinErrorActivity extends AppCompatActivity {

    public static final String EXTRA_ERROR_TYPE = "extra_error_type";
    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_MIC_MUTED = "extra_mic_muted";
    public static final String EXTRA_CAMERA_ON = "extra_camera_on";

    public static final int TYPE_NOT_FOUND = 1;
    public static final int TYPE_MEETING_FULL = 2;
    public static final int TYPE_CONNECTION_FAILED = 3;

    private int errorType = TYPE_NOT_FOUND;
    private String meetingCode = "K7MPQX";
    private String userName = "Linh Nguyen";
    private boolean isMicMuted = true;
    private boolean isCameraOn = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);

        // Get extras
        errorType = getIntent().getIntExtra(EXTRA_ERROR_TYPE, TYPE_NOT_FOUND);
        String codeExtra = getIntent().getStringExtra(EXTRA_MEETING_CODE);
        if (!TextUtils.isEmpty(codeExtra)) {
            meetingCode = codeExtra.toUpperCase();
        }
        String nameExtra = getIntent().getStringExtra(EXTRA_USER_NAME);
        if (!TextUtils.isEmpty(nameExtra)) {
            userName = nameExtra;
        }
        isMicMuted = getIntent().getBooleanExtra(EXTRA_MIC_MUTED, true);
        isCameraOn = getIntent().getBooleanExtra(EXTRA_CAMERA_ON, true);

        // Set layout based on error type
        if (errorType == TYPE_MEETING_FULL) {
            setupMeetingFullLayout();
        } else if (errorType == TYPE_CONNECTION_FAILED) {
            setupConnectionFailedLayout();
        } else {
            setupNotFoundLayout();
        }
    }

    private void setupNotFoundLayout() {
        setContentView(R.layout.activity_join_meeting_not_found);
        applyWindowInsets(findViewById(R.id.not_found_root));

        TextView tvCode = findViewById(R.id.tv_retained_code_not_found);
        TextView tvUser = findViewById(R.id.tv_joining_as_not_found);
        tvCode.setText(meetingCode);
        tvUser.setText("Joining as " + userName);

        findViewById(R.id.btn_back_not_found).setOnClickListener(v -> finish());
        findViewById(R.id.btn_back_to_preview_not_found).setOnClickListener(v -> finish());

        View.OnClickListener changeCodeListener = v -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
            finish();
        };

        findViewById(R.id.btn_action_change_code).setOnClickListener(changeCodeListener);
        findViewById(R.id.btn_edit_code_inline_not_found).setOnClickListener(changeCodeListener);
    }

    private void setupMeetingFullLayout() {
        setContentView(R.layout.activity_join_meeting_full);
        applyWindowInsets(findViewById(R.id.meeting_full_root));

        TextView tvCode = findViewById(R.id.tv_retained_code_full);
        TextView tvUser = findViewById(R.id.tv_joining_as_full);
        tvCode.setText(meetingCode);
        tvUser.setText("Joining as " + userName);

        findViewById(R.id.btn_back_full).setOnClickListener(v -> finish());
        findViewById(R.id.btn_back_secondary_full).setOnClickListener(v -> finish());

        findViewById(R.id.btn_edit_code_inline_full).setOnClickListener(v -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
            finish();
        });

        findViewById(R.id.btn_action_try_again_full).setOnClickListener(v -> retryConnection());
    }

    private void setupConnectionFailedLayout() {
        setContentView(R.layout.activity_join_connection_failed);
        applyWindowInsets(findViewById(R.id.connection_failed_root));

        TextView tvCode = findViewById(R.id.tv_retained_code_failed);
        TextView tvUser = findViewById(R.id.tv_joining_as_failed);
        tvCode.setText(meetingCode);
        tvUser.setText("Joining as " + userName);

        findViewById(R.id.btn_back_failed).setOnClickListener(v -> finish());
        findViewById(R.id.btn_back_secondary_failed).setOnClickListener(v -> finish());

        findViewById(R.id.btn_edit_code_inline_failed).setOnClickListener(v -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
            finish();
        });

        findViewById(R.id.btn_action_try_again_failed).setOnClickListener(v -> retryConnection());
    }

    private void retryConnection() {
        Intent intent = new Intent(this, JoinConnectingActivity.class);
        intent.putExtra(JoinConnectingActivity.EXTRA_MEETING_CODE, meetingCode);
        intent.putExtra(JoinConnectingActivity.EXTRA_USER_NAME, userName);
        intent.putExtra(JoinConnectingActivity.EXTRA_MIC_MUTED, isMicMuted);
        intent.putExtra(JoinConnectingActivity.EXTRA_CAMERA_ON, isCameraOn);
        startActivity(intent);
        finish();
    }

    private void applyWindowInsets(View root) {
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return insets;
            });
        }
    }
}
