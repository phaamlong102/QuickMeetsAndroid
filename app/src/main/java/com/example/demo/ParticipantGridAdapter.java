package com.example.demo;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ParticipantGridAdapter extends RecyclerView.Adapter<ParticipantGridAdapter.ViewHolder> {

    public interface OnParticipantClickListener {
        void onParticipantClick(ParticipantItem item);
    }

    public static class ParticipantItem {
        public String id;
        public String name;
        public String initials;
        public boolean isHost;
        public boolean isSpeaking;
        public boolean isMicOn;
        public boolean isCamOn;
        public int avatarRes;
        public int cardColor;

        public ParticipantItem(String id, String name, String initials, boolean isHost,
                              boolean isSpeaking, boolean isMicOn, boolean isCamOn,
                              int avatarRes, int cardColor) {
            this.id = id;
            this.name = name;
            this.initials = initials;
            this.isHost = isHost;
            this.isSpeaking = isSpeaking;
            this.isMicOn = isMicOn;
            this.isCamOn = isCamOn;
            this.avatarRes = avatarRes;
            this.cardColor = cardColor;
        }
    }

    private final Context context;
    private final List<ParticipantItem> items = new ArrayList<>();
    private int computedTileHeight = 0;
    private int computedSingleColumnWidth = 0;
    private OnParticipantClickListener listener;

    public ParticipantGridAdapter(Context context) {
        this.context = context;
    }

    public void setOnParticipantClickListener(OnParticipantClickListener listener) {
        this.listener = listener;
    }

    public void updateData(List<ParticipantItem> newItems, int availableWidth, int availableHeight) {
        this.items.clear();
        if (newItems != null) {
            this.items.addAll(newItems);
        }

        recalculateDimensions(availableWidth, availableHeight);
        notifyDataSetChanged();
    }

    private void recalculateDimensions(int availableWidth, int availableHeight) {
        if (availableWidth <= 0 || availableHeight <= 0) return;

        int count = items.size();
        int gapVertical = dpToPx(context, 8);
        int gapHorizontal = dpToPx(context, 8);

        int rows;
        if (count <= 1) {
            rows = 1;
        } else if (count <= 2) {
            rows = 1; // 2 people in 2 columns
        } else if (count <= 4) {
            rows = 2; // 3 or 4 people
        } else if (count <= 6) {
            rows = 3; // 5 or 6 people
        } else if (count <= 8) {
            rows = 4; // 7 or 8 people
        } else {
            rows = 5; // 9 or 10 people
        }

        if (count == 1) {
            computedTileHeight = Math.min(availableHeight - dpToPx(context, 24), dpToPx(context, 350));
        } else if (count == 2) {
            computedTileHeight = Math.min(availableHeight - dpToPx(context, 16), dpToPx(context, 320));
        } else {
            int totalGaps = (rows - 1) * gapVertical;
            computedTileHeight = Math.max((availableHeight - totalGaps) / rows, dpToPx(context, 80));
        }

        computedSingleColumnWidth = (availableWidth - gapHorizontal) / 2;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_meeting_participant_grid, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ParticipantItem item = items.get(position);
        int count = items.size();

        // 1. Configure dimensions and centering for odd-last item
        ViewGroup.LayoutParams rootParams = holder.itemRoot.getLayoutParams();
        if (computedTileHeight > 0) {
            rootParams.height = computedTileHeight;
        }
        holder.itemRoot.setLayoutParams(rootParams);

        FrameLayout.LayoutParams cardParams = (FrameLayout.LayoutParams) holder.cardTile.getLayoutParams();
        if (computedTileHeight > 0) {
            cardParams.height = computedTileHeight;
        }

        if (count == 1) {
            // 1 person: full width hero card centered
            cardParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            cardParams.gravity = Gravity.CENTER;
        } else if (count % 2 != 0 && position == count - 1) {
            // Odd last item (3rd, 5th, 7th, 9th person):
            // Root has span 2 (full row width), inner card is set to single-column width & centered horizontally!
            cardParams.width = computedSingleColumnWidth > 0 ? computedSingleColumnWidth : ViewGroup.LayoutParams.WRAP_CONTENT;
            cardParams.gravity = Gravity.CENTER_HORIZONTAL;
        } else {
            // Normal 2-column item
            cardParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            cardParams.gravity = Gravity.CENTER;
        }
        holder.cardTile.setLayoutParams(cardParams);

        // 2. Card background color
        if (item.cardColor != 0) {
            holder.cardTile.setCardBackgroundColor(item.cardColor);
        } else {
            holder.cardTile.setCardBackgroundColor(ContextCompat.getColor(context, R.color.dark_card));
        }

        // 3. Name & Initials
        holder.tvName.setText(item.name);
        holder.tvInitials.setText(item.initials != null ? item.initials : "LN");

        // 4. Host badge
        if (item.isHost) {
            holder.tvBadgeHost.setVisibility(View.VISIBLE);
        } else {
            holder.tvBadgeHost.setVisibility(View.GONE);
        }

        // 5. Camera ON / OFF
        if (item.isCamOn) {
            holder.ivAvatar.setVisibility(View.VISIBLE);
            holder.layoutCameraOff.setVisibility(View.GONE);
            if (item.avatarRes != 0) {
                holder.ivAvatar.setImageResource(item.avatarRes);
            } else {
                holder.ivAvatar.setImageResource(R.drawable.ic_avatar_you);
            }
        } else {
            holder.ivAvatar.setVisibility(View.GONE);
            holder.layoutCameraOff.setVisibility(View.VISIBLE);
        }

        // 6. Mic status
        if (item.isSpeaking) {
            holder.ivMic.setImageResource(R.drawable.ic_audio_wave);
            holder.ivMic.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.primary)));
        } else if (item.isMicOn) {
            holder.ivMic.setImageResource(R.drawable.ic_mic_on);
            holder.ivMic.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.primary)));
        } else {
            holder.ivMic.setImageResource(R.drawable.ic_mic_off);
            holder.ivMic.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.dark_muted)));
        }

        // 7. Click listener
        holder.cardTile.setOnClickListener(v -> {
            if (listener != null) {
                listener.onParticipantClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        FrameLayout itemRoot;
        CardView cardTile;
        ImageView ivAvatar;
        View layoutCameraOff;
        TextView tvInitials;
        TextView tvBadgeHost;
        TextView tvName;
        ImageView ivMic;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            itemRoot = itemView.findViewById(R.id.item_root_container);
            cardTile = itemView.findViewById(R.id.card_participant_tile);
            ivAvatar = itemView.findViewById(R.id.iv_participant_avatar);
            layoutCameraOff = itemView.findViewById(R.id.layout_camera_off);
            tvInitials = itemView.findViewById(R.id.tv_avatar_initials);
            tvBadgeHost = itemView.findViewById(R.id.tv_badge_host);
            tvName = itemView.findViewById(R.id.tv_participant_name);
            ivMic = itemView.findViewById(R.id.iv_mic_status);
        }
    }

    private static int dpToPx(Context context, int dp) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }
}
