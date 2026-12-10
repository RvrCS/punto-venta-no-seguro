package com.curso.pv.reporte;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reportes")
// CORRECCION BAC-02/BAC-03: todo /api/reportes/** exige ROL_ADMIN (SecurityConfig).
public class ReporteControlador {

    private final ReporteServicio servicio;

    public ReporteControlador(ReporteServicio servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/resumen")
    public Map<String, Object> resumen() {
        return servicio.resumen();
    }

    // VULNERABILIDAD (SQLi): los filtros se concatenan en la consulta nativa
    @GetMapping("/ventas")
    public List<Map<String, Object>> ventas(@RequestParam(defaultValue = "2000-01-01") String desde,
                                            @RequestParam(defaultValue = "2099-12-31") String hasta,
                                            @RequestParam(defaultValue = "COMPLETADA") String estado) {
        return servicio.ventasPorPeriodo(desde, hasta, estado);
    }

    // CORRECCION XSS-02: nombreCliente se escapa aqui (ADR-0002); estado y los datos de la BD,
    // en ReporteServicio.exportarHtml (ADR-0011)
    @GetMapping(value = "/exportar/html", produces = MediaType.TEXT_HTML_VALUE)
    public String exportarHtml(@RequestParam(required = false) String nombreCliente,
                               @RequestParam(defaultValue = "COMPLETADA") String estado) {

        // CORRECCIÓN: Escapar el parámetro para neutralizar etiquetas HTML/JavaScript
        String clienteSeguro = (nombreCliente != null) ? HtmlUtils.htmlEscape(nombreCliente) : "General";

        return servicio.exportarHtml(clienteSeguro, estado);
    }

    @GetMapping(value = "/exportar/csv", produces = "text/csv")
    public String exportarCsv(@RequestParam(defaultValue = "COMPLETADA") String estado) {
        return servicio.exportarCsv(estado);
    }

    // VULNERABILIDAD: expone la estructura de la base de datos
    @GetMapping("/base-datos")
    public List<Map<String, Object>> estructura() {
        return servicio.estructuraBaseDatos();
    }

    @GetMapping("/vendedor/{usuarioId}")
    public Map<String, Object> porVendedor(@PathVariable Long usuarioId) {
        return servicio.ventasPorUsuario(usuarioId);
    }
}