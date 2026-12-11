package com.curso.pv.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * CORRECCION CTRL-02 (ADR-0008): limita los intentos de login por IP.
 *
 * Cuenta todas las peticiones a POST /api/auth/login (exitosas o no) dentro
 * de una ventana deslizante por IP. Al superar el umbral responde 429 Too
 * Many Requests sin siquiera invocar al AuthenticationManager, lo que
 * dificulta el fuerza bruta/credential stuffing contra el login.
 *
 * Se registra ANTES del resto de la cadena de autenticacion (ver el bean
 * rateLimitLoginFilter() y el .addFilterBefore(...) en SecurityConfig), asi
 * que una IP bloqueada ni siquiera llega a intentar autenticarse.
 */
public class RateLimitLoginFilter extends OncePerRequestFilter {

    static final int MAX_INTENTOS = 5;
    static final long VENTANA_MS = 60_000; // 1 minuto

    /** Codigo de error que el frontend puede usar para distinguir este caso de otros 4xx. */
    static final String CODIGO_TOO_MANY_ATTEMPTS = "TOO_MANY_ATTEMPTS";

    private final ConcurrentHashMap<String, AtomicReference<Ventana>> intentosPorIp = new ConcurrentHashMap<>();
    private final Clock reloj;

    public RateLimitLoginFilter() {
        this(Clock.systemUTC());
    }

    /** Visible para pruebas: permite inyectar un reloj controlado. */
    RateLimitLoginFilter(Clock reloj) {
        this.reloj = reloj;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if (!esIntentoDeLogin(request)) {
            chain.doFilter(request, response);
            return;
        }

        String ip = clienteIp(request);
        long ahora = reloj.millis();

        AtomicReference<Ventana> casilla = intentosPorIp.computeIfAbsent(ip, k -> new AtomicReference<>());
        Ventana ventana = casilla.updateAndGet(actual ->
                (actual == null || ahora - actual.inicioMs() > VENTANA_MS)
                        ? new Ventana(ahora, 1)
                        : actual.incrementar());

        if (ventana.conteo() > MAX_INTENTOS) {
            long restanteMs = VENTANA_MS - (ahora - ventana.inicioMs());
            responder429(response, Math.max(1, restanteMs / 1000));
            return;
        }

        chain.doFilter(request, response);
    }

    private boolean esIntentoDeLogin(HttpServletRequest request) {
        return "POST".equalsIgnoreCase(request.getMethod())
                && "/api/auth/login".equals(request.getRequestURI());
    }

    private void responder429(HttpServletResponse response, long retryAfterSegundos) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value()); // 429
        response.setHeader("Retry-After", String.valueOf(retryAfterSegundos));
        response.setContentType("application/json");
        response.getWriter().write(
                "{\"codigo\":\"" + CODIGO_TOO_MANY_ATTEMPTS + "\","
                        + "\"error\":\"Demasiados intentos de inicio de sesion. Intenta de nuevo en unos segundos.\"}");
    }

    /**
     * La API publica es responsable de reenviar el IP real del cliente aunque
     * el backend este detras del proxy de nginx (ADR-0007: ya no es alcanzable
     * directamente, nginx es el unico que le habla). nginx.conf ya hace
     * `proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for`.
     */
    private String clienteIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private record Ventana(long inicioMs, int conteo) {
        Ventana incrementar() {
            return new Ventana(inicioMs, conteo + 1);
        }
    }
}