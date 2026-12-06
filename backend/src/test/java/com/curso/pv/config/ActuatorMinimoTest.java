package com.curso.pv.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.actuate.autoconfigure.endpoint.PropertiesEndpointAccessResolver;
import org.springframework.boot.actuate.autoconfigure.endpoint.expose.EndpointExposure;
import org.springframework.boot.actuate.autoconfigure.endpoint.expose.IncludeExcludeEndpointFilter;
import org.springframework.boot.actuate.endpoint.Access;
import org.springframework.boot.actuate.endpoint.EndpointId;
import org.springframework.boot.actuate.endpoint.web.ExposableWebEndpoint;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba del hardening HARD-02: actuator minimo.
 *
 * Sin MySQL: lee el application.yml REAL y le pregunta a las mismas clases que
 * usa Spring Boot al arrancar (IncludeExcludeEndpointFilter para la exposicion
 * web y PropertiesEndpointAccessResolver para el acceso) que endpoints quedan
 * publicados.
 *
 * ROJO: con la configuracion original
 *     management.endpoints.web.exposure.include: "*"  -> env, heapdump, beans... expuestos
 *     management.endpoint.health.show-details: always -> health revela detalles internos
 *     management.info.env.enabled: true               -> /info vuelca variables
 * Para ver el rojo basta con restaurar esos valores y correr:
 *     ./mvnw test -Dtest=ActuatorMinimoTest
 *
 * VERDE: solo /actuator/health, de solo lectura y sin detalles.
 */
class ActuatorMinimoTest {

    private static StandardEnvironment entorno;

    @BeforeAll
    static void cargarApplicationYmlReal() throws Exception {
        entorno = new StandardEnvironment();
        // El mismo conversor que usa Spring Boot ("none" -> Access.NONE, sin importar mayusculas)
        entorno.setConversionService(new ApplicationConversionService());
        List<PropertySource<?>> fuentes = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));
        fuentes.forEach(fuente -> entorno.getPropertySources().addLast(fuente));
    }

    private static boolean expuestoPorWeb(String endpoint) {
        IncludeExcludeEndpointFilter<ExposableWebEndpoint> filtro = new IncludeExcludeEndpointFilter<>(
                ExposableWebEndpoint.class, entorno, "management.endpoints.web.exposure",
                EndpointExposure.WEB.getDefaultIncludes());
        return filtro.match(EndpointId.of(endpoint));
    }

    private static Access acceso(String endpoint) {
        return new PropertiesEndpointAccessResolver(entorno)
                .accessFor(EndpointId.of(endpoint), Access.UNRESTRICTED);
    }

    @Test
    @DisplayName("/actuator/health sigue publicado (lo usa el monitoreo)")
    void healthSigueDisponible() {
        assertThat(expuestoPorWeb("health")).isTrue();
        assertThat(acceso("health")).isEqualTo(Access.READ_ONLY);
    }

    @ParameterizedTest(name = "/actuator/{0} no se expone por HTTP")
    @ValueSource(strings = {"env", "configprops", "heapdump", "threaddump", "beans",
            "mappings", "loggers", "info", "metrics", "shutdown"})
    void endpointsSensiblesNoSeExponen(String endpoint) {
        // ROJO con include: "*" -> todos estos quedan publicados
        assertThat(expuestoPorWeb(endpoint))
                .as("/actuator/%s no debe estar expuesto por web", endpoint)
                .isFalse();
    }

    @ParameterizedTest(name = "/actuator/{0} esta deshabilitado (acceso NONE)")
    @ValueSource(strings = {"env", "configprops", "heapdump", "beans", "loggers", "shutdown"})
    void endpointsSensiblesSinAcceso(String endpoint) {
        // Defensa en profundidad: aunque alguien amplie la exposicion, siguen apagados.
        // ROJO sin management.endpoints.access.default: none -> UNRESTRICTED
        assertThat(acceso(endpoint)).isEqualTo(Access.NONE);
    }

    @Test
    @DisplayName("health no muestra detalles ni componentes internos")
    void healthSinDetalles() {
        // ROJO con show-details: always -> revela BD, disco, versiones
        assertThat(entorno.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
        assertThat(entorno.getProperty("management.endpoint.health.show-components")).isEqualTo("never");
    }

    @Test
    @DisplayName("info no vuelca variables de entorno")
    void infoSinVariablesDeEntorno() {
        // ROJO con management.info.env.enabled: true
        assertThat(entorno.getProperty("management.info.env.enabled", Boolean.class)).isFalse();
    }
}
