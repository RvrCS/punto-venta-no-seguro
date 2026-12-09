# ADR-0009: Ningún secreto en el código ni en el repositorio

## Contexto

La checklist (`adr/CHECKLIST.md`, control 5.4) ya señalaba esta falla sin
corregir, citando tres lugares concretos:

1. `pago/PagoServicio.java:23-24`: `apiKey` y `apiSecret` de la pasarela
   escritos como literales `String` directamente en el `.java`.
2. `backend/src/main/resources/application.yml`: `app.pasarela-api-key`,
   `app.pasarela-secret`, `app.jwt-secret`, `app.smtp-password`, y además un
   usuario `root/root` hardcodeado en `spring.security.user` que no se usa
   (ver más abajo).
3. `docker-compose.yml`: ya corregido en el commit `178c56e` ("Endurece
   permisos del backend y MySQL"), que movió las credenciales de MySQL a
   `.env`; este ADR extiende el mismo patrón a los secretos de aplicación
   que faltaban.

`database/seed.sql:102-111` (tabla `configuracion`: claves de pasarela,
secreto JWT y contraseña de correo insertadas por SQL) **no se toca en este
ADR**. Esos valores son el dato de prueba que demuestra CRY-04 ("secretos en
claro en la tabla configuración"), un hallazgo de la familia de Criptografía
de la Unidad 2, no de esta sección del proyecto final. Tocar esa semilla
cambiaría el escenario de esa vulnerabilidad sin que se nos haya pedido
corregirla todavía.

## Decisión

1. **`PagoServicio`** deja de declarar los campos como literales; los recibe
   por constructor con `@Value("${app.pasarela-api-key}")` /
   `@Value("${app.pasarela-secret}")`. Spring los resuelve en tiempo de
   arranque desde `application.yml`.
2. **`application.yml`** deja de tener el valor en claro: cada propiedad
   pasa a ser una referencia `${VARIABLE_DE_ENTORNO}` **sin valor por
   defecto**. Si la variable no está definida, el arranque del backend falla
   con un error claro en vez de usar silenciosamente un secreto de ejemplo.
   Se quita también el bloque `spring.security.user.name/password: root/root`:
   es un remanente sin efecto, porque `UsuariosDetailsService` +
   `DaoAuthenticationProvider` (ya configurados en `SecurityConfig`) hacen
   que Spring Boot nunca llegue a crear el `InMemoryUserDetailsManager` que
   leería esas propiedades (`UserDetailsServiceAutoConfiguration` se
   desactiva en cuanto existe otro `UserDetailsService`/`AuthenticationProvider`).
3. **`docker-compose.yml`** pasa esas variables al contenedor `backend` desde
   `.env`, con la misma convención `${VAR:?Falta VAR en .env}` que ya se usa
   para las credenciales de MySQL (HARD-03): si falta una, `docker compose
   up` falla inmediatamente con un mensaje explícito, en vez de arrancar con
   un secreto vacío o de ejemplo.
4. **`.env.example`** (el único de los dos que se versiona) deja de tener
   valores que parecen reales (`sk_live_...`, `s3cr3t-pasarela-...`) — que
   además son justo el tipo de patrón que una herramienta como gitleaks
   marcaría como secreto verdadero — y pasa a tener placeholders obviamente
   falsos (`cambiar-por-tu-propia-api-key`). Se agregan las dos variables
   nuevas que no existían: `JWT_SECRET` y `FACTURACION_API_TOKEN`.

## Alternativas consideradas

1. **Vault / AWS Secrets Manager / un gestor de secretos externo.** Es lo
   correcto para un entorno productivo real, pero es una pieza de
   infraestructura adicional fuera de alcance para un proyecto que corre con
   `docker compose` en una sola máquina. Variables de entorno vía `.env`
   (fuera de Git) es el nivel de madurez que pide el proyecto final.
2. **Valores por defecto en `application.yml` como red de seguridad**
   (`${PAGADORA_API_KEY:valor-de-ejemplo}`). Se descartó a propósito: un
   valor por defecto "de ejemplo" es exactamente el patrón que llevó al
   problema original (alguien despliega a producción sin notar que sigue
   usando el secreto del repositorio). Preferimos que falte la variable y
   el arranque truene, no que arranque con un secreto equivocado.
3. **Dejar los literales en `PagoServicio` y solo mover
   `application.yml`.** Se descartó: el objetivo es "ningún secreto en el
   código ni en el repositorio", y el `.java` es código tanto como el
   `.yml`.

## Consecuencias

- Hace falta un `.env` con todas las variables nuevas (`PAGADORA_API_KEY`,
  `PAGADORA_SECRET`, `JWT_SECRET`, `SMTP_USER`, `SMTP_PASSWORD`,
  `FACTURACION_API_TOKEN`) para que `docker compose up` arranque; sin ellas,
  falla rápido y dice cuál falta, en vez de arrancar en un estado a medias.
- El desarrollo del backend fuera de Docker (`./mvnw spring-boot:run`) ahora
  también necesita esas variables exportadas en el entorno (o un
  `application-local.yml`/`--spring.config.additional-location` propio,
  fuera de Git), porque `application.yml` ya no trae valores de respaldo.
- `PagoServicioSecretosTest` prueba que el valor devuelto por
  `configuracionPasarela()` depende de lo que se inyecta por constructor y
  nunca es el literal `sk_live_9f8a7b6c5d4e3f2a1b0c9d8e7f6a5b4c` que vivía en
  el código original.
- `CRY-04` (secretos en `database/seed.sql`) sigue pendiente a propósito; se
  deja documentado en `adr/CHECKLIST.md` para no confundirlo con este
  control ya cerrado.
