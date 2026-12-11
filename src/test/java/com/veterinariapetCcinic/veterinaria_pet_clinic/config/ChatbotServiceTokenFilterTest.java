package com.veterinariapetCcinic.veterinaria_pet_clinic.config;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "app.chatbot.token=token-de-prueba")
@AutoConfigureMockMvc
class ChatbotServiceTokenFilterTest {

    private static final String TOKEN = "token-de-prueba";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void endpointsInternosSinTokenDevuelven401() throws Exception {
        mockMvc.perform(get("/api/chatbot/clientes")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/chatbot/mascotas")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/chatbot/resumen")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/chatbot/historial/abc")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/chatbot/historial/abc")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/chatbot/mensajes").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenIncorrectoDevuelve401() throws Exception {
        mockMvc.perform(get("/api/chatbot/clientes").header(ChatbotServiceTokenFilter.HEADER, "otro"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenCorrectoPermiteElAcceso() throws Exception {
        mockMvc.perform(get("/api/chatbot/clientes").header(ChatbotServiceTokenFilter.HEADER, TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/chatbot/historial/abc").header(ChatbotServiceTokenFilter.HEADER, TOKEN))
                .andExpect(status().isOk());
    }

    @Test
    void elChatDelWidgetSigueSiendoPublico() throws Exception {
        int estado = mockMvc.perform(post("/api/chatbot/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\"}"))
                .andReturn().getResponse().getStatus();
        // Puede ser 200 o 503 (si el servicio Python no está levantado), pero nunca 401/403/redirección al login.
        assertNotEquals(401, estado);
        assertNotEquals(403, estado);
        assertNotEquals(302, estado);
    }
}
