package com.curso.pv.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.HashMap;
import java.util.Map;

// VULNERABILIDAD: devuelve el stack trace completo y la clase de la excepcion al cliente
@RestControllerAdvice
public class ManejadorGlobalDeErrores {

    // @Valid fallo -> 400
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> validacion(MethodArgumentNotValidException excepcion) {
        return ResponseEntity.badRequest().body(Map.of("error", "Datos invalidos"));
    }

    // 403 / 404 / 400 / 409 lanzados a proposito desde los servicios
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> estado(ResponseStatusException excepcion) {
        String razon = excepcion.getReason() != null ? excepcion.getReason() : "Error";
        return ResponseEntity.status(excepcion.getStatusCode()).body(Map.of("error", razon));
    }

    // Login rechazado (contrasena incorrecta o usuario inexistente) -> 401 con un mensaje
    // generico. Antes caia en el manejador de abajo y salia como 200: el frontend lo
    // tomaba como sesion iniciada aunque el backend hubiera rechazado la contrasena.
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Map<String, Object>> autenticacion(AuthenticationException excepcion) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Credenciales invalidas"));
    }

    @ExceptionHandler(Exception.class)
    public Map<String, Object> manejar(Exception excepcion) {
        StringWriter buffer = new StringWriter();
        excepcion.printStackTrace(new PrintWriter(buffer));

        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("error", excepcion.getClass().getName());
        respuesta.put("mensaje", excepcion.getMessage());
        respuesta.put("stackTrace", buffer.toString());
        respuesta.put("causa", excepcion.getCause() != null ? excepcion.getCause().toString() : null);
        return respuesta;
    }
}