# punto-venta-no-seguro
Proyecto de un punto de venta para el curso de cyberseguridad aplicada que tiene todas las vulnerabilidades típicas de una aplicación web. Esta dividido en backend desarrollado con SpringBoot 4.1.0 + Java 21. El frontend con React 19 + Vite 6. La base de datos es MySQL 8.4 y se implementa mediante Docker y Docker compose

# Arquitectura

```
punto-venta-no-seguro/
├─ docker-compose.yml       # mysql + backend + frontend + adminer
├─ .env.example
├─ backend/                 # Spring Boot 4.1.0 + Java 21 (Maven Wrapper)
├─ frontend/                # React 19 + Vite 6
├─ database/                # init.sql (esquema) + seed.sql (datos)
```

## Puesta en marcha

```bash
docker compose up --build
```

| Servicio | URL | Credenciales |
|---|---|---|
| Frontend (HTTPS) | https://localhost:5443 | - |
| Frontend (HTTP, redirige a HTTPS) | http://localhost:5173 | - |
| Backend API (vía proxy de nginx) | https://localhost:5443/api/salud | - |
| Adminer (BD) | http://localhost:8081 | servidor `mysql`, usuario de la app en `.env` (`DB_APP_USER`) |
| MySQL (host) | localhost:3307 | usuario `root` en `.env` (`MYSQL_ROOT_PASSWORD`) |

CORRECCION CRY (5.6, ADR-0011): nginx sirve HTTPS con un certificado
autofirmado (generado en `frontend/Dockerfile`); el navegador va a mostrar
una advertencia de "conexión no privada/no confiable" la primera vez —
es esperable con un certificado autofirmado y no indica que algo falló.
Hay que aceptarla ("Avanzado" → "Continuar a localhost") para usar la app.
El puerto 5173 (HTTP) ya solo redirige a 5443 (HTTPS), no sirve nada en claro.

CORRECCION CTRL-01 (ADR-0007): el backend ya no publica el puerto 8080 al
host. Con `docker compose up`, la única puerta de entrada a la API es el
frontend (nginx hace *proxy* de `/api/` hacia el backend); todas las
pruebas con curl/Postman/PowerShell deben apuntar a
`https://localhost:5443/api/...` (no a `http://localhost:5173/...`, que
ahora solo redirige, ni a `http://localhost:8080/...`). El backend sigue
escuchando en el 8080 solo dentro de la red interna de Docker (`pv-net`).
Como el certificado es autofirmado (5.6), cada cliente necesita decirle
explícitamente que confíe en él para esta prueba: `curl -k`,
`Invoke-RestMethod -SkipCertificateCheck` en PowerShell 7+, o en Postman
desactivar "SSL certificate verification" en Settings.

Usuarios sembrados (VULNERABILIDAD: passwords en texto plano):
- `admin` / `admin` (ADMIN)
- `vendedor` / `vendedor` (VENDEDOR)
- `cajero` / `cajero` (VENDEDOR)
- `admin2` / `123456` (ADMIN)

Para reiniciar la base de datos desde cero hay que borrar el volumen:
```bash
docker compose down -v
```

## Módulos

| Módulo | Endpoints | Qué incluye |
|---|---|---|
| Autenticación | `/api/auth/*` | login, registro, logout, sesión, cookie `PVSESSION` |
| Usuarios | `/api/usuarios/*` | alta, edición, borrado, cambio de contraseña, búsqueda SQLi |
| Productos | `/api/productos/*` | catálogo, categorías, carga de imagen, stock |
| Categorías | `/api/categorias/*` | listado, búsqueda y alta |
| Clientes | `/api/clientes/*` | CRUD y búsqueda |
| Punto de venta | `/api/ventas/*` | carrito en sesión, checkout, anulación, facturas |
| Inventario | `/api/ventas/inventario/*` | entradas, salidas y Kardex |
| Pagos | `/api/pagos/*` | cobro simulado, consulta por tarjeta |
| Reportes | `/api/reportes/*` | resumen, ventas, export HTML/CSV, estructura de la BD |
| Integraciones | `/api/integraciones/*` | consulta y envío de datos a URLs arbitrarias |
| Configuración | `/api/configuracion/*`, `/api/diagnostico` | variables y secretos del sistema |

Los movimientos quedan registrados en la tabla `auditoria` (VULNERABILIDAD: se
guarda en texto plano y se inserta directo desde los servicios, sin control de
acceso).

Frontend: React 19 con rutas para login, registro, dashboard, catálogo, clientes,
punto de venta, pagos, facturas, reportes, usuarios y diagnóstico. Nginx sirve la
build y hace proxy de `/api` al backend, de modo que la sesión viaja por cookie.

## Desarrollo local (fuera de Docker)

```bash
# backend (necesita MySQL escuchando en localhost:3307)
cd backend && ./mvnw spring-boot:run

# frontend
cd frontend && npm install && npm run dev
```

El `.env.example` documenta las variables necesarias. CORRECCION CTRL-03
(ADR-0009): ya no hay secretos escritos en `application.yml`; son
referencias `${VARIABLE}` sin valor por defecto. Para `./mvnw
spring-boot:run` (fuera de Docker, donde `docker-compose.yml` no inyecta
nada) hay que exportarlas antes, por ejemplo:

```bash
set -a; source .env; set +a   # con un .env ya creado a partir de .env.example
cd backend && ./mvnw spring-boot:run
```

Sin estas variables el backend no arranca (falla rápido con un error claro
en vez de usar un secreto de ejemplo).

# Vulnerabilidades típicas que el proyecto tiene:
- No sanitiza los datos en el envío desde el frontend
- No sanitiza los datos en la recepción en el backend
- Broken Access Control
- Permite SQL Injection
- Permite XSS (Cross-Site Scripting)
- No implementa políticas de Seguridad de Contenido como prevención.
- Permite SSRF (Server-Side Request Forgery).
- Expone de datos sensibles.
- No maneja excepciones adecuadamente.
- Expone el Stack Trace a los clientes cuando ocurre una falla.
- No realizar logging seguro.
- No aplica cifrado en reposo.
- No gestiona de forma segura las sesiones.
- Maneja las variables de configuración directamente en código.
- Utiliza el usuario root para conectarse con la bd
- Permite manipular el precio de los productos desde el carrito
- Path traversal en la carga de imágenes de producto
- Contraseñas viajando en la URL

## Actividad para el alumno

El objetivo es que **encuentres, documentes y expliques** las vulnerabilidades por
tu cuenta. La lista de arriba indica *qué tipos* de fallos buscar; dónde se
producen y cómo explotarlos es parte del ejercicio.

Pistas de metodología:

- Revisa el tráfico con las DevTools del navegador y un proxy de interceptación
  (Burp Suite / OWASP ZAP). No todo lo sensible se ve en pantalla: parte de la
  configuración se "cachea" del lado del cliente en distintos almacenes.
- Inspecciona `Application > Local Storage`, `IndexedDB` y `Cookies` en DevTools.
- Observa qué cabeceras viajan en las respuestas (algunas cookies no se pueden
  leer desde JavaScript y solo aparecen interceptando la respuesta HTTP).
- Prueba los endpoints de la API directamente, sin pasar por el frontend.