package com.curso.pv.venta;

import com.curso.pv.security.UsuarioActual;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * BOLA: un vendedor no puede tocar la venta de otro usuario.
 * Sin el "if" de AutorizacionVenta, la primera prueba FALLA.
 */
@ExtendWith(MockitoExtension.class)
class BolaVentaTest {

    @Mock
    VentaRepositorio ventas;
    @Mock
    UsuarioActual usuarioActual;
    @InjectMocks
    AutorizacionVenta autorizacion;

    private Venta ventaDe(Long usuarioId) {
        Venta v = new Venta();
        v.setUsuarioId(usuarioId);
        return v;
    }

    @Test
    void vendedorNoPuedeAccederAVentaAjena() {
        when(ventas.findById(2L)).thenReturn(Optional.of(ventaDe(4L)));
        when(usuarioActual.esAdmin()).thenReturn(false);
        when(usuarioActual.id()).thenReturn(3L);

        assertThatThrownBy(() -> autorizacion.exigirAcceso(2L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(403));
    }

    @Test
    void vendedorSiPuedeAccederASuVenta() {
        when(ventas.findById(2L)).thenReturn(Optional.of(ventaDe(3L)));
        when(usuarioActual.esAdmin()).thenReturn(false);
        when(usuarioActual.id()).thenReturn(3L);

        assertThat(autorizacion.exigirAcceso(2L)).isNotNull();
    }

    @Test
    void adminPuedeAccederACualquierVenta() {
        when(ventas.findById(2L)).thenReturn(Optional.of(ventaDe(4L)));
        when(usuarioActual.esAdmin()).thenReturn(true);

        assertThat(autorizacion.exigirAcceso(2L)).isNotNull();
    }
}