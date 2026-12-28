package com.sandhyasofttech.geotagcamera;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** The only link between the map and your gallery code. */
final class MapPhotoSource {

    static final class MapPhoto {
        final Uri uri;
        final long time;
        final double lat, lng;
        final String address; // may be null

        MapPhoto(Uri uri, long time, double lat, double lng, String address) {
            this.uri = uri;
            this.time = time;
            this.lat = lat;
            this.lng = lng;
            this.address = address;
        }
    }

    /** Runs on a background thread. TODO: map PhotoRepository results into MapPhoto. */
    static List<MapPhoto> load(Context context) {
        return new ArrayList<>();
    }

    /** TODO: open PhotoViewerActivity with its own intent extras. */
    static void open(Context context, Uri uri) {
        context.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "image/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }
}