import { createContext, useContext, useEffect, useState } from 'react'
import cliente from '../api/client'

const ContextoAuth = createContext(null)

// Solo se recuerda el nombre y los roles para pintar el menu. Ocultar opciones en el
// frontend es comodidad, no seguridad: el backend decide (SecurityConfig + servicios).
const CLAVE_USUARIO = 'pv_usuario'

// /auth/login y /auth/yo responden { username, autoridades }. Se normaliza a la misma
// forma: antes, tras recargar la pagina, "authorities" quedaba vacio y un ADMIN perdia
// su menu aunque el backend si le reconocia el rol.
const aSesion = (data) => ({
  username: data?.username,
  authorities: data?.autoridades ?? [],
})

export function ProveedorAuth({ children }) {
  const [usuario, setUsuario] = useState(() => {
    try {
      return JSON.parse(localStorage.getItem(CLAVE_USUARIO))
    } catch {
      return null
    }
  })
  const [cargando, setCargando] = useState(true)

  useEffect(() => {
    // Esta llamada tambien entrega la cookie XSRF-TOKEN que axios usa en los POST
    cliente
      .get('/auth/yo')
      .then((r) => {
        const sesion = aSesion(r.data)
        setUsuario(sesion)
        localStorage.setItem(CLAVE_USUARIO, JSON.stringify(sesion))
      })
      .catch(() => {
        setUsuario(null)
        localStorage.removeItem(CLAVE_USUARIO)
      })
      .finally(() => setCargando(false))
  }, [])

  const login = async (username, password) => {
    const { data } = await cliente.post('/auth/login', { username, password })
    // Defensa extra: sin username en la respuesta no hay sesion, aunque el codigo sea 200
    if (!data?.username) {
      throw new Error('Credenciales invalidas')
    }
    const sesion = aSesion(data)
    setUsuario(sesion)
    localStorage.setItem(CLAVE_USUARIO, JSON.stringify(sesion))
    return sesion
  }

  const logout = async () => {
    try {
      await cliente.post('/auth/logout')
    } finally {
      setUsuario(null)
      localStorage.removeItem(CLAVE_USUARIO)
    }
  }

  const esAdmin = () => (usuario?.authorities ?? []).some((a) => a.authority === 'ROL_ADMIN')

  return (
    <ContextoAuth.Provider value={{ usuario, cargando, login, logout, esAdmin }}>
      {children}
    </ContextoAuth.Provider>
  )
}

export function useAuth() {
  return useContext(ContextoAuth)
}
