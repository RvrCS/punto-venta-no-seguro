package com.curso.pv.auth;

import com.curso.pv.log.ServicioAuditoria;
import com.curso.pv.usuario.Usuario;
import com.curso.pv.usuario.UsuarioConsultasInseguras;
import com.curso.pv.usuario.UsuarioRepositorio;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mass Assignment: el registro siempre crea un VENDEDOR, el rol no sale del cliente.
 */
@ExtendWith(MockitoExtension.class)
class MassAssignmentRegistroTest {

    @Mock
    UsuarioRepositorio usuarios;
    @Mock
    UsuarioConsultasInseguras consultas;
    @Mock
    ServicioAuditoria auditoria;
    @Mock
    PasswordEncoder passwordEncoder;
    @InjectMocks
    AuthServicio servicio;

    @Test
    void registroSiempreCreaVendedor() {
        when(consultas.porUsername("nuevo")).thenReturn(null);
        when(passwordEncoder.encode(any())).thenReturn("hash");
        when(usuarios.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        servicio.registrar(new RegistroRequest("nuevo", "Password123", "Nuevo", "n@x.com"),
                mock(HttpServletRequest.class));

        ArgumentCaptor<Usuario> guardado = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarios).save(guardado.capture());
        assertThat(guardado.getValue().getRol()).isEqualTo("VENDEDOR");
    }
}