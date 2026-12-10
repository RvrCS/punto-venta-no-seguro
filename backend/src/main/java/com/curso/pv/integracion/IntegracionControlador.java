package com.curso.pv.integracion;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/integraciones")
public class IntegracionControlador {

    private final IntegracionServicio servicio;

    public IntegracionControlador(IntegracionServicio servicio) {
        this.servicio = servicio;
    }

    // CORRECCION SSRF (ADR-0012): la URL la sigue mandando el usuario, pero IntegracionServicio
    // solo la usa si es https a un proveedor de la lista blanca; si no, responde 400
    @PostMapping("/consultar-url")
    public Map<String, Object> consultar(@RequestParam String url) {
        return servicio.consultarUrl(url);
    }

    @PostMapping("/enviar")
    public Map<String, Object> enviar(@RequestParam String url, @RequestBody Map<String, Object> cuerpo) {
        return servicio.enviarPost(url, cuerpo);
    }

    // CORRECCION SSRF-01 (ADR-0012): solo proveedores de la lista blanca en el 443; ya no escanea puertos
    @GetMapping("/verificar-host")
    public Map<String, Object> verificar(@RequestParam String host, @RequestParam(defaultValue = "443") Integer puerto) {
        return servicio.verificarHost(host, puerto);
    }
}