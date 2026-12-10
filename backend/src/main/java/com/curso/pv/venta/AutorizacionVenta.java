package com.curso.pv.venta;

import com.curso.pv.security.UsuarioActual;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Objects;

/**
 * BOLA: revisa que la venta sea del usuario con sesion (o que sea ADMIN).
 */
@Component
public class AutorizacionVenta {

    private final VentaRepositorio ventas;
    private final UsuarioActual usuarioActual;

    public AutorizacionVenta(VentaRepositorio ventas, UsuarioActual usuarioActual) {
        this.ventas = ventas;
        this.usuarioActual = usuarioActual;
    }

    public Venta exigirAcceso(Long ventaId) {
        Venta venta = ventas.findById(ventaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Venta no encontrada"));
        if (!usuarioActual.esAdmin() && !Objects.equals(venta.getUsuarioId(), usuarioActual.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes acceso a esta venta");
        }
        return venta;
    }
}