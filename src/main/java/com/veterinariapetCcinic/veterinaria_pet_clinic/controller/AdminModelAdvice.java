package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;

/**
 * Expone el usuario logueado a todas las vistas del administrador
 * (lo usan el sidebar y la barra superior de fragments/sildebar_admin.html).
 */
@ControllerAdvice(assignableTypes = { AdminController.class, AdminAnaliticaController.class })
public class AdminModelAdvice {

    private final UsuarioRepository usuarioRepository;

    public AdminModelAdvice(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @ModelAttribute
    public void agregarUsuario(Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth != null ? auth.getName() : "Administrador";
        model.addAttribute("nombreUsuario", username);
        usuarioRepository.findByUsername(username).ifPresent(u -> {
            model.addAttribute("nombreUsuarioCompleto", u.getNombre());
            if (u.getFotoUrl() != null && !u.getFotoUrl().isBlank()) {
                model.addAttribute("fotoUsuario", u.getFotoUrl());
            }
        });
    }
}
