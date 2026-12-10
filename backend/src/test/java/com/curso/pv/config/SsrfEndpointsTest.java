package com.curso.pv.config;

import com.curso.pv.integracion.IntegracionControlador;
import com.curso.pv.integracion.IntegracionServicio;
import com.curso.pv.integracion.ValidadorDeDestino;
import com.curso.pv.security.UsuariosDetailsService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SSRF-01, SSRF-02, SSRF-03 de punta a punta: /api/integraciones con un ADMIN (el unico
 * rol que entra, ADR-0010), los ataques del reporte de auditoria responden 400 con un
 * mensaje generico, sin contenido ni detalles de la red interna.
 *
 * ROJO sin la correccion: respondian 200 con "contenido", "error" o "abierto".
 */
@WebMvcTest(controllers = IntegracionControlador.class)
@Import({SecurityConfig.class, CorsConfig.class, IntegracionServicio.class, ValidadorDeDestino.class})
@TestPropertySource(properties = "app.integraciones.hosts-permitidos=api.proveedor.com")
class SsrfEndpointsTest {

    private static final RequestPostProcessor ADMIN = user("admin").authorities(() -> "ROL_ADMIN");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UsuariosDetailsService usuariosDetailsService;

    @ParameterizedTest(name = "{0} {1} -> 400")
    @CsvSource({
            "POST, /api/integraciones/consultar-url?url=http://169.254.169.254/latest/meta-data/",
            "POST, /api/integraciones/consultar-url?url=http://localhost:8080/api/configuracion",
            "POST, /api/integraciones/consultar-url?url=http://adminer:8080/",
            "POST, /api/integraciones/consultar-url?url=file:///etc/passwd",
            "POST, /api/integraciones/enviar?url=http://localhost:8080/api/usuarios",
            "GET,  /api/integraciones/verificar-host?host=mysql&puerto=3306",
            "GET,  /api/integraciones/verificar-host?host=adminer&puerto=8080",
            "GET,  /api/integraciones/verificar-host?host=169.254.169.254&puerto=80",
    })
    void ataquesDelReporteDan400(String metodo, String ruta) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(metodo), ruta)
                        .with(ADMIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Destino no permitido"))
                .andExpect(jsonPath("$.contenido").doesNotExist())
                .andExpect(jsonPath("$.abierto").doesNotExist())
                .andExpect(content().string(not(containsString("Exception"))));
    }
}
