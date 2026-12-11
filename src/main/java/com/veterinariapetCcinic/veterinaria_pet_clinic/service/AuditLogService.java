package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.AuditLog;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.AuditLogRepository;

@Service
public class AuditLogService {

    private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);
    private static final int DETALLE_MAX = 1000;

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    public void registrar(String accion, String entidad, Long entidadId, String usuario, String detalle) {
        AuditLog registro = new AuditLog();
        registro.setAccion(accion);
        registro.setEntidad(entidad);
        registro.setEntidadId(entidadId);
        registro.setUsuario(usuario != null && !usuario.isBlank() ? usuario : "sistema");
        registro.setDetalle(detalle != null && detalle.length() > DETALLE_MAX ? detalle.substring(0, DETALLE_MAX) : detalle);
        auditLogRepository.save(registro);
    }

    /**
     * Registra una acción hecha por el usuario que tiene la sesión iniciada (o "sistema" si no hay sesión,
     * por ejemplo en tareas programadas). Se usa desde los servicios de los demás módulos.
     * Va en su propia transacción y nunca lanza excepción: un fallo de auditoría no debe
     * impedir la operación principal.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarActual(String accion, String entidad, Long entidadId, String detalle) {
        try {
            registrar(accion, entidad, entidadId, usuarioActual(), detalle);
        } catch (RuntimeException e) {
            log.warn("No se pudo registrar la auditoría ({} {} #{}): {}", accion, entidad, entidadId, e.getMessage());
        }
    }

    public static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return "sistema";
        }
        return auth.getName();
    }

    public List<AuditLog> recientes() {
        return auditLogRepository.findTop10ByOrderByFechaHoraDesc();
    }

    public List<AuditLog> listarTodos() {
        return auditLogRepository.findAllByOrderByFechaHoraDesc();
    }
}
