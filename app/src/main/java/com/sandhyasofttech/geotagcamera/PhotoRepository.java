package com.sandhyasofttech.geotagcamera;


import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.exifinterface.media.ExifInterface;

import java.io.IOException;
import java.io.InputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads GeoTag Camera photos from MediaStore on a background thread.
 * Call all public methods from the main thread. Call close() when finished.
 */
@SuppressWarnings("deprecation") // DATA column: Android 8 and 9 only
public final class PhotoRepository {

    public enum Error { PERMISSION_DENIED, QUERY_FAILED }

    public interface Callback {
        /** May be called twice: first the photos, then again with GPS data. */
        void onLoaded(@NonNull List<PhotoModel> photos);

        void onError(@NonNull Error error);
    }

    // Must match the album and file names used in PhotoStorage.
    private static final String ALBUM = "GeoTag Camera";
    private static final Pattern NAME =
            Pattern.compile("GTC_(\\d{8}_\\d{6}_\\d{3})(_WM)?.*\\.jpg");
    private static final Uri COLLECTION = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;

    // The original is named a little before its watermarked copy.
    private static final long PAIR_WINDOW_MS = 5_000;
    private static final long OBSERVER_DELAY_MS = 500;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    // Used on the executor thread only. GPS and address read from each file.
    private final Map<String, Meta> metaCache = new HashMap<>();

    private ContentObserver observer;
    private Runnable pendingChange;
    private volatile int generation;
    private volatile boolean closed;

    public PhotoRepository(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** Loads newest first. A newer call cancels the older one. */
    public void load(@NonNull Callback callback) {
        if (closed) return;
        int request = ++generation;
        executor.execute(() -> loadInBackground(request, callback));
    }

    /** Calls onChange (on the main thread) when images are added or removed. */
    public void startObserving(@NonNull Runnable onChange) {
        if (closed) return;
        stopObserving();
        pendingChange = onChange;
        observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                // Saving one photo sends several events, so wait for them to settle.
                handler.removeCallbacks(onChange);
                handler.postDelayed(onChange, OBSERVER_DELAY_MS);
            }
        };
        context.getContentResolver().registerContentObserver(COLLECTION, true, observer);
    }

    public void stopObserving() {
        if (observer != null) {
            context.getContentResolver().unregisterContentObserver(observer);
            observer = null;
        }
        if (pendingChange != null) {
            handler.removeCallbacks(pendingChange);
            pendingChange = null;
        }
    }

    public void close() {
        closed = true;
        stopObserving();
        executor.shutdownNow();
    }

    private boolean isStale(int request) {
        return closed || request != generation;
    }

    private void loadInBackground(int request, Callback callback) {
        if (isStale(request)) return;
        try {
            List<Row> rows = queryRows();
            List<Item> items = pair(rows);
            Collections.sort(items, (a, b) -> {
                int byTime = Long.compare(b.shown().takenAt, a.shown().takenAt);
                return byTime != 0 ? byTime : Long.compare(b.shown().id, a.shown().id);
            });

            // Show the grid at once, using any metadata already cached.
            deliver(request, callback, toModels(items));

            boolean changed = false;
            for (Item item : items) {
                if (isStale(request)) return;
                Row row = item.shown();
                if (!metaCache.containsKey(row.cacheKey())) {
                    Meta meta = readMeta(row.uri());
                    metaCache.put(row.cacheKey(), meta);
                    changed |= meta.latLong != null || meta.address != null;
                }
            }
            if (changed) deliver(request, callback, toModels(items));
        } catch (SecurityException e) {
            fail(request, callback, Error.PERMISSION_DENIED);
        } catch (RuntimeException e) {
            fail(request, callback, Error.QUERY_FAILED);
        }
    }

    private void deliver(int request, Callback callback, List<PhotoModel> photos) {
        handler.post(() -> {
            if (!isStale(request)) callback.onLoaded(photos);
        });
    }

    private void fail(int request, Callback callback, Error error) {
        handler.post(() -> {
            if (!isStale(request)) callback.onError(error);
        });
    }

    private List<Row> queryRows() {
        String[] projection = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_MODIFIED
        };
        String selection;
        String[] args;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = MediaStore.MediaColumns.RELATIVE_PATH + " = ?";
            args = new String[]{Environment.DIRECTORY_PICTURES + "/" + ALBUM + "/"};
        } else {
            selection = MediaStore.MediaColumns.DATA + " LIKE ?";
            args = new String[]{"%/" + Environment.DIRECTORY_PICTURES
                    + "/" + ALBUM + "/%"};
        }

        ContentResolver resolver = context.getContentResolver();
        try (Cursor cursor = resolver.query(COLLECTION, projection, selection, args, null)) {
            if (cursor == null) throw new IllegalStateException("MediaStore unavailable");
            List<Row> rows = new ArrayList<>(cursor.getCount());
            SimpleDateFormat format =
                    new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US);
            while (cursor.moveToNext()) {
                Row row = new Row();
                row.id = cursor.getLong(0);
                row.name = cursor.getString(1) == null ? "" : cursor.getString(1);
                row.modified = cursor.getLong(4);

                Matcher matcher = NAME.matcher(row.name);
                if (matcher.matches()) {
                    row.watermarked = matcher.group(2) != null;
                    try {
                        row.nameTime = format.parse(matcher.group(1)).getTime();
                    } catch (ParseException e) {
                        row.nameTime = 0;
                    }
                }

                long taken = cursor.getLong(2); // 0 when MediaStore has no value
                if (taken > 0) {
                    row.takenAt = taken;
                } else if (row.nameTime > 0) {
                    row.takenAt = row.nameTime;
                } else {
                    row.takenAt = cursor.getLong(3) * 1000;
                }
                rows.add(row);
            }
            return rows;
        }
    }

    /** Joins each watermarked copy with the original taken just before it. */
    private static List<Item> pair(List<Row> rows) {
        List<Item> items = new ArrayList<>();
        TreeMap<Long, Row> originals = new TreeMap<>();
        List<Row> copies = new ArrayList<>();

        for (Row row : rows) {
            if (row.watermarked) {
                copies.add(row);
            } else if (row.nameTime == 0 || originals.containsKey(row.nameTime)) {
                items.add(new Item(row, null));
            } else {
                originals.put(row.nameTime, row);
            }
        }

        Collections.sort(copies, (a, b) -> Long.compare(a.nameTime, b.nameTime));
        for (Row copy : copies) {
            Map.Entry<Long, Row> match = originals.floorEntry(copy.nameTime);
            Row original = null;
            if (match != null && copy.nameTime - match.getKey() <= PAIR_WINDOW_MS) {
                original = match.getValue();
                originals.remove(match.getKey());
            }
            items.add(new Item(original, copy));
        }

        for (Row original : originals.values()) {
            items.add(new Item(original, null));
        }
        return items;
    }

    private List<PhotoModel> toModels(List<Item> items) {
        List<PhotoModel> photos = new ArrayList<>(items.size());
        for (Item item : items) {
            Row row = item.shown();
            PhotoModel.Builder builder =
                    new PhotoModel.Builder(row.id, row.name, row.takenAt);
            if (item.original != null) builder.originalUri(item.original.uri());
            if (item.copy != null) builder.watermarkedUri(item.copy.uri());
            Meta meta = metaCache.get(row.cacheKey());
            if (meta != null) {
                if (meta.latLong != null) {
                    builder.location(meta.latLong[0], meta.latLong[1]);
                }
                builder.address(meta.address);
            }
            photos.add(builder.build());
        }
        return Collections.unmodifiableList(photos);
    }

    @NonNull
    private Meta readMeta(Uri uri) {
        // Needed only for files this install does not own (e.g. after a reinstall).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && ContextCompat.checkSelfPermission(context,
                Manifest.permission.ACCESS_MEDIA_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                return readExif(MediaStore.setRequireOriginal(uri));
            } catch (IOException | RuntimeException e) {
                // Fall back to the normal URI below.
            }
        }
        try {
            return readExif(uri);
        } catch (IOException | RuntimeException e) {
            return new Meta(null, null); // Deleted or damaged file.
        }
    }

    @NonNull
    private Meta readExif(Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) return new Meta(null, null);
            ExifInterface exif = new ExifInterface(in);
            return new Meta(exif.getLatLong(), PhotoStorage.decodeAddress(
                    exif.getAttribute(ExifInterface.TAG_USER_COMMENT)));
        }
    }

    private static final class Meta {
        final double[] latLong;
        final String address;

        Meta(@Nullable double[] latLong, @Nullable String address) {
            this.latLong = latLong;
            this.address = address;
        }
    }

    private static final class Row {
        long id;
        String name;
        long takenAt;
        long nameTime;
        long modified;
        boolean watermarked;

        Uri uri() {
            return ContentUris.withAppendedId(COLLECTION, id);
        }

        String cacheKey() {
            return id + ":" + modified;
        }
    }

    private static final class Item {
        final Row original;
        final Row copy;

        Item(Row original, Row copy) {
            this.original = original;
            this.copy = copy;
        }

        Row shown() {
            return copy != null ? copy : original;
        }
    }
}