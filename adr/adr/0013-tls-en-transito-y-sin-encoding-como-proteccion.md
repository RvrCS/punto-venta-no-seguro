# ADR-0011: TLS en tránsito (BD y frontend) y dejar de usar codificación como protección

## Contexto

Con ADR-0010 (PAN cifrado, CVV eliminado) quedaban todavía dos controles
abiertos en la sección 5 ("Criptografía y cifrado en reposo") de
`adr/CHECKLIST.md`, los dos sin hallazgo propio en el reporte de auditoría
("No reportado") pero sí detectados en el código:

1. **5.5 — Codificación (base64) no usada como protección (x).**
   `frontend/src/pages/Diagnostico.jsx:60` (línea original):
   `document.cookie = \`pv_mail=${btoa(correo)}; path=/; SameSite=Lax\``
   guardaba la contraseña de correo del administrador en una cookie legible
   por JavaScript, "protegida" únicamente con `btoa()`. Base64 no es cifrado:
   es una codificación reversible sin clave, que cualquiera deshace con
   `atob()` desde la consola del navegador. El comentario original incluso lo
   decía ("hay que decodificarlo"), tratando esa reversibilidad trivial como
   si fuera una barrera.
2. **5.6 — TLS hacia la BD y HTTPS (x).** Dos conexiones viajaban en claro:
    - Backend → MySQL: `useSSL=false` tanto en
      `backend/src/main/resources/application.yml` como en el
      `SPRING_DATASOURCE_URL` de `docker-compose.yml`.
    - Navegador → frontend: `frontend/nginx.conf` solo tenía
      `listen 80;`, sin ningún bloque HTTPS.

**Fuera de alcance de este ADR** (son otras familias, no cifrado):

- El resto de lo que cachea `Diagnostico.jsx` (localStorage, IndexedDB) sigue
  ahí a propósito: es la demostración de DATA 4.7 ("nada sensible en
  localStorage/IndexedDB/cookies legibles"), que sigue x y no es lo que pide
  este ADR. Solo se tocó la línea que usaba codificación como si fuera
  protección.
- `config/CorsConfig.java` (`allowedOriginPatterns("*")`, BAC-06) y la
  ausencia de cabeceras de seguridad en nginx (XSS-04) no se tocan aquí.
- Forzar `require_secure_transport=ON` en el servidor MySQL (que rechazaría
  cualquier conexión sin TLS, no solo la del backend) se consideró y se
  descartó por ahora: ver "Alternativas consideradas".

## Decisión

1. **`Diagnostico.jsx`**: se quitó por completo la línea que guardaba
   `correo.password` en la cookie `pv_mail` codificada en base64. No se
   reemplazó por una versión "cifrada" del mismo patrón: si un dato no debe
   ser legible por el cliente, la corrección no es ofuscarlo mejor, es dejar
   de mandarlo. No hay ninguna razón de negocio para que el navegador tenga
   esa contraseña.
2. **Backend → MySQL**: `useSSL=false` se reemplaza por **`sslMode=REQUIRED`**
   en ambos lugares (`application.yml` y `docker-compose.yml`). MySQL 8.4
   genera automáticamente un certificado autofirmado al iniciar si no se le
   da uno propio, así que no hace falta tocar el servicio `mysql` del
   compose: `sslMode=REQUIRED` exige que el canal esté cifrado (si no hay
   TLS disponible, la conexión falla en vez de caer en claro en silencio) sin
   validar ese certificado contra una CA, porque no hay una CA real de por
   medio en este entorno.
3. **Navegador → frontend (HTTPS)**:
    - `frontend/Dockerfile` genera, durante el build de la imagen de nginx,
      un certificado autofirmado (`openssl req -x509 ... -days 825 -subj
     "/CN=localhost"`) en `/etc/nginx/certs/`.
    - `frontend/nginx.conf`: el `server` de `listen 80` ya no sirve nada, solo
      responde `return 301 https://$host$request_uri;`. Un `server` nuevo con
      `listen 443 ssl` sirve la SPA y el proxy `/api/` (las mismas
      `location` de antes, sin cambios ahí), usando ese certificado.
    - `docker-compose.yml`: el servicio `frontend` publica tanto `5173:80`
      (el redirect) como **`5443:443`** (la app real, por HTTPS).
    - `README.md` se actualizó: la URL principal pasa a ser
      `https://localhost:5443`, con la advertencia esperada del navegador por
      ser autofirmado, y una nota para quien pruebe con curl/Postman/PowerShell
      (necesitan decirle al cliente que ignore la validación del certificado:
      `curl -k`, `-SkipCertificateCheck`, etc.).

## Alternativas consideradas

1. **Certificado real vía Let's Encrypt/ACME.** Requiere un dominio público
   resoluble por DNS y un servidor accesible desde internet en el puerto 80;
   nada de eso aplica a un `docker compose up` en `localhost`. Autofirmado es
   lo correcto para este entorno; en un despliegue real a un dominio, el
   certificado lo emitiría una CA de verdad (Let's Encrypt u otra), no este.
2. **`require_secure_transport=ON` en el servicio `mysql` del compose**, para
   que el servidor rechace cualquier conexión sin TLS (no solo la del
   backend, que ya pide TLS por su cuenta con `sslMode=REQUIRED`). Se
   descartó por ahora: Adminer (el contenedor `adminer`, usado durante todo
   el curso para inspeccionar la base) se conecta por TCP sin configurar TLS
   del lado de PHP/mysqli, así que forzarlo a nivel de servidor
   probablemente rompería el inicio de sesión en Adminer sin arreglar
   también su conexión — un problema de otra pieza del stack, no del backend.
   `database/03-usuario-app.sh` no se ve afectado de cualquier forma, porque
   usa `--protocol=socket` (MySQL exime las conexiones por socket Unix de
   esta restricción). Queda documentado como pendiente si se quiere cerrar
   del todo.
3. **Terminar TLS en un balanceador/reverse proxy externo (Traefik, Caddy,
   etc.) en vez de en el propio nginx del frontend.** Es una opción más
   habitual en producción con varios servicios detrás, pero añade un
   contenedor y una pieza de infraestructura nueva para un proyecto que ya
   tiene a nginx sirviendo ese rol; se prefirió extender el nginx existente.
4. **HSTS (`Strict-Transport-Security`) una vez que hay HTTPS real.** Se
   consideró agregarlo junto con este cambio, pero el resto de cabeceras de
   seguridad de nginx (CSP, X-Content-Type-Options, frame-ancestors) ya están
   señaladas como un hallazgo propio y pendiente (XSS-04, control 2.4/2.5);
   agregar solo HSTS por separado habría sido inconsistente. Se deja para
   cuando se corrija esa familia completa.

## Consecuencias

- El backend falla al arrancar si MySQL no puede ofrecer TLS (no debería
  pasar con la imagen `mysql:8.4` tal cual está, que lo soporta out of the
  box); antes, con `useSSL=false`, un MySQL mal configurado simplemente
  conversaba en claro sin que nadie lo notara.
- `https://localhost:5443` es la URL real de la app desde ahora;
  `http://localhost:5173` solo redirige. Cualquier bookmark, script de
  pruebas o colección de Postman apuntando al puerto 5173 con rutas `/api/...`
  sigue funcionando porque nginx redirige con el mismo path, pero quien use
  un cliente que no sigue redirects (o que falla por el certificado
  autofirmado) tiene que actualizar la URL y aceptar/ignorar el certificado.
- El navegador muestra la advertencia de certificado no confiable la primera
  vez que se visita `https://localhost:5443`; es el costo esperado de un
  certificado autofirmado y no indica una falla de la app.
- `Diagnostico.jsx` ya no crea la cookie `pv_mail`; quien revise ese hallazgo
  específico (5.5) ya no lo encuentra, pero el resto de la página (localStorage,
  IndexedDB, actuator) sigue intacto porque son hallazgos de otra familia
  (DATA 4.7, HARD-02) sin tocar.
- Queda pendiente, documentado arriba, si se quiere forzar
  `require_secure_transport=ON` en MySQL a nivel de servidor; requeriría antes
  (o junto con) arreglar la conexión de Adminer.