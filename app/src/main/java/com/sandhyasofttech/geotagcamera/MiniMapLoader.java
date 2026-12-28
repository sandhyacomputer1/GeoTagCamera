//package com.sandhyasofttech.geotagcamera;
//
//import android.content.Context;
//import android.graphics.Bitmap;
//import android.graphics.BitmapFactory;
//import android.graphics.Canvas;
//
//import androidx.annotation.Nullable;
//
//import java.io.ByteArrayOutputStream;
//import java.io.File;
//import java.io.FileOutputStream;
//import java.io.IOException;
//import java.io.InputStream;
//import java.io.OutputStream;
//import java.net.HttpURLConnection;
//import java.net.URL;
//
///** Builds a small map centred on a point. Call from a background thread. */
//final class MiniMapLoader {
//
//    private static final int ZOOM = 16;
//    private static final int TILE = 256;
//    private static final long MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000;
//
//    private MiniMapLoader() { }
//
//    @Nullable
//    static Bitmap load(Context context, double latitude, double longitude) {
//        double n = 1 << ZOOM;
//        double lat = Math.toRadians(Math.max(-85, Math.min(85, latitude)));
//        double x = (longitude + 180) / 360 * n * TILE;
//        double y = (1 - Math.log(Math.tan(lat) + 1 / Math.cos(lat)) / Math.PI)
//                / 2 * n * TILE;
//        int left = (int) Math.round(x) - TILE / 2;
//        int top = (int) Math.round(y) - TILE / 2;
//
//        Bitmap map = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888);
//        Canvas canvas = new Canvas(map);
//        for (int tx = Math.floorDiv(left, TILE);
//             tx <= Math.floorDiv(left + TILE - 1, TILE); tx++) {
//            for (int ty = Math.floorDiv(top, TILE);
//                 ty <= Math.floorDiv(top + TILE - 1, TILE); ty++) {
//                Bitmap tile = tile(context, Math.floorMod(tx, (int) n), ty);
//                if (tile == null) return null;
//                canvas.drawBitmap(tile, tx * TILE - left, ty * TILE - top, null);
//            }
//        }
//        return map;
//    }
//
//    @Nullable
//    private static Bitmap tile(Context context, int x, int y) {
//        File folder = new File(context.getCacheDir(), "tiles");
//        File file = new File(folder, ZOOM + "_" + x + "_" + y + ".png");
//        boolean fresh = file.exists()
//                && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS;
//        if (!fresh && (folder.exists() || folder.mkdirs())) {
//            download(context, "https://tile.openstreetmap.org/"
//                    + ZOOM + "/" + x + "/" + y + ".png", file);
//        }
//        // An older cached tile is still useful when offline.
//        return file.exists() ? BitmapFactory.decodeFile(file.getPath()) : null;
//    }
//
//    private static void download(Context context, String address, File file) {
//        HttpURLConnection connection = null;
//        try {
//            connection = (HttpURLConnection) new URL(address).openConnection();
//            connection.setRequestProperty("User-Agent",
//                    "GeoTagCamera/1.0 (" + context.getPackageName() + ")");
//            connection.setConnectTimeout(4000);
//            connection.setReadTimeout(4000);
//            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return;
//
//            ByteArrayOutputStream data = new ByteArrayOutputStream();
//            try (InputStream in = connection.getInputStream()) {
//                byte[] buffer = new byte[8192];
//                int read;
//                while ((read = in.read(buffer)) != -1) data.write(buffer, 0, read);
//            }
//            // Written only after a complete download.
//            try (OutputStream out = new FileOutputStream(file)) {
//                data.writeTo(out);
//            }
//        } catch (IOException ignored) {
//            // Offline: the watermark is made without a map.
//        } finally {
//            if (connection != null) connection.disconnect();
//        }
//    }
//}

package com.sandhyasofttech.geotagcamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Builds a small map centred on a point. Call from a background thread. */
final class MiniMapLoader {

    private static final int ZOOM = 16;
    private static final int TILE = 256;
    private static final long MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000;
    private static final String STREET_URL =
            "https://tile.openstreetmap.org/{z}/{x}/{y}.png";

    private MiniMapLoader() { }

    @Nullable
    static Bitmap load(Context context, double latitude, double longitude) {
        double n = 1 << ZOOM;
        double lat = Math.toRadians(Math.max(-85, Math.min(85, latitude)));
        double x = (longitude + 180) / 360 * n * TILE;
        double y = (1 - Math.log(Math.tan(lat) + 1 / Math.cos(lat)) / Math.PI)
                / 2 * n * TILE;
        int left = (int) Math.round(x) - TILE / 2;
        int top = (int) Math.round(y) - TILE / 2;

        Bitmap map = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(map);
        for (int tx = Math.floorDiv(left, TILE);
             tx <= Math.floorDiv(left + TILE - 1, TILE); tx++) {
            for (int ty = Math.floorDiv(top, TILE);
                 ty <= Math.floorDiv(top + TILE - 1, TILE); ty++) {
                Bitmap tile = tile(context, Math.floorMod(tx, (int) n), ty);
                if (tile == null) return null;
                canvas.drawBitmap(tile, null, new android.graphics.Rect(
                        tx * TILE - left, ty * TILE - top,
                        tx * TILE - left + TILE, ty * TILE - top + TILE), null);
            }
        }
        return map;
    }

    @Nullable
    private static Bitmap tile(Context context, int x, int y) {
        String satellite = context.getString(R.string.satellite_tile_url);
        // Street map until a satellite URL with a real key is configured.
        boolean useSatellite = !satellite.isEmpty() && !satellite.contains("YOUR_KEY");

        File folder = new File(context.getCacheDir(), "tiles");
        File file = new File(folder,
                (useSatellite ? "sat_" : "") + ZOOM + "_" + x + "_" + y + ".img");
        boolean fresh = file.exists()
                && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS;
        if (!fresh && (folder.exists() || folder.mkdirs())) {
            String address = (useSatellite ? satellite : STREET_URL)
                    .replace("{z}", String.valueOf(ZOOM))
                    .replace("{x}", String.valueOf(x))
                    .replace("{y}", String.valueOf(y));
            download(context, address, file);
        }
        // An older cached tile is still useful when offline.
        return file.exists() ? BitmapFactory.decodeFile(file.getPath()) : null;
    }

    private static void download(Context context, String address, File file) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setRequestProperty("User-Agent",
                    "GeoTagCamera/1.0 (" + context.getPackageName() + ")");
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(4000);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return;

            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) data.write(buffer, 0, read);
            }
            // Written only after a complete download.
            try (OutputStream out = new FileOutputStream(file)) {
                data.writeTo(out);
            }
        } catch (IOException ignored) {
            // Offline: the watermark is made without a map.
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}