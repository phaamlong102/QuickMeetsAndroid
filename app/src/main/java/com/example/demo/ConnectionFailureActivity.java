package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class ConnectionFailureActivity extends AppCompatActivity {

    public static final String EXTRA_USER_NAME = "extra_user_name";
    public static final String EXTRA_MIC_MUTED = "extra_mic_muted";
    public static final String EXTRA_CAMERA_ON = "extra_camera_on";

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

        setContentView(R.layout.activity_connection_failure);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.failure_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Extras
        if (getIntent().hasExtra(EXTRA_USER_NAME)) {
            userName = getIntent().getStringExtra(EXTRA_USER_NAME);
        }
        isMicMuted = getIntent().getBooleanExtra(EXTRA_MIC_MUTED, true);
        isCameraOn = getIntent().getBooleanExtra(EXTRA_CAMERA_ON, true);

        // Bind Views
        TextView tvRetainedName = findViewById(R.id.tv_retained_name);
        TextView tvRetainedDevices = findViewById(R.id.tv_retained_devices);

        tvRetainedName.setText(userName != null && !userName.trim().isEmpty() ? userName : "Guest");
        String micStatus = isMicMuted ? "Mic off" : "Mic on";
        String camStatus = isCameraOn ? "Camera on" : "Camera off";
        tvRetainedDevices.setText(micStatus + " · " + camStatus);

        // Back button & Back to preview button
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_back_to_preview).setOnClickListener(v -> finish());

        // Try again button
        findViewById(R.id.btn_try_again).setOnClickListener(v -> {
            Toast.makeText(this, "Retrying meeting creation...", Toast.LENGTH_SHORT).show();
            Intent intent = new Intent(this, PrepareActivity.class);
            intent.putExtra("retry_create", true);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        });
    }
}
