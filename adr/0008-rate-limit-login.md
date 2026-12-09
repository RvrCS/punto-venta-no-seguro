# ADR-0008: Rate limiting en el login

## Contexto

`POST /api/auth/login` (`auth/AuthControlador.java`) es una ruta pública por
diseño (debe serlo para que alguien pueda iniciar sesión) y no tenía ningún
límite de intentos. Un atacante podía automatizar fuerza bruta o credential
stuffing contra cualquier cuenta sin que el servidor opusiera resistencia
más allá de la propia latencia de la petición.

Este control no corresponde a ninguna familia de la Unidad 2 (no es un
problema de control de acceso sobre un recurso, ni de datos expuestos): es
un control de **abuso de la propia superficie de autenticación**, exigido
explícitamente en la sección "Control y secretos" del proyecto final.

## Decisión

Se agrega `RateLimitLoginFilter`
(`backend/src/main/java/com/curso/pv/config/RateLimitLoginFilter.java`), un
`OncePerRequestFilter` que:

- Solo actúa sobre `POST /api/auth/login`; cualquier otra ruta lo atraviesa
  sin costo.
- Cuenta intentos por IP en una ventana deslizante de 60 segundos
  (`MAX_INTENTOS = 5`).
- Al superar el umbral, responde `429 Too Many Requests` con cabecera
  `Retry-After` y un JSON de error, **sin** invocar al
  `AuthenticationManager` (no se gasta tiempo validando credenciales de una
  IP ya bloqueada).
- Se registra en `SecurityConfig` con
  `.addFilterBefore(rateLimitLoginFilter(), BasicAuthenticationFilter.class)`,
  es decir, antes de que la cadena de Spring Security procese la petición.

El contador cuenta **todos** los intentos (exitosos o fallidos), no solo los
fallidos: así un atacante que acierta la contraseña en el intento 6 tampoco
se libra del límite, y mantiene la lógica simple de auditar.

La IP del cliente se toma de `X-Forwarded-For` cuando está presente. Esto es
seguro de confiar porque, tras el ADR-0007, el backend ya no es alcanzable
directamente: nginx es el único que le habla, y es nginx quien agrega esa
cabecera (`frontend/nginx.conf`: `proxy_set_header X-Forwarded-For
$proxy_add_x_forwarded_for`). Si el backend volviera a exponerse
directamente, esta cabecera podría falsificarse y el límite se podría
evadir; por eso el ADR-0007 es un prerrequisito implícito de este control.

## Alternativas consideradas

1. **Bucket4j o una librería de rate limiting dedicada.** Se descartó por
   ahora: agrega una dependencia nueva (y su superficie de mantenimiento)
   para un caso de uso que un filtro de ~80 líneas con un
   `ConcurrentHashMap` resuelve de forma suficiente para un solo pod/instancia
   del backend. Si el proyecto llegara a correr con más de una instancia del
   backend detrás de un balanceador, este enfoque en memoria dejaría de ser
   correcto (cada instancia tendría su propio contador) y habría que migrar
   a un almacén compartido (Redis) con Bucket4j u otra librería equivalente.
2. **Rate limiting a nivel de nginx** (`limit_req_zone`). Es una capa
   adicional razonable y más barata en recursos (rechaza antes de llegar al
   backend), pero no sustituye el control en el backend: alguien con acceso
   directo a `pv-net` (otro contenedor) seguiría pudiendo hacer fuerza bruta
   sin pasar por nginx. Queda como mejora futura, no como reemplazo.
3. **Bloquear la cuenta tras N intentos fallidos** (en vez de la IP). Se
   descartó como único mecanismo: permite que un atacante bloquee la cuenta
   de otro usuario a propósito (denegación de servicio dirigida) con solo
   conocer su username. Limitar por IP no tiene ese problema; combinar
   ambos querda como mejora futura.

## Consecuencias

- Las pruebas de la auditoría original que hacían múltiples logins seguidos
  desde la misma IP (por ejemplo, para probar SES-03/SES-04) pueden toparse
  con el límite si se repiten más de 5 veces en menos de un minuto. Hay que
  esperar la ventana o variar la IP de origen al automatizar pruebas.
- El contador vive en memoria del proceso: se reinicia si el backend se
  reinicia, y no se comparte entre instancias si el backend llegara a
  escalar horizontalmente (ver alternativa 1).
- `RateLimitLoginTest` cubre: los primeros `MAX_INTENTOS` no se bloquean, el
  siguiente en la misma ventana responde 429 con `Retry-After`, otras rutas
  nunca se ven afectadas, y la ventana expira correctamente (prueba unitaria
  con reloj controlado).
