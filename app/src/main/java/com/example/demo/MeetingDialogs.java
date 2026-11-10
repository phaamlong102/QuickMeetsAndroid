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

import java.util.ArrayList;
import java.util.List;

public class MeetingDialogs {

    public static void showMeetingInfoDialog(Activity activity, String meetingCode) {
        showMeetingInfoDialog(activity, meetingCode, 4);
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

    public static class ParticipantModel {
        public String initials;
        public String name;
        public boolean isHost;
        public boolean isYou;
        public boolean isMicOn;
        public boolean isSpeaking;
        public boolean isCamOn;

        public ParticipantModel(String initials, String name, boolean isHost, boolean isYou, boolean isMicOn, boolean isSpeaking, boolean isCamOn) {
            this.initials = initials;
            this.name = name;
            this.isHost = isHost;
            this.isYou = isYou;
            this.isMicOn = isMicOn;
            this.isSpeaking = isSpeaking;
            this.isCamOn = isCamOn;
        }
    }

    public interface OnParticipantCountChangeListener {
        void onCountChanged(int newCount);
    }

    public interface OnParticipantStateChangeListener {
        void onCountChanged(int newCount);
        void onParticipantMediaChanged(int index, boolean isMicOn, boolean isCamOn);
    }

    public static List<ParticipantModel> getParticipantsForCount(int count, String currentUserName, boolean userMicOn, boolean userCamOn) {
        List<ParticipantModel> fullList = new ArrayList<>();
        String youName = (currentUserName != null && !currentUserName.isEmpty()) ? currentUserName : "Linh Nguyen";
        String youInitials = youName.length() >= 2 ? youName.substring(0, 2).toUpperCase() : "LN";

        // 10 people in order matching Figma (QuickMeets Current · 11 · Participants)
        fullList.add(new ParticipantModel(youInitials, youName, false, true, userMicOn, false, userCamOn));
        fullList.add(new ParticipantModel("MC", "Maya Chen", true, false, true, false, true));
        fullList.add(new ParticipantModel("AM", "Alex Morgan", false, false, false, false, true));
        fullList.add(new ParticipantModel("PS", "Priya Shah", false, false, false, false, true));
        fullList.add(new ParticipantModel("DK", "Daniel Kim", false, false, false, false, true));
        fullList.add(new ParticipantModel("SG", "Sofia Garcia", false, false, false, false, true));
        fullList.add(new ParticipantModel("NW", "Noah Williams", false, false, false, false, true));
        fullList.add(new ParticipantModel("AP", "Aisha Patel", false, false, false, false, true));
        fullList.add(new ParticipantModel("LM", "Leo Martin", false, false, false, false, true));
        fullList.add(new ParticipantModel("EW", "Emma Wilson", false, false, false, false, true));

        int safeCount = Math.max(1, Math.min(count, fullList.size()));
        return new ArrayList<>(fullList.subList(0, safeCount));
    }

    public static void showParticipantsDialog(Activity activity, boolean isHost) {
        showParticipantsDialog(activity, "K7MPQX", isHost ? "Host" : "Linh", 4, false, true, null);
    }

    public static void showParticipantsDialog(Activity activity, String meetingCode, String currentUserName) {
        showParticipantsDialog(activity, meetingCode, currentUserName, 4, false, true, null);
    }

    public static void showParticipantsDialog(Activity activity, String meetingCode, String currentUserName,
                                              int participantCount, boolean userMicOn, boolean userCamOn) {
        showParticipantsDialog(activity, meetingCode, currentUserName, participantCount, userMicOn, userCamOn, null);
    }

    public static void showParticipantsDialog(Activity activity, String meetingCode, String currentUserName,
                                              int initialCount, boolean userMicOn, boolean userCamOn,
                                              OnParticipantCountChangeListener listener) {
        showParticipantsDialog(activity, meetingCode, currentUserName, initialCount, userMicOn, userCamOn, true,
                listener != null ? new OnParticipantStateChangeListener() {
                    @Override
                    public void onCountChanged(int newCount) {
                        listener.onCountChanged(newCount);
                    }
                    @Override
                    public void onParticipantMediaChanged(int index, boolean isMicOn, boolean isCamOn) {
                    }
                } : null);
    }

    public static void showParticipantsDialog(Activity activity, String meetingCode, String currentUserName,
                                              int initialCount, boolean userMicOn, boolean userCamOn,
                                              boolean isHost,
                                              OnParticipantStateChangeListener listener) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_meeting_participants);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
        }

        final int[] currentCount = new int[]{Math.max(1, Math.min(initialCount, 10))};
        TextView tvSubtitle = dialog.findViewById(R.id.tv_participants_dialog_subtitle);
        TextView tvFooter = dialog.findViewById(R.id.tv_participants_dialog_footer);
        if (tvFooter != null) {
            if (isHost) {
                tvFooter.setText("Chủ phòng có thể nhấn vào biểu tượng mic/camera để bật/tắt thiết bị của thành viên.");
            } else {
                tvFooter.setText("Each person controls their own mic and camera.");
            }
        }
        LinearLayout container = dialog.findViewById(R.id.layout_participants_list);
        View closeBtn = dialog.findViewById(R.id.btn_close_participants_dialog);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

        List<ParticipantModel> fullParticipants = getParticipantsForCount(10, currentUserName, userMicOn, userCamOn);

        Runnable populateList = () -> {
            if (tvSubtitle != null) {
                tvSubtitle.setText(currentCount[0] + " of 10 · device icons show status");
            }
            if (container != null) {
                container.removeAllViews();
                LayoutInflater inflater = LayoutInflater.from(activity);

                for (int i = 0; i < currentCount[0] && i < fullParticipants.size(); i++) {
                    final int participantIndex = i;
                    ParticipantModel p = fullParticipants.get(participantIndex);
                    View itemView = inflater.inflate(R.layout.item_dialog_participant, container, false);

                    TextView tvInitials = itemView.findViewById(R.id.tv_initials);
                    TextView tvName = itemView.findViewById(R.id.tv_name);
                    TextView tvRole = itemView.findViewById(R.id.tv_role_tag);
                    ImageView ivCam = itemView.findViewById(R.id.iv_cam_status);
                    ImageView ivMic = itemView.findViewById(R.id.iv_mic_status);

                    if (tvInitials != null) tvInitials.setText(p.initials);
                    if (tvName != null) tvName.setText(p.name);
                    if (tvRole != null) {
                        if (p.isYou) {
                            tvRole.setVisibility(View.VISIBLE);
                            tvRole.setText("You");
                            tvRole.setBackgroundResource(R.drawable.bg_badge_you);
                            tvRole.setTextColor(Color.parseColor("#8EA0FF"));
                        } else if (p.isHost) {
                            tvRole.setVisibility(View.VISIBLE);
                            tvRole.setText("Host");
                            tvRole.setBackgroundResource(R.drawable.bg_badge_host);
                            tvRole.setTextColor(Color.parseColor("#8EA0FF"));
                        } else {
                            tvRole.setVisibility(View.GONE);
                        }
                    }

                    // Helper to refresh mic visual
                    Runnable updateMicVisual = () -> {
                        if (ivMic != null) {
                            if (p.isSpeaking) {
                                ivMic.setImageResource(R.drawable.ic_audio_wave);
                                ivMic.setColorFilter(ContextCompat.getColor(activity, R.color.primary));
                            } else if (p.isMicOn) {
                                ivMic.setImageResource(R.drawable.ic_mic_on);
                                ivMic.setColorFilter(ContextCompat.getColor(activity, R.color.primary));
                            } else {
                                ivMic.setImageResource(R.drawable.ic_mic_off);
                                ivMic.setColorFilter(ContextCompat.getColor(activity, R.color.dark_muted));
                            }
                        }
                    };

                    // Helper to refresh cam visual
                    Runnable updateCamVisual = () -> {
                        if (ivCam != null) {
                            if (p.isCamOn) {
                                ivCam.setImageResource(R.drawable.ic_camera_outline);
                                ivCam.setColorFilter(ContextCompat.getColor(activity, R.color.primary));
                            } else {
                                ivCam.setImageResource(R.drawable.ic_camera_off);
                                ivCam.setColorFilter(ContextCompat.getColor(activity, R.color.dark_muted));
                            }
                        }
                    };

                    updateMicVisual.run();
                    updateCamVisual.run();

                    // Host permissions: allow Host to toggle mic and camera of participants
                    if (ivMic != null) {
                        ivMic.setOnClickListener(v -> {
                            if (isHost) {
                                p.isMicOn = !p.isMicOn;
                                p.isSpeaking = false;
                                updateMicVisual.run();
                                String targetName = p.isYou ? "bạn" : p.name;
                                Toast.makeText(activity, (p.isMicOn ? "Đã bật mic của " : "Đã tắt mic của ") + targetName, Toast.LENGTH_SHORT).show();
                                if (listener != null) {
                                    listener.onParticipantMediaChanged(participantIndex, p.isMicOn, p.isCamOn);
                                }
                            }
                        });
                    }

                    if (ivCam != null) {
                        ivCam.setOnClickListener(v -> {
                            if (isHost) {
                                p.isCamOn = !p.isCamOn;
                                updateCamVisual.run();
                                String targetName = p.isYou ? "bạn" : p.name;
                                Toast.makeText(activity, (p.isCamOn ? "Đã bật camera của " : "Đã tắt camera của ") + targetName, Toast.LENGTH_SHORT).show();
                                if (listener != null) {
                                    listener.onParticipantMediaChanged(participantIndex, p.isMicOn, p.isCamOn);
                                }
                            }
                        });
                    }

                    container.addView(itemView);

                    // Add divider between rows except after last item
                    if (i < currentCount[0] - 1 && i < fullParticipants.size() - 1) {
                        View divider = new View(activity);
                        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, 1);
                        divider.setLayoutParams(divParams);
                        divider.setBackgroundColor(ContextCompat.getColor(activity, R.color.dark_border));
                        container.addView(divider);
                    }
                }
            }
        };

        populateList.run();

        // Simulate add/remove participant buttons
        View btnAdd = dialog.findViewById(R.id.btn_simulate_add_participant);
        View btnRemove = dialog.findViewById(R.id.btn_simulate_remove_participant);
        if (btnAdd != null) {
            btnAdd.setOnClickListener(v -> {
                if (currentCount[0] < 10) {
                    currentCount[0]++;
                    populateList.run();
                    if (listener != null) listener.onCountChanged(currentCount[0]);
                } else {
                    Toast.makeText(activity, "Đã đạt tối đa 10 người", Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (btnRemove != null) {
            btnRemove.setOnClickListener(v -> {
                if (currentCount[0] > 1) {
                    currentCount[0]--;
                    populateList.run();
                    if (listener != null) listener.onCountChanged(currentCount[0]);
                } else {
                    Toast.makeText(activity, "Tối thiểu 1 người trong phòng", Toast.LENGTH_SHORT).show();
                }
            });
        }

        // Limit height for large list (10 people) so bottom sheet fits comfortably
        View scrollView = dialog.findViewById(R.id.scroll_participants);
        if (scrollView != null) {
            int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
            int maxScrollHeight = (int) (screenHeight * 0.55);
            ViewGroup.LayoutParams lp = scrollView.getLayoutParams();
            if (initialCount >= 6) {
                lp.height = maxScrollHeight;
                scrollView.setLayoutParams(lp);
            }
        }

        dialog.show();
    }

    public static void showChatDialog(Activity activity) {
        showChatDialog(activity, "Linh");
    }

    public static void showChatDialog(Activity activity, String currentUserName) {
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
        LinearLayout messagesContainer = dialog.findViewById(R.id.layout_chat_messages_container);
        androidx.core.widget.NestedScrollView scrollView = dialog.findViewById(R.id.scroll_chat_messages);

        View closeBtn = dialog.findViewById(R.id.btn_close_chat_dialog);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

        View downloadBtn = dialog.findViewById(R.id.btn_download_file);
        if (downloadBtn != null) {
            downloadBtn.setOnClickListener(v ->
                    Toast.makeText(activity, "Downloading Project brief.pdf (3.2 MB)...", Toast.LENGTH_SHORT).show()
            );
        }

        View attachBtn = dialog.findViewById(R.id.btn_attach_file);
        if (attachBtn != null) {
            attachBtn.setOnClickListener(v ->
                    Toast.makeText(activity, "File attachment opened", Toast.LENGTH_SHORT).show()
            );
        }

        View sendBtn = dialog.findViewById(R.id.btn_send_chat);
        if (sendBtn != null) {
            sendBtn.setOnClickListener(v -> {
                String text = etChat != null && etChat.getText() != null ? etChat.getText().toString().trim() : "";
                if (!text.isEmpty()) {
                    // Create formatted message wrapper
                    LinearLayout wrapper = new LinearLayout(activity);
                    wrapper.setOrientation(LinearLayout.VERTICAL);
                    wrapper.setGravity(Gravity.END);
                    LinearLayout.LayoutParams wrapParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    wrapParams.bottomMargin = 28;
                    wrapper.setLayoutParams(wrapParams);

                    TextView tvHeader = new TextView(activity);
                    tvHeader.setText("You · Just now");
                    tvHeader.setTextColor(ContextCompat.getColor(activity, R.color.dark_muted));
                    tvHeader.setTextSize(11);
                    wrapper.addView(tvHeader);

                    TextView newMsg = new TextView(activity);
                    newMsg.setText(text);
                    newMsg.setTextColor(Color.WHITE);
                    newMsg.setTextSize(14);
                    newMsg.setPadding(36, 24, 36, 24);
                    newMsg.setBackgroundResource(R.drawable.bg_chat_bubble_you);

                    LinearLayout.LayoutParams msgParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    msgParams.topMargin = 10;
                    newMsg.setLayoutParams(msgParams);

                    wrapper.addView(newMsg);
                    if (messagesContainer != null) {
                        messagesContainer.addView(wrapper);
                        if (scrollView != null) {
                            scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
                        }
                    }
                    if (etChat != null) etChat.setText("");
                }
            });
        }

        dialog.show();
    }

    public static void showMoreDialog(Activity activity) {
        showMoreDialog(activity, false);
    }

    public static void showMoreDialog(Activity activity, boolean isHost) {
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
        if (recordBtn != null) {
            TextView tvRecordLabel = dialog.findViewById(R.id.tv_record_label);
            if (isRecording(activity)) {
                if (tvRecordLabel != null) tvRecordLabel.setText("Stop recording");
                recordBtn.setOnClickListener(v -> {
                    dialog.dismiss();
                    showStopRecordingDialog(activity, () -> toggleActivityRecording(activity));
                });
            } else {
                if (tvRecordLabel != null) tvRecordLabel.setText("Record meeting");
                recordBtn.setOnClickListener(v -> {
                    dialog.dismiss();
                    showStartRecordingDialog(activity, () -> toggleActivityRecording(activity));
                });
            }
        }

        dialog.show();
    }

    public static void showGuestLeaveDialog(Activity activity, String meetingCode, String userName) {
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
                dialog.dismiss();
                Intent intent = new Intent(activity, MeetingExitActivity.class);
                intent.putExtra(MeetingExitActivity.EXTRA_EXIT_TYPE, MeetingExitActivity.TYPE_LEFT);
                intent.putExtra(MeetingExitActivity.EXTRA_MEETING_CODE, meetingCode);
                intent.putExtra(MeetingExitActivity.EXTRA_USER_NAME, userName);
                activity.startActivity(intent);
                activity.finish();
            });
        }

        View btnCancel = dialog.findViewById(R.id.btnCancelGuestLeave);
        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.show();
    }

    public static void showHostLeaveOrEndDialog(Activity activity) {
        showHostLeaveOrEndDialog(activity, "K7MPQX", "Host");
    }

    public static void showHostLeaveOrEndDialog(Activity activity, String meetingCode, String userName) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_host_leave_or_end);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
        }

        View btnLeave = dialog.findViewById(R.id.btnLeaveMeeting);
        if (btnLeave != null) {
            btnLeave.setOnClickListener(v -> {
                dialog.dismiss();
                Intent intent = new Intent(activity, MeetingExitActivity.class);
                intent.putExtra(MeetingExitActivity.EXTRA_EXIT_TYPE, MeetingExitActivity.TYPE_LEFT);
                intent.putExtra(MeetingExitActivity.EXTRA_MEETING_CODE, meetingCode);
                intent.putExtra(MeetingExitActivity.EXTRA_USER_NAME, userName);
                activity.startActivity(intent);
                activity.finish();
            });
        }

        View btnEnd = dialog.findViewById(R.id.btnEndForAll);
        if (btnEnd != null) {
            btnEnd.setOnClickListener(v -> {
                dialog.dismiss();
                showEndForAllConfirmationDialog(activity, meetingCode, userName);
            });
        }

        View btnCancel = dialog.findViewById(R.id.btnCancelLeave);
        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.show();
    }

    public static void showEndForAllConfirmationDialog(Activity activity, String meetingCode, String userName) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_end_for_everyone);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
        }

        View btnConfirm = dialog.findViewById(R.id.btnConfirmEndForAll);
        if (btnConfirm != null) {
            btnConfirm.setOnClickListener(v -> {
                dialog.dismiss();
                Intent intent = new Intent(activity, MeetingExitActivity.class);
                intent.putExtra(MeetingExitActivity.EXTRA_EXIT_TYPE, MeetingExitActivity.TYPE_ENDED);
                intent.putExtra(MeetingExitActivity.EXTRA_MEETING_CODE, meetingCode);
                intent.putExtra(MeetingExitActivity.EXTRA_USER_NAME, userName);
                activity.startActivity(intent);
                activity.finish();
            });
        }

        View btnCancel = dialog.findViewById(R.id.btnCancelEndForAll);
        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.show();
    }

    public static void showScreenShareConsentDialog(Activity activity, String meetingCode, boolean isHost) {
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
                Intent intent = new Intent(activity, MeetingScreenSharingActivity.class);
                intent.putExtra(MeetingRoomActivity.EXTRA_MEETING_CODE, meetingCode);
                intent.putExtra(MeetingRoomActivity.EXTRA_IS_HOST, isHost);
                activity.startActivity(intent);
            });
        }

        dialog.show();
    }

    public static void showStartRecordingDialog(Activity activity, Runnable onConfirm) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_host_leave_or_end);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
        }

        TextView tvTitle = dialog.findViewById(R.id.tvLeaveTitle);
        TextView tvDesc = dialog.findViewById(R.id.tvLeaveDesc);
        View btnAction = dialog.findViewById(R.id.btnLeaveMeeting);
        View btnDestructive = dialog.findViewById(R.id.btnEndForAll);
        View btnCancel = dialog.findViewById(R.id.btnCancelLeave);

        if (tvTitle != null) tvTitle.setText("Record this meeting?");
        if (tvDesc != null) tvDesc.setText("All participants will be notified that this session is being recorded.");
        if (btnDestructive != null) btnDestructive.setVisibility(View.GONE);
        if (btnAction != null) {
            ((TextView) btnAction).setText("Start recording");
            btnAction.setBackgroundResource(R.drawable.bg_btn_primary);
            ((TextView) btnAction).setTextColor(Color.WHITE);
            btnAction.setOnClickListener(v -> {
                dialog.dismiss();
                if (onConfirm != null) onConfirm.run();
            });
        }
        if (btnCancel != null) btnCancel.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    public static void showStopRecordingDialog(Activity activity, Runnable onConfirm) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_guest_leave_confirmation);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.CENTER);
        }

        TextView tvTitle = dialog.findViewById(R.id.tvGuestLeaveTitle);
        TextView tvDesc = dialog.findViewById(R.id.tvGuestLeaveDesc);
        android.widget.Button btnAction = dialog.findViewById(R.id.btnConfirmGuestLeave);
        View btnCancel = dialog.findViewById(R.id.btnCancelGuestLeave);

        if (tvTitle != null) tvTitle.setText("Stop recording?");
        if (tvDesc != null) tvDesc.setText("The recording will be saved and available after the meeting.");
        if (btnAction != null) {
            btnAction.setText("Stop recording");
            btnAction.setOnClickListener(v -> {
                dialog.dismiss();
                if (onConfirm != null) onConfirm.run();
            });
        }
        if (btnCancel != null) btnCancel.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    public static boolean isRecording(Activity activity) {
        View rec = findRecIndicator(activity);
        return rec != null && rec.getVisibility() == View.VISIBLE;
    }

    public static View findRecIndicator(Activity activity) {
        View rec = activity.findViewById(R.id.layout_rec_indicator);
        if (rec == null) rec = activity.findViewById(R.id.layout_rec_indicator_two);
        if (rec == null) rec = activity.findViewById(R.id.layout_rec_indicator_four);
        if (rec == null) rec = activity.findViewById(R.id.layout_rec_indicator_focused);
        return rec;
    }

    public static View findDurationView(Activity activity) {
        View dur = activity.findViewById(R.id.tvTimer);
        if (dur == null) dur = activity.findViewById(R.id.tv_duration_two);
        if (dur == null) dur = activity.findViewById(R.id.tv_duration_four);
        if (dur == null) dur = activity.findViewById(R.id.tv_duration_focused);
        if (dur == null) dur = activity.findViewById(R.id.tv_duration);
        return dur;
    }

    public static void toggleActivityRecording(Activity activity) {
        View rec = findRecIndicator(activity);
        View dur = findDurationView(activity);

        if (rec != null) {
            boolean isNowRecording = rec.getVisibility() != View.VISIBLE;
            if (isNowRecording) {
                rec.setVisibility(View.VISIBLE);
                if (dur != null) dur.setVisibility(View.GONE);
                rec.setOnClickListener(v ->
                    showStopRecordingDialog(activity, () -> toggleActivityRecording(activity))
                );
                Toast.makeText(activity, "● Recording started", Toast.LENGTH_SHORT).show();
            } else {
                rec.setVisibility(View.GONE);
                if (dur != null) dur.setVisibility(View.VISIBLE);
                Toast.makeText(activity, "Recording stopped", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
