package com.curso.pv.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba del hardening HARD-03: el backend no usa el usuario root de MySQL.
 *
 * Revisa los archivos REALES que deciden con que usuario se conecta el backend
 * y que permisos tiene:
 *   - backend/src/main/resources/application.yml  (datasource)
 *   - docker-compose.yml                           (variables del backend y de mysql)
 *   - database/init.sql y database/03-usuario-app.sh (GRANT del usuario de la app)
 *
 * ROJO: con la configuracion original
 *     application.yml   username: root / password: root123
 *     docker-compose    SPRING_DATASOURCE_USERNAME: root, MYSQL_USER: app
 *     init.sql          GRANT ALL PRIVILEGES ON punto_venta.* TO 'app'
 * Para ver el rojo basta con restaurar cualquiera de esos valores y correr:
 *     ./mvnw test -Dtest=BaseDeDatosSinRootTest
 *
 * VERDE: el backend usa pv_app (desde .env) con solo SELECT, INSERT, UPDATE, DELETE.
 *
 * Comprobacion en vivo (DROP denegado):
 *     docker exec pv-mysql sh -c 'mysql -u"$DB_APP_USER" -p"$DB_APP_PASSWORD" punto_venta -e "DROP TABLE auditoria"'
 */
class BaseDeDatosSinRootTest {

    /** Lo unico que necesita el backend: leer y escribir filas. */
    private static final List<String> PRIVILEGIOS_PERMITIDOS = List.of("SELECT", "INSERT", "UPDATE", "DELETE");

    private static final Path RAIZ = Path.of("..");

    private static StandardEnvironment applicationYml;
    private static Map<String, Object> compose;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void cargarConfiguracion() throws Exception {
        applicationYml = new StandardEnvironment();
        List<PropertySource<?>> fuentes = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));
        fuentes.forEach(fuente -> applicationYml.getPropertySources().addLast(fuente));

        compose = new Yaml().load(Files.readString(RAIZ.resolve("docker-compose.yml")));
    }

    /** Valor crudo del yml, sin resolver ${...} (no queremos depender del entorno). */
    private static String crudo(String propiedad) {
        for (PropertySource<?> fuente : applicationYml.getPropertySources()) {
            Object valor = fuente.getProperty(propiedad);
            if (valor != null) {
                return valor.toString();
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> entornoDelServicio(String servicio) {
        Map<String, Object> servicios = (Map<String, Object>) compose.get("services");
        Map<String, Object> definicion = (Map<String, Object>) servicios.get(servicio);
        return (Map<String, Object>) definicion.get("environment");
    }

    @Test
    @DisplayName("application.yml no trae usuario ni contrasena de la BD en el codigo")
    void datasourceSinCredencialesEnElCodigo() {
        // ROJO con username: root / password: root123
        assertThat(crudo("spring.datasource.username")).startsWith("${").doesNotContainIgnoringCase("root");
        assertThat(crudo("spring.datasource.password")).startsWith("${");
    }

    @Test
    @DisplayName("docker-compose: el backend se conecta con el usuario de la app, no con root")
    void backendNoUsaRoot() {
        Map<String, Object> backend = entornoDelServicio("backend");
        // ROJO con SPRING_DATASOURCE_USERNAME: root
        assertThat(String.valueOf(backend.get("SPRING_DATASOURCE_USERNAME")))
                .contains("${DB_APP_USER")
                .doesNotContainIgnoringCase("root");
        assertThat(String.valueOf(backend.get("SPRING_DATASOURCE_PASSWORD"))).startsWith("${");
    }

    @Test
    @DisplayName("docker-compose: no usa MYSQL_USER (la imagen le daria ALL PRIVILEGES)")
    void sinMysqlUser() {
        // ROJO con MYSQL_USER: app -> la imagen oficial hace GRANT ALL sobre la base
        assertThat(entornoDelServicio("mysql")).doesNotContainKeys("MYSQL_USER", "MYSQL_PASSWORD");
    }

    @Test
    @DisplayName("docker-compose: sin contrasenas escritas en el archivo")
    void composeSinContrasenas() throws Exception {
        String texto = Files.readString(RAIZ.resolve("docker-compose.yml"));
        assertThat(texto).doesNotContain("root123", "app123");
        assertThat(String.valueOf(entornoDelServicio("mysql").get("MYSQL_ROOT_PASSWORD"))).startsWith("${");
    }

    @Test
    @DisplayName("Ningun script de la BD concede ALL PRIVILEGES")
    void sinAllPrivileges() throws Exception {
        // ROJO con el init.sql original: GRANT ALL PRIVILEGES ON punto_venta.* TO 'app'
        for (String archivo : List.of("database/init.sql", "database/seed.sql", "database/03-usuario-app.sh")) {
            String texto = sinComentarios(Files.readString(RAIZ.resolve(archivo)));
            assertThat(texto).as(archivo).doesNotContainIgnoringCase("ALL PRIVILEGES");
        }
    }

    @Test
    @DisplayName("El usuario de la app solo tiene SELECT, INSERT, UPDATE, DELETE sobre su base")
    void usuarioDeLaAppConMinimoPrivilegio() throws Exception {
        String script = sinComentarios(Files.readString(RAIZ.resolve("database/03-usuario-app.sh")));
        Matcher grant = Pattern.compile("GRANT\\s+(.+?)\\s+ON\\s+(\\S+)\\s+TO", Pattern.CASE_INSENSITIVE)
                .matcher(script);

        assertThat(grant.find()).as("03-usuario-app.sh debe tener un GRANT").isTrue();
        List<String> privilegios = Arrays.stream(grant.group(1).split(","))
                .map(p -> p.strip().toUpperCase(Locale.ROOT))
                .toList();
        assertThat(privilegios).containsExactlyInAnyOrderElementsOf(PRIVILEGIOS_PERMITIDOS);
        // Solo sobre la base de la app, nunca sobre todo el servidor (*.*)
        assertThat(grant.group(2)).doesNotStartWith("*.");
        assertThat(grant.find()).as("no debe haber un segundo GRANT").isFalse();
    }

    private static String sinComentarios(String texto) {
        return texto.lines()
                .filter(linea -> !linea.strip().startsWith("#") && !linea.strip().startsWith("--"))
                .reduce("", (a, b) -> a + "\n" + b);
    }
}
