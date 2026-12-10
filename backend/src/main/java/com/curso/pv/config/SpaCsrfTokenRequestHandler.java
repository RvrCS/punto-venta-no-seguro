package com.curso.pv.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import java.util.function.Supplier;

/**
 * CORRECCION BAC-06: manejo del token CSRF para una SPA (patron de la documentacion
 * de Spring Security).
 *
 *  - Al responder, carga el token en cada peticion para que CookieCsrfTokenRepository
 *    siempre emita la cookie XSRF-TOKEN (aun en un GET que termina en 401). Asi el
 *    frontend ya tiene el token antes de su primer POST (el login).
 *  - Al validar, si el token llega en la cabecera X-XSRF-TOKEN (axios copia el valor
 *    crudo de la cookie) se compara tal cual; si llega en un parametro se usa la
 *    version con mascara XOR (proteccion BREACH) de los formularios del servidor.
 */
final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

    private final CsrfTokenRequestHandler plano = new CsrfTokenRequestAttributeHandler();
    private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        this.xor.handle(request, response, csrfToken);
        // Fuerza la carga del token diferido: escribe la cookie XSRF-TOKEN en la respuesta
        csrfToken.get();
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        String cabecera = request.getHeader(csrfToken.getHeaderName());
        return (StringUtils.hasText(cabecera) ? this.plano : this.xor).resolveCsrfTokenValue(request, csrfToken);
    }
}
