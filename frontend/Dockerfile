# --- Build ---
FROM node:22-alpine AS build

WORKDIR /app

COPY package*.json ./
RUN npm install

COPY . .
RUN npm run build

# --- Servidor estatico ---
FROM nginx:1.27-alpine

# CORRECCION CRY (5.6, ADR-0011): certificado autofirmado para que nginx pueda
# servir HTTPS. Autofirmado porque esto corre en localhost via docker compose,
# sin un dominio real al que una CA (p. ej. Let's Encrypt) pueda emitirle un
# certificado; el navegador va a mostrar la advertencia de "no confiable" la
# primera vez, pero el trafico SI viaja cifrado. Para un dominio real en
# produccion, esto se reemplaza por un certificado de una CA, no por este.
RUN apk add --no-cache openssl \
    && mkdir -p /etc/nginx/certs \
    && openssl req -x509 -nodes -newkey rsa:2048 \
         -keyout /etc/nginx/certs/localhost.key \
         -out /etc/nginx/certs/localhost.crt \
         -days 825 \
         -subj "/CN=localhost" \
         -addext "subjectAltName=DNS:localhost"

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80 443

CMD ["nginx", "-g", "daemon off;"]