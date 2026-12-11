package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DetalleVenta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Producto;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Venta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.MedicamentoRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ProductoRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.PromocionRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.RecetaMedicaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.VentaRepository;

/** Items 16, 17 y 18: cantidades, stock atómico y fin del "stock infinito" de 999. */
/*
 * "null": las firmas de Spring Data están anotadas como @NonNull y los matchers de Mockito
 * (any(), any(Clase.class)) devuelven null por diseño; el análisis de nulos del IDE no aplica aquí.
 */
@SuppressWarnings("null")
@ExtendWith(MockitoExtension.class)
class VentaStockTest {

    @Mock private VentaRepository ventaRepository;
    @Mock private ProductoRepository productoRepository;
    @Mock private MedicamentoRepository medicamentoRepository;
    @Mock private ClienteRepository clienteRepository;
    @Mock private PromocionRepository promocionRepository;
    @Mock private RecetaMedicaRepository recetaMedicaRepository;

    private VentaService ventaService;

    @BeforeEach
    public void setUp() {
        ventaService = new VentaService(ventaRepository, productoRepository, medicamentoRepository,
                clienteRepository, promocionRepository, recetaMedicaRepository);
        Cliente cliente = new Cliente();
        cliente.setId(1L);
        cliente.setNombre("Ana Torres");
        lenient().when(clienteRepository.findByNombre("Ana Torres")).thenReturn(cliente);
        lenient().when(promocionRepository.findPromocionesActivas(any())).thenReturn(List.of());
        lenient().when(ventaRepository.save(any(Venta.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Producto producto(long id, int stock) {
        Producto p = new Producto();
        p.setId(id);
        p.setNombre("Producto " + id);
        p.setPrecio(new BigDecimal("10.00"));
        p.setStock(stock);
        lenient().when(productoRepository.findById(id)).thenReturn(Optional.of(p));
        return p;
    }

    private Venta venta(Object... productoYCantidad) {
        Venta v = new Venta();
        Cliente c = new Cliente();
        c.setNombre("Ana Torres");
        v.setCliente(c);
        List<DetalleVenta> detalles = new ArrayList<>();
        for (int i = 0; i < productoYCantidad.length; i += 2) {
            DetalleVenta d = new DetalleVenta();
            d.setProducto((Producto) productoYCantidad[i]);
            d.setCantidad((Integer) productoYCantidad[i + 1]);
            detalles.add(d);
        }
        v.setDetalles(detalles);
        return v;
    }

    @Test
    void rechazaCantidadNegativaOCeroSinTocarElStock() {
        Producto p = producto(1L, 10);

        assertThatThrownBy(() -> ventaService.procesarVenta(venta(p, -5)))
                .hasMessageContaining("mayor a cero");
        assertThatThrownBy(() -> ventaService.procesarVenta(venta(p, 0)))
                .hasMessageContaining("mayor a cero");

        verify(productoRepository, never()).descontarStockSiAlcanza(anyLong(), anyInt());
        verify(ventaRepository, never()).save(any());
    }

    @Test
    void rechazaCantidadDesproporcionada() {
        Producto p = producto(1L, 5000);
        assertThatThrownBy(() -> ventaService.procesarVenta(venta(p, 1001)))
                .hasMessageContaining("1000");
    }

    @Test
    void siLaBaseNoDescuentaPorqueNoAlcanzaLaVentaFallaConElStockReal() {
        Producto p = producto(1L, 5);            // la entidad en memoria dice 5...
        when(productoRepository.descontarStockSiAlcanza(1L, 3)).thenReturn(0);
        when(productoRepository.stockActual(1L)).thenReturn(2);   // ...pero otra venta dejó 2

        assertThatThrownBy(() -> ventaService.procesarVenta(venta(p, 3)))
                .hasMessageContaining("Stock insuficiente")
                .hasMessageContaining("Disponible: 2");
        verify(ventaRepository, never()).save(any());
    }

    @Test
    void elStockDe999OMasTambienSeDescuenta() {
        Producto p = producto(1L, 1000);
        when(productoRepository.descontarStockSiAlcanza(1L, 4)).thenReturn(1);

        Venta guardada = ventaService.procesarVenta(venta(p, 4));

        verify(productoRepository).descontarStockSiAlcanza(1L, 4);
        assertThat(guardada.getTotal()).isEqualByComparingTo("40.00");
    }

    @Test
    void elMismoProductoEnDosLineasSeDescuentaUnaSolaVezConLaSuma() {
        Producto p = producto(1L, 10);
        when(productoRepository.descontarStockSiAlcanza(1L, 5)).thenReturn(1);

        ventaService.procesarVenta(venta(p, 2, p, 3));

        verify(productoRepository).descontarStockSiAlcanza(1L, 5);
    }
}
