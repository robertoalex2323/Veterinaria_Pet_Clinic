package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Medicamento;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Proveedor;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.MedicamentoRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ProveedorRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.NotificacionService;

/*
 * Guardado del modal de inventario. "Sin proveedor asignado" envía proveedor.id vacío, lo que
 * antes provocaba TransientPropertyValueException.
 * "null": los parámetros de Spring están anotados como @NonNull y el IDE no puede probar
 * que los ids devueltos por save() no son null.
 */
@SuppressWarnings("null")
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "FARMACEUTICO")
class InventarioGuardarTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MedicamentoRepository medicamentoRepository;
    @Autowired private ProveedorRepository proveedorRepository;
    @MockBean private NotificacionService notificacionService;

    @Test
    void guardaMedicamentoNuevoSinProveedor() throws Exception {
        mockMvc.perform(post("/farmaceutico/inventario/guardar").with(csrf())
                        .param("nombre", "Prueba sin proveedor")
                        .param("precio", "10.50")
                        .param("stock", "4")
                        .param("stockMinimo", "2")
                        .param("proveedor.id", ""))
                .andExpect(redirectedUrl("/farmaceutico/inventario"))
                .andExpect(flash().attributeExists("success"));

        Medicamento guardado = medicamentoRepository.findAll().stream()
                .filter(m -> "Prueba sin proveedor".equals(m.getNombre()))
                .findFirst().orElseThrow();
        assertThat(guardado.getProveedor()).isNull();
    }

    @Test
    void editarAsignaProveedorYConservaCamposQueNoEstanEnElModal() throws Exception {
        Proveedor proveedor = new Proveedor();
        proveedor.setNombre("Proveedor de prueba");
        proveedor.setRuc("20999888777");
        proveedor = proveedorRepository.save(proveedor);

        Medicamento med = new Medicamento();
        med.setNombre("Prueba edición");
        med.setPrecio(new BigDecimal("5.00"));
        med.setStock(1);
        med.setStockMinimo(1);
        med.setDescripcion("Descripción clínica");
        med = medicamentoRepository.save(med);

        mockMvc.perform(post("/farmaceutico/inventario/guardar").with(csrf())
                        .param("id", med.getId().toString())
                        .param("nombre", "Prueba edición")
                        .param("precio", "6.00")
                        .param("stock", "8")
                        .param("stockMinimo", "1")
                        .param("proveedor.id", proveedor.getId().toString()))
                .andExpect(redirectedUrl("/farmaceutico/inventario"))
                .andExpect(flash().attributeExists("success"));

        Medicamento actualizado = medicamentoRepository.findById(med.getId()).orElseThrow();
        assertThat(actualizado.getStock()).isEqualTo(8);
        assertThat(actualizado.getProveedor()).isNotNull();
        assertThat(actualizado.getProveedor().getId()).isEqualTo(proveedor.getId());
        assertThat(actualizado.getDescripcion()).isEqualTo("Descripción clínica");
    }
}
