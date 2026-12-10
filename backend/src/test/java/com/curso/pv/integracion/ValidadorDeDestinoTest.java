package com.curso.pv.integracion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SSRF-01, SSRF-02, SSRF-03: reglas de ValidadorDeDestino, sin red ni Spring.
 *
 * El DNS es falso (mapa de abajo) para poder probar un host de la lista blanca que
 * resuelve a una IP interna, que es lo que haria un DNS manipulado.
 *
 * ROJO sin la correccion: el servicio original no tenia ninguna validacion; todas
 * estas URL llegaban al cliente HTTP.
 */
class ValidadorDeDestinoTest {

    private static final Map<String, String> DNS = Map.of(
            "api.proveedor.com", "93.184.216.34",          // publica: permitida
            "api.facturacion.com", "2606:2800:220:1::1",   // publica IPv6: permitida
            "interno.proveedor.com", "10.0.0.5",           // en la lista, pero apunta a la red interna
            "metadatos.proveedor.com", "169.254.169.254",
            "local.proveedor.com", "127.0.0.1",
            "cgnat.proveedor.com", "100.64.0.1",
            "ula.proveedor.com", "fd00::1",
            "mapeada.proveedor.com", "::ffff:192.168.1.10");

    private final ValidadorDeDestino validador = new ValidadorDeDestino(
            List.of("api.proveedor.com", " API.Facturacion.com ", "interno.proveedor.com",
                    "metadatos.proveedor.com", "local.proveedor.com", "cgnat.proveedor.com",
                    "ula.proveedor.com", "mapeada.proveedor.com", "no-resuelve.proveedor.com",
                    "169.254.169.254", ""),
            host -> {
                // Una IP literal "resuelve" a si misma; un nombre, segun el mapa
                String ip = host.matches("[0-9.]+|.*:.*") ? host : DNS.get(host);
                if (ip == null) {
                    throw new UnknownHostException(host);
                }
                return new InetAddress[] { InetAddress.getByName(ip) };
            });

    private void assertRechazada(String url) {
        assertThatThrownBy(() -> validador.validar(url))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400")
                // El motivo exacto no se le dice al cliente (no es un oraculo)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getReason())
                        .isEqualTo(ValidadorDeDestino.MENSAJE));
    }

    @ParameterizedTest(name = "rechaza {0}")
    @DisplayName("Rechaza los destinos del reporte y los trucos conocidos")
    @ValueSource(strings = {
            // Los ejemplos del reporte de auditoria
            "http://169.254.169.254/latest/meta-data/",
            "http://localhost:8080/api/configuracion",
            "http://adminer:8080/",
            "http://mysql:3306/",
            // Esquemas que no son https
            "file:///etc/passwd",
            "gopher://api.proveedor.com/_x",
            "jar:https://api.proveedor.com/x.jar!/",
            "http://api.proveedor.com/estado",
            "ftp://api.proveedor.com/",
            // Host permitido, pero con otro puerto o con credenciales
            "https://api.proveedor.com:8080/",
            "https://api.proveedor.com:22/",
            "https://usuario:clave@api.proveedor.com/",
            "https://api.proveedor.com@169.254.169.254/",
            // Hosts que se parecen al permitido
            "https://api.proveedor.com.atacante.com/",
            "https://atacante.com/?r=https://api.proveedor.com/",
            "https://xapi.proveedor.com/",
            // IP literales e IP escritas de otra forma
            "https://127.0.0.1/",
            "https://[::1]/",
            "https://2130706433/",
            "https://0x7f000001/",
            "https://169.254.169.254/",
            // Basura
            "no es una url",
            "https:///sin-host",
            "https://",
    })
    void rechazaDestinosNoPermitidos(String url) {
        assertRechazada(url);
    }

    @ParameterizedTest(name = "rechaza {0}")
    @DisplayName("Rechaza un host de la lista blanca si resuelve a una IP interna o no resuelve")
    @ValueSource(strings = {
            "https://interno.proveedor.com/",
            "https://metadatos.proveedor.com/latest/meta-data/",
            "https://local.proveedor.com/",
            "https://cgnat.proveedor.com/",
            "https://ula.proveedor.com/",
            "https://mapeada.proveedor.com/",
            "https://no-resuelve.proveedor.com/",
    })
    void rechazaHostPermitidoQueApuntaAdentro(String url) {
        assertRechazada(url);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("Rechaza una URL vacia o nula")
    void rechazaVacia(String url) {
        assertRechazada(url);
    }

    @ParameterizedTest(name = "permite {0}")
    @DisplayName("Permite https a los proveedores de la lista")
    @CsvSource({
            "https://api.proveedor.com/estado,         api.proveedor.com",
            "https://api.proveedor.com:443/estado?x=1, api.proveedor.com",
            "HTTPS://API.PROVEEDOR.COM/estado,         API.PROVEEDOR.COM",
            "https://api.proveedor.com./estado,        api.proveedor.com.",
            "https://api.facturacion.com/cfdi,         api.facturacion.com",
    })
    void permiteProveedores(String url, String host) {
        assertThat(validador.validar(url).getHost()).isEqualTo(host);
    }

    @Test
    @DisplayName("Clasifica bien las IP internas y publicas")
    void clasificaIps() throws Exception {
        for (String interna : List.of("127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.0.1",
                "169.254.169.254", "0.0.0.0", "100.64.0.1", "100.127.255.255", "198.18.0.1", "240.0.0.1",
                "255.255.255.255", "224.0.0.1", "::1", "::", "fe80::1", "fc00::1", "fd12:3456::1",
                "::ffff:10.0.0.1", "::127.0.0.1", "64:ff9b::a9fe:a9fe")) {
            assertThat(ValidadorDeDestino.esIpInterna(InetAddress.getByName(interna))).as(interna).isTrue();
        }
        for (String publica : List.of("8.8.8.8", "93.184.216.34", "172.32.0.1", "100.128.0.1",
                "2606:2800:220:1::1", "64:ff9b::808:808")) {
            assertThat(ValidadorDeDestino.esIpInterna(InetAddress.getByName(publica))).as(publica).isFalse();
        }
    }
}
