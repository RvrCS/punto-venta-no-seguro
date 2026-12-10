package com.curso.pv.integracion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * CORRECCION SSRF-01, SSRF-02, SSRF-03 (ADR-0012): decide si el backend puede hacer
 * una peticion a la URL que manda el usuario. Solo pasa si se cumple todo:
 *
 *   1. Esquema https (nada de http, file://, gopher://, jar:...).
 *   2. Sin usuario/contrasena en la URL y en el puerto 443.
 *   3. El host esta, tal cual, en la lista blanca app.integraciones.hosts-permitidos.
 *   4. Todas las IP a las que resuelve ese host son publicas: ni loopback, ni red
 *      privada, ni link-local (169.254.169.254, metadatos de la nube), ni las demas
 *      de esIpInterna(). Asi una entrada de la lista que apunte (por error o por un
 *      DNS manipulado) a la red interna tambien se rechaza.
 *
 * Si algo falla responde 400 con un mensaje generico: el motivo exacto solo va al log,
 * para no darle al atacante un oraculo de que hosts o IPs existen por dentro.
 */
@Component
public class ValidadorDeDestino {

    private static final Logger log = LoggerFactory.getLogger(ValidadorDeDestino.class);

    static final String MENSAJE = "Destino no permitido";

    /** Resuelve un nombre a sus IP. Las pruebas lo sustituyen para no depender del DNS. */
    @FunctionalInterface
    interface Resolutor {
        InetAddress[] resolver(String host) throws UnknownHostException;
    }

    private final Set<String> hostsPermitidos;
    private final Resolutor resolutor;

    @Autowired
    public ValidadorDeDestino(@Value("${app.integraciones.hosts-permitidos:}") List<String> hostsPermitidos) {
        this(hostsPermitidos, InetAddress::getAllByName);
    }

    ValidadorDeDestino(Collection<String> hostsPermitidos, Resolutor resolutor) {
        this.hostsPermitidos = hostsPermitidos.stream()
                .map(ValidadorDeDestino::normalizar)
                .filter(host -> !host.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.resolutor = resolutor;
    }

    /** Devuelve la URI ya validada o lanza 400. Usa la URI devuelta, no el texto original. */
    public URI validar(String url) {
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException | NullPointerException error) {
            throw rechazo("URL mal formada");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw rechazo("esquema no permitido: " + uri.getScheme());
        }
        if (uri.getRawUserInfo() != null) {
            throw rechazo("la URL trae usuario o contrasena");
        }
        if (uri.getPort() != -1 && uri.getPort() != 443) {
            throw rechazo("puerto no permitido: " + uri.getPort());
        }
        String host = normalizar(uri.getHost());
        if (!hostsPermitidos.contains(host)) {
            throw rechazo("host fuera de la lista blanca: " + host);
        }
        InetAddress[] ips;
        try {
            ips = resolutor.resolver(host);
        } catch (UnknownHostException error) {
            throw rechazo("el host no resuelve: " + host);
        }
        for (InetAddress ip : ips) {
            if (esIpInterna(ip)) {
                throw rechazo(host + " resuelve a una IP interna: " + ip.getHostAddress());
            }
        }
        return uri;
    }

    /** true si la IP no es de Internet publico. */
    static boolean esIpInterna(InetAddress ip) {
        if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                || ip.isSiteLocalAddress() || ip.isMulticastAddress()) {
            return true; // 0.0.0.0, 127/8, ::1, 169.254/16, fe80::/10, 10/8, 172.16/12, 192.168/16, fec0::/10, multicast
        }
        byte[] b = ip.getAddress();
        if (b.length == 4) {
            int a = b[0] & 0xff;
            int s = b[1] & 0xff;
            return a == 0                                      // 0.0.0.0/8
                    || (a == 100 && s >= 64 && s <= 127)       // 100.64.0.0/10 (NAT de operador)
                    || (a == 192 && s == 0 && (b[2] & 0xff) == 0) // 192.0.0.0/24
                    || (a == 198 && (s == 18 || s == 19))      // 198.18.0.0/15 (pruebas de red)
                    || a >= 240;                               // 240.0.0.0/4 y 255.255.255.255
        }
        if ((b[0] & 0xfe) == 0xfc) {
            return true; // fc00::/7 (direcciones locales unicas de IPv6)
        }
        // IPv4 escondida dentro de IPv6: ::a.b.c.d, ::ffff:a.b.c.d y 64:ff9b::a.b.c.d (NAT64)
        boolean compatible = todosCero(b, 0, 10) && ((b[10] == 0 && b[11] == 0) || (b[10] == (byte) 0xff && b[11] == (byte) 0xff));
        boolean nat64 = b[0] == 0 && b[1] == 0x64 && b[2] == (byte) 0xff && b[3] == (byte) 0x9b && todosCero(b, 4, 12);
        if (compatible || nat64) {
            try {
                return esIpInterna(InetAddress.getByAddress(Arrays.copyOfRange(b, 12, 16)));
            } catch (UnknownHostException imposible) {
                return true;
            }
        }
        return false;
    }

    private static boolean todosCero(byte[] b, int desde, int hasta) {
        for (int i = desde; i < hasta; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return true;
    }

    private static String normalizar(String host) {
        if (host == null) {
            return "";
        }
        String limpio = host.trim().toLowerCase(Locale.ROOT);
        return limpio.endsWith(".") ? limpio.substring(0, limpio.length() - 1) : limpio;
    }

    private static ResponseStatusException rechazo(String motivo) {
        // Se quitan saltos de linea para que la URL del usuario no pueda falsificar lineas del log
        log.warn("Integracion rechazada: {}", motivo.replaceAll("[\\r\\n]", "_"));
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, MENSAJE);
    }
}
