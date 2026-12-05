package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MlTriajeService;

/**
 * Puente entre el panel veterinario y el modelo de Machine Learning de triaje (chatbot_service).
 * Lo usan diagnostico.js (Diagnóstico IA) y el modal de triaje de Pacientes.
 */
@RestController
@RequestMapping("/veterinaria/api/ml")
public class VeterinariaMlController {

    private final MlTriajeService mlTriajeService;

    public VeterinariaMlController(MlTriajeService mlTriajeService) {
        this.mlTriajeService = mlTriajeService;
    }

    @PostMapping("/diagnostico")
    public ResponseEntity<Map<String, Object>> diagnostico(@RequestBody Map<String, Object> body) {
        String sintomas = texto(body.get("sintomas"));
        if (sintomas.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Los síntomas son obligatorios."));
        }
        try {
            return ResponseEntity.ok(mlTriajeService.diagnosticar(texto(body.get("especie")), body.get("edad"),
                    body.get("temperatura"), sintomas));
        } catch (MlTriajeService.MlNoDisponibleException e) {
            return noDisponible();
        }
    }

    @PostMapping("/triaje")
    public ResponseEntity<Map<String, Object>> triaje(@RequestBody Map<String, Object> body) {
        String sintomas = texto(body.get("sintomas"));
        if (sintomas.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Describe el motivo o los síntomas para la sugerencia."));
        }
        try {
            return ResponseEntity.ok(mlTriajeService.predecirTriaje(texto(body.get("especie")), body.get("edad"),
                    body.get("temperatura"), sintomas));
        } catch (MlTriajeService.MlNoDisponibleException e) {
            return noDisponible();
        }
    }

    @GetMapping("/metricas")
    public ResponseEntity<Map<String, Object>> metricas() {
        try {
            return ResponseEntity.ok(mlTriajeService.metricas());
        } catch (MlTriajeService.MlNoDisponibleException e) {
            return noDisponible();
        }
    }

    private ResponseEntity<Map<String, Object>> noDisponible() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "error", "El servicio de Machine Learning no está disponible. Ejecuta \"py -3 app.py\" en la carpeta chatbot_service.",
                "url", mlTriajeService.getBaseUrl()));
    }

    private static String texto(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
