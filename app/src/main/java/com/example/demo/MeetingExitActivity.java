package com.example.demo;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class MeetingExitActivity extends AppCompatActivity {

    public static final String EXTRA_EXIT_TYPE = "extra_exit_type";
    public static final int TYPE_LEFT = 1;     // Screen 21: You left the call
    public static final int TYPE_ENDED = 2;    // Screen 22: This meeting has ended

    public static final String EXTRA_MEETING_CODE = "extra_meeting_code";
    public static final String EXTRA_USER_NAME = "extra_user_name";

    private int exitType = TYPE_LEFT;
    private String meetingCode = "K7MPQX";
    private String userName = "Linh";

    private ImageView ivExitResultIcon;
    private TextView tvExitTitle;
    private TextView tvExitSubtitle;
    private Button btnPrimaryAction;
    private Button btnSecondaryAction;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.activity.EdgeToEdge.enable(this);

        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);

        setContentView(R.layout.activity_meeting_exit);

        if (getIntent() != null) {
            exitType = getIntent().getIntExtra(EXTRA_EXIT_TYPE, TYPE_LEFT);
            String code = getIntent().getStringExtra(EXTRA_MEETING_CODE);
            if (code != null && !code.isEmpty()) {
                meetingCode = code;
            }
            String name = getIntent().getStringExtra(EXTRA_USER_NAME);
            if (name != null && !name.isEmpty()) {
                userName = name;
            }
        }

        initViews();
        setupContent();
    }

    private void initViews() {
        ivExitResultIcon = findViewById(R.id.ivExitResultIcon);
        tvExitTitle = findViewById(R.id.tvExitTitle);
        tvExitSubtitle = findViewById(R.id.tvExitSubtitle);
        btnPrimaryAction = findViewById(R.id.btnPrimaryAction);
        btnSecondaryAction = findViewById(R.id.btnSecondaryAction);
    }

    private void setupContent() {
        if (exitType == TYPE_ENDED) {
            // Screen 22: This meeting has ended
            ivExitResultIcon.setImageResource(R.drawable.ic_end_call_circle);
            tvExitTitle.setText("This meeting has ended");
            tvExitSubtitle.setText("The host ended the call for everyone.");
            btnPrimaryAction.setText("Back to home");
            btnSecondaryAction.setVisibility(View.GONE);

            btnPrimaryAction.setOnClickListener(v -> navigateToHome());
        } else {
            // Screen 21: You left the call
            ivExitResultIcon.setImageResource(R.drawable.ic_check_circle);
            tvExitTitle.setText("You left the call");
            tvExitSubtitle.setText("The meeting can continue for the other participants.");
            btnPrimaryAction.setText("Prepare to rejoin meeting");
            btnSecondaryAction.setVisibility(View.VISIBLE);
            btnSecondaryAction.setText("Back to home");

            btnPrimaryAction.setOnClickListener(v -> {
                Intent rejoinIntent = new Intent(this, JoinPrepareActivity.class);
                rejoinIntent.putExtra(JoinPrepareActivity.EXTRA_MEETING_CODE, meetingCode);
                rejoinIntent.putExtra(JoinPrepareActivity.EXTRA_USER_NAME, userName);
                startActivity(rejoinIntent);
                finish();
            });

            btnSecondaryAction.setOnClickListener(v -> navigateToHome());
        }
    }

    private void navigateToHome() {
        Intent homeIntent = new Intent(this, MainActivity.class);
        homeIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(homeIntent);
        finish();
    }
}
