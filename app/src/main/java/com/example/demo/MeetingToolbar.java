package com.example.demo;

import android.content.res.ColorStateList;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.demo.session.MeetingSessionManager;

/** Shared rendering rules for meeting controls and participant mic indicators. */
final class MeetingToolbar {
    private MeetingToolbar() { }

    static void renderMic(View background, ImageView icon, TextView label, boolean enabled) {
        renderMedia(background, icon, label, enabled, R.drawable.ic_mic_on,
                R.drawable.ic_mic_off, "Mic on", "Mic off");
    }

    static void renderCamera(View background, ImageView icon, TextView label, boolean enabled) {
        renderMedia(background, icon, label, enabled, R.drawable.ic_camera_outline,
                R.drawable.ic_camera_off, "Cam on", "Cam off");
    }

    static void renderParticipantMic(ImageView icon, boolean enabled) {
        icon.setImageResource(enabled ? R.drawable.ic_mic_on : R.drawable.ic_mic_off);
        icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(icon.getContext(),
                enabled ? R.color.primary : R.color.dark_muted)));
        icon.setContentDescription(icon.getContext().getString(enabled
                ? R.string.participant_mic_on : R.string.participant_mic_muted));
    }

    private static void renderMedia(View background, ImageView icon, TextView label,
                                    boolean enabled, int onIcon, int offIcon,
                                    String onLabel, String offLabel) {
        background.setBackgroundResource(enabled
                ? R.drawable.bg_circle_toolbar_cam : R.drawable.bg_circle_toolbar_dark);
        icon.setImageResource(enabled ? onIcon : offIcon);
        // The vector assets have their own light-theme purple stroke; override both states.
        icon.setImageTintList(ColorStateList.valueOf(
                ContextCompat.getColor(icon.getContext(), R.color.dark_text)));
        label.setText(enabled ? onLabel : offLabel);
    }

    static void renderPresent(View background, TextView label, MeetingSessionManager session) {
        boolean sharing = session.isSelfSharing();
        boolean busy = session.isOtherSharing();
        background.setBackgroundResource(sharing
                ? R.drawable.bg_circle_toolbar_cam : R.drawable.bg_circle_toolbar_dark);
        label.setText(sharing ? "Sharing" : busy ? "Busy" : "Present");
        label.setTextColor(ContextCompat.getColor(label.getContext(), sharing
                ? R.color.primary : busy ? R.color.dark_muted : R.color.dark_text));
    }
}
