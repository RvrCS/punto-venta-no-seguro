package com.curso.pv.config;

import com.curso.pv.recurso.SaludController;
import com.curso.pv.security.UsuariosDetailsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * XSS-04: cabeceras de seguridad de la API (SecurityConfig).
 *
 * La CSP del frontend vive en frontend/nginx.conf y la prueba frontend/tests/xss.test.js.
 *
 * ROJO sin la correccion: con .headers(headers -> { }) la API no manda
 * Content-Security-Policy ni Referrer-Policy.
 */
@WebMvcTest(controllers = SaludController.class)
@Import({SecurityConfig.class, CorsConfig.class})
class CabecerasCspTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UsuariosDetailsService usuariosDetailsService;

    @Test
    @DisplayName("La API responde con una CSP que no deja cargar ni ejecutar nada")
    void apiMandaCsp() throws Exception {
        mvc.perform(get("/api/salud"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("base-uri 'none'")));
    }

    @Test
    @DisplayName("La API manda nosniff, X-Frame-Options y Referrer-Policy")
    void apiMandaDemasCabeceras() throws Exception {
        mvc.perform(get("/api/salud"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
    }
}
