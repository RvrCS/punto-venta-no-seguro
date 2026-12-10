// Pruebas de XSS y CSP del frontend (XSS-01, XSS-04).
// Usan el runner que trae Node (node:test): no requieren dependencias.
// Ejecutar desde frontend/:  npm test
//
// ROJO sin la correccion:
//   - habia 8 dangerouslySetInnerHTML con datos de la API  -> falla "sin HTML crudo"
//   - nginx.conf no mandaba CSP ni cabeceras               -> fallan las de nginx
//   - un target="_blank" no tenia rel="noopener"           -> falla "noopener"
import { test } from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const RAIZ = path.join(path.dirname(fileURLToPath(import.meta.url)), '..')
const leer = (ruta) => fs.readFileSync(path.join(RAIZ, ruta), 'utf8')

function archivosDe(carpeta) {
  return fs.readdirSync(path.join(RAIZ, carpeta), { withFileTypes: true }).flatMap((e) => {
    const ruta = path.join(carpeta, e.name)
    if (e.isDirectory()) return archivosDe(ruta)
    return /\.(jsx?|tsx?)$/.test(e.name) ? [ruta] : []
  })
}

function cspDeNginx() {
  const csp = leer('nginx.conf').match(/add_header\s+Content-Security-Policy\s+"([^"]+)"\s+always;/)
  assert.ok(csp, 'nginx.conf debe mandar Content-Security-Policy con "always"')
  return Object.fromEntries(
    csp[1].split(';').map((d) => d.trim()).filter(Boolean)
      .map((d) => [d.split(/\s+/)[0], d.split(/\s+/).slice(1)]),
  )
}

test('sin HTML crudo: ningun componente inserta HTML con datos (React escapa el texto)', () => {
  const peligrosos = /dangerouslySetInnerHTML|\.innerHTML\s*=|\.outerHTML\s*=|insertAdjacentHTML|document\.write/
  const encontrados = archivosDe('src')
    .flatMap((ruta) => leer(ruta).split('\n').map((linea, i) => ({ ruta, n: i + 1, linea })))
    .filter(({ linea }) => peligrosos.test(linea))
    .map(({ ruta, n }) => `${ruta}:${n}`)
  assert.deepEqual(encontrados, [], `HTML crudo en: ${encontrados.join(', ')}`)
})

// rel="noreferrer" implica noopener segun el estandar HTML, asi que vale cualquiera de los dos
test('noopener: todo enlace target="_blank" lleva rel="noopener" o "noreferrer"', () => {
  const sinNoopener = archivosDe('src').flatMap((ruta) =>
    [...leer(ruta).matchAll(/<a\b[^>]*target="_blank"[^>]*>/g)]
      .filter((m) => !/rel="[^"]*\bno(opener|referrer)\b/.test(m[0]))
      .map((m) => `${ruta}: ${m[0]}`),
  )
  assert.deepEqual(sinNoopener, [])
})

test('CSP de nginx: solo scripts del propio sitio, sin inline ni eval', () => {
  const csp = cspDeNginx()
  assert.deepEqual(csp['script-src'], ["'self'"])
  for (const [directiva, fuentes] of Object.entries(csp)) {
    assert.ok(!fuentes.includes("'unsafe-inline'") || directiva !== 'script-src', 'script-src sin unsafe-inline')
    assert.ok(!fuentes.includes("'unsafe-eval'"), `${directiva} no debe permitir unsafe-eval`)
  }
  assert.deepEqual(csp['object-src'], ["'none'"])
  assert.deepEqual(csp['frame-ancestors'], ["'none'"])
  assert.deepEqual(csp['base-uri'], ["'self'"])
})

test('nginx manda nosniff, X-Frame-Options y Referrer-Policy', () => {
  const nginx = leer('nginx.conf')
  assert.match(nginx, /add_header\s+X-Content-Type-Options\s+"nosniff"\s+always;/)
  assert.match(nginx, /add_header\s+X-Frame-Options\s+"DENY"\s+always;/)
  assert.match(nginx, /add_header\s+Referrer-Policy\s+"no-referrer"\s+always;/)
})

test('index.html no tiene scripts inline (la CSP los bloquearia)', () => {
  const inline = [...leer('index.html').matchAll(/<script\b([^>]*)>/g)].filter((m) => !/\bsrc=/.test(m[1]))
  assert.equal(inline.length, 0)
})
