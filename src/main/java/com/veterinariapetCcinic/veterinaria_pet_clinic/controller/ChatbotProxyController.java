package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MlTriajeService;

/**
 * Proxy del widget de chat (chatbot-widget.js) hacia el servicio Python (chatbot_service).
 * El navegador solo habla con Spring, así que el widget funciona aunque el puerto 5000 no sea
 * accesible desde el equipo del usuario (Docker, despliegue en servidor) y sin depender de CORS.
 */
@RestController
@RequestMapping("/api/chatbot")
public class ChatbotProxyController {

    private static final int MAX_LONGITUD_MENSAJE = 1000;

    private final MlTriajeService mlTriajeService;

    public ChatbotProxyController(MlTriajeService mlTriajeService) {
        this.mlTriajeService = mlTriajeService;
    }

    @PostMapping("/chat")
    public ResponseEntity<Map<String, Object>> chat(@RequestBody Map<String, Object> body) {
        String mensaje = texto(body.get("message"));
        if (mensaje.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "El mensaje es obligatorio."));
        }
        if (mensaje.length() > MAX_LONGITUD_MENSAJE) {
            mensaje = mensaje.substring(0, MAX_LONGITUD_MENSAJE);
        }
        try {
            return ResponseEntity.ok(mlTriajeService.chat(mensaje, texto(body.get("session_id"))));
        } catch (MlTriajeService.MlNoDisponibleException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "El asistente virtual no está disponible en este momento."));
        }
    }

    private static String texto(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
