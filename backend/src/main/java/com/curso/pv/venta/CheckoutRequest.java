package com.curso.pv.venta;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CheckoutRequest(
        @Positive Long clienteId,
        @DecimalMin("0.00") BigDecimal descuento,
        @Size(max = 500) String observaciones) {
}