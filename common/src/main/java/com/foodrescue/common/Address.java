package com.foodrescue.common;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;
import java.io.Serial;
import java.io.Serializable;

@Embeddable
public class Address implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    protected Address() { }

    private String street;
    private String city;
    private String stateOrRegion;
    private String postalCode;
    private String country;

    public Address(String street, String city, String stateOrRegion, String postalCode, String country) { // Variables need default values
        this.street = street;
        this.city = city;
        this.stateOrRegion = stateOrRegion;
        this.postalCode = postalCode;
        this.country = country;
    }

    public String getStreet() { return street; }
    public void setStreet(String street) { this.street = street; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getStateOrRegion() { return stateOrRegion; }
    public void setStateOrRegion(String stateOrRegion) { this.stateOrRegion = stateOrRegion; }
    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
}
