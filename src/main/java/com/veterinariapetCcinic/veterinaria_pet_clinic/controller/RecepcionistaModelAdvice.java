package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;

/**
 * Expone el usuario logueado a todas las vistas del recepcionista
 * (lo usa el sidebar/navbar de fragments/sidebar_recepcionista.html).
 */
@ControllerAdvice(assignableTypes = { RecepcionistaController.class, RecepcionistaAgendaController.class })
public class RecepcionistaModelAdvice {

    private final UsuarioRepository usuarioRepository;

    public RecepcionistaModelAdvice(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @ModelAttribute
    public void agregarUsuario(Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth != null ? auth.getName() : "Recepcionista";
        model.addAttribute("nombreUsuario", username);
        usuarioRepository.findByUsername(username)
                .ifPresent(u -> model.addAttribute("nombreUsuarioCompleto", u.getNombre()));
    }
}
