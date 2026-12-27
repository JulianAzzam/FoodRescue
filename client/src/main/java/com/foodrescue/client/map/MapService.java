package com.foodrescue.client.map;

import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebEvent;
import javafx.scene.web.WebView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The only class that talks to Leaflet. Controllers call these Java methods and never run JavaScript themselves.
 * Must be used on the JavaFX Application Thread. Calls made before the page is ready are queued.
 */
public class MapService {
    /** Haifa, the agreed starting view. */
    public static final double DEFAULT_LATITUDE = 32.7940;
    public static final double DEFAULT_LONGITUDE = 34.9896;
    public static final int DEFAULT_ZOOM = 13;

    public static final String OSM_TILES = "https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png";
    public static final String OSM_ATTRIBUTION = "&copy; OpenStreetMap contributors";

    private static final String EVENT_PREFIX = "foodrescue:";
    private static final Pattern TYPE = Pattern.compile("\"type\"\\s*:\\s*\"(\\w+)\"");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");

    private final WebEngine engine;
    private final String tileUrl;
    private final String attribution;
    private final List<String> pending = new ArrayList<>();
    private boolean ready;

    private BiConsumer<Double, Double> onMapClick = (lat, lng) -> { };
    private Consumer<UUID> onMarkerClick = id -> { };
    private Consumer<String> onProblem = message -> { };

    public MapService(WebView view) {
        this(view, OSM_TILES, OSM_ATTRIBUTION);
    }

    /** The tile provider is configurable; keep its attribution visible. */
    public MapService(WebView view, String tileUrl, String attribution) {
        requireFxThread();
        this.engine = Objects.requireNonNull(view).getEngine();
        this.tileUrl = Objects.requireNonNull(tileUrl);
        this.attribution = Objects.requireNonNull(attribution);
        engine.setOnAlert(this::handleEvent);
        engine.getLoadWorker().stateProperty().addListener((obs, old, state) -> {
            if (state == Worker.State.SUCCEEDED) pageLoaded();
            if (state == Worker.State.FAILED) onProblem.accept("The map page could not be loaded.");
        });
        var page = MapService.class.getResource("/map/map.html");
        if (page == null) throw new IllegalStateException("map/map.html is missing from the client resources");
        engine.load(page.toExternalForm());
    }

    public void setOnMapClick(BiConsumer<Double, Double> handler) { onMapClick = Objects.requireNonNull(handler); }
    public void setOnMarkerClick(Consumer<UUID> handler) { onMarkerClick = Objects.requireNonNull(handler); }
    public void setOnProblem(Consumer<String> handler) { onProblem = Objects.requireNonNull(handler); }
    public boolean isReady() { return ready; }

    public void setCenter(double latitude, double longitude, int zoom) {
        MapScript.requireCoordinates(latitude, longitude);
        run(MapScript.call("setCenter", latitude, longitude, Math.max(1, Math.min(19, zoom))));
    }

    /** Adding a marker with an id that is already on the map replaces it, so refreshes never duplicate markers. */
    public void addMarker(UUID id, double latitude, double longitude, String label, MarkerKind kind) {
        Objects.requireNonNull(id);
        MapScript.requireCoordinates(latitude, longitude);
        run(MapScript.call("addMarker", id.toString(), latitude, longitude,
                Objects.requireNonNullElse(label, ""), Objects.requireNonNull(kind).name()));
    }

    public void addMarker(UUID id, double latitude, double longitude, String label) {
        addMarker(id, latitude, longitude, label, MarkerKind.RESTAURANT);
    }

    public void removeMarker(UUID id) {
        run(MapScript.call("removeMarker", Objects.requireNonNull(id).toString()));
    }

    public void clearMarkers() {
        run(MapScript.call("clearMarkers"));
    }

    /** Zooms so every marker (and the user's location, if shown) is visible. */
    public void fitMarkers() {
        run(MapScript.call("fitMarkers"));
    }

    public void showMyLocation(double latitude, double longitude, double accuracy) {
        MapScript.requireCoordinates(latitude, longitude);
        double radius = Double.isFinite(accuracy) && accuracy > 0 ? accuracy : 0;
        String label = radius > 0 ? "You are here (±" + Math.round(radius) + " m)" : "Your chosen location";
        run(MapScript.call("showMyLocation", latitude, longitude, radius, label));
    }

    private void pageLoaded() {
        Object api = engine.executeScript("typeof window.FoodRescueMap === 'object' && typeof L === 'object'");
        if (!Boolean.TRUE.equals(api)) {
            onProblem.accept("The map scripts did not load.");
            return;
        }
        engine.executeScript(MapScript.call("init", tileUrl, attribution,
                DEFAULT_LATITUDE, DEFAULT_LONGITUDE, DEFAULT_ZOOM));
        ready = true;
        List<String> queued = List.copyOf(pending);
        pending.clear();
        queued.forEach(engine::executeScript);
    }

    private void run(String script) {
        requireFxThread();
        if (ready) engine.executeScript(script);
        else pending.add(script);
    }

    private void handleEvent(WebEvent<String> event) {
        String data = event.getData();
        if (data == null || !data.startsWith(EVENT_PREFIX)) return;
        String json = data.substring(EVENT_PREFIX.length());
        Matcher type = TYPE.matcher(json);
        if (!type.find()) return;
        switch (type.group(1)) {
            case "mapClick" -> {
                double lat = number(json, "lat");
                double lng = number(json, "lng");
                if (MapScript.validCoordinates(lat, lng)) onMapClick.accept(lat, lng);
            }
            case "markerClick" -> {
                Matcher id = ID.matcher(json);
                if (id.find()) onMarkerClick.accept(UUID.fromString(id.group(1)));
            }
            case "tileError" -> onProblem.accept("Map tiles could not be loaded. Check the internet connection.");
            default -> { }
        }
    }

    private static double number(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[0-9.]+(?:[eE][-+]?[0-9]+)?)").matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : Double.NaN;
    }

    private static void requireFxThread() {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("MapService must be used on the JavaFX Application Thread");
        }
    }
}
