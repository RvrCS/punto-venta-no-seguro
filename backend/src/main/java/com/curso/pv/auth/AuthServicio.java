package com.curso.pv.auth;

import com.curso.pv.log.ServicioAuditoria;
import com.curso.pv.usuario.Usuario;
import com.curso.pv.usuario.UsuarioConsultasInseguras;
import com.curso.pv.usuario.UsuarioDTO;
import com.curso.pv.usuario.UsuarioRepositorio;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Service
public class AuthServicio {

    private final UsuarioRepositorio usuarios;
    private final UsuarioConsultasInseguras consultas;
    private final ServicioAuditoria auditoria;
    private final PasswordEncoder passwordEncoder;

    public AuthServicio(UsuarioRepositorio usuarios,
                        UsuarioConsultasInseguras consultas,
                        ServicioAuditoria auditoria,
                        PasswordEncoder passwordEncoder) {
        this.usuarios = usuarios;
        this.consultas = consultas;
        this.auditoria = auditoria;
        this.passwordEncoder = passwordEncoder;
    }

    // Mass Assignment: RegistroRequest no tiene "rol", siempre se crea VENDEDOR.
    @Transactional
    public Map<String, Object> registrar(RegistroRequest datos, HttpServletRequest request) {
        Map<String, Object> respuesta = new HashMap<>();

        // VULNERABILIDAD (SQLi): fuera del alcance de este fix
        Usuario existente = consultas.porUsername(datos.username());
        if (existente != null) {
            respuesta.put("error", "El usuario ya existe");
            return respuesta;
        }

        Usuario usuario = new Usuario();
        usuario.setUsername(datos.username());
        // CORRECCION CRY-03: se hashea antes de guardar
        usuario.setPassword(passwordEncoder.encode(datos.password()));
        usuario.setNombre(datos.nombre() != null && !datos.nombre().isBlank() ? datos.nombre() : datos.username());
        usuario.setEmail(datos.email());
        usuario.setRol("VENDEDOR");   // el rol nunca viene del cliente
        usuario.setActivo(true);

        Usuario guardado = usuarios.save(usuario);

        // CORRECCION DATA-03: la auditoria no lleva la contrasena
        Map<String, Object> detalleAuditoria = new HashMap<>();
        detalleAuditoria.put("username", guardado.getUsername());
        detalleAuditoria.put("email", guardado.getEmail());
        auditoria.registrar(guardado.getId(), guardado.getUsername(), "REGISTRO", "USUARIO",
                guardado.getId(), detalleAuditoria, request);

        respuesta.put("mensaje", "Usuario registrado");
        // CORRECCION DATA-03: se devuelve el DTO, nunca la entidad con el hash
        respuesta.put("usuario", UsuarioDTO.desde(guardado));
        return respuesta;
    }
}