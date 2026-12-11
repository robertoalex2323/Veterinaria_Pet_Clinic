package com.veterinariapetCcinic.veterinaria_pet_clinic.config;

import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

import com.veterinariapetCcinic.veterinaria_pet_clinic.service.AuditLogService;

/** Deja en la auditoría los inicios de sesión correctos y los intentos fallidos. */
@Component
public class AuditoriaAccesoListener {

    private final AuditLogService auditLogService;

    public AuditoriaAccesoListener(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @EventListener
    public void loginCorrecto(AuthenticationSuccessEvent event) {
        String usuario = event.getAuthentication().getName();
        try {
            auditLogService.registrar("LOGIN", "Sesion", null, usuario, "Inició sesión");
        } catch (RuntimeException ignored) {
            // la auditoría nunca debe impedir el inicio de sesión
        }
    }

    @EventListener
    public void loginFallido(AbstractAuthenticationFailureEvent event) {
        String usuario = event.getAuthentication() != null ? event.getAuthentication().getName() : "desconocido";
        String motivo = event.getException() != null ? event.getException().getClass().getSimpleName() : "";
        try {
            auditLogService.registrar("LOGIN_FALLIDO", "Sesion", null, usuario,
                    "Intento de inicio de sesión fallido" + (motivo.isEmpty() ? "" : " (" + motivo + ")"));
        } catch (RuntimeException ignored) {
            // la auditoría nunca debe impedir el inicio de sesión
        }
    }
}
