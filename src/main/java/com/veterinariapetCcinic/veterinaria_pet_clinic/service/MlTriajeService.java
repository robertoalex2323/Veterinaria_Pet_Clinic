package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Cliente del microservicio Python (chatbot_service) que expone el modelo de Machine Learning
 * de triaje (Random Forest, modelo_triaje_clinico.pkl).
 *
 * Las llamadas pasan por Spring en lugar de hacerse desde el navegador: así funciona aunque el
 * servicio Python no sea accesible desde el equipo del usuario y no depende de CORS.
 */
@Service
public class MlTriajeService {

    private static final Logger log = LoggerFactory.getLogger(MlTriajeService.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() {};

    private final RestClient client;
    private final String baseUrl;

    public MlTriajeService(@Value("${app.ml.url:http://localhost:5000}") String baseUrl) {
        this.baseUrl = baseUrl;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(25));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    /** Diagnóstico orientativo (modelo ML + IA generativa si está configurada). */
    public Map<String, Object> diagnosticar(String especie, Object edad, Object temperatura, String sintomas) {
        return post("/diagnostico", cuerpo(especie, edad, temperatura, sintomas));
    }

    /** Solo el clasificador de triaje (nivel de prioridad + confianza). */
    public Map<String, Object> predecirTriaje(String especie, Object edad, Object temperatura, String sintomas) {
        return post("/triaje/predecir", cuerpo(especie, edad, temperatura, sintomas));
    }

    /** Métricas de evaluación del modelo (accuracy, matriz de confusión, reporte por clase). */
    public Map<String, Object> metricas() {
        return get("/triaje/metricas");
    }

    public boolean disponible() {
        try {
            client.get().uri("/health").retrieve().toBodilessEntity();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Map<String, Object> cuerpo(String especie, Object edad, Object temperatura, String sintomas) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("especie", especie != null ? especie : "");
        body.put("edad", edad != null ? String.valueOf(edad) : "");
        body.put("temperatura", temperatura != null ? String.valueOf(temperatura) : "");
        body.put("sintomas", sintomas != null ? sintomas : "");
        return body;
    }

    private Map<String, Object> post(String ruta, Map<String, Object> body) {
        try {
            return client.post().uri(ruta).contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().body(MAPA);
        } catch (Exception e) {
            log.warn("Servicio ML no disponible en {}{}: {}", baseUrl, ruta, e.getMessage());
            throw new MlNoDisponibleException(e);
        }
    }

    private Map<String, Object> get(String ruta) {
        try {
            return client.get().uri(ruta).retrieve().body(MAPA);
        } catch (Exception e) {
            log.warn("Servicio ML no disponible en {}{}: {}", baseUrl, ruta, e.getMessage());
            throw new MlNoDisponibleException(e);
        }
    }

    public static class MlNoDisponibleException extends RuntimeException {
        public MlNoDisponibleException(Throwable causa) {
            super("El servicio de Machine Learning no está disponible.", causa);
        }
    }
}
