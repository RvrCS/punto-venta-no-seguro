package com.curso.pv.usuario;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UsuarioRequest(
        // CORRECCION XSS-03: mismo patron que RegistroRequest; el username se muestra en el
        // encabezado de la app, asi que no admite etiquetas HTML ni comillas
        @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = "^[A-Za-z0-9._-]+$") String username,
        @Size(max = 72) String password,
        @NotBlank @Size(max = 100) String nombre,
        @Email @Size(max = 120) String email,
        @NotBlank @Pattern(regexp = "ADMIN|VENDEDOR") String rol,
        Boolean activo) {
}