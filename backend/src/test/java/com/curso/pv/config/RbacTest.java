package com.curso.pv.config;

import com.curso.pv.recurso.SaludController;
import com.curso.pv.security.UsuariosDetailsService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RBAC: un VENDEDOR recibe 403 en las funciones de administrador.
 * Sin las reglas hasAuthority de SecurityConfig, estas pruebas FALLAN.
 */
@WebMvcTest(controllers = SaludController.class)
@Import({SecurityConfig.class, CorsConfig.class})
class RbacTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    UsuariosDetailsService usuariosDetailsService;

    static final RequestPostProcessor VENDEDOR = user("vendedor").authorities(() -> "ROL_VENDEDOR");
    static final RequestPostProcessor ADMIN = user("admin").authorities(() -> "ROL_ADMIN");

    @ParameterizedTest(name = "VENDEDOR {0} {1} -> 403")
    @CsvSource({
            "GET,    /api/usuarios",
            "PUT,    /api/usuarios/1",
            "DELETE, /api/usuarios/1",
            "POST,   /api/auth/registro",
            "GET,    /api/configuracion",
            "GET,    /api/diagnostico",
            "GET,    /api/reportes/base-datos",
            "GET,    /api/pagos/tarjeta?numero=4111111111111111",
            "DELETE, /api/productos/1",
            "DELETE, /api/clientes/1",
    })
    void vendedorNoEntraAFuncionesDeAdmin(String metodo, String ruta) throws Exception {
        // csrf(): con token valido, el 403 solo puede venir de la regla de rol (no de CSRF)
        mvc.perform(request(HttpMethod.valueOf(metodo), ruta).with(VENDEDOR).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "ADMIN {0} {1} -> permitido")
    @CsvSource({
            "GET,    /api/usuarios",
            "GET,    /api/configuracion",
            "DELETE, /api/productos/1",
    })
    void adminSiEntra(String metodo, String ruta) throws Exception {
        int codigo = mvc.perform(request(HttpMethod.valueOf(metodo), ruta).with(ADMIN).with(csrf()))
                .andReturn().getResponse().getStatus();
        assertThat(codigo).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "VENDEDOR {0} {1} -> sigue permitido")
    @CsvSource({
            "GET,  /api/productos",
            "GET,  /api/clientes",
            "POST, /api/ventas/checkout",
            "POST, /api/pagos/procesar",
            "GET,  /api/ventas",
    })
    void vendedorSigueVendiendo(String metodo, String ruta) throws Exception {
        int codigo = mvc.perform(request(HttpMethod.valueOf(metodo), ruta).with(VENDEDOR).with(csrf()))
                .andReturn().getResponse().getStatus();
        assertThat(codigo).isNotIn(401, 403);
    }
}