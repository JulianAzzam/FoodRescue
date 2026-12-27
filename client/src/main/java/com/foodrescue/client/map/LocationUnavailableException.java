package com.foodrescue.client.map;

/** The device location could not be read; the message is safe to show to the user. */
public class LocationUnavailableException extends RuntimeException {
    public enum Reason { UNSUPPORTED_SYSTEM, PERMISSION_DENIED, UNAVAILABLE, TIMED_OUT, FAILED }

    private final Reason reason;

    public LocationUnavailableException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() { return reason; }
}
