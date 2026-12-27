package com.foodrescue.client.map;

import com.foodrescue.common.Location;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the device's position on Windows through PowerShell 5.1 and GeoCoordinateWatcher (as in the POC).
 * Runs off the JavaFX thread, has a bounded timeout, and fails with a clear reason on other systems,
 * so the user can pick a location on the map by hand instead.
 */
public class LocationService {
    /** Starts the location process; replaced in tests. */
    @FunctionalInterface
    public interface ProcessStarter {
        Process start(List<String> command) throws IOException;
    }

    static final String SCRIPT = String.join("\n",
            "$ErrorActionPreference = 'Stop'",
            "Add-Type -AssemblyName System.Device",
            "$w = New-Object System.Device.Location.GeoCoordinateWatcher([System.Device.Location.GeoPositionAccuracy]::High)",
            "try {",
            "  $c = [System.Globalization.CultureInfo]::InvariantCulture",
            "  $null = $w.TryStart($false, [TimeSpan]::FromSeconds(10))",
            "  $deadline = (Get-Date).AddSeconds(10)",
            "  while ($w.Status -ne 'Ready' -and $w.Permission -ne 'Denied' -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 200 }",
            "  if ($w.Permission -eq 'Denied') { '{\"status\":\"denied\"}' }",
            "  elseif ($w.Position.Location.IsUnknown) { '{\"status\":\"unavailable\"}' }",
            "  else {",
            "    $l = $w.Position.Location",
            "    '{\"status\":\"ok\",\"lat\":' + $l.Latitude.ToString($c) + ',\"lng\":' + $l.Longitude.ToString($c) + ',\"accuracy\":' + $l.HorizontalAccuracy.ToString($c) + '}'",
            "  }",
            "} catch { '{\"status\":\"error\"}' } finally { $w.Stop(); $w.Dispose() }");

    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"(\\w+)\"");

    private final String osName;
    private final ProcessStarter starter;
    private final Duration timeout;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "foodrescue-location");
        thread.setDaemon(true);
        return thread;
    });

    public LocationService() {
        this(System.getProperty("os.name", ""), command -> new ProcessBuilder(command).redirectErrorStream(true).start(),
                Duration.ofSeconds(25));
    }

    public LocationService(String osName, ProcessStarter starter, Duration timeout) {
        this.osName = Objects.requireNonNullElse(osName, "");
        this.starter = Objects.requireNonNull(starter);
        this.timeout = Objects.requireNonNull(timeout);
    }

    public boolean isSupported() {
        return osName.toLowerCase(Locale.ROOT).startsWith("windows");
    }

    /** Completes with the position, or exceptionally with a LocationUnavailableException. Never blocks the caller. */
    public CompletableFuture<LocationFix> getCurrentLocation() {
        if (!isSupported()) {
            return CompletableFuture.failedFuture(new LocationUnavailableException(
                    LocationUnavailableException.Reason.UNSUPPORTED_SYSTEM,
                    "Automatic location works on Windows only. Click the map to choose your location."));
        }
        return CompletableFuture.supplyAsync(this::detect, executor);
    }

    private LocationFix detect() {
        String encoded = Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE));
        Process process;
        try {
            process = starter.start(List.of("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded));
        } catch (IOException e) {
            throw failure(LocationUnavailableException.Reason.FAILED, "Could not start Windows location detection.");
        }
        try {
            CompletableFuture<String> output = CompletableFuture.supplyAsync(() -> read(process.getInputStream()));
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw failure(LocationUnavailableException.Reason.TIMED_OUT, "Location detection took too long.");
            }
            return parse(output.get(2, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw failure(LocationUnavailableException.Reason.FAILED, "Location detection was interrupted.");
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            process.destroyForcibly();
            throw failure(LocationUnavailableException.Reason.FAILED, "Could not read the location result.");
        }
    }

    private static String read(InputStream in) {
        try (in) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /** Parses the script's one-line JSON answer. */
    static LocationFix parse(String output) {
        Matcher status = STATUS.matcher(output == null ? "" : output);
        if (!status.find()) {
            throw failure(LocationUnavailableException.Reason.FAILED, "Unexpected answer from location detection.");
        }
        return switch (status.group(1)) {
            case "ok" -> {
                double lat = number(output, "lat");
                double lng = number(output, "lng");
                if (!MapScript.validCoordinates(lat, lng)) {
                    throw failure(LocationUnavailableException.Reason.UNAVAILABLE, "The device reported an invalid position.");
                }
                yield new LocationFix(new Location(lat, lng, null, "My location"), number(output, "accuracy"));
            }
            case "denied" -> throw failure(LocationUnavailableException.Reason.PERMISSION_DENIED,
                    "Location access is turned off. Allow it in Windows Settings > Privacy > Location, or click the map.");
            case "unavailable" -> throw failure(LocationUnavailableException.Reason.UNAVAILABLE,
                    "Your location is not available right now. Click the map to choose it.");
            default -> throw failure(LocationUnavailableException.Reason.FAILED,
                    "Location detection failed. Click the map to choose your location.");
        };
    }

    private static double number(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[0-9.]+(?:[eE][-+]?[0-9]+)?)").matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : Double.NaN;
    }

    private static LocationUnavailableException failure(LocationUnavailableException.Reason reason, String message) {
        return new LocationUnavailableException(reason, message);
    }
}
