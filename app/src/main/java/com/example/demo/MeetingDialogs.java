package com.example.demo;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.example.demo.model.ChatMessageItem;
import com.example.demo.model.FileMeta;
import com.example.demo.model.MediaState;
import com.example.demo.model.PeerInfo;
import com.example.demo.network.ApiClient;
import com.example.demo.session.MeetingSessionManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MeetingDialogs {

    public static void showMeetingInfoDialog(Activity activity, String meetingCode) {
        int count = MeetingSessionManager.getInstance().isInRoom()
                ? MeetingSessionManager.getInstance().getTotalParticipantCount() : 1;
        showMeetingInfoDialog(activity, meetingCode, count);
    }

    public static void showMeetingInfoDialog(Activity activity, String meetingCode, int participantCount) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_meeting_info);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
        }

        TextView tvCode = dialog.findViewById(R.id.tv_dialog_info_code);
        TextView tvNote = dialog.findViewById(R.id.tv_dialog_info_note);
        if (tvCode != null) tvCode.setText(meetingCode);
        if (tvNote != null) tvNote.setText(participantCount + " of 10 people · Share this code to invite others.");

        View closeBtn = dialog.findViewById(R.id.btn_close_info_dialog);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

        View copyBtn = dialog.findViewById(R.id.btn_dialog_copy_code);
        if (copyBtn != null) {
            copyBtn.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Meeting Code", meetingCode));
                    Toast.makeText(activity, "Meeting code copied: " + meetingCode, Toast.LENGTH_SHORT).show();
                }
            });
        }

        View shareBtn = dialog.findViewById(R.id.btn_dialog_share_code);
        if (shareBtn != null) {
            shareBtn.setOnClickListener(v -> {
                Intent sendIntent = new Intent(Intent.ACTION_SEND);
                sendIntent.putExtra(Intent.EXTRA_TEXT, "Join my QuickMeets call with code: " + meetingCode);
                sendIntent.setType("text/plain");
                activity.startActivity(Intent.createChooser(sendIntent, "Share meeting code via"));
            });
        }

        dialog.show();
    }

    /**
     * Equal-peer Participants sheet backed directly by MeetingSessionManager.
     * No host badges and no remote mic/cam controls.
     */
    public static void showParticipantsDialog(Activity activity) {
        MeetingSessionManager session = MeetingSessionManager.getInstance();
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_meeting_participants);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
        }

        TextView tvSubtitle = dialog.findViewById(R.id.tv_participants_dialog_subtitle);
        TextView tvFooter = dialog.findViewById(R.id.tv_participants_dialog_footer);
        LinearLayout container = dialog.findViewById(R.id.layout_participants_list);
        View closeBtn = dialog.findViewById(R.id.btn_close_participants_dialog);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

        if (tvFooter != null) {
            tvFooter.setText("Each person controls their own mic and camera.");
        }

        Runnable populate = () -> {
            if (container == null) return;
            container.removeAllViews();
            List<PeerInfo> remotePeers = session.getRemotePeers();
            int total = 1 + remotePeers.size();
            if (tvSubtitle != null) {
                tvSubtitle.setText(total + " of 10 · device icons show status");
            }

            LayoutInflater inflater = LayoutInflater.from(activity);
            String selfName = session.getDisplayName().isEmpty() ? "You" : session.getDisplayName();
            addParticipantRow(activity, inflater, container, selfName, true, session.getSelfMediaState());

            for (PeerInfo p : remotePeers) {
                View divider = new View(activity);
                divider.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                divider.setBackgroundColor(ContextCompat.getColor(activity, R.color.dark_border));
                container.addView(divider);
                addParticipantRow(activity, inflater, container, p.displayName, false, p.mediaState);
            }
        };

        populate.run();

        MeetingSessionManager.SessionListener liveListener = new MeetingSessionManager.SessionListener() {
            @Override
            public void onParticipantsChanged() {
                if (dialog.isShowing()) {
                    populate.run();
                }
            }
        };
        session.addListener(liveListener);
        dialog.setOnDismissListener(d -> session.removeListener(liveListener));

        View scrollView = dialog.findViewById(R.id.scroll_participants);
        if (scrollView != null && session.getTotalParticipantCount() >= 6) {
            int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.55);
            ViewGroup.LayoutParams lp = scrollView.getLayoutParams();
            lp.height = maxHeight;
            scrollView.setLayoutParams(lp);
        }

        dialog.show();
    }

    private static void addParticipantRow(Activity activity, LayoutInflater inflater,
                                          LinearLayout container, String name, boolean isYou,
                                          MediaState mediaState) {
        View itemView = inflater.inflate(R.layout.item_dialog_participant, container, false);
        TextView tvInitials = itemView.findViewById(R.id.tv_initials);
        TextView tvName = itemView.findViewById(R.id.tv_name);
        TextView tvRole = itemView.findViewById(R.id.tv_role_tag);
        ImageView ivCam = itemView.findViewById(R.id.iv_cam_status);
        ImageView ivMic = itemView.findViewById(R.id.iv_mic_status);

        if (tvInitials != null) tvInitials.setText(getInitials(name));
        if (tvName != null) tvName.setText(name);
        if (tvRole != null) {
            if (isYou) {
                tvRole.setVisibility(View.VISIBLE);
                tvRole.setText("You");
                tvRole.setBackgroundResource(R.drawable.bg_badge_you);
                tvRole.setTextColor(Color.parseColor("#8EA0FF"));
            } else {
                tvRole.setVisibility(View.GONE);
            }
        }

        boolean micOn = mediaState != null && mediaState.micEnabled;
        boolean camOn = mediaState != null && mediaState.cameraEnabled;

        if (ivMic != null) {
            ivMic.setImageResource(micOn ? R.drawable.ic_mic_on : R.drawable.ic_mic_off);
            ivMic.setColorFilter(ContextCompat.getColor(activity, micOn ? R.color.primary : R.color.dark_muted));
            ivMic.setClickable(false);
        }
        if (ivCam != null) {
            ivCam.setImageResource(camOn ? R.drawable.ic_camera_outline : R.drawable.ic_camera_off);
            ivCam.setColorFilter(ContextCompat.getColor(activity, camOn ? R.color.primary : R.color.dark_muted));
            ivCam.setClickable(false);
        }

        container.addView(itemView);
    }

    /**
     * Real-time Chat & File sharing dialog backed by MeetingSessionManager.
     */
    public static void showChatDialog(Activity activity, Runnable onPickFile) {
        MeetingSessionManager session = MeetingSessionManager.getInstance();
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_meeting_chat);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
        }

        EditText etChat = dialog.findViewById(R.id.et_chat_input);
        LinearLayout container = dialog.findViewById(R.id.layout_chat_messages_container);
        NestedScrollView scrollView = dialog.findViewById(R.id.scroll_chat_messages);

        View closeBtn = dialog.findViewById(R.id.btn_close_chat_dialog);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

        View attachBtn = dialog.findViewById(R.id.btn_attach_file);
        if (attachBtn != null) {
            attachBtn.setOnClickListener(v -> {
                if (onPickFile != null) {
                    onPickFile.run();
                } else {
                    Toast.makeText(activity, "Open chat from meeting room to attach files", Toast.LENGTH_SHORT).show();
                }
            });
        }

        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        String selfId = session.getSelfId();

        Runnable scrollToBottom = () -> {
            if (scrollView != null) {
                scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
            }
        };

        for (ChatMessageItem item : session.getMessages()) {
            appendChatItem(activity, container, item, selfId, timeFmt, session);
        }
        scrollToBottom.run();

        View sendBtn = dialog.findViewById(R.id.btn_send_chat);
        if (sendBtn != null) {
            sendBtn.setOnClickListener(v -> {
                String text = etChat != null && etChat.getText() != null
                        ? etChat.getText().toString().trim() : "";
                if (text.isEmpty()) return;
                sendBtn.setEnabled(false);
                session.sendChatMessage(text, new MeetingSessionManager.SimpleCallback() {
                    @Override
                    public void onSuccess() {
                        sendBtn.setEnabled(true);
                        if (etChat != null) etChat.setText("");
                    }

                    @Override
                    public void onError(String code, String message) {
                        sendBtn.setEnabled(true);
                        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }

        session.setChatVisible(true);
        MeetingSessionManager.SessionListener listener = new MeetingSessionManager.SessionListener() {
            @Override
            public void onChatMessageAdded(ChatMessageItem item) {
                if (dialog.isShowing() && container != null) {
                    appendChatItem(activity, container, item, session.getSelfId(), timeFmt, session);
                    scrollToBottom.run();
                }
            }
        };
        session.addListener(listener);
        dialog.setOnDismissListener(d -> {
            session.removeListener(listener);
            session.setChatVisible(false);
        });

        dialog.show();
    }

    private static void appendChatItem(Activity activity, LinearLayout container, ChatMessageItem item,
                                       String selfId, SimpleDateFormat timeFmt,
                                       MeetingSessionManager session) {
        if (container == null || item == null) return;
        boolean isSelf = selfId != null && selfId.equals(item.senderId);
        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout wrapper = new LinearLayout(activity);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(isSelf ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams wrapParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrapParams.bottomMargin = Math.round(14 * d);
        wrapper.setLayoutParams(wrapParams);

        TextView tvHeader = new TextView(activity);
        String timeStr = timeFmt.format(new Date(item.timestamp));
        tvHeader.setText((isSelf ? "You" : item.senderName) + " · " + timeStr);
        tvHeader.setTextColor(ContextCompat.getColor(activity, R.color.dark_muted));
        tvHeader.setTextSize(11);
        wrapper.addView(tvHeader);

        if (item.isFile()) {
            FileMeta file = item.file;
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(isSelf ? R.drawable.bg_chat_bubble_you : R.drawable.bg_chat_bubble_other);
            int pad = Math.round(14 * d);
            card.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    Math.round(280 * d), ViewGroup.LayoutParams.WRAP_CONTENT);
            cardParams.topMargin = Math.round(5 * d);
            card.setLayoutParams(cardParams);

            LinearLayout topRow = new LinearLayout(activity);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_file_document);
            icon.setColorFilter(Color.parseColor("#8EA0FF"));
            topRow.addView(icon, new LinearLayout.LayoutParams(Math.round(26 * d), Math.round(26 * d)));

            LinearLayout metaCol = new LinearLayout(activity);
            metaCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            metaParams.setMarginStart(Math.round(10 * d));
            metaCol.setLayoutParams(metaParams);

            TextView tvName = new TextView(activity);
            tvName.setText(file.name);
            tvName.setTextColor(ContextCompat.getColor(activity, R.color.dark_text));
            tvName.setTextSize(14);
            metaCol.addView(tvName);

            TextView tvSize = new TextView(activity);
            tvSize.setText(file.getFormattedSize());
            tvSize.setTextColor(ContextCompat.getColor(activity, R.color.dark_muted));
            tvSize.setTextSize(11);
            metaCol.addView(tvSize);

            topRow.addView(metaCol);
            card.addView(topRow);

            LinearLayout bottomRow = new LinearLayout(activity);
            bottomRow.setOrientation(LinearLayout.HORIZONTAL);
            bottomRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams brParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            brParams.topMargin = Math.round(10 * d);
            bottomRow.setLayoutParams(brParams);

            TextView tvNote = new TextView(activity);
            tvNote.setText("Sent to this meeting");
            tvNote.setTextColor(ContextCompat.getColor(activity, R.color.dark_muted));
            tvNote.setTextSize(11);
            tvNote.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bottomRow.addView(tvNote);

            TextView btnDownload = new TextView(activity);
            btnDownload.setText("Download");
            btnDownload.setTextColor(ContextCompat.getColor(activity, R.color.dark_text));
            btnDownload.setTextSize(12);
            btnDownload.setBackgroundResource(R.drawable.bg_pill_button);
            btnDownload.setGravity(Gravity.CENTER);
            btnDownload.setPadding(Math.round(12 * d), Math.round(6 * d), Math.round(12 * d), Math.round(6 * d));
            btnDownload.setOnClickListener(v -> {
                btnDownload.setEnabled(false);
                btnDownload.setText("Saving...");
                session.downloadFile(activity, file, new ApiClient.ResultCallback<String>() {
                    @Override
                    public void onSuccess(String savedPath) {
                        btnDownload.setEnabled(true);
                        btnDownload.setText("Saved");
                        Toast.makeText(activity, "Đã lưu: " + savedPath, Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(String code, String message) {
                        btnDownload.setEnabled(true);
                        btnDownload.setText("Download");
                        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                    }
                });
            });
            bottomRow.addView(btnDownload);
            card.addView(bottomRow);
            wrapper.addView(card);
        } else {
            TextView bubble = new TextView(activity);
            bubble.setText(item.text);
            bubble.setTextColor(ContextCompat.getColor(activity, R.color.dark_text));
            bubble.setTextSize(14);
            bubble.setMaxWidth(Math.round(280 * d));
            bubble.setPadding(Math.round(16 * d), Math.round(12 * d), Math.round(16 * d), Math.round(12 * d));
            bubble.setBackgroundResource(isSelf ? R.drawable.bg_chat_bubble_you : R.drawable.bg_chat_bubble_other);
            LinearLayout.LayoutParams msgParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            msgParams.topMargin = Math.round(5 * d);
            bubble.setLayoutParams(msgParams);
            wrapper.addView(bubble);
        }

        container.addView(wrapper);
    }

    public static void showMoreDialog(Activity activity) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_meeting_more);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
        }

        View closeBtn = dialog.findViewById(R.id.btn_more_close);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

        View settingsBtn = dialog.findViewById(R.id.btn_more_settings);
        if (settingsBtn != null) {
            settingsBtn.setOnClickListener(v -> {
                dialog.dismiss();
                Intent intent = new Intent(activity, SettingsActivity.class);
                intent.putExtra(SettingsActivity.EXTRA_DARK_THEME, true);
                activity.startActivity(intent);
            });
        }

        View recordBtn = dialog.findViewById(R.id.btn_more_record);
        if (recordBtn != null) recordBtn.setVisibility(View.GONE);

        dialog.show();
    }

    /**
     * Equal-peer leave confirmation (no Host / End for everyone).
     */
    public static void showLeaveDialog(Activity activity, String meetingCode, String userName) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_guest_leave_confirmation);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
        }

        View btnLeave = dialog.findViewById(R.id.btnConfirmGuestLeave);
        if (btnLeave != null) {
            btnLeave.setOnClickListener(v -> {
                btnLeave.setEnabled(false);
                MeetingSessionManager.getInstance().leaveMeeting(() -> {
                    if (dialog.isShowing()) dialog.dismiss();
                    Intent intent = new Intent(activity, MeetingExitActivity.class);
                    intent.putExtra(MeetingExitActivity.EXTRA_EXIT_TYPE, MeetingExitActivity.TYPE_LEFT);
                    intent.putExtra(MeetingExitActivity.EXTRA_MEETING_CODE, meetingCode);
                    intent.putExtra(MeetingExitActivity.EXTRA_USER_NAME, userName);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(intent);
                    activity.finish();
                });
            });
        }

        View btnCancel = dialog.findViewById(R.id.btnCancelGuestLeave);
        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.show();
    }

    public static void showScreenShareConsentDialog(Activity activity, Runnable onContinue) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_share_screen_prompt);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
        }

        View closeBtn = dialog.findViewById(R.id.btnCloseSharePrompt);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

        View cancelBtn = dialog.findViewById(R.id.btnCancelShare);
        if (cancelBtn != null) cancelBtn.setOnClickListener(v -> dialog.dismiss());

        View continueBtn = dialog.findViewById(R.id.btnContinueShare);
        if (continueBtn != null) {
            continueBtn.setOnClickListener(v -> {
                dialog.dismiss();
                if (onContinue != null) onContinue.run();
            });
        }

        dialog.show();
    }

    public static String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "Q";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }
}
