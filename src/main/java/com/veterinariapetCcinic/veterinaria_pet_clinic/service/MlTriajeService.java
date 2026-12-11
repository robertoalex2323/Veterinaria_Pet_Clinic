package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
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

    /** Campos clínicos que entiende el modelo (los demás que lleguen del navegador se descartan). */
    private static final List<String> CAMPOS_CLINICOS = List.of(
            "especie", "edad", "peso", "temperatura", "frecuenciaCardiaca", "frecuenciaRespiratoria", "sintomas");

    /**
     * Diagnóstico orientativo: nivel de triaje, diagnóstico diferencial (3 sistemas más probables),
     * lectura de signos vitales por especie y, si está configurada, IA generativa.
     */
    public Map<String, Object> diagnosticar(Map<String, Object> datosClinicos) {
        return post("/diagnostico", cuerpo(datosClinicos));
    }

    /** Triaje (prioridad + confianza) usando síntomas, especie y signos vitales. */
    public Map<String, Object> predecirTriaje(Map<String, Object> datosClinicos) {
        return post("/triaje/predecir", cuerpo(datosClinicos));
    }

    /**
     * Recomendador de productos del Vendedor (contenido TF-IDF + filtrado colaborativo sobre ventas).
     * El cuerpo lleva el catálogo, las ventas con su detalle y el perfil de la mascota/cliente.
     */
    public Map<String, Object> recomendar(Map<String, Object> cuerpo) {
        return post("/recomendaciones", cuerpo);
    }

    /**
     * Mensaje del widget de chat (POST /chat del servicio Python). Solo se reenvían el texto y el
     * identificador de sesión; la respuesta (response, intent, session_id...) vuelve tal cual.
     */
    public Map<String, Object> chat(String mensaje, String sessionId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", mensaje);
        body.put("session_id", sessionId != null ? sessionId : "");
        return post("/chat", body);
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

    private Map<String, Object> cuerpo(Map<String, Object> datos) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (String campo : CAMPOS_CLINICOS) {
            Object valor = datos != null ? datos.get(campo) : null;
            body.put(campo, valor != null ? String.valueOf(valor).trim() : "");
        }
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
