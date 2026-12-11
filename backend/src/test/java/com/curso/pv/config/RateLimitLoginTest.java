package com.curso.pv.config;

import com.curso.pv.recurso.SaludController;
import com.curso.pv.security.UsuariosDetailsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Prueba del control CTRL-02 (rate limit en el login) y de la decision ADR-0008.
 *
 * Se monta la cadena de seguridad real (SecurityConfig), que registra
 * RateLimitLoginFilter antes que cualquier otro filtro de autenticacion. No
 * se carga AuthControlador (solo SaludController), asi que lo que termina
 * respondiendo a una peticion NO bloqueada es un 404 (no hay mapeo) o lo que
 * sea; lo unico que se comprueba aqui es si el filtro corta la peticion con
 * 429 antes de llegar ahi.
 *
 * ROJO: si RateLimitLoginFilter no estuviera registrado en SecurityConfig
 * (o si se le quita el .addFilterBefore(...)), las 6 peticiones llegarian
 * todas igual de "no bloqueadas" (ninguna 429) y testeSextaPeticionRecibe429
 * fallaria.
 * VERDE: con el filtro registrado, la sexta peticion en la misma ventana
 * responde 429 con cabecera Retry-After y el cuerpo {"codigo":"TOO_MANY_ATTEMPTS", ...}.
 */
@WebMvcTest(controllers = SaludController.class)
@Import(SecurityConfig.class)
class RateLimitLoginTest {

    @org.springframework.beans.factory.annotation.Autowired
    private MockMvc mvc;

    @MockitoBean
    private UsuariosDetailsService usuariosDetailsService;

    private static final String LOGIN = "/api/auth/login";
    private static final String CUERPO = "{\"username\":\"x\",\"password\":\"y\"}";

    // Cada metodo usa su propia IP simulada (X-Forwarded-For): el filtro vive
    // en un bean singleton y el contexto de @WebMvcTest se reutiliza entre
    // pruebas de esta clase, asi que sin esto el contador de un metodo se
    // sumaria al de otro segun el orden en que JUnit los ejecute.

    @Test
    @DisplayName("Las primeras 5 peticiones de login en la ventana no se bloquean por rate limit")
    void primerosCincoIntentosNoSeBloquean() throws Exception {
        for (int i = 0; i < RateLimitLoginFilter.MAX_INTENTOS; i++) {
            int status = mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(CUERPO)
                            .header("X-Forwarded-For", "10.0.1.1"))
                    .andReturn().getResponse().getStatus();
            assertThat(status).isNotEqualTo(429);
        }
    }

    @Test
    @DisplayName("Al superar el umbral, el login responde 429 con Retry-After y codigo TOO_MANY_ATTEMPTS")
    void sextaPeticionEnLaMismaVentanaRecibe429() throws Exception {
        for (int i = 0; i < RateLimitLoginFilter.MAX_INTENTOS; i++) {
            mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(CUERPO)
                    .header("X-Forwarded-For", "10.0.1.2"));
        }

        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(CUERPO)
                        .header("X-Forwarded-For", "10.0.1.2"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is(429))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .exists("Retry-After"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.codigo").value("TOO_MANY_ATTEMPTS"));
    }

    @Test
    @DisplayName("Una IP distinta conserva sus propios 5 intentos, sin importar lo que hagan otras")
    void unaIpNoConsumeLaCuotaDeOtra() throws Exception {
        for (int i = 0; i < RateLimitLoginFilter.MAX_INTENTOS; i++) {
            mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(CUERPO)
                    .header("X-Forwarded-For", "10.0.1.3"));
        }
        // la IP .3 ya agoto su cuota; la IP .4 debe seguir pudiendo intentar
        int status = mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(CUERPO)
                        .header("X-Forwarded-For", "10.0.1.4"))
                .andReturn().getResponse().getStatus();
        assertThat(status).isNotEqualTo(429);
    }

    @Test
    @DisplayName("Otras rutas (p. ej. /api/salud) nunca se cuentan ni se bloquean")
    void otrasRutasNoSeVenAfectadas() throws Exception {
        for (int i = 0; i < RateLimitLoginFilter.MAX_INTENTOS + 5; i++) {
            int status = mvc.perform(
                            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/salud")
                                    .header("X-Forwarded-For", "10.0.1.5"))
                    .andReturn().getResponse().getStatus();
            assertThat(status).isNotEqualTo(429);
        }
    }

    /**
     * Prueba unitaria de la logica de ventana, sin Spring: controla el reloj
     * para demostrar que, pasada la ventana de 1 minuto, el contador se
     * reinicia y una IP vuelve a tener sus 5 intentos.
     */
    @Test
    @DisplayName("La ventana expira: tras 61s la misma IP vuelve a tener intentos disponibles")
    void laVentanaExpiraYReiniciaElContador() throws Exception {
        Instant inicio = Instant.parse("2026-01-01T00:00:00Z");
        java.util.concurrent.atomic.AtomicReference<Instant> reloj = new java.util.concurrent.atomic.AtomicReference<>(inicio);
        Clock clockControlado = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return reloj.get(); }
        };

        RateLimitLoginFilter filtro = construirFiltroConReloj(clockControlado);
        jakarta.servlet.http.HttpServletRequest req =
                new org.springframework.mock.web.MockHttpServletRequest("POST", LOGIN);
        ((org.springframework.mock.web.MockHttpServletRequest) req).setRemoteAddr("10.0.0.5");

        // agota los 5 intentos permitidos
        for (int i = 0; i < RateLimitLoginFilter.MAX_INTENTOS; i++) {
            org.springframework.mock.web.MockHttpServletResponse resp = new org.springframework.mock.web.MockHttpServletResponse();
            filtro.doFilter(req, resp, (rq, rs) -> { });
            assertThat(resp.getStatus()).isNotEqualTo(429);
        }

        // el siguiente, en la misma ventana, se bloquea
        org.springframework.mock.web.MockHttpServletResponse bloqueado = new org.springframework.mock.web.MockHttpServletResponse();
        filtro.doFilter(req, bloqueado, (rq, rs) -> { });
        assertThat(bloqueado.getStatus()).isEqualTo(429);

        // avanza el reloj 61s: la ventana expiro, debe permitir de nuevo
        reloj.set(inicio.plusSeconds(61));
        org.springframework.mock.web.MockHttpServletResponse permitido = new org.springframework.mock.web.MockHttpServletResponse();
        filtro.doFilter(req, permitido, (rq, rs) -> { });
        assertThat(permitido.getStatus()).isNotEqualTo(429);
    }

    private static RateLimitLoginFilter construirFiltroConReloj(Clock reloj) throws Exception {
        java.lang.reflect.Constructor<RateLimitLoginFilter> ctor =
                RateLimitLoginFilter.class.getDeclaredConstructor(Clock.class);
        ctor.setAccessible(true);
        return ctor.newInstance(reloj);
    }
}