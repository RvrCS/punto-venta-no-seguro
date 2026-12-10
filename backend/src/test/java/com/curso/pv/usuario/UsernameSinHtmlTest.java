package com.curso.pv.usuario;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * XSS-03: el username se pinta en el encabezado de la app, asi que /api/usuarios no
 * debe aceptar HTML (el registro ya lo validaba con RegistroRequest).
 *
 * ROJO sin la correccion: UsuarioRequest.username no tenia @Pattern y aceptaba
 * "<img src=x onerror=alert(1)>".
 */
class UsernameSinHtmlTest {

    private static Validator validador;

    @BeforeAll
    static void iniciar() {
        validador = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private static UsuarioRequest conUsername(String username) {
        return new UsuarioRequest(username, "Password123", "Nombre", "n@x.com", "VENDEDOR", true);
    }

    @Test
    @DisplayName("Un username con etiquetas HTML se rechaza")
    void usernameConHtmlSeRechaza() {
        assertThat(validador.validate(conUsername("<img src=x onerror=alert(1)>")))
                .extracting(v -> v.getPropertyPath().toString())
                .contains("username");
    }

    @Test
    @DisplayName("Un username normal sigue siendo valido")
    void usernameNormalEsValido() {
        assertThat(validador.validate(conUsername("cajero.turno-2"))).isEmpty();
    }
}
