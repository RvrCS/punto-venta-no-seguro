package com.curso.pv.integracion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RequestCallback;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

import java.util.HashMap;
import java.util.Map;

@Service
public class IntegracionServicio {

    private static final Logger log = LoggerFactory.getLogger(IntegracionServicio.class);

    // SSRF-04: limites del cliente HTTP
    private static final int MAX_BYTES = 100_000;

    private final RestTemplate cliente = crearCliente();

    // CORRECCION SSRF-01/02/03 (ADR-0012): ninguna URL del usuario llega al cliente sin pasar por aqui
    private final ValidadorDeDestino validador;

    public IntegracionServicio(ValidadorDeDestino validador) {
        this.validador = validador;
    }

    private static RestTemplate crearCliente() {
        HttpClient http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(3));
        return new RestTemplate(fabrica);
    }

    // CORRECCION SSRF-01/02 (ADR-0012): de la respuesta solo se conserva el codigo HTTP y
    // cuantos bytes llegaron (como maximo MAX_BYTES); el contenido no sale del servidor
    private record Resultado(int codigoHttp, int longitud) { }

    private Resultado ejecutar(URI destino, HttpMethod metodo, RequestCallback peticion) {
        return cliente.execute(destino, metodo, peticion, resp -> {
            try (InputStream in = resp.getBody()) {
                return new Resultado(resp.getStatusCode().value(), in.readNBytes(MAX_BYTES).length);
            }
        });
    }

    /**
     * CORRECCION SSRF-01/02 (ADR-0012). Antes el backend pedia cualquier URL (localhost,
     * mysql, adminer, 169.254.169.254, file://) y devolvia el contenido y el error crudo.
     * Ahora:
     *   - la URL pasa por ValidadorDeDestino (https, puerto 443, lista blanca, IP publica);
     *   - se devuelve solo si respondio, el codigo HTTP y cuantos bytes llegaron.
     */
    public Map<String, Object> consultarUrl(String url) {
        URI destino = validador.validar(url); // 400 si no es un proveedor permitido
        log.info("Consultando proveedor {}", destino.getHost());
        return llamar(destino, HttpMethod.GET, null);
    }

    /**
     * CORRECCION SSRF-03 (ADR-0012): mismo filtro que consultarUrl. El cuerpo solo puede
     * ir a un proveedor de la lista blanca, y la respuesta tampoco se devuelve. Ademas,
     * ahora la respuesta tambien se lee con el limite de MAX_BYTES (antes no lo tenia).
     */
    public Map<String, Object> enviarPost(String url, Map<String, Object> cuerpo) {
        URI destino = validador.validar(url);
        log.info("POST a proveedor {}", destino.getHost());
        return llamar(destino, HttpMethod.POST, cliente.httpEntityCallback(cuerpo));
    }

    /**
     * CORRECCION SSRF-01 (ADR-0012): ya no sirve para escanear puertos. Solo acepta
     * proveedores de la lista blanca en el 443 y responde si estan disponibles, sin el
     * error de Java (que distinguia "puerto cerrado" de "host inexistente").
     */
    public Map<String, Object> verificarHost(String host, Integer puerto) {
        URI destino = validador.validar("https://" + host + ":" + puerto + "/");
        Map<String, Object> resultado = llamar(destino, HttpMethod.GET, null);

        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("host", destino.getHost());
        respuesta.put("disponible", "OK".equals(resultado.get("estado")));
        return respuesta;
    }

    private Map<String, Object> llamar(URI destino, HttpMethod metodo, RequestCallback peticion) {
        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("url", destino.toString());
        try {
            Resultado resultado = ejecutar(destino, metodo, peticion);
            respuesta.put("estado", "OK");
            respuesta.put("codigoHttp", resultado.codigoHttp());
            respuesta.put("longitud", resultado.longitud());
        } catch (Exception error) {
            // El detalle (host inexistente, conexion rechazada, timeout...) solo va al log
            log.warn("Fallo la llamada a {}: {}", destino.getHost(), error.toString());
            respuesta.put("estado", "ERROR");
            respuesta.put("mensaje", "No se pudo contactar al proveedor");
        }
        return respuesta;
    }
}