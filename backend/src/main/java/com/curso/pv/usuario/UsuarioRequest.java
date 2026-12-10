package com.curso.pv.usuario;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UsuarioRequest(
        @NotBlank @Size(min = 3, max = 50) String username,
        @Size(max = 72) String password,
        @NotBlank @Size(max = 100) String nombre,
        @Email @Size(max = 120) String email,
        @NotBlank @Pattern(regexp = "ADMIN|VENDEDOR") String rol,
        Boolean activo) {
}