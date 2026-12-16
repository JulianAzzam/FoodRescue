package com.foodrescue.common.communication;

import java.io.Serializable;

public record PickupLocation(double latitude, double longitude, String label, String street,
                             String city, String stateOrRegion, String postalCode, String country)
        implements Serializable { }
