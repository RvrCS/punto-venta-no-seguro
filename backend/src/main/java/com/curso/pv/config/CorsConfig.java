package com.curso.pv.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * CORRECCION BAC-06: CORS con lista blanca de origenes.
 *
 * Antes: allowedOriginPatterns("*") + allowCredentials(true), es decir, cualquier
 * sitio podia llamar a la API con la cookie de sesion de la victima y leer la respuesta.
 *
 * El frontend se sirve por nginx (o el proxy de Vite) en el mismo origen que /api, asi
 * que en uso normal el navegador ni siquiera aplica CORS. La lista solo sirve para
 * clientes legitimos en otro origen; por defecto, el frontend en desarrollo.
 * Se cambia con la propiedad app.cors.origenes (separados por coma).
 */
@Configuration
public class CorsConfig {

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.origenes:http://localhost:5173}") String origenes) {

        CorsConfiguration configuracion = new CorsConfiguration();
        configuracion
                //.setAllowedOriginPatterns(List.of("*"));
                .setAllowedOrigins(Arrays.stream(origenes.split(","))
                .map(String::trim)
                .filter(origen -> !origen.isEmpty())
                .toList());
        configuracion.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuracion.setAllowedHeaders(List.of("Content-Type", "X-XSRF-TOKEN", "X-Requested-With"));
        configuracion.setAllowCredentials(true);
        configuracion.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource fuente = new UrlBasedCorsConfigurationSource();
        fuente.registerCorsConfiguration("/api/**", configuracion);
        return fuente;
    }
}
