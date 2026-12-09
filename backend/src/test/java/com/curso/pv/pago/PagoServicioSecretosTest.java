package com.curso.pv.pago;

import com.curso.pv.log.ServicioAuditoria;
import com.curso.pv.security.UsuarioActual;
import com.curso.pv.venta.VentaRepositorio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Prueba del control CTRL-03 (secretos fuera del codigo) y de la decision
 * ADR-0009, para la parte de PagoServicio.
 *
 * No necesita Spring ni base de datos: construye el servicio directamente,
 * como lo haria el contenedor de Spring, pasandole dos valores de API key /
 * secret conocidos y verifica que son exactamente esos los que termina
 * exponiendo configuracionPasarela(), no un literal fijo en el .java.
 *
 * ROJO: con los campos hardcodeados del codigo original
 *   (private final String apiKey = "sk_live_9f8a7b6c5d4e3f2a1b0c9d8e7f6a5b4c";)
 * esta prueba falla: configuracionPasarela() siempre devuelve ese mismo valor
 * sin importar que se le pase al constructor.
 *
 * VERDE: con apiKey/apiSecret inyectados por constructor (@Value en
 * SecurityConfig/Spring hacia application.yml -> variables de entorno), el
 * valor devuelto es el que efectivamente se configuro.
 */
class PagoServicioSecretosTest {

    private static final String API_KEY_DE_PRUEBA = "clave-de-prueba-no-es-un-secreto-real";
    private static final String API_SECRET_DE_PRUEBA = "secreto-de-prueba-no-es-real";

    // El literal que vivia hardcodeado en el codigo original; si alguna vez
    // reaparece como valor devuelto pase lo que pase, esta prueba lo atrapa.
    private static final String LITERAL_HARDCODEADO_ORIGINAL = "sk_live_9f8a7b6c5d4e3f2a1b0c9d8e7f6a5b4c";

    @Test
    @DisplayName("La API key de la pasarela es la inyectada, no un literal fijo en el codigo")
    void apiKeyEsLaInyectadaPorConstructor() {
        PagoServicio servicio = new PagoServicio(
                API_KEY_DE_PRUEBA,
                API_SECRET_DE_PRUEBA,
                mock(PagoRepositorio.class),
                mock(PagoConsultasInseguras.class),
                mock(VentaRepositorio.class),
                mock(ServicioAuditoria.class),
                mock(UsuarioActual.class));

        Map<String, Object> configuracion = servicio.configuracionPasarela();

        assertThat(configuracion.get("apiKey")).isEqualTo(API_KEY_DE_PRUEBA);
        assertThat(configuracion.get("apiSecret")).isEqualTo(API_SECRET_DE_PRUEBA);
        assertThat(configuracion.get("apiKey")).isNotEqualTo(LITERAL_HARDCODEADO_ORIGINAL);
    }

    @Test
    @DisplayName("Dos instancias con distintas credenciales devuelven valores distintos")
    void doblandoLasCredencialesCambiaLaRespuesta() {
        PagoServicio conA = new PagoServicio("api-key-A", "secreto-A",
                mock(PagoRepositorio.class), mock(PagoConsultasInseguras.class),
                mock(VentaRepositorio.class), mock(ServicioAuditoria.class), mock(UsuarioActual.class));
        PagoServicio conB = new PagoServicio("api-key-B", "secreto-B",
                mock(PagoRepositorio.class), mock(PagoConsultasInseguras.class),
                mock(VentaRepositorio.class), mock(ServicioAuditoria.class), mock(UsuarioActual.class));

        // Si los valores siguieran hardcodeados en el .java, ambas instancias
        // devolverian exactamente lo mismo sin importar el constructor.
        assertThat(conA.configuracionPasarela().get("apiKey"))
                .isNotEqualTo(conB.configuracionPasarela().get("apiKey"));
    }
}

