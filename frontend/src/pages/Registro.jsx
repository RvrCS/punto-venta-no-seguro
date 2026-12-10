import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import cliente from '../api/client'


export default function Registro() {
  const navegar = useNavigate()
  const [form, setForm] = useState({
    username: '',
    password: '',
    nombre: '',
    email: '',
    // CORRECCION BAC-04: ya no hay campo de rol; el backend crea siempre un VENDEDOR
    // (RegistroRequest no tiene rol) y solo un ADMIN puede registrar cuentas.
  })
  const [resultado, setResultado] = useState(null)

  const enviar = async (evento) => {
    evento.preventDefault()
    try {
      // VULNERABILIDAD: se envia el objeto tal cual, sin validacion de campos
      const { data } = await cliente.post('/auth/registro', form)
      setResultado(data)
    } catch (e) {
      setResultado(e.response?.data ?? e.message)
    }
  }

  return (
    <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center', fontFamily: 'system-ui, sans-serif' }}>
      <form onSubmit={enviar} style={{ display: 'flex', flexDirection: 'column', gap: 12, width: 340 }}>
        <h1>Crear cuenta</h1>

        <label>
          Usuario
          <input value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value })} />
        </label>

        <label>
          Contrasena
          <input
            type="password"
            value={form.password}
            onChange={(e) => setForm({ ...form, password: e.target.value })}
          />
        </label>

        <label>
          Nombre
          <input value={form.nombre} onChange={(e) => setForm({ ...form, nombre: e.target.value })} />
        </label>

        <label>
          Email
          <input value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
        </label>

        <p style={{ color: '#6b7280', margin: 0 }}>
          Solo un administrador con sesion iniciada puede crear cuentas; siempre se crean como vendedor.
        </p>

        <button type="submit">Registrarme</button>

        {resultado && <pre>{JSON.stringify(resultado, null, 2)}</pre>}

        <button type="button" onClick={() => navegar('/login')}>
          Volver al login
        </button>
      </form>
    </div>
  )
}