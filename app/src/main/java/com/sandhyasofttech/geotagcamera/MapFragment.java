package com.sandhyasofttech.geotagcamera;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.view.Menu;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.chip.Chip;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.Layer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonOptions;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.Point;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MapFragment extends Fragment {

    private static final String STYLE_LIGHT = "https://tiles.openfreemap.org/styles/liberty";
    private static final String STYLE_DARK = "https://tiles.openfreemap.org/styles/dark";
    // Free key from cloud.maptiler.com, needed only for the Satellite style
    private static final String MAPTILER_KEY = "t3icRPSwyJpDOUvIR7iE";
    private static final String STYLE_SATELLITE =
            "https://api.maptiler.com/maps/hybrid/style.json?key=" + MAPTILER_KEY;
    private static final String PREFS = "map_prefs";
    private static final String KEY_THEME = "theme"; // 0 system, 1 light, 2 dark
    private static final String KEY_TYPE = "type";   // 0 normal, 1 satellite
    private static final String SRC_PHOTOS = "photos", SRC_ME = "me";
    private static final String L_CLUSTER = "clusters", L_COUNT = "cluster-count",
            L_DOT = "photo-dot", L_THUMB = "photo-thumb";

    private final Map<String, List<PhotoModel>> groups = new LinkedHashMap<>();
    private final List<CustomTarget<Bitmap>> targets = new ArrayList<>();
    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (result.containsValue(true)) locate();
                else toast(R.string.map_msg_permission);
            });

    private PhotoRepository repository;
    private MapView mapView;
    private MapLibreMap map;
    private Style style;
    private BottomSheetBehavior<View> sheet;
    private List<PhotoModel> selected = new ArrayList<>();
    private int index;
    private boolean cameraFitted;
    private boolean announceRefresh;
    private LatLng myLocation;

    public MapFragment() {
        super(R.layout.fragment_map);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        MapLibre.getInstance(requireContext().getApplicationContext());
        repository = new PhotoRepository(requireContext());
        // Fires after a new photo or its watermarked copy is saved, and after a delete
        repository.startObserving(this::loadPhotos);
        cameraFitted = state != null;

        mapView = new MapView(requireContext());
        ((FrameLayout) view.findViewById(R.id.mapContainer)).addView(mapView, 0);
        mapView.onCreate(state);
        mapView.addOnDidFailLoadingMapListener(error ->
                toast(isOnline() ? R.string.map_msg_load_failed : R.string.map_msg_offline));

        setupSheet(view);

        androidx.appcompat.widget.Toolbar toolbar = view.findViewById(R.id.toolbarMap);
        Menu menu = toolbar.getMenu();
        int[] themes = {R.id.theme_system, R.id.theme_light, R.id.theme_dark};
        menu.findItem(themes[prefs().getInt(KEY_THEME, 0)]).setChecked(true);
        menu.findItem(prefs().getInt(KEY_TYPE, 0) == 1
                ? R.id.type_satellite : R.id.type_normal).setChecked(true);
        toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.theme_system) setMapTheme(0);
            else if (id == R.id.theme_light) setMapTheme(1);
            else if (id == R.id.theme_dark) setMapTheme(2);
            else if (id == R.id.type_normal) setMapType(0);
            else if (id == R.id.type_satellite) {
                if (MAPTILER_KEY.isEmpty()) {
                    toast(R.string.map_msg_no_key);
                    return true;
                }
                setMapType(1);
            } else if (id == R.id.action_map_refresh) {
                refresh();
                return true;
            } else {
                return false; // lets the two submenus open
            }
            item.setChecked(true);
            return true;
        });
        // The toolbar already has the style button
        view.findViewById(R.id.fabMapStyle).setVisibility(View.GONE);
        view.findViewById(R.id.fabMyLocation).setOnClickListener(v -> onMyLocation());
        ((Chip) view.findViewById(R.id.chipGeotagged))
                .setOnCheckedChangeListener((chip, checked) -> applyVisibility());

        mapView.getMapAsync(readyMap -> {
            if (mapView == null) return;
            map = readyMap;
            map.addOnMapClickListener(this::onMapTap);
            applyStyle();
            if (!isOnline()) toast(R.string.map_msg_offline);
        });
    }

    // ---------- Style and layers ----------

    private SharedPreferences prefs() {
        return requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private void applyStyle() {
        if (map == null) return;
        int theme = prefs().getInt(KEY_THEME, 0);
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean dark = theme == 2 || (theme == 0 && night);
        boolean satellite = prefs().getInt(KEY_TYPE, 0) == 1 && !MAPTILER_KEY.isEmpty();
        style = null;
        String url = satellite ? STYLE_SATELLITE : dark ? STYLE_DARK : STYLE_LIGHT;
        map.setStyle(new Style.Builder().fromUri(url), loaded -> {
            if (mapView == null) return;
            style = loaded;
            addLayers(loaded);
            loadPhotos();
        });
    }

    private void setMapTheme(int theme) {
        prefs().edit().putInt(KEY_THEME, theme).apply();
        if (prefs().getInt(KEY_TYPE, 0) == 1) toast(R.string.map_msg_theme_normal_only);
        else applyStyle();
    }

    private void setMapType(int type) {
        prefs().edit().putInt(KEY_TYPE, type).apply();
        applyStyle();
    }

    private void addLayers(Style s) {
        int teal = Color.parseColor("#14B8A6"); // map paint needs an int, same in both themes
        s.addSource(new GeoJsonSource(SRC_PHOTOS,
                FeatureCollection.fromFeatures(new ArrayList<Feature>()),
                new GeoJsonOptions()
                        .withCluster(true)
                        .withClusterMaxZoom(16)
                        .withClusterRadius(50)
                        .withClusterProperty("total", Expression.literal("+"),
                                Expression.get("photos"))));

        CircleLayer clusters = new CircleLayer(L_CLUSTER, SRC_PHOTOS);
        clusters.setProperties(PropertyFactory.circleColor(teal),
                PropertyFactory.circleRadius(22f),
                PropertyFactory.circleStrokeColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(3f));
        clusters.setFilter(Expression.has("point_count"));
        s.addLayer(clusters);

        SymbolLayer count = new SymbolLayer(L_COUNT, SRC_PHOTOS);
        count.setProperties(
                PropertyFactory.textField(Expression.toString(Expression.get("total"))),
                PropertyFactory.textFont(new String[]{"Noto Sans Regular"}),
                PropertyFactory.textSize(14f),
                PropertyFactory.textColor(Color.WHITE),
                PropertyFactory.textAllowOverlap(true));
        count.setFilter(Expression.has("point_count"));
        s.addLayer(count);

        CircleLayer dot = new CircleLayer(L_DOT, SRC_PHOTOS);
        dot.setProperties(PropertyFactory.circleColor(teal), PropertyFactory.circleRadius(24f));
        dot.setFilter(Expression.not(Expression.has("point_count")));
        s.addLayer(dot);

        SymbolLayer thumb = new SymbolLayer(L_THUMB, SRC_PHOTOS);
        thumb.setProperties(PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconAllowOverlap(true));
        thumb.setFilter(Expression.not(Expression.has("point_count")));
        s.addLayer(thumb);

        s.addSource(new GeoJsonSource(SRC_ME,
                FeatureCollection.fromFeatures(new ArrayList<Feature>())));
        CircleLayer me = new CircleLayer("me-dot", SRC_ME);
        me.setProperties(PropertyFactory.circleColor(Color.parseColor("#2563EB")),
                PropertyFactory.circleRadius(8f),
                PropertyFactory.circleStrokeColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(3f));
        s.addLayer(me);

        showMyDot();
        applyVisibility();
    }

    private void applyVisibility() {
        if (style == null || getView() == null) return;
        boolean show = ((Chip) requireView().findViewById(R.id.chipGeotagged)).isChecked();
        for (String id : new String[]{L_CLUSTER, L_COUNT, L_DOT, L_THUMB}) {
            Layer layer = style.getLayer(id);
            if (layer != null) layer.setProperties(
                    PropertyFactory.visibility(show ? Property.VISIBLE : Property.NONE));
        }
        if (!show) hideSheet();
    }

    // ---------- Photos ----------

    private void refresh() {
        if (!isOnline()) toast(R.string.map_msg_offline);
        if (style == null) {
            applyStyle(); // the map did not load earlier, so try again
            return;
        }
        cameraFitted = false; // move back to the photos
        announceRefresh = true;
        loadPhotos();
    }

    private void loadPhotos() {
        if (repository == null || style == null) return;
        repository.load(new PhotoRepository.Callback() {
            @Override
            public void onLoaded(@NonNull List<PhotoModel> photos) {
                Map<String, List<PhotoModel>> result = new LinkedHashMap<>();
                for (PhotoModel p : photos) {
                    if (!p.hasLocation() || !isValid(p.getLatitude(), p.getLongitude())) continue;
                    String key = String.format(Locale.US, "%.5f,%.5f",
                            p.getLatitude(), p.getLongitude());
                    List<PhotoModel> list = result.get(key);
                    if (list == null) result.put(key, list = new ArrayList<>());
                    list.add(p);
                }
                showPhotos(result);
                refreshSheet();
                if (announceRefresh && getContext() != null) {
                    announceRefresh = false;
                    int total = 0;
                    for (List<PhotoModel> list : result.values()) total += list.size();
                    Toast.makeText(getContext(), getString(R.string.map_msg_refreshed, total),
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(@NonNull PhotoRepository.Error error) {
                toast(R.string.map_msg_photos_failed);
            }
        });
    }

    /** Keeps the open sheet on the same photo, or closes it if that photo is gone. */
    private void refreshSheet() {
        if (sheet == null || sheet.getState() == BottomSheetBehavior.STATE_HIDDEN
                || selected.isEmpty()) return;
        long id = selected.get(index).getId();
        for (List<PhotoModel> list : groups.values()) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).getId() == id) {
                    selected = list;
                    index = i;
                    showSelected();
                    return;
                }
            }
        }
        // The first delivery can lack GPS for a moment, so only close for real removals
        if (!groups.isEmpty()) hideSheet();
    }

    private static boolean isValid(double lat, double lng) {
        return Math.abs(lat) <= 90 && Math.abs(lng) <= 180 && !(lat == 0 && lng == 0);
    }

    private void showPhotos(Map<String, List<PhotoModel>> result) {
        if (getView() == null) return;
        groups.clear();
        groups.putAll(result);
        requireView().findViewById(R.id.txtMapEmpty)
                .setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
        if (style == null) return;

        List<Feature> features = new ArrayList<>();
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        for (Map.Entry<String, List<PhotoModel>> entry : groups.entrySet()) {
            PhotoModel first = entry.getValue().get(0);
            String icon = first.getDisplayUri().toString();
            Feature feature = Feature.fromGeometry(Point.fromLngLat(first.getLongitude(), first.getLatitude()));
            feature.addStringProperty("key", entry.getKey());
            feature.addStringProperty("icon", icon);
            feature.addNumberProperty("photos", entry.getValue().size());
            features.add(feature);
            bounds.include(new LatLng(first.getLatitude(), first.getLongitude()));
            if (style.getImage(icon) == null) loadIcon(style, icon, first);
        }
        GeoJsonSource source = style.getSourceAs(SRC_PHOTOS);
        if (source != null) source.setGeoJson(FeatureCollection.fromFeatures(features));

        if (!cameraFitted && !features.isEmpty()) {
            cameraFitted = true;
            if (features.size() == 1) {
                PhotoModel p = groups.values().iterator().next().get(0);
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(p.getLatitude(), p.getLongitude()), 15));
            } else {
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 120));
            }
        }
    }

    private void loadIcon(Style target, String id, PhotoModel photo) {
        int size = Math.round(44 * getResources().getDisplayMetrics().density);
        CustomTarget<Bitmap> request = new CustomTarget<Bitmap>(size, size) {
            @Override
            public void onResourceReady(@NonNull Bitmap bitmap,
                                        @Nullable Transition<? super Bitmap> transition) {
                // Copy, because Glide may recycle its own bitmap later
                if (style == target) target.addImage(id, bitmap.copy(Bitmap.Config.ARGB_8888, false));
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) { }
        };
        targets.add(request);
        Glide.with(requireContext().getApplicationContext())
                .asBitmap().load(photo.getDisplayUri()).circleCrop().into(request);
    }

    // ---------- Tap and bottom sheet ----------

    private boolean onMapTap(LatLng latLng) {
        if (style == null) return false;
        PointF p = map.getProjection().toScreenLocation(latLng);
        RectF area = new RectF(p.x - 24, p.y - 24, p.x + 24, p.y + 24);

        List<Feature> clusters = map.queryRenderedFeatures(area, L_CLUSTER);
        GeoJsonSource source = style.getSourceAs(SRC_PHOTOS);
        if (!clusters.isEmpty() && source != null) {
            Point c = (Point) clusters.get(0).geometry();
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(
                    new LatLng(c.latitude(), c.longitude()),
                    source.getClusterExpansionZoom(clusters.get(0))));
            return true;
        }
        List<Feature> photos = map.queryRenderedFeatures(area, L_DOT, L_THUMB);
        if (!photos.isEmpty()) {
            List<PhotoModel> list = groups.get(photos.get(0).getStringProperty("key"));
            if (list != null) {
                selected = list;
                index = 0;
                showSelected();
                return true;
            }
        }
        hideSheet();
        return false;
    }

    private void setupSheet(View view) {
        sheet = BottomSheetBehavior.from(view.findViewById(R.id.bottomSheetLocation));
        sheet.setSkipCollapsed(true);
        sheet.setState(BottomSheetBehavior.STATE_HIDDEN);
        sheet.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override
            public void onStateChanged(@NonNull View bottomSheet, int newState) {
                if (newState == BottomSheetBehavior.STATE_HIDDEN) setFabsVisible(view, true);
            }

            @Override
            public void onSlide(@NonNull View bottomSheet, float offset) { }
        });
        view.findViewById(R.id.btnPreviousPhoto).setOnClickListener(v -> {
            index--;
            showSelected();
        });
        view.findViewById(R.id.btnNextPhoto).setOnClickListener(v -> {
            index++;
            showSelected();
        });
        view.findViewById(R.id.btnViewPhoto).setOnClickListener(v -> {
            if (selected.isEmpty()) return;
            try {
                startActivity(new Intent(requireContext(), PhotoViewerActivity.class)
                        .putExtra(PhotoViewerActivity.EXTRA_PHOTO_ID,
                                selected.get(index).getId()));
            } catch (RuntimeException e) {
                toast(R.string.map_msg_open_failed);
            }
        });
    }

    private void showSelected() {
        View view = requireView();
        index = Math.max(0, Math.min(index, selected.size() - 1));
        PhotoModel photo = selected.get(index);

        Glide.with(this).load(photo.getDisplayUri()).centerCrop()
                .into((ImageView) view.findViewById(R.id.imgMapPhoto));
        ((TextView) view.findViewById(R.id.txtLocationTitle)).setText(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(new Date(photo.getCapturedAtMillis())));
        String details = String.format(Locale.US, "Lat %.6f\nLng %.6f",
                photo.getLatitude(), photo.getLongitude());
        if (photo.getAddress() != null && !photo.getAddress().trim().isEmpty()) {
            details = photo.getAddress() + "\n" + details;
        }
        ((TextView) view.findViewById(R.id.txtLocationDetails)).setText(details);
        ((TextView) view.findViewById(R.id.txtPhotoCount)).setText(
                getString(R.string.map_msg_count, index + 1, selected.size()));
        view.findViewById(R.id.btnPreviousPhoto).setEnabled(index > 0);
        view.findViewById(R.id.btnNextPhoto).setEnabled(index < selected.size() - 1);

        setFabsVisible(view, false);
        sheet.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void setFabsVisible(View view, boolean visible) {
        int v = visible ? View.VISIBLE : View.INVISIBLE;
        view.findViewById(R.id.fabMyLocation).setVisibility(v);
    }

    private void hideSheet() {
        if (sheet != null) sheet.setState(BottomSheetBehavior.STATE_HIDDEN);
    }

    // ---------- Current location ----------

    private void onMyLocation() {
        if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                || hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            locate();
        } else {
            permissionLauncher.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION});
        }
    }

    private boolean hasPermission(String permission) {
        return ContextCompat.checkSelfPermission(requireContext(), permission)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void locate() {
        LocationManager manager = (LocationManager)
                requireContext().getSystemService(Context.LOCATION_SERVICE);
        if (!LocationManagerCompat.isLocationEnabled(manager)) {
            toast(R.string.map_msg_location_off);
            return;
        }
        LocationServices.getFusedLocationProviderClient(requireContext())
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener(location -> {
                    if (map == null) return;
                    if (location == null) {
                        toast(R.string.map_msg_no_fix);
                        return;
                    }
                    myLocation = new LatLng(location.getLatitude(), location.getLongitude());
                    showMyDot();
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(myLocation, 16));
                })
                .addOnFailureListener(e -> toast(R.string.map_msg_no_fix));
    }

    private void showMyDot() {
        if (style == null || myLocation == null) return;
        GeoJsonSource source = style.getSourceAs(SRC_ME);
        if (source != null) source.setGeoJson(Feature.fromGeometry(
                Point.fromLngLat(myLocation.getLongitude(), myLocation.getLatitude())));
    }

    private boolean isOnline() {
        Context context = getContext();
        if (context == null) return true;
        ConnectivityManager cm = (ConnectivityManager)
                context.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private void toast(int message) {
        if (getContext() != null) Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }

    // ---------- Lifecycle ----------

    @Override
    public void onStart() {
        super.onStart();
        if (mapView != null) mapView.onStart();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mapView != null) mapView.onResume();
        loadPhotos();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) loadPhotos();
    }

    @Override
    public void onPause() {
        if (mapView != null) mapView.onPause();
        super.onPause();
    }

    @Override
    public void onStop() {
        if (mapView != null) mapView.onStop();
        super.onStop();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mapView != null) mapView.onSaveInstanceState(outState);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (mapView != null) mapView.onLowMemory();
    }

    @Override
    public void onDestroyView() {
        Context app = requireContext().getApplicationContext();
        for (CustomTarget<Bitmap> t : targets) Glide.with(app).clear(t);
        targets.clear();
        if (repository != null) repository.close();
        repository = null;
        if (mapView != null) mapView.onDestroy();
        mapView = null;
        map = null;
        style = null;
        sheet = null;
        super.onDestroyView();
    }
}