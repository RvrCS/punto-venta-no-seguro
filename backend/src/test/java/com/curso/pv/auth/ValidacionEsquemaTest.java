package com.curso.pv.auth;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @Valid: datos mal formados se rechazan. Sin las anotaciones del DTO, la primera prueba FALLA.
 */
class ValidacionEsquemaTest {

    static Validator validator;

    @BeforeAll
    static void init() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void registroRechazaDatosInvalidos() {
        var malos = new RegistroRequest("a", "123", "x", "no-es-correo");

        assertThat(validator.validate(malos))
                .extracting(v -> v.getPropertyPath().toString())
                .contains("username", "password", "email");
    }

    @Test
    void registroAceptaDatosValidos() {
        var bueno = new RegistroRequest("nuevo.usuario", "Password123", "Nuevo Usuario", "n@x.com");

        assertThat(validator.validate(bueno)).isEmpty();
    }
}