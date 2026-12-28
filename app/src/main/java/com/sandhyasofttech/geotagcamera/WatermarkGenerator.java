package com.sandhyasofttech.geotagcamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ImageSpan;
import android.util.DisplayMetrics;
import android.util.Log;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.exifinterface.media.ExifInterface;

import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class WatermarkGenerator {

    public interface Callback {
        void onDone(boolean success);
    }

    // Process-wide, so a copy still finishes if the screen is closed.
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    // Separate, so a slow preview lookup never delays saving a photo.
    private static final ExecutorService PREVIEW_EXECUTOR = Executors.newSingleThreadExecutor();

    // Live preview data. Used on the main thread only.
    private static Location lookedUp;
    private static Address previewAddress;
    private static Bitmap previewMap;
    private static long lookedUpAt;
    private static boolean loading;
    private static CharSequence card;
    private static String cardKey;

    private WatermarkGenerator() { }

    /** The live card for the camera screen, drawn like the saved watermark. */
    public static CharSequence buildText(Context context, long time,
                                         @Nullable Location location,
                                         @Nullable String unused) {
        CameraSettings settings = new CameraSettings(context);
        if (!settings.get(CameraSettings.WATERMARK)) return "";
        refreshPreview(context.getApplicationContext(), location);

        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        // Screen width minus the view's margins (32dp) and padding (24dp).
        int width = metrics.widthPixels - Math.round(8 * metrics.density);
        // Rounded to about 11 m, so GPS jitter does not redraw the card every second.
        String key = time / 60_000 + "|" + width
                + "|" + settings.get(CameraSettings.GPS_TAGGING) + "|"
                + (location == null ? "none" : String.format(Locale.US, "%.4f,%.4f",
                location.getLatitude(), location.getLongitude()));
        if (card != null && key.equals(cardKey)) return card;

        boolean nearby = location != null && lookedUp != null
                && location.distanceTo(lookedUp) < 200;
        // The card only covers the bottom, so half the height is enough.
        int height = width / 2;
        Bitmap full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        float top = draw(context, new Canvas(full), width, height, width,
                time, location,
                nearby ? previewAddress : null,
                nearby ? previewMap : null);
        int cropTop = Math.max(0, (int) top);
        Bitmap cropped = Bitmap.createBitmap(full, 0, cropTop, width, height - cropTop);

        BitmapDrawable drawable = new BitmapDrawable(context.getResources(), cropped);
        drawable.setBounds(0, 0, cropped.getWidth(), cropped.getHeight());
        SpannableString text = new SpannableString(" ");
        text.setSpan(new ImageSpan(drawable), 0, 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        card = text;
        cardKey = key;
        return card;
    }

    /** Looks up again after moving 30 m, or every 30 s if something is missing. */
    private static void refreshPreview(Context app, @Nullable Location location) {
        if (location == null || loading) return;
        boolean moved = lookedUp == null || location.distanceTo(lookedUp) > 30;
        boolean retry = (previewAddress == null || previewMap == null)
                && SystemClock.elapsedRealtime() - lookedUpAt > 30_000;
        if (!moved && !retry) return;

        loading = true;
        Location target = new Location(location);
        PREVIEW_EXECUTOR.execute(() -> {
            Address address = null;
            Bitmap map = null;
            try {
                address = findAddress(app, target);
                map = MiniMapLoader.load(
                        app, target.getLatitude(), target.getLongitude());
            } catch (RuntimeException e) {
                Log.w("Watermark", "Preview lookup failed", e);
            }
            Address foundAddress = address;
            Bitmap foundMap = map;
            ContextCompat.getMainExecutor(app).execute(() -> {
                lookedUp = target;
                previewAddress = foundAddress;
                previewMap = foundMap;
                lookedUpAt = SystemClock.elapsedRealtime();
                loading = false;
                card = null; // redraw with the new data
            });
        });
    }

    private static String locationLine(Context context, @Nullable Location location) {
        if (location != null) {
            return context.getString(R.string.watermark_lat_long,
                    location.getLatitude(), location.getLongitude());
        }
        boolean tagging = new CameraSettings(context).get(CameraSettings.GPS_TAGGING);
        return context.getString(tagging
                ? R.string.watermark_no_location
                : R.string.watermark_location_off);
    }

    private static String dateLine(long time) {
        return new SimpleDateFormat("EEEE, dd/MM/yyyy hh:mm a 'GMT' XXX",
                Locale.getDefault()).format(new Date(time));
    }

    /**
     * Call on the main thread.
     * If keepOriginal is false, it is deleted only after the copy is saved.
     */
    public static void createAsync(Context context, Uri original, long time,
                                   @Nullable Location location, boolean keepOriginal,
                                   Callback callback) {
        Context app = context.getApplicationContext();
        // Reuse what the live card already loaded for this spot.
        boolean same = location != null && lookedUp != null
                && location.distanceTo(lookedUp) < 10;
        Address knownAddress = same ? previewAddress : null;
        Bitmap knownMap = same ? previewMap : null;
        int maxSide = new CameraSettings(app).get(CameraSettings.HIGH_QUALITY) ? 4096 : 2560;
        EXECUTOR.execute(() -> {
            boolean success = create(app, original, time, location,
                    knownAddress, knownMap, maxSide);
            if (success && !keepOriginal) {
                try {
                    app.getContentResolver().delete(original, null, null);
                } catch (SecurityException e) {
                    Log.w("Watermark", "Original could not be removed", e);
                }
            }
            ContextCompat.getMainExecutor(app).execute(() -> callback.onDone(success));
        });
    }

    private static boolean create(Context context, Uri original, long time,
                                  @Nullable Location location,
                                  @Nullable Address address, @Nullable Bitmap map,
                                  int largest) {
        if (location != null && address == null) address = findAddress(context, location);
        if (location != null && map == null) {
            map = MiniMapLoader.load(
                    context, location.getLatitude(), location.getLongitude());
        }
        // Retry at a smaller size on phones with little memory.
        for (int maxSide : new int[]{largest, 2048}) {
            try {
                Bitmap bitmap = decodeUpright(context, original, maxSide);
                draw(context, new Canvas(bitmap), bitmap.getWidth(), bitmap.getHeight(),
                        Math.min(bitmap.getWidth(), bitmap.getHeight()),
                        time, location, address, map);
                PhotoStorage.saveWatermarked(context, bitmap, time, location);
                bitmap.recycle();
                return true;
            } catch (OutOfMemoryError e) {
                Log.w("Watermark", "Low memory at size " + maxSide);
            } catch (IOException | RuntimeException e) {
                Log.e("Watermark", "Could not create copy", e);
                return false;
            }
        }
        return false;
    }

    /** Draws the card at the bottom of the canvas and returns its top edge. */
    private static float draw(Context context, Canvas canvas, int canvasWidth,
                              int canvasHeight, float base, long time,
                              @Nullable Location location, @Nullable Address address,
                              @Nullable Bitmap map) {
        float margin = base * 0.015f;
        float mapSize = base * 0.21f;
        float bottom = canvasHeight - margin;
        float left = map == null ? margin : margin * 2 + mapSize;
        float right = canvasWidth - margin;
        int textWidth = Math.round(right - left - margin * 2);

        TextPaint titlePaint = textPaint(context, base * 0.034f);
        TextPaint bodyPaint = textPaint(context, base * 0.022f);

        String place = place(address);
        String title = location == null
                ? locationLine(context, null)
                : place.isEmpty() ? context.getString(R.string.app_name) : place;

        StringBuilder body = new StringBuilder();
        if (location != null) {
            if (address != null && address.getAddressLine(0) != null) {
                body.append(address.getAddressLine(0)).append('\n');
            }
            body.append(locationLine(context, location)).append('\n');
        }
        body.append(dateLine(time)).append('\n')
                .append(context.getString(R.string.watermark_note));

        StaticLayout titleLayout = layout(title, titlePaint, textWidth);
        StaticLayout bodyLayout = layout(body.toString(), bodyPaint, textWidth);

        float height = titleLayout.getHeight() + bodyLayout.getHeight() + margin * 2;
        if (map != null) height = Math.max(height, mapSize);
        RectF panel = new RectF(left, bottom - height, right, bottom);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color(context, R.color.gt_watermark_bg));
        canvas.drawRoundRect(panel, margin, margin, paint);

        // App name badge above the panel.
        String badge = context.getString(R.string.app_name);
        float badgeWidth = bodyPaint.measureText(badge) + margin * 2;
        RectF tag = new RectF(right - badgeWidth,
                panel.top - bodyPaint.getTextSize() * 1.8f, right, panel.top);
        canvas.drawRect(tag, paint);
        canvas.drawText(badge, tag.left + margin,
                tag.bottom - bodyPaint.getTextSize() * 0.5f, bodyPaint);

        canvas.save();
        canvas.translate(left + margin, panel.top + margin);
        titleLayout.draw(canvas);
        canvas.translate(0, titleLayout.getHeight());
        bodyLayout.draw(canvas);
        canvas.restore();

        if (map != null) {
            drawMap(context, canvas, map,
                    new RectF(margin, bottom - mapSize, margin + mapSize, bottom));
        }
        return Math.min(tag.top, map == null ? tag.top : bottom - mapSize);
    }

    private static void drawMap(Context context, Canvas canvas, Bitmap map, RectF area) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(map, (Rect) null, area, paint);

        // Pin: its tip is the photo location.
        float r = area.width() * 0.07f;
        float x = area.centerX();
        float tip = area.centerY();
        float head = tip - r * 2;
        Path pin = new Path();
        pin.moveTo(x, tip);
        pin.lineTo(x - r * 0.87f, head + r * 0.5f);
        pin.lineTo(x + r * 0.87f, head + r * 0.5f);
        pin.close();
        paint.setColor(color(context, R.color.gt_map_pin));
        canvas.drawPath(pin, paint);
        canvas.drawCircle(x, head, r, paint);
        paint.setColor(color(context, R.color.gt_white));
        canvas.drawCircle(x, head, r * 0.4f, paint);

        // Credit is required by OpenStreetMap. Do not remove it.
        String credit = context.getString(R.string.map_credit);
        paint.setTextSize(area.width() * 0.07f);
        float width = paint.measureText(credit);
        float max = area.width() * 0.94f;
        if (width > max) paint.setTextSize(paint.getTextSize() * max / width);
        paint.setColor(color(context, R.color.gt_watermark_bg));
        canvas.drawRect(area.left, area.bottom - paint.getTextSize() * 1.6f,
                area.right, area.bottom, paint);
        paint.setColor(color(context, R.color.gt_white));
        canvas.drawText(credit, area.left + area.width() * 0.03f,
                area.bottom - paint.getTextSize() * 0.45f, paint);
    }

    private static String place(@Nullable Address address) {
        if (address == null) return "";
        StringBuilder text = new StringBuilder();
        for (String part : new String[]{address.getLocality(),
                address.getAdminArea(), address.getCountryName()}) {
            if (part == null) continue;
            if (text.length() > 0) text.append(", ");
            text.append(part);
        }
        String code = address.getCountryCode();
        if (code != null && code.matches("[A-Z]{2}")) {
            text.append(' ')
                    .appendCodePoint(0x1F1E6 + code.charAt(0) - 'A')
                    .appendCodePoint(0x1F1E6 + code.charAt(1) - 'A');
        }
        return text.toString().trim();
    }

    private static int color(Context context, @ColorRes int id) {
        return ContextCompat.getColor(context, id);
    }

    private static TextPaint textPaint(Context context, float size) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(size);
        paint.setColor(color(context, R.color.gt_white));
        return paint;
    }

    private static StaticLayout layout(String text, TextPaint paint, int width) {
        return StaticLayout.Builder
                .obtain(text, 0, text.length(), paint, width)
                .build();
    }

    private static Bitmap decodeUpright(Context context, Uri uri, int maxSide)
            throws IOException {
        int rotation;
        boolean flipped;
        try (InputStream in = open(context, uri)) {
            ExifInterface exif = new ExifInterface(in);
            rotation = exif.getRotationDegrees();
            flipped = exif.isFlipped();
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = open(context, uri)) {
            BitmapFactory.decodeStream(in, null, options);
        }
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight)
                / options.inSampleSize > maxSide) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        options.inMutable = true; // lets us draw on it without a copy

        Bitmap source;
        try (InputStream in = open(context, uri)) {
            source = BitmapFactory.decodeStream(in, null, options);
        }
        if (source == null) throw new IOException("Cannot decode photo");
        if (rotation == 0 && !flipped && source.isMutable()) return source;

        Matrix matrix = new Matrix();
        if (flipped) matrix.postScale(-1, 1);
        matrix.postRotate(rotation);
        RectF bounds = new RectF(0, 0, source.getWidth(), source.getHeight());
        matrix.mapRect(bounds);
        matrix.postTranslate(-bounds.left, -bounds.top);

        Bitmap output = Bitmap.createBitmap(Math.round(bounds.width()),
                Math.round(bounds.height()), Bitmap.Config.ARGB_8888);
        new Canvas(output).drawBitmap(source, matrix,
                new Paint(Paint.FILTER_BITMAP_FLAG));
        source.recycle();
        return output;
    }

    private static InputStream open(Context context, Uri uri) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Cannot open photo");
        return in;
    }

    /** Optional. Returns null when offline or no address is found. */
    @SuppressWarnings("deprecation") // the listener version needs Android 13
    @Nullable
    private static Address findAddress(Context context, Location location) {
        if (!Geocoder.isPresent()) return null;
        Geocoder geocoder = new Geocoder(context, Locale.getDefault());
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                return first(geocoder.getFromLocation(
                        location.getLatitude(), location.getLongitude(), 1));
            }
            Address[] result = {null};
            CountDownLatch latch = new CountDownLatch(1);
            geocoder.getFromLocation(location.getLatitude(), location.getLongitude(), 1,
                    new Geocoder.GeocodeListener() {
                        @Override
                        public void onGeocode(@NonNull List<Address> addresses) {
                            result[0] = first(addresses);
                            latch.countDown();
                        }

                        @Override
                        public void onError(@Nullable String message) {
                            latch.countDown();
                        }
                    });
            return latch.await(3, TimeUnit.SECONDS) ? result[0] : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    private static Address first(@Nullable List<Address> addresses) {
        return addresses == null || addresses.isEmpty() ? null : addresses.get(0);
    }
}