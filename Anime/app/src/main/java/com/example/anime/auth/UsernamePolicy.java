package com.example.anime.auth;

public final class UsernamePolicy {
    public static final String ERROR = "El usuario solo permite letras A-Z y números, sin espacios, símbolos ni guiones (máximo 20 caracteres)";

    private UsernamePolicy() {}

    public static boolean isValid(String username) {
        return username != null && username.matches("[A-Za-z0-9]{1,20}");
    }
}
