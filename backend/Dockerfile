# --- Imagen de build ---
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

# Cache de dependencias
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

# --- Imagen de ejecucion ---
FROM eclipse-temurin:21-jre

WORKDIR /app

# CORRECCION HARD-01: el proceso corre con un usuario sin privilegios, no como root.
# Si alguien explota el backend, no obtiene root dentro del contenedor.
RUN groupadd --system --gid 10001 pv \
    && useradd --system --uid 10001 --gid pv --no-create-home --shell /usr/sbin/nologin pv \
    && mkdir -p /app/logs /app/uploads \
    && chown -R pv:pv /app/logs /app/uploads

# El jar queda de root y solo lectura para pv: el proceso no puede modificar su propio codigo.
COPY --from=build /app/target/punto-venta-backend.jar app.jar

USER pv

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]