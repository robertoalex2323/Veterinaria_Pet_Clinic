package com.veterinariapetCcinic.veterinaria_pet_clinic.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Protege los endpoints internos de /api/chatbot/** (resumen, clientes, mascotas, mensajes,
 * historial), que solo debe llamar el microservicio Python, nunca el navegador.
 * <p>
 * El servicio Python debe enviar la cabecera {@value #HEADER} con el mismo valor que
 * {@code app.chatbot.token} (variable de entorno CHATBOT_API_TOKEN). Si el token no está
 * configurado, los endpoints quedan cerrados.
 * <p>
 * {@code /api/chatbot/chat} queda público: es el que usa el widget y no expone datos.
 */
@Component
public class ChatbotServiceTokenFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Chatbot-Token";
    private static final String PREFIJO = "/api/chatbot/";
    private static final String RUTA_PUBLICA = "/api/chatbot/chat";

    private final byte[] tokenEsperado;

    public ChatbotServiceTokenFilter(@Value("${app.chatbot.token:}") String token) {
        this.tokenEsperado = token == null ? new byte[0] : token.trim().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String ruta = request.getRequestURI().substring(request.getContextPath().length());
        return !ruta.startsWith(PREFIJO) || ruta.equals(RUTA_PUBLICA);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String recibido = request.getHeader(HEADER);
        boolean valido = tokenEsperado.length > 0
                && recibido != null
                && MessageDigest.isEqual(tokenEsperado, recibido.trim().getBytes(StandardCharsets.UTF_8));

        if (!valido) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"error\":\"No autorizado.\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
