package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CodigoRecuperacionRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.NotificacionService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PasswordResetService;

/*
 * "null": los parámetros de Spring (save, session(...)) están anotados como @NonNull y el análisis
 * de nulos del IDE no puede probar que los campos inicializados en @BeforeEach no son null.
 */
@SuppressWarnings("null")
@SpringBootTest
@AutoConfigureMockMvc
class RecuperarPasswordControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private CodigoRecuperacionRepository codigoRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @MockBean private NotificacionService notificacionService;

    private Usuario usuario;
    private MockHttpSession session;

    @BeforeEach
    public void preparar() {
        codigoRepository.deleteAll();
        usuario = usuarioRepository.findByUsername("prueba_reset").orElseGet(Usuario::new);
        usuario.setUsername("prueba_reset");
        usuario.setNombre("Usuario Prueba");
        usuario.setEmail("prueba.reset@example.com");
        usuario.setRol("RECEPCIONISTA");
        usuario.setActivo(true);
        usuario.setBloqueado(false);
        usuario.setPassword(passwordEncoder.encode("vieja123"));
        usuario.setFechaCreacion(LocalDateTime.now());
        usuario = usuarioRepository.save(usuario);
        session = new MockHttpSession();
    }

    /** Pide el código y devuelve el que se "envió" por correo. */
    private String pedirCodigo(String cuenta) throws Exception {
        mockMvc.perform(post("/recuperar-contrasena").session(session).param("usuario", cuenta))
                .andExpect(redirectedUrl("/recuperar-contrasena/codigo"));
        ArgumentCaptor<String> codigo = ArgumentCaptor.forClass(String.class);
        verify(notificacionService, timeout(3000)).enviarCodigoRecuperacion(
                eq("prueba.reset@example.com"), anyString(), eq("prueba_reset"), codigo.capture(), any(), any());
        return codigo.getValue();
    }

    private static String otroCodigo(String codigo) {
        return codigo.equals("000000") ? "111111" : "000000";
    }

    @Test
    void pantallasPublicasYPasosProtegidos() throws Exception {
        mockMvc.perform(get("/recuperar-contrasena")).andExpect(status().isOk()).andExpect(model().attribute("paso", 1));
        // Sin haber pasado por el paso 1 no se puede entrar al 2 ni al 3
        mockMvc.perform(get("/recuperar-contrasena/codigo")).andExpect(redirectedUrl("/recuperar-contrasena"));
        mockMvc.perform(get("/recuperar-contrasena/nueva")).andExpect(redirectedUrl("/recuperar-contrasena"));
    }

    @Test
    void flujoCompletoConCodigo() throws Exception {
        String codigo = pedirCodigo("PRUEBA.RESET@example.com");
        assertTrue(codigo.matches("\\d{6}"));

        mockMvc.perform(get("/recuperar-contrasena/codigo").session(session)).andExpect(model().attribute("paso", 2));

        // Código incorrecto
        mockMvc.perform(post("/recuperar-contrasena/codigo").session(session).param("codigo", otroCodigo(codigo)))
                .andExpect(model().attribute("error", PasswordResetService.MSG_CODIGO_INVALIDO));
        // Sin verificar no se puede ir al paso 3
        mockMvc.perform(get("/recuperar-contrasena/nueva").session(session))
                .andExpect(redirectedUrl("/recuperar-contrasena/codigo"));

        // Código correcto
        mockMvc.perform(post("/recuperar-contrasena/codigo").session(session).param("codigo", codigo))
                .andExpect(redirectedUrl("/recuperar-contrasena/nueva"));
        mockMvc.perform(get("/recuperar-contrasena/nueva").session(session)).andExpect(model().attribute("paso", 3));

        // Contraseñas distintas
        mockMvc.perform(post("/recuperar-contrasena/nueva").session(session)
                        .param("password", "nueva123").param("confirmacion", "otra123"))
                .andExpect(model().attribute("error", "Las contraseñas no coinciden."));

        mockMvc.perform(post("/recuperar-contrasena/nueva").session(session)
                        .param("password", "nueva123").param("confirmacion", "nueva123"))
                .andExpect(redirectedUrl("/login?reset"));

        Usuario actualizado = usuarioRepository.findByUsername("prueba_reset").orElseThrow();
        assertTrue(passwordEncoder.matches("nueva123", actualizado.getPassword()));
        assertFalse(passwordEncoder.matches("vieja123", actualizado.getPassword()));
        assertNull(session.getAttribute(RecuperarPasswordController.SESION_CODIGO_VERIFICADO));

        // El mismo código no sirve otra vez
        session = new MockHttpSession();
        session.setAttribute(RecuperarPasswordController.SESION_CUENTA, "prueba_reset");
        mockMvc.perform(post("/recuperar-contrasena/codigo").session(session).param("codigo", codigo))
                .andExpect(model().attribute("error", PasswordResetService.MSG_CODIGO_INVALIDO));
    }

    @Test
    void elCodigoSeAnulaTrasCincoIntentosFallidos() throws Exception {
        String codigo = pedirCodigo("prueba_reset");
        for (int i = 0; i < PasswordResetService.MAX_INTENTOS; i++) {
            mockMvc.perform(post("/recuperar-contrasena/codigo").session(session).param("codigo", otroCodigo(codigo)))
                    .andExpect(model().attribute("error", PasswordResetService.MSG_CODIGO_INVALIDO));
        }
        // Ni siquiera el código correcto funciona ya
        mockMvc.perform(post("/recuperar-contrasena/codigo").session(session).param("codigo", codigo))
                .andExpect(model().attribute("error", PasswordResetService.MSG_CODIGO_INVALIDO));
    }

    @Test
    void formatoDeCodigoInvalido() throws Exception {
        pedirCodigo("prueba_reset");
        mockMvc.perform(post("/recuperar-contrasena/codigo").session(session).param("codigo", "12ab"))
                .andExpect(model().attribute("error", "Ingresa los 6 dígitos del código."));
    }

    @Test
    void cuentaInexistenteSigueElMismoCaminoSinEnviarCorreo() throws Exception {
        mockMvc.perform(post("/recuperar-contrasena").session(session).param("usuario", "no_existe"))
                .andExpect(redirectedUrl("/recuperar-contrasena/codigo"));
        mockMvc.perform(post("/recuperar-contrasena/codigo").session(session).param("codigo", "123456"))
                .andExpect(model().attribute("error", PasswordResetService.MSG_CODIGO_INVALIDO));
        verify(notificacionService, after(500).never())
                .enviarCodigoRecuperacion(anyString(), anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void usuarioBloqueadoNoRecibeCodigo() throws Exception {
        usuario.setBloqueado(true);
        usuarioRepository.save(usuario);
        mockMvc.perform(post("/recuperar-contrasena").session(session).param("usuario", "prueba_reset"))
                .andExpect(redirectedUrl("/recuperar-contrasena/codigo"));
        verify(notificacionService, after(500).never())
                .enviarCodigoRecuperacion(anyString(), anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void reenviarAntesDeUnMinutoNoEnviaOtroCorreo() throws Exception {
        pedirCodigo("prueba_reset");
        mockMvc.perform(post("/recuperar-contrasena/reenviar").session(session))
                .andExpect(redirectedUrl("/recuperar-contrasena/codigo"));
        verify(notificacionService, after(800).times(1))
                .enviarCodigoRecuperacion(anyString(), anyString(), anyString(), anyString(), any(), any());
        assertEquals(1, codigoRepository.count());
    }

    @Test
    @WithMockUser(roles = "FARMACEUTICO")
    void editarMedicamentoRedirigeAlModalDelInventario() throws Exception {
        mockMvc.perform(get("/farmaceutico/inventario/editar/5"))
                .andExpect(redirectedUrl("/farmaceutico/inventario?editar=5"));
    }
}
