package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Item 14: los precios de venta incluyen IGV, igual que los cobros de recepción. */
class VentaTotalesTest {

    private Venta ventaDe(String precio, int cantidad) {
        DetalleVenta d = new DetalleVenta();
        d.setPrecioUnitario(new BigDecimal(precio));
        d.setCantidad(cantidad);
        Venta v = new Venta();
        List<DetalleVenta> detalles = new ArrayList<>();
        detalles.add(d);
        v.setDetalles(detalles);
        return v;
    }

    @Test
    void elTotalEsElPrecioDeCatalogoYSeDesglosaElIgv() {
        Venta v = ventaDe("50.00", 2);
        assertEquals(new BigDecimal("100.00"), v.getTotal());
        assertEquals(new BigDecimal("84.75"), v.getSubtotal());
        assertEquals(new BigDecimal("15.25"), v.getIgv());
    }

    @Test
    void elDescuentoSeRestaDelPrecioFinalYLaBaseCuadra() {
        Venta v = ventaDe("50.00", 2);
        v.setDescuentoAplicado(new BigDecimal("10.00"));
        v.recalcularTotales();
        assertEquals(new BigDecimal("90.00"), v.getTotal());
        assertEquals(v.getTotal(), v.getSubtotal().add(v.getIgv()));
        assertEquals(new BigDecimal("100.00"), v.getImporteBruto());
    }

    @Test
    void elDescuentoNuncaDejaElTotalNegativo() {
        Venta v = ventaDe("20.00", 1);
        v.setDescuentoAplicado(new BigDecimal("999.00"));
        v.recalcularTotales();
        assertEquals(new BigDecimal("0.00"), v.getTotal());
    }
}
