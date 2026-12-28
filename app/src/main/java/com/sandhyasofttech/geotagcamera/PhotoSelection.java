package com.sandhyasofttech.geotagcamera;

import androidx.annotation.NonNull;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Selected photo ids. Selection mode is on while at least one is selected. */
public final class PhotoSelection {

    private final Set<Long> ids = new LinkedHashSet<>();

    public boolean isActive() {
        return !ids.isEmpty();
    }

    public int size() {
        return ids.size();
    }

    public boolean contains(long id) {
        return ids.contains(id);
    }

    public void toggle(long id) {
        if (!ids.remove(id)) ids.add(id);
    }

    public void addAll(@NonNull Collection<Long> values) {
        ids.addAll(values);
    }

    /** Drops photos that were deleted or are hidden by a filter. */
    public void retain(@NonNull Collection<Long> visible) {
        ids.retainAll(visible);
    }

    public void clear() {
        ids.clear();
    }

    @NonNull
    public Set<Long> getIds() {
        return ids;
    }

    @NonNull
    public long[] toArray() {
        long[] array = new long[ids.size()];
        int i = 0;
        for (long id : ids) array[i++] = id;
        return array;
    }
}