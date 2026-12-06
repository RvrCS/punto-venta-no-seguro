#!/bin/bash
# CORRECCION HARD-03: usuario de la aplicacion con minimo privilegio.
# Lo ejecuta la imagen de MySQL solo al crear la base (volumen vacio), despues de
# init.sql y seed.sql. Las credenciales vienen del .env (fuera de Git), no del repo.
# El backend solo lee y escribe filas: sin DROP, ALTER, CREATE, GRANT, FILE, etc.

: "${DB_APP_USER:?Falta DB_APP_USER en .env}"
: "${DB_APP_PASSWORD:?Falta DB_APP_PASSWORD en .env}"
: "${MYSQL_DATABASE:?Falta MYSQL_DATABASE}"

mysql --protocol=socket -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS '${DB_APP_USER}'@'%' IDENTIFIED BY '${DB_APP_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE ON \`${MYSQL_DATABASE}\`.* TO '${DB_APP_USER}'@'%';
FLUSH PRIVILEGES;
SQL
