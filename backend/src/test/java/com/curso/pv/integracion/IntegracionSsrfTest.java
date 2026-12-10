package com.curso.pv.integracion;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SSRF-01, SSRF-02, SSRF-03 con el IntegracionServicio y el ValidadorDeDestino reales.
 *
 * Un HttpServer en 127.0.0.1 hace de "servicio interno" (como adminer o el actuator) y
 * cuenta cuantas peticiones recibe. Lo que importa no es solo que la API responda 400,
 * sino que el servidor interno NO reciba ninguna peticion.
 *
 * ROJO sin la correccion: consultarUrl/enviarPost/verificarHost llegaban al servidor
 * interno, devolvian "DATO-INTERNO" en "contenido" y el error de Java en "error".
 */
class IntegracionSsrfTest {

    private HttpServer interno;
    private final AtomicInteger peticiones = new AtomicInteger();
    private int puerto;

    // Lista blanca con un proveedor; incluye "localhost" y "127.0.0.1" a proposito para
    // probar que, aunque alguien los agregue por error, las demas reglas los frenan.
    // "proveedor.invalid" "resuelve" a una IP publica para pasar el validador, pero el
    // dominio .invalid no existe de verdad, asi que la llamada real falla.
    private final ValidadorDeDestino validador = new ValidadorDeDestino(
            List.of("api.proveedor.com", "localhost", "127.0.0.1", "proveedor.invalid"),
            host -> switch (host) {
                case "proveedor.invalid" -> new InetAddress[] { InetAddress.getByName("203.0.113.10") };
                case "localhost", "127.0.0.1" -> new InetAddress[] { InetAddress.getByName("127.0.0.1") };
                default -> throw new UnknownHostException(host);
            });
    private final IntegracionServicio servicio = new IntegracionServicio(validador);

    @BeforeEach
    void iniciar() throws Exception {
        interno = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        interno.createContext("/", ex -> {
            peticiones.incrementAndGet();
            byte[] b = "DATO-INTERNO".getBytes();
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        interno.start();
        puerto = interno.getAddress().getPort();
    }

    @AfterEach
    void detener() {
        interno.stop(0);
    }

    private void assertBloqueado(Runnable llamada) {
        assertThatThrownBy(llamada::run)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(400));
        assertThat(peticiones.get()).as("peticiones que llegaron al servicio interno").isZero();
    }

    @Test
    @DisplayName("consultarUrl no llega a un servicio interno (http, https a localhost, otro puerto)")
    void consultarUrlNoLlegaAdentro() {
        assertBloqueado(() -> servicio.consultarUrl("http://127.0.0.1:" + puerto + "/secreto"));
        assertBloqueado(() -> servicio.consultarUrl("https://localhost:" + puerto + "/secreto"));
        assertBloqueado(() -> servicio.consultarUrl("https://localhost/secreto"));
        assertBloqueado(() -> servicio.consultarUrl("http://169.254.169.254/latest/meta-data/"));
        assertBloqueado(() -> servicio.consultarUrl("file:///etc/passwd"));
    }

    @Test
    @DisplayName("enviarPost no manda datos a un servicio interno")
    void enviarPostNoLlegaAdentro() {
        assertBloqueado(() -> servicio.enviarPost("http://127.0.0.1:" + puerto + "/", Map.of("a", 1)));
        assertBloqueado(() -> servicio.enviarPost("http://adminer:8080/", Map.of("server", "mysql")));
    }

    @Test
    @DisplayName("verificarHost ya no sirve para escanear puertos")
    void verificarHostNoEscanea() {
        assertBloqueado(() -> servicio.verificarHost("127.0.0.1", puerto));
        assertBloqueado(() -> servicio.verificarHost("localhost", puerto));
        assertBloqueado(() -> servicio.verificarHost("mysql", 3306));
        assertBloqueado(() -> servicio.verificarHost("adminer", 8080));
    }

    @Test
    @DisplayName("Si el proveedor falla, no se devuelve el error de Java ni contenido")
    void errorGenerico() {
        Map<String, Object> respuesta = servicio.consultarUrl("https://proveedor.invalid/estado");

        assertThat(respuesta).containsOnlyKeys("url", "estado", "mensaje");
        assertThat(respuesta.get("estado")).isEqualTo("ERROR");
        assertThat(respuesta.get("mensaje")).isEqualTo("No se pudo contactar al proveedor");
    }

    @Test
    @DisplayName("verificarHost de un proveedor solo dice si esta disponible")
    void verificarHostSoloDisponible() {
        Map<String, Object> respuesta = servicio.verificarHost("proveedor.invalid", 443);

        assertThat(respuesta).containsOnlyKeys("host", "disponible");
        assertThat(respuesta.get("disponible")).isEqualTo(false);
    }
}
