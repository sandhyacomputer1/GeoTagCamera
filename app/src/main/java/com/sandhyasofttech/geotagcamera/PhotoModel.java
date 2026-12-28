package com.sandhyasofttech.geotagcamera;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

/**
 * One gallery item. It can hold an original image, a watermarked image, or both.
 * MediaStore supplies the image data now; Room can fill the optional metadata later.
 */
public final class PhotoModel {

    private final long id;
    private final String displayName;
    private final long capturedAtMillis;
    private final Uri originalUri;
    private final Uri watermarkedUri;
    private final Double latitude;
    private final Double longitude;
    private final String address;
    private final String projectName;
    private final String siteName;
    private final String fieldVisitId;

    private PhotoModel(Builder builder) {
        id = builder.id;
        displayName = builder.displayName;
        capturedAtMillis = builder.capturedAtMillis;
        originalUri = builder.originalUri;
        watermarkedUri = builder.watermarkedUri;
        latitude = builder.latitude;
        longitude = builder.longitude;
        address = builder.address;
        projectName = builder.projectName;
        siteName = builder.siteName;
        fieldVisitId = builder.fieldVisitId;
    }

    /** MediaStore _ID of the image shown in the grid. */
    public long getId() {
        return id;
    }

    @NonNull
    public String getDisplayName() {
        return displayName;
    }

    public long getCapturedAtMillis() {
        return capturedAtMillis;
    }

    /** Local calendar date, used by the date filters and date grouping. */
    @NonNull
    public LocalDate getCaptureDate(@NonNull ZoneId zone) {
        return Instant.ofEpochMilli(capturedAtMillis).atZone(zone).toLocalDate();
    }

    /** The watermarked image if there is one, otherwise the original. */
    @NonNull
    public Uri getDisplayUri() {
        return watermarkedUri != null ? watermarkedUri : originalUri;
    }

    @Nullable
    public Uri getOriginalUri() {
        return originalUri;
    }

    @Nullable
    public Uri getWatermarkedUri() {
        return watermarkedUri;
    }

    public boolean hasWatermark() {
        return watermarkedUri != null;
    }

    public boolean hasBothVersions() {
        return originalUri != null && watermarkedUri != null;
    }

    @Nullable
    public Double getLatitude() {
        return latitude;
    }

    @Nullable
    public Double getLongitude() {
        return longitude;
    }

    public boolean hasLocation() {
        return latitude != null && longitude != null;
    }

    @Nullable
    public String getAddress() {
        return address;
    }

    @Nullable
    public String getProjectName() {
        return projectName;
    }

    @Nullable
    public String getSiteName() {
        return siteName;
    }

    @Nullable
    public String getFieldVisitId() {
        return fieldVisitId;
    }

    /** Returns a builder with the same values, for adding metadata later. */
    @NonNull
    public Builder buildUpon() {
        return new Builder(id, displayName, capturedAtMillis)
                .originalUri(originalUri)
                .watermarkedUri(watermarkedUri)
                .location(latitude, longitude)
                .address(address)
                .project(projectName, siteName, fieldVisitId);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof PhotoModel)) return false;
        PhotoModel photo = (PhotoModel) other;
        return id == photo.id
                && capturedAtMillis == photo.capturedAtMillis
                && displayName.equals(photo.displayName)
                && Objects.equals(originalUri, photo.originalUri)
                && Objects.equals(watermarkedUri, photo.watermarkedUri)
                && Objects.equals(latitude, photo.latitude)
                && Objects.equals(longitude, photo.longitude)
                && Objects.equals(address, photo.address)
                && Objects.equals(projectName, photo.projectName)
                && Objects.equals(siteName, photo.siteName)
                && Objects.equals(fieldVisitId, photo.fieldVisitId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, displayName, capturedAtMillis, originalUri,
                watermarkedUri, latitude, longitude, address, projectName,
                siteName, fieldVisitId);
    }

    public static final class Builder {

        private final long id;
        private final String displayName;
        private final long capturedAtMillis;
        private Uri originalUri;
        private Uri watermarkedUri;
        private Double latitude;
        private Double longitude;
        private String address;
        private String projectName;
        private String siteName;
        private String fieldVisitId;

        public Builder(long id, @Nullable String displayName, long capturedAtMillis) {
            this.id = id;
            this.displayName = displayName == null ? "" : displayName;
            this.capturedAtMillis = capturedAtMillis;
        }

        public Builder originalUri(@Nullable Uri uri) {
            originalUri = uri;
            return this;
        }

        public Builder watermarkedUri(@Nullable Uri uri) {
            watermarkedUri = uri;
            return this;
        }

        /** Stores the location only when both values are valid. */
        public Builder location(@Nullable Double lat, @Nullable Double lng) {
            boolean valid = lat != null && lng != null
                    && Math.abs(lat) <= 90 && Math.abs(lng) <= 180;
            latitude = valid ? lat : null;
            longitude = valid ? lng : null;
            return this;
        }

        public Builder address(@Nullable String value) {
            address = value;
            return this;
        }

        public Builder project(@Nullable String project, @Nullable String site,
                               @Nullable String visitId) {
            projectName = project;
            siteName = site;
            fieldVisitId = visitId;
            return this;
        }

        @NonNull
        public PhotoModel build() {
            if (originalUri == null && watermarkedUri == null) {
                throw new IllegalStateException("A photo needs at least one image URI");
            }
            return new PhotoModel(this);
        }
    }
}