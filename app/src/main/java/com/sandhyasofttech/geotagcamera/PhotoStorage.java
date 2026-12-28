package com.sandhyasofttech.geotagcamera;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Size;

import androidx.annotation.Nullable;
import androidx.camera.core.ImageCapture;
import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@SuppressWarnings("deprecation") // DATA, public directory, synchronous Geocoder
public final class PhotoStorage {

    private static final String ALBUM = "GeoTag Camera";
    private static final String ADDRESS_PREFIX = "GTCADDR:";
    private static final Uri COLLECTION = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;

    private PhotoStorage() { }

    public static ImageCapture.OutputFileOptions newOutputOptions(
            Context context, long time, @Nullable Location location) throws IOException {
        ImageCapture.OutputFileOptions.Builder builder =
                new ImageCapture.OutputFileOptions.Builder(context.getContentResolver(),
                        COLLECTION, newValues(fileName(time, "")));
        if (location != null) {
            ImageCapture.Metadata metadata = new ImageCapture.Metadata();
            metadata.setLocation(location);
            builder.setMetadata(metadata);
        }
        return builder.build();
    }

    /** Call from a background thread. */
    static void saveWatermarked(Context context, Bitmap bitmap, long time,
                                @Nullable Location location) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = newValues(fileName(time, "_WM"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        }

        Uri uri = resolver.insert(COLLECTION, values);
        if (uri == null) throw new IOException("Cannot create the copy");
        boolean saved = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null
                        || !bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                    throw new IOException("Cannot write the copy");
                }
            }
            try (ParcelFileDescriptor file = resolver.openFileDescriptor(uri, "rw")) {
                if (file == null) throw new IOException("Cannot tag the copy");
                ExifInterface exif = new ExifInterface(file.getFileDescriptor());
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL,
                        new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
                                .format(new Date(time)));
                if (location != null) {
                    exif.setGpsInfo(location);
                    String address = findAddressLine(context, location);
                    if (address != null) {
                        // Encoded so that Hindi, Marathi etc. survive in EXIF.
                        exif.setAttribute(ExifInterface.TAG_USER_COMMENT,
                                ADDRESS_PREFIX + Uri.encode(address));
                    }
                }
                exif.saveAttributes();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
            }
            saved = true;
        } finally {
            if (!saved) resolver.delete(uri, null, null);
        }
    }

    /** Returns null when offline or no address is found. */
    @Nullable
    private static String findAddressLine(Context context, Location location) {
        if (!Geocoder.isPresent()) return null;
        try {
            List<Address> result = new Geocoder(context, Locale.getDefault())
                    .getFromLocation(location.getLatitude(), location.getLongitude(), 1);
            return result == null || result.isEmpty()
                    ? null : result.get(0).getAddressLine(0);
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    static String decodeAddress(@Nullable String comment) {
        return comment != null && comment.startsWith(ADDRESS_PREFIX)
                ? Uri.decode(comment.substring(ADDRESS_PREFIX.length())) : null;
    }

    private static String fileName(long time, String suffix) {
        return "GTC_" + new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
                .format(new Date(time)) + suffix + ".jpg";
    }

    private static ContentValues newValues(String name) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/" + ALBUM);
        } else {
            File folder = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_PICTURES), ALBUM);
            if (!folder.exists() && !folder.mkdirs()) {
                throw new IOException("Cannot create album folder");
            }
            values.put(MediaStore.MediaColumns.DATA,
                    new File(folder, name).getAbsolutePath());
        }
        return values;
    }

    /** Call from a background thread. */
    @Nullable
    public static Uri findLatest(Context context) {
        String selection;
        String[] args;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = MediaStore.MediaColumns.RELATIVE_PATH + " = ?";
            args = new String[]{Environment.DIRECTORY_PICTURES + "/" + ALBUM + "/"};
        } else {
            selection = MediaStore.MediaColumns.DATA + " LIKE ?";
            args = new String[]{"%/" + ALBUM + "/%"};
        }

        try (Cursor cursor = context.getContentResolver().query(COLLECTION,
                new String[]{MediaStore.MediaColumns._ID}, selection, args,
                MediaStore.MediaColumns.DATE_ADDED + " DESC, "
                        + MediaStore.MediaColumns._ID + " DESC")) {
            if (cursor != null && cursor.moveToFirst()) {
                return ContentUris.withAppendedId(COLLECTION, cursor.getLong(0));
            }
        } catch (SecurityException e) {
            return null;
        }
        return null;
    }

    /** Call from a background thread. */
    @Nullable
    public static Bitmap loadThumbnail(Context context, Uri uri, int sizePx)
            throws IOException {
        ContentResolver resolver = context.getContentResolver();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return resolver.loadThumbnail(uri, new Size(sizePx, sizePx), null);
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, options);
        }
        options.inSampleSize = 1;
        while (Math.min(options.outWidth, options.outHeight)
                / (options.inSampleSize * 2) >= sizePx) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;

        Bitmap bitmap;
        try (InputStream in = resolver.openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) return null;

        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return bitmap;
            Matrix matrix = new Matrix();
            matrix.postRotate(new ExifInterface(in).getRotationDegrees());
            return Bitmap.createBitmap(bitmap, 0, 0,
                    bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        }
    }
}