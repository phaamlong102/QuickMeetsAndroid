package com.example.demo;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        // Ensure status bar icons are dark against the light background
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);

        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Initialize session manager & wake up Render backend silently
        com.example.demo.session.MeetingSessionManager.getInstance().init(this);
        com.example.demo.session.MeetingSessionManager.getInstance().getApiClient().wakeUpServer();

        // Interactive bindings
        findViewById(R.id.btn_settings).setOnClickListener(v -> {
            android.content.Intent intent = new android.content.Intent(this, SettingsActivity.class);
            intent.putExtra(SettingsActivity.EXTRA_DARK_THEME, false);
            startActivity(intent);
        });

        findViewById(R.id.btn_create_meeting).setOnClickListener(v -> {
            startActivity(new android.content.Intent(this, PrepareActivity.class));
        });

        EditText etMeetingCode = findViewById(R.id.et_meeting_code);
        findViewById(R.id.layout_input_meeting_code).setOnClickListener(v -> {
            etMeetingCode.requestFocus();
        });

        findViewById(R.id.btn_join_meeting).setOnClickListener(v -> {
            String code = etMeetingCode.getText() != null
                    ? etMeetingCode.getText().toString().trim().toUpperCase() : "";
            if (TextUtils.isEmpty(code)) {
                Toast.makeText(this, "Please enter a meeting code", Toast.LENGTH_SHORT).show();
                etMeetingCode.requestFocus();
            } else {
                android.content.Intent intent = new android.content.Intent(this, JoinPrepareActivity.class);
                intent.putExtra(JoinPrepareActivity.EXTRA_MEETING_CODE, code);
                startActivity(intent);
            }
        });
    }
}
