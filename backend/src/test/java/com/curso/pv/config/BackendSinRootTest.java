package com.curso.pv.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba del hardening HARD-01: el backend no corre como root en el contenedor.
 *
 * Lee el Dockerfile REAL del backend y revisa la etapa final (la imagen que se
 * ejecuta): debe cambiar a un usuario sin privilegios con USER antes del
 * ENTRYPOINT. Sin instruccion USER, Docker ejecuta el proceso como root.
 *
 * ROJO: con el Dockerfile original (sin USER) -> falla "la imagen final declara USER".
 * Para ver el rojo basta con borrar la linea "USER pv" y correr:
 *     ./mvnw test -Dtest=BackendSinRootTest
 *
 * VERDE: la etapa final crea el usuario pv (uid 10001) y hace USER pv.
 *
 * Comprobacion en vivo:  docker exec pv-backend id  ->  uid=10001(pv)
 */
class BackendSinRootTest {

    private static List<String> etapaFinal;

    @BeforeAll
    static void leerDockerfile() throws Exception {
        // Maven corre las pruebas con backend/ como directorio de trabajo
        List<String> lineas = Files.readAllLines(Path.of("Dockerfile")).stream()
                .map(String::strip)
                .filter(linea -> !linea.isEmpty() && !linea.startsWith("#"))
                .toList();
        int ultimoFrom = 0;
        for (int i = 0; i < lineas.size(); i++) {
            if (instruccion(lineas.get(i)).equals("FROM")) {
                ultimoFrom = i;
            }
        }
        etapaFinal = lineas.subList(ultimoFrom, lineas.size());
    }

    private static String instruccion(String linea) {
        return linea.split("\\s+")[0].toUpperCase(Locale.ROOT);
    }

    private static int indiceDe(String instruccion) {
        for (int i = etapaFinal.size() - 1; i >= 0; i--) {
            if (instruccion(etapaFinal.get(i)).equals(instruccion)) {
                return i;
            }
        }
        return -1;
    }

    @Test
    @DisplayName("La imagen final declara USER")
    void declaraUsuario() {
        // ROJO con el Dockerfile original: no hay USER -> el proceso corre como root
        assertThat(indiceDe("USER")).as("la etapa final debe tener una instruccion USER").isNotNegative();
    }

    @Test
    @DisplayName("El USER no es root (ni uid 0)")
    void usuarioNoEsRoot() {
        int indice = indiceDe("USER");
        assertThat(indice).isNotNegative();
        String usuario = etapaFinal.get(indice).split("\\s+")[1].split(":")[0];
        assertThat(usuario).isNotIn("root", "0");
    }

    @Test
    @DisplayName("USER se aplica antes del ENTRYPOINT")
    void usuarioAntesDelEntrypoint() {
        int usuario = indiceDe("USER");
        int entrypoint = indiceDe("ENTRYPOINT");
        assertThat(entrypoint).isNotNegative();
        assertThat(usuario).as("USER debe ir antes de ENTRYPOINT").isBetween(0, entrypoint);
    }
}
