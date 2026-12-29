package com.example.demo;

import android.content.Context;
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

import com.example.demo.session.MeetingSessionManager;
import com.example.demo.webrtc.WebRtcManager;

import org.webrtc.EglBase;
import org.webrtc.RendererCommon;
import org.webrtc.SurfaceViewRenderer;

import java.util.ArrayList;
import java.util.List;

public class ParticipantGridAdapter extends RecyclerView.Adapter<ParticipantGridAdapter.ViewHolder> {

    public interface OnParticipantClickListener {
        void onParticipantClick(ParticipantItem item);
    }

    public static class ParticipantItem {
        public final String id;          // peerId
        public final String name;
        public final String initials;
        public final boolean isSelf;
        public final boolean isMicOn;
        public final boolean isCamOn;
        public final int cardColor;

        public ParticipantItem(String id, String name, String initials,
                               boolean isSelf, boolean isMicOn, boolean isCamOn, int cardColor) {
            this.id = id;
            this.name = name;
            this.initials = initials;
            this.isSelf = isSelf;
            this.isMicOn = isMicOn;
            this.isCamOn = isCamOn;
            this.cardColor = cardColor;
        }
    }

    private final Context context;
    private final List<ParticipantItem> items = new ArrayList<>();
    private int computedTileHeight = 0;
    private int releasedHeight;
    private int availableHeight;
    private int computedSingleColumnWidth = 0;
    private OnParticipantClickListener listener;

    public ParticipantGridAdapter(Context context) {
        this.context = context;
    }

    public void setOnParticipantClickListener(OnParticipantClickListener listener) {
        this.listener = listener;
    }

    public void updateData(List<ParticipantItem> newItems, int availableWidth) {
        this.items.clear();
        if (newItems != null) {
            this.items.addAll(newItems);
        }
        recalculateDimensions(availableWidth);
        notifyDataSetChanged();
    }

    /** Resize in place without rebinding camera sinks during chrome transitions. */
    public void resizeTiles(RecyclerView recycler, int releasedHeight, int availableHeight) {
        this.releasedHeight = releasedHeight;
        this.availableHeight = availableHeight;
        recalculateDimensions(recycler.getWidth());
        for (int i = 0; i < recycler.getChildCount(); i++) {
            RecyclerView.ViewHolder holder = recycler.getChildViewHolder(recycler.getChildAt(i));
            if (holder instanceof ViewHolder) applyDimensions((ViewHolder) holder,
                    holder.getAdapterPosition());
        }
    }

    private void recalculateDimensions(int availableWidth) {
        int count = items.size();
        int gapHorizontal = dpToPx(context, 8);
        if (availableWidth > 0) {
            computedSingleColumnWidth = (availableWidth - gapHorizontal) / 2;
        }
        if (count <= 2) {
            computedTileHeight = dpToPx(context, 220);
        } else if (count <= 4) {
            computedTileHeight = dpToPx(context, 180);
        } else {
            computedTileHeight = dpToPx(context, 150);
        }
        int rows = Math.max(1, (count + 1) / 2);
        int expanded = computedTileHeight + releasedHeight / rows;
        computedTileHeight = Math.max(computedTileHeight,
                Math.min(expanded, (availableHeight - dpToPx(context, 8) * (rows - 1)) / rows));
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
        unbindRenderer(holder);

        applyDimensions(holder, position);

        holder.cardTile.setCardBackgroundColor(
                item.cardColor != 0 ? item.cardColor : ContextCompat.getColor(context, R.color.dark_card));

        holder.tvName.setText(item.name);
        holder.tvInitials.setText(item.initials != null ? item.initials : "Q");
        holder.tvBadgeHost.setVisibility(View.GONE); // equal-peer model

        WebRtcManager rtc = MeetingSessionManager.getInstance().getWebRtcManager();
        EglBase.Context eglCtx = MeetingSessionManager.getInstance().getEglBaseContext();
        boolean showVideo = item.isCamOn && rtc != null && eglCtx != null
                && (item.isSelf || rtc.hasActiveRemoteCamera(item.id));

        if (showVideo) {
            holder.ensureSurfaceInitialized(eglCtx);
            holder.surfaceVideo.setMirror(item.isSelf);
            holder.surfaceVideo.setVisibility(View.VISIBLE);
            holder.ivAvatar.setVisibility(View.GONE);
            holder.layoutCameraOff.setVisibility(View.GONE);

            holder.boundPeerId = item.id;
            holder.boundIsSelf = item.isSelf;
            if (item.isSelf) {
                rtc.bindLocalCameraSink(holder.surfaceVideo);
            } else {
                rtc.bindRemoteCameraSink(item.id, holder.surfaceVideo);
            }
        } else {
            holder.surfaceVideo.setVisibility(View.GONE);
            holder.ivAvatar.setVisibility(View.GONE);
            holder.layoutCameraOff.setVisibility(View.VISIBLE);
        }

        MeetingToolbar.renderParticipantMic(holder.ivMic, item.isMicOn);

        holder.cardTile.setOnClickListener(v -> {
            if (listener != null) listener.onParticipantClick(item);
        });
    }

    private void applyDimensions(ViewHolder holder, int position) {
        int count = items.size();
        ViewGroup.LayoutParams rootParams = holder.itemRoot.getLayoutParams();
        int height = computedTileHeight > 0 ? computedTileHeight : dpToPx(context, 180);
        if (rootParams.height != height) {
            rootParams.height = height;
            holder.itemRoot.setLayoutParams(rootParams);
        }

        FrameLayout.LayoutParams cardParams = (FrameLayout.LayoutParams) holder.cardTile.getLayoutParams();
        int oldHeight = cardParams.height, oldWidth = cardParams.width, oldGravity = cardParams.gravity;
        cardParams.height = height;
        if (count == 1) {
            cardParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            cardParams.gravity = Gravity.CENTER;
        } else if (count % 2 != 0 && position == count - 1) {
            cardParams.width = computedSingleColumnWidth > 0 ? computedSingleColumnWidth : ViewGroup.LayoutParams.WRAP_CONTENT;
            cardParams.gravity = Gravity.CENTER_HORIZONTAL;
        } else {
            cardParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            cardParams.gravity = Gravity.CENTER;
        }
        if (oldHeight != cardParams.height || oldWidth != cardParams.width || oldGravity != cardParams.gravity)
            holder.cardTile.setLayoutParams(cardParams);

    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        unbindRenderer(holder);
        super.onViewRecycled(holder);
    }

    private void unbindRenderer(ViewHolder holder) {
        if (holder.boundPeerId == null && !holder.boundIsSelf) return;
        WebRtcManager rtc = MeetingSessionManager.getInstance().getWebRtcManager();
        if (rtc != null) {
            if (holder.boundIsSelf) {
                rtc.unbindLocalCameraSink(holder.surfaceVideo);
            } else if (holder.boundPeerId != null) {
                rtc.unbindRemoteCameraSink(holder.boundPeerId, holder.surfaceVideo);
            }
        }
        holder.boundPeerId = null;
        holder.boundIsSelf = false;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        FrameLayout itemRoot;
        CardView cardTile;
        SurfaceViewRenderer surfaceVideo;
        ImageView ivAvatar;
        View layoutCameraOff;
        TextView tvInitials;
        TextView tvBadgeHost;
        TextView tvName;
        ImageView ivMic;

        boolean surfaceInitialized = false;
        String boundPeerId = null;
        boolean boundIsSelf = false;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            itemRoot = itemView.findViewById(R.id.item_root_container);
            cardTile = itemView.findViewById(R.id.card_participant_tile);
            surfaceVideo = itemView.findViewById(R.id.surface_participant_video);
            ivAvatar = itemView.findViewById(R.id.iv_participant_avatar);
            layoutCameraOff = itemView.findViewById(R.id.layout_camera_off);
            tvInitials = itemView.findViewById(R.id.tv_avatar_initials);
            tvBadgeHost = itemView.findViewById(R.id.tv_badge_host);
            tvName = itemView.findViewById(R.id.tv_participant_name);
            ivMic = itemView.findViewById(R.id.iv_mic_status);
        }

        void ensureSurfaceInitialized(EglBase.Context eglCtx) {
            if (surfaceInitialized || surfaceVideo == null || eglCtx == null) return;
            surfaceVideo.init(eglCtx, null);
            surfaceVideo.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
            surfaceVideo.setEnableHardwareScaler(true);
            surfaceInitialized = true;
        }
    }

    private static int dpToPx(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
