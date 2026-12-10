package com.curso.pv.reporte;

import com.curso.pv.venta.VentaRepositorio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * XSS-02 en el reporte HTML (GET /api/reportes/exportar/html), a nivel de servicio.
 *
 * XssTest (ADR-0002) ya prueba que el controlador escapa nombreCliente, pero simula
 * el servicio. Esta prueba usa el ReporteServicio real con una base simulada para
 * cubrir lo que quedaba: el "estado" reflejado, los valores que vienen de la BD
 * (XSS almacenado) y el mensaje de error.
 *
 * ROJO sin la correccion: los tres casos encuentran la etiqueta cruda en el HTML.
 */
class ReporteHtmlXssTest {

    private static final String SCRIPT = "<script>alert('xss')</script>";
    private static final String IMG = "<img src=x onerror=alert(1)>";

    private Statement statement;
    private ResultSet filas;
    private ReporteServicio servicio;

    @BeforeEach
    void baseSimulada() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection conexion = mock(Connection.class);
        statement = mock(Statement.class);
        filas = mock(ResultSet.class);
        when(dataSource.getConnection()).thenReturn(conexion);
        when(conexion.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(filas);

        servicio = new ReporteServicio(mock(VentaRepositorio.class), dataSource);
    }

    @Test
    @DisplayName("El estado que manda el cliente se escapa (XSS reflejado)")
    void estadoReflejadoSeEscapa() throws SQLException {
        when(filas.next()).thenReturn(false);

        String html = servicio.exportarHtml("General", SCRIPT);

        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    @DisplayName("Los valores guardados en la BD se escapan (XSS almacenado)")
    void valoresDeLaBaseSeEscapan() throws SQLException {
        when(filas.next()).thenReturn(true, false);
        when(filas.getString("folio")).thenReturn(IMG);
        when(filas.getBigDecimal("total")).thenReturn(new BigDecimal("10.00"));
        when(filas.getString("estado")).thenReturn(SCRIPT);

        String html = servicio.exportarHtml("General", "COMPLETADA");

        assertThat(html)
                .doesNotContain("<img", "<script>")
                .contains("&lt;img src=x onerror=alert(1)&gt;", "&lt;script&gt;")
                // La estructura de la tabla sigue siendo HTML real
                .contains("<table", "<tr><td>");
    }

    @Test
    @DisplayName("El mensaje de error de la BD (que puede repetir lo inyectado) se escapa")
    void errorDeLaBaseSeEscapa() throws SQLException {
        when(statement.executeQuery(anyString()))
                .thenThrow(new SQLException("Error de sintaxis cerca de '" + SCRIPT + "'"));

        String html = servicio.exportarHtml("General", "COMPLETADA");

        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;");
    }
}
