package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;

/** DNI / CE del cliente: obligatorio al registrar, único y no modificable. */
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "recepcion", roles = "RECEPCIONISTA")
class ClienteDocumentoTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ClienteRepository clienteRepository;

    @BeforeEach
    void limpiar() {
        clienteRepository.findAll().stream()
                .filter(c -> c.getTelefono() != null && c.getTelefono().startsWith("90000"))
                .forEach(clienteRepository::delete);
    }

    private Cliente crear(String telefono, String tipo, String numero) {
        Cliente c = new Cliente();
        c.setNombre("Cliente " + telefono);
        c.setTelefono(telefono);
        c.setDocumentoTipo(tipo);
        c.setDocumentoNumero(numero);
        c.setFechaRegistro(LocalDateTime.now());
        return clienteRepository.save(c);
    }

    @Test
    void registrarExigeUnDocumentoValido() throws Exception {
        mockMvc.perform(post("/recepcionista/clientes/guardar")
                        .param("nombre", "Ana Pérez").param("telefono", "900000001")
                        .param("documentoTipo", "DNI").param("documentoNumero", ""))
                .andExpect(model().attribute("error", "Ingrese el número de documento (DNI o carné de extranjería)."));

        mockMvc.perform(post("/recepcionista/clientes/guardar")
                        .param("nombre", "Ana Pérez").param("telefono", "900000001")
                        .param("documentoTipo", "DNI").param("documentoNumero", "1234"))
                .andExpect(model().attribute("error", "El DNI debe tener exactamente 8 dígitos."));

        mockMvc.perform(post("/recepcionista/clientes/guardar")
                        .param("nombre", "Ana Pérez").param("telefono", "900000001")
                        .param("documentoTipo", "DNI").param("documentoNumero", " 4455 6677 "))
                .andExpect(redirectedUrl("/recepcionista/clientes"));

        Cliente guardado = clienteRepository.findByTelefono("900000001").orElseThrow();
        assertEquals("DNI", guardado.getDocumentoTipo());
        assertEquals("44556677", guardado.getDocumentoNumero());
    }

    @Test
    void elDocumentoNoSePuedeRepetir() throws Exception {
        crear("900000002", "CE", "AB1234567");
        mockMvc.perform(post("/recepcionista/clientes/guardar")
                        .param("nombre", "Otra Persona").param("telefono", "900000003")
                        .param("documentoTipo", "CE").param("documentoNumero", "ab1234567"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("documentoBloqueado", false));
        assertTrue(clienteRepository.findByTelefono("900000003").isEmpty());

        mockMvc.perform(get("/recepcionista/clientes/verificar-documento").param("numero", "AB1234567"))
                .andExpect(jsonPath("$.existe").value(true))
                .andExpect(jsonPath("$.nombre").value("Cliente 900000002"));
    }

    @Test
    void alEditarNoSePuedeCambiarElDocumento() throws Exception {
        Cliente c = crear("900000004", "DNI", "11223344");

        mockMvc.perform(get("/recepcionista/clientes/editar/" + c.getId()))
                .andExpect(model().attribute("documentoBloqueado", true));

        // Intento de cambiarlo (p. ej. manipulando el formulario): se rechaza
        mockMvc.perform(post("/recepcionista/clientes/actualizar/" + c.getId())
                        .param("nombre", "Nombre Cambiado").param("telefono", "900000004")
                        .param("documentoTipo", "DNI").param("documentoNumero", "99999999"))
                .andExpect(model().attribute("error", "El documento de identidad no se puede modificar una vez registrado."))
                .andExpect(model().attribute("documentoBloqueado", true));

        // El resto de datos sí se actualiza, y el documento sigue igual
        mockMvc.perform(post("/recepcionista/clientes/actualizar/" + c.getId())
                        .param("nombre", "Nombre Cambiado").param("telefono", "900000004")
                        .param("documentoTipo", "DNI").param("documentoNumero", "11223344"))
                .andExpect(redirectedUrl("/recepcionista/clientes"));

        Cliente actualizado = clienteRepository.findById(c.getId()).orElseThrow();
        assertEquals("Nombre Cambiado", actualizado.getNombre());
        assertEquals("11223344", actualizado.getDocumentoNumero());
    }

    @Test
    void clienteAntiguoSinDocumentoLoCompletaUnaSolaVez() throws Exception {
        Cliente c = crear("900000005", null, null);

        mockMvc.perform(get("/recepcionista/clientes/editar/" + c.getId()))
                .andExpect(model().attribute("documentoBloqueado", false));

        mockMvc.perform(post("/recepcionista/clientes/actualizar/" + c.getId())
                        .param("nombre", c.getNombre()).param("telefono", "900000005")
                        .param("documentoTipo", "CE").param("documentoNumero", "001234567"))
                .andExpect(redirectedUrl("/recepcionista/clientes"));

        Cliente actualizado = clienteRepository.findById(c.getId()).orElseThrow();
        assertEquals("CE", actualizado.getDocumentoTipo());
        assertEquals("001234567", actualizado.getDocumentoNumero());

        mockMvc.perform(get("/recepcionista/clientes/editar/" + c.getId()))
                .andExpect(model().attribute("documentoBloqueado", true));
    }

    @Test
    void laListaBuscaPorDocumento() throws Exception {
        crear("900000006", "DNI", "55667788");
        mockMvc.perform(get("/recepcionista/clientes").param("buscar", "5566"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("clientes",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasProperty("documentoNumero",
                                org.hamcrest.Matchers.is("55667788")))));
    }
}
