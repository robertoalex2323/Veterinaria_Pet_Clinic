package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.veterinariapetCcinic.veterinaria_pet_clinic.service.AnaliticaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MlTriajeService;

/**
 * Panel "Analítica e IA" del administrador: monitor del modelo de triaje
 * (métricas que publica chatbot_service en /triaje/metricas) y pronóstico /
 * anomalías de demanda de citas e ingresos.
 * Protegido por /admin/** en SecurityConfig.
 */
@Controller
@RequestMapping("/admin")
public class AdminAnaliticaController {

    private final MlTriajeService mlTriajeService;
    private final AnaliticaService analiticaService;

    public AdminAnaliticaController(MlTriajeService mlTriajeService, AnaliticaService analiticaService) {
        this.mlTriajeService = mlTriajeService;
        this.analiticaService = analiticaService;
    }

    @GetMapping("/analitica")
    public String analitica() {
        return "admin/analitica";
    }

    @GetMapping("/api/ml/metricas")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> metricasModelo() {
        try {
            return ResponseEntity.ok(mlTriajeService.metricas());
        } catch (MlTriajeService.MlNoDisponibleException e) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("error", "El servicio de Machine Learning no está disponible o aún no tiene métricas "
                    + "(ejecuta train_model.py en chatbot_service).");
            error.put("url", mlTriajeService.getBaseUrl());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
        }
    }

    @GetMapping("/api/analitica/demanda")
    @ResponseBody
    public Map<String, Object> demanda(@RequestParam(defaultValue = "90") int dias) {
        return analiticaService.demandaEIngresos(dias);
    }
}
