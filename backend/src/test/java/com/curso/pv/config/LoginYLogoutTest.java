package com.curso.pv.config;

import com.curso.pv.auth.AuthControlador;
import com.curso.pv.auth.AuthServicio;
import com.curso.pv.security.UsuariosDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Login con contrasena incorrecta y logout.
 *
 * Carga la SecurityConfig real y AuthControlador; solo se simula la busqueda del
 * usuario en la base. La contrasena se compara con el BCrypt real.
 *
 * ROJO sin la correccion:
 *   - "vendedor" / "admin" respondia 200 (con el stack trace) y el frontend
 *     entraba a una pantalla vacia                -> falla contrasenaIncorrectaResponde401
 *   - el logout solo quitaba el carrito; la sesion
 *     seguia viva en el servidor                  -> falla logoutInvalidaLaSesion
 */
@WebMvcTest(controllers = AuthControlador.class)
@Import({SecurityConfig.class, CorsConfig.class})
class LoginYLogoutTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UsuariosDetailsService usuariosDetailsService;

    @MockitoBean
    private AuthServicio authServicio;

    @BeforeEach
    void usuarioVendedor() {
        when(usuariosDetailsService.loadUserByUsername("vendedor")).thenReturn(
                User.withUsername("vendedor")
                        .password(new BCryptPasswordEncoder().encode("vendedor"))
                        .authorities("ROL_VENDEDOR")
                        .build());
        when(usuariosDetailsService.loadUserByUsername("noexiste"))
                .thenThrow(new UsernameNotFoundException("noexiste"));
    }

    private static String credenciales(String usuario, String contrasena) {
        return "{\"username\":\"" + usuario + "\",\"password\":\"" + contrasena + "\"}";
    }

    @Test
    void contrasenaIncorrectaResponde401() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("vendedor", "admin")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Credenciales invalidas"))
                .andExpect(jsonPath("$.stackTrace").doesNotExist())
                .andExpect(jsonPath("$.username").doesNotExist());
    }

    @Test
    void usuarioInexistenteResponde401() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("noexiste", "loquesea")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Credenciales invalidas"));
    }

    @Test
    void contrasenaCorrectaSiInicia() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("vendedor", "vendedor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("vendedor"));
    }

    @Test
    void logoutInvalidaLaSesion() throws Exception {
        MockHttpSession sesion = new MockHttpSession();

        mvc.perform(post("/api/auth/logout").session(sesion).with(csrf()))
                .andExpect(status().isOk());

        assertThat(sesion.isInvalid()).isTrue();
    }
}
