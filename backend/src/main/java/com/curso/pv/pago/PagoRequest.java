package com.curso.pv.pago;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record PagoRequest(
        @NotNull @Positive Long ventaId,
        @Pattern(regexp = "TARJETA|EFECTIVO|TRANSFERENCIA") String metodo,
        @Size(max = 120) String titular,
        @Pattern(regexp = "^[0-9]{13,19}$") String numeroTarjeta,
        @Pattern(regexp = "^[0-9]{3,4}$") String cvv,
        @Pattern(regexp = "^(0[1-9]|1[0-2])/([0-9]{2}|[0-9]{4})$") String fechaVencimiento) {
}