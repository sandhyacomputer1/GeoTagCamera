package com.sandhyasofttech.geotagcamera;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Photo grid with a header for each capture date. */
public class PhotoAdapter extends ListAdapter<PhotoAdapter.Entry, RecyclerView.ViewHolder> {

    public interface Listener {
        void onPhotoClick(@NonNull PhotoModel photo);

        void onPhotoLongClick(@NonNull PhotoModel photo);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_PHOTO = 1;
    private static final Object SELECTION_CHANGED = new Object();

    private final Listener listener;
    private final Set<Long> selectedIds = new HashSet<>();
    private boolean selectionMode;

    public PhotoAdapter(@NonNull Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    /** The list must already be sorted newest first. */
    public void submitPhotos(@NonNull List<PhotoModel> photos, @Nullable Runnable done) {
        List<Entry> entries = new ArrayList<>();
        DateTimeFormatter format = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL);
        ZoneId zone = ZoneId.systemDefault();
        LocalDate previous = null;
        for (PhotoModel photo : photos) {
            LocalDate date = photo.getCaptureDate(zone);
            if (!date.equals(previous)) {
                entries.add(new Entry(date.format(format), null));
                previous = date;
            }
            entries.add(new Entry(null, photo));
        }
        submitList(entries, done);
    }

    public void setSelection(boolean active, @NonNull Set<Long> ids) {
        selectionMode = active;
        selectedIds.clear();
        selectedIds.addAll(ids);
        notifyItemRangeChanged(0, getItemCount(), SELECTION_CHANGED);
    }

    /** For GridLayoutManager.SpanSizeLookup: headers take the full row. */
    public boolean isHeader(int position) {
        return getItemViewType(position) == TYPE_HEADER;
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).photo == null ? TYPE_HEADER : TYPE_PHOTO;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (type == TYPE_HEADER) {
            View view = inflater.inflate(R.layout.item_gallery_header, parent, false);
            return new RecyclerView.ViewHolder(view) { };
        }
        return new PhotoHolder(
                inflater.inflate(R.layout.item_gallery_photo, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Entry entry = getItem(position);
        if (!(holder instanceof PhotoHolder)) {
            ((TextView) holder.itemView).setText(entry.header);
            return;
        }
        PhotoHolder item = (PhotoHolder) holder;
        PhotoModel photo = entry.photo;
        Glide.with(item.image)
                .load(photo.getDisplayUri())
                .centerCrop()
                .error(R.drawable.ic_photo)
                .into(item.image);
        item.geotag.setVisibility(photo.hasLocation() ? View.VISIBLE : View.GONE);
        item.watermark.setVisibility(photo.hasWatermark() ? View.VISIBLE : View.GONE);
        item.itemView.setOnClickListener(v -> listener.onPhotoClick(photo));
        item.itemView.setOnLongClickListener(v -> {
            listener.onPhotoLongClick(photo);
            return true;
        });
        bindSelection(item, photo);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position);
        } else if (holder instanceof PhotoHolder) {
            bindSelection((PhotoHolder) holder, getItem(position).photo);
        }
    }

    private void bindSelection(PhotoHolder holder, PhotoModel photo) {
        boolean selected = selectedIds.contains(photo.getId());
        holder.itemView.setSelected(selected);
        holder.overlay.setVisibility(selected ? View.VISIBLE : View.GONE);
        holder.check.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        holder.check.setImageResource(
                selected ? R.drawable.ic_check_on : R.drawable.ic_check_off);
    }

    private static final class PhotoHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final ImageView geotag;
        final ImageView watermark;
        final ImageView check;
        final View overlay;

        PhotoHolder(View view) {
            super(view);
            image = view.findViewById(R.id.imgPhoto);
            geotag = view.findViewById(R.id.imgGeotag);
            watermark = view.findViewById(R.id.imgWatermark);
            check = view.findViewById(R.id.imgCheck);
            overlay = view.findViewById(R.id.viewSelected);
        }
    }

    static final class Entry {
        final String header;
        final PhotoModel photo;

        Entry(String header, PhotoModel photo) {
            this.header = header;
            this.photo = photo;
        }
    }

    private static final DiffUtil.ItemCallback<Entry> DIFF =
            new DiffUtil.ItemCallback<Entry>() {
                @Override
                public boolean areItemsTheSame(@NonNull Entry a, @NonNull Entry b) {
                    if (a.photo == null || b.photo == null) {
                        return a.photo == b.photo && a.header.equals(b.header);
                    }
                    return a.photo.getId() == b.photo.getId();
                }

                @Override
                public boolean areContentsTheSame(@NonNull Entry a, @NonNull Entry b) {
                    return a.photo == null
                            ? a.header.equals(b.header) : a.photo.equals(b.photo);
                }
            };
}