package com.foodrescue.common.communication;

import java.io.Serial;
import java.io.Serializable;

public final class LoginRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String email;
    private final String password;

    public LoginRequest(String email, String password) {
        this.email = email;
        this.password = password;
    }

    public String getEmail() {
        return email;
    }

    public String getPassword() {
        return password;
    }
}