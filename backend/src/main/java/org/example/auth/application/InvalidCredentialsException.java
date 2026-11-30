package org.example.auth.application;

public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Недействительные учётные данные или токен");
    }
}