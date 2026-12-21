package org.example.auth.application;

import org.example.auth.api.LoginRequest;
import org.example.auth.api.LoginResponse;
import org.example.auth.api.RegisterRequest;
import org.example.auth.domain.Actor;

public interface AuthModule {

    LoginResponse register(RegisterRequest request);

    LoginResponse login(LoginRequest credentials);

    Actor authenticate(String bearerToken);
}
