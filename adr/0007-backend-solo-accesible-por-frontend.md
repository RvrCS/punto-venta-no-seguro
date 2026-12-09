# ADR-0007: El backend solo es accesible a través del frontend

## Contexto

En `docker-compose.yml`, el servicio `backend` publicaba su puerto con
`ports: - "8080:8080"`. Esto permitía que cualquier cliente con acceso a la
red del host (no solo el navegador que usa el frontend) llamara directamente
a la API en `http://<host>:8080/api/...`, saltándose por completo a nginx.

Esto no es un hallazgo de la Unidad 2 (que trata sobre *qué* puede hacer un
cliente ya autenticado o anónimo dentro de la API), sino un control de
**superficie de red**: reducir el número de puertas de entrada al sistema,
sin importar qué tan bien protegida esté la API detrás de cada una.

En particular, exponer el backend directamente:
- Duplica la superficie de ataque: un atacante tiene dos rutas (`:5173/api/`
  y `:8080/api/`) a auditar y explotar en vez de una.
- Hace que cualquier cabecera o comportamiento que nginx agregue en el futuro
  (CSP, `X-Frame-Options`, rate limiting a nivel de proxy, WAF) sea evitable
  simplemente llamando al puerto 8080 en vez de al 5173.
- No aporta ningún beneficio funcional: el frontend ya hace *proxy* de
  `/api/` hacia `backend:8080` (`frontend/nginx.conf:10-20`), así que el
  puerto 8080 publicado al host es redundante para el funcionamiento normal
  de la aplicación.

## Decisión

Se quita `ports: - "8080:8080"` del servicio `backend` en
`docker-compose.yml`. El backend sigue siendo accesible:
- Desde el servicio `frontend` (nginx), vía la red interna `pv-net`, en
  `http://backend:8080`.
- Desde otros servicios dentro de `pv-net` si fuera necesario (por ejemplo,
  herramientas de diagnóstico que corran como un contenedor más).

Ya **no** es accesible:
- Desde el navegador o cualquier cliente HTTP corriendo directamente en el
  host (o fuera de él), en `http://localhost:8080`.

Toda prueba manual (curl, Postman, PowerShell) que antes apuntaba a
`http://localhost:8080/api/...` debe apuntar ahora a
`http://localhost:5173/api/...` (el puerto publicado del frontend), que
nginx reenvía al backend tal como lo hace el navegador.

## Alternativas consideradas

1. **Dejar el puerto publicado y restringir por CORS/firewall.** Se
   descartó: CORS solo protege peticiones hechas *desde un navegador*: un
   script, `curl` o Postman ignoran CORS por completo, así que seguiría
   siendo trivial llamar a `:8080` directamente. Un firewall a nivel de host
   agrega una pieza de infraestructura adicional que mantener, cuando Docker
   ya ofrece un aislamiento de red nativo y más simple con `networks`.
2. **Publicar el puerto solo en `127.0.0.1:8080` en vez de `0.0.0.0:8080`.**
   Reduce el problema a la máquina local, pero en este proyecto (contenedores
   corriendo en la misma máquina que se usa para desarrollar y probar) eso
   seguiría permitiendo saltarse a nginx desde la misma terminal. No resuelve
   el objetivo de "una sola puerta de entrada".
3. **Quitar el puerto por completo (elegida).** Es la opción más simple y
   la que de verdad garantiza una sola puerta de entrada hacia el sistema.
   El costo es que las pruebas con Postman/curl que se hicieron durante la
   auditoría (todas contra `:8080`) hay que rehacerlas contra `:5173/api/`.

## Consecuencias

- Todas las pruebas manuales documentadas en el reporte de auditoría y en
  los ADR anteriores que usan `http://localhost:8080/...` siguen siendo
  válidas conceptualmente, pero deben ejecutarse contra
  `http://localhost:5173/api/...` para reproducirse con `docker compose up`.
- El desarrollo del backend *fuera* de Docker (`./mvnw spring-boot:run`,
  descrito en el README) no se ve afectado: en ese escenario no existe
  `docker-compose.yml` y el backend sigue escuchando en `localhost:8080`
  directamente, porque ahí no hay un nginx de por medio.
- Las pruebas automatizadas (`@WebMvcTest`/`@SpringBootTest`) tampoco se ven
  afectadas: no dependen de Docker ni de puertos publicados.
- Si en el futuro se necesita depurar el backend directamente sin pasar por
  nginx, se puede publicar el puerto de forma temporal y local con un
  `docker-compose.override.yml` (ignorado por Git) en vez de reintroducirlo
  en el archivo compartido por el equipo.
