package com.foodrescue.client.map;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class LocationServiceTest {
    @Test void parsesAPosition() {
        LocationFix fix = LocationService.parse("{\"status\":\"ok\",\"lat\":32.7940,\"lng\":34.9896,\"accuracy\":35.5}");
        assertEquals(32.794, fix.latitude(), 1e-9);
        assertEquals(34.9896, fix.longitude(), 1e-9);
        assertEquals(35.5, fix.accuracyMeters(), 1e-9);
    }

    @Test void reportsDeniedAndUnavailable() {
        assertReason(LocationUnavailableException.Reason.PERMISSION_DENIED, "{\"status\":\"denied\"}");
        assertReason(LocationUnavailableException.Reason.UNAVAILABLE, "{\"status\":\"unavailable\"}");
        assertReason(LocationUnavailableException.Reason.FAILED, "{\"status\":\"error\"}");
        assertReason(LocationUnavailableException.Reason.FAILED, "garbage");
        assertReason(LocationUnavailableException.Reason.UNAVAILABLE, "{\"status\":\"ok\",\"lat\":200,\"lng\":0,\"accuracy\":1}");
    }

    @Test void otherSystemsFailRightAwayWithoutStartingAProcess() {
        var service = new LocationService("Mac OS X", command -> fail("must not start a process"), Duration.ofSeconds(1));
        assertFalse(service.isSupported());
        var error = assertThrows(CompletionException.class, () -> service.getCurrentLocation().join());
        assertEquals(LocationUnavailableException.Reason.UNSUPPORTED_SYSTEM,
                ((LocationUnavailableException) error.getCause()).reason());
    }

    @Test void runsPowerShellOnWindows() {
        AtomicReference<List<String>> started = new AtomicReference<>();
        var service = new LocationService("Windows 11", command -> {
            started.set(command);
            return new FakeProcess("{\"status\":\"ok\",\"lat\":32.8,\"lng\":35.0,\"accuracy\":20}", false);
        }, Duration.ofSeconds(5));
        LocationFix fix = service.getCurrentLocation().join();
        assertEquals(32.8, fix.latitude(), 1e-9);
        assertEquals("powershell.exe", started.get().get(0));
        assertTrue(started.get().contains("-EncodedCommand"));
    }

    @Test void killsAStalledProcess() {
        FakeProcess stuck = new FakeProcess("", true);
        var service = new LocationService("Windows 10", command -> stuck, Duration.ofMillis(50));
        var error = assertThrows(CompletionException.class, () -> service.getCurrentLocation().join());
        assertEquals(LocationUnavailableException.Reason.TIMED_OUT,
                ((LocationUnavailableException) error.getCause()).reason());
        assertTrue(stuck.destroyed);
    }

    @Test void theScriptStopsTheWatcher() {
        assertTrue(LocationService.SCRIPT.contains("$w.Stop()"));
    }

    private static void assertReason(LocationUnavailableException.Reason reason, String output) {
        var error = assertThrows(LocationUnavailableException.class, () -> LocationService.parse(output));
        assertEquals(reason, error.reason());
    }

    private static final class FakeProcess extends Process {
        private final byte[] output;
        private final boolean hangs;
        volatile boolean destroyed;

        FakeProcess(String output, boolean hangs) {
            this.output = output.getBytes(StandardCharsets.UTF_8);
            this.hangs = hangs;
        }

        @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(output); }
        @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        @Override public int waitFor() { return 0; }
        @Override public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
            if (hangs) { unit.sleep(timeout); return false; }
            return true;
        }
        @Override public int exitValue() { return 0; }
        @Override public void destroy() { destroyed = true; }
        @Override public Process destroyForcibly() { destroyed = true; return this; }
    }
}
