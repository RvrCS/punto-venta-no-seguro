package com.curso.pv.config;

import com.curso.pv.recurso.SaludController;
import com.curso.pv.security.UsuariosDetailsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Complementa RbacTest (reglas por rol base): prueba las rutas de ADMIN que se agregaron
 * despues (BAC-03), el token CSRF y la lista blanca de CORS (BAC-06).
 *
 * Igual que ControlDeAccesoTest, carga solo la SecurityConfig y la CorsConfig reales;
 * los controladores de negocio no se cargan, asi que una peticion que SI pasa la
 * seguridad termina en 404/405. Lo que se comprueba es la decision de acceso.
 *
 * ROJO sin la correccion:
 *   - un VENDEDOR leia reportes, buscaba todas las ventas o veia el kardex -> falla vendedorRecibe403
 *   - un POST con sesion y sin token CSRF pasaba                         -> falla postSinTokenCsrfRecibe403
 *   - el preflight desde cualquier origen se aceptaba                    -> falla origenDesconocidoRechazado
 */
@WebMvcTest(controllers = SaludController.class)
@Import({SecurityConfig.class, CorsConfig.class})
class RbacCsrfCorsTest {

    private static final RequestPostProcessor VENDEDOR =
            user("vendedor").authorities(() -> "ROL_VENDEDOR");
    private static final RequestPostProcessor ADMIN =
            user("admin").authorities(() -> "ROL_ADMIN");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UsuariosDetailsService usuariosDetailsService;

    private int codigo(String metodo, String ruta, RequestPostProcessor quien) throws Exception {
        return mvc.perform(request(HttpMethod.valueOf(metodo), ruta).with(quien).with(csrf()))
                .andReturn().getResponse().getStatus();
    }

    // ------------------------------------------------------------------ RBAC

    @ParameterizedTest(name = "VENDEDOR {0} {1} -> 403")
    @DisplayName("Un VENDEDOR no alcanza reportes, busqueda global de ventas, kardex ni actuator")
    @CsvSource({
            "GET,    /api/reportes/resumen",
            "GET,    /api/reportes/exportar/csv",
            "GET,    /api/reportes/vendedor/4",
            "GET,    /api/ventas/buscar?estado=COMPLETADA",
            "GET,    /api/ventas/inventario/movimientos",
            "PUT,    /api/categorias/1",
            "GET,    /actuator/env",
    })
    void vendedorRecibe403(String metodo, String ruta) throws Exception {
        assertThat(codigo(metodo, ruta, VENDEDOR)).isEqualTo(403);
    }

    @ParameterizedTest(name = "ADMIN {0} {1} -> permitido")
    @DisplayName("Un ADMIN si pasa esas mismas reglas")
    @CsvSource({
            "GET,    /api/reportes/resumen",
            "GET,    /api/ventas/buscar?estado=COMPLETADA",
    })
    void adminPasa(String metodo, String ruta) throws Exception {
        assertThat(codigo(metodo, ruta, ADMIN)).isNotIn(401, 403);
    }

    // ------------------------------------------------------------------ CSRF

    @Test
    @DisplayName("Con sesion pero sin token CSRF, un POST se rechaza con 403")
    void postSinTokenCsrfRecibe403() throws Exception {
        mvc.perform(post("/api/ventas/checkout").with(VENDEDOR))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Un token CSRF falso tambien se rechaza")
    void tokenCsrfInvalidoRecibe403() throws Exception {
        mvc.perform(post("/api/ventas/checkout").with(VENDEDOR).with(csrf().useInvalidToken()))
                .andExpect(status().isForbidden());
    }

    // Contexto nuevo para este metodo: el post-procesador csrf() de spring-security-test
    // (que usan las demas pruebas de la clase) reemplaza el repositorio del CsrfFilter
    // compartido por un TestCsrfTokenRepository basado en la sesion. Sin contexto limpio,
    // esta prueba veria ese repositorio de prueba y no el CookieCsrfTokenRepository
    // que configura SecurityConfig.
    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("Cualquier respuesta entrega la cookie XSRF-TOKEN que usa el frontend")
    void seEmiteLaCookieXsrf() throws Exception {
        mvc.perform(get("/api/salud"))
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false));
    }

    // ------------------------------------------------------------------ CORS

    @Test
    @DisplayName("CORS: un origen desconocido no puede llamar a la API con credenciales")
    void origenDesconocidoRechazado() throws Exception {
        mvc.perform(options("/api/ventas")
                        .header(HttpHeaders.ORIGIN, "https://sitio-malicioso.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    @DisplayName("CORS: el origen del frontend si esta permitido")
    void origenDelFrontendPermitido() throws Exception {
        mvc.perform(options("/api/ventas")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
    }
}
