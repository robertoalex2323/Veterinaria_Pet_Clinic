package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cita;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Pago;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.SerieComprobante;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Tarifa;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CitaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.PagoRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.SerieComprobanteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.TarifaRepository;

/*
 * "null": las firmas de Spring Data están anotadas como @NonNull y los matchers de Mockito
 * (any(), any(Clase.class)) devuelven null por diseño; el análisis de nulos del IDE no aplica aquí.
 */
@SuppressWarnings("null")
@ExtendWith(MockitoExtension.class)
class PagoServiceTest {

    @Mock private PagoRepository pagoRepository;
    @Mock private CitaRepository citaRepository;
    @Mock private ClienteRepository clienteRepository;
    @Mock private TarifaRepository tarifaRepository;
    @Mock private SerieComprobanteRepository serieRepository;
    @Mock private AuditLogService auditLogService;

    private PagoService pagoService;
    private Cliente cliente;
    private Tarifa consulta;
    private SerieComprobante serieBoleta;

    @BeforeEach
    public void setUp() {
        pagoService = new PagoService(pagoRepository, citaRepository, clienteRepository, tarifaRepository,
                serieRepository, auditLogService);

        cliente = new Cliente();
        cliente.setId(1L);
        cliente.setNombre("Ana Torres");

        consulta = new Tarifa("Consulta general", null, new BigDecimal("50.00"));
        consulta.setId(10L);

        serieBoleta = new SerieComprobante("B001", 41L);

        lenient().when(clienteRepository.findById(1L)).thenReturn(Optional.of(cliente));
        lenient().when(tarifaRepository.findById(10L)).thenReturn(Optional.of(consulta));
        lenient().when(serieRepository.bloquear("B001")).thenReturn(Optional.of(serieBoleta));
        lenient().when(pagoRepository.saveAndFlush(any(Pago.class))).thenAnswer(inv -> {
            Pago p = inv.getArgument(0);
            p.setId(99L);
            return p;
        });
    }

    private PagoService.SolicitudPago solicitud(Long citaId, String monto, String observaciones) {
        return new PagoService.SolicitudPago(1L, citaId, 10L, monto == null ? null : new BigDecimal(monto), "Efectivo",
                null, null, null, null, "BOLETA", null, null, null, observaciones);
    }

    // ---------------- Item 5: monto ----------------

    @Test
    void rechazaMontoCeroNegativoConMuchosDecimalesOExcesivo() {
        assertThatThrownBy(() -> PagoService.validarMonto(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PagoService.validarMonto(BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PagoService.validarMonto(new BigDecimal("-10"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PagoService.validarMonto(new BigDecimal("10.005"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PagoService.validarMonto(new BigDecimal("50000.01"))).isInstanceOf(IllegalArgumentException.class);
        assertEquals(new BigDecimal("10.50"), PagoService.validarMonto(new BigDecimal("10.5")));
    }

    @Test
    void noGuardaPagoConMontoNegativo() {
        assertThatThrownBy(() -> pagoService.registrar(solicitud(null, "-50", null))).isInstanceOf(IllegalArgumentException.class);
        verify(pagoRepository, never()).saveAndFlush(any());
    }

    // ---------------- Item 6: correlativo ----------------

    @Test
    void generaCorrelativoDeLaSerieBloqueada() {
        Pago pago = pagoService.registrar(solicitud(null, "50.00", null));

        assertEquals("B001-00000042", pago.getComprobante());
        assertEquals(42L, serieBoleta.getUltimoNumero());
        assertEquals(Pago.PAGADO, pago.getEstado());
        assertEquals("Consulta general", pago.getConcepto());
    }

    // ---------------- Item 7 y 12: cita ----------------

    @Test
    void noCobraDosVecesLaMismaCita() {
        Cita cita = citaDe(cliente);
        when(citaRepository.bloquearPorId(5L)).thenReturn(Optional.of(cita));
        when(pagoRepository.existsPagoPagadoPorCita(5L)).thenReturn(true);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> pagoService.registrar(solicitud(5L, "50.00", null)));
        assertTrue(e.getMessage().contains("ya fue pagada"));
        verify(pagoRepository, never()).saveAndFlush(any());
    }

    @Test
    void rechazaClienteDistintoAlDuenioDeLaCita() {
        Cliente otro = new Cliente();
        otro.setId(2L);
        otro.setNombre("Luis Ramos");
        when(citaRepository.bloquearPorId(5L)).thenReturn(Optional.of(citaDe(otro)));

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> pagoService.registrar(solicitud(5L, "50.00", null)));
        assertTrue(e.getMessage().contains("Luis Ramos"));
    }

    @Test
    void cobraUnaCitaCuyoPagoAnteriorFueAnulado() {
        Cita cita = citaDe(cliente);
        when(citaRepository.bloquearPorId(5L)).thenReturn(Optional.of(cita));
        when(pagoRepository.existsPagoPagadoPorCita(5L)).thenReturn(false);

        Pago pago = pagoService.registrar(solicitud(5L, "50.00", null));
        assertEquals(cita, pago.getCita());
    }

    // ---------------- Item 13: tarifario ----------------

    @Test
    void exigeMotivoSiElMontoDifiereDeLaTarifa() {
        assertThatThrownBy(() -> pagoService.registrar(solicitud(null, "40.00", null))).isInstanceOf(IllegalArgumentException.class);

        Pago pago = pagoService.registrar(solicitud(null, "40.00", "Descuento campaña de vacunación"));
        assertTrue(pago.isAjusteManual());
        assertEquals(new BigDecimal("50.00"), pago.getPrecioTarifa());
    }

    // ---------------- Item 10: estados ----------------

    @Test
    void anularExigeMotivoYEsDefinitivo() {
        Pago pago = new Pago();
        pago.setId(7L);
        pago.setEstado(Pago.PAGADO);
        when(pagoRepository.findById(7L)).thenReturn(Optional.of(pago));
        when(pagoRepository.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> pagoService.cambiarEstado(7L, "ANULADO", "", "recep")).isInstanceOf(IllegalArgumentException.class);

        pagoService.cambiarEstado(7L, "ANULADO", "Cobro duplicado", "recep");
        assertEquals(Pago.ANULADO, pago.getEstado());
        assertEquals("recep", pago.getAnuladoPor());
        assertNotNull(pago.getFechaAnulacion());

        assertThatThrownBy(() -> pagoService.cambiarEstado(7L, "PAGADO", null, "recep")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pagoService.cambiarEstado(7L, "REGALADO", null, "recep")).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------- Item 14: IGV incluido ----------------

    @Test
    void desglosaIgvIncluidoYCuadraConElTotal() {
        Pago pago = new Pago();
        pago.setMonto(new BigDecimal("100.00"));
        assertEquals(new BigDecimal("84.75"), pago.getBaseImponible());
        assertEquals(new BigDecimal("15.25"), pago.getIgv());
        assertEquals(pago.getMonto(), pago.getBaseImponible().add(pago.getIgv()));
    }

    // ---------------- Item 15: SUNAT ----------------

    @Test
    void validaRucConDigitoVerificador() {
        assertTrue(PagoService.esRucValido("20131312955"));
        assertTrue(PagoService.esRucValido("10467793549"));
        assertFalse(PagoService.esRucValido("20131312956"));
        assertFalse(PagoService.esRucValido("30131312955"));
        assertFalse(PagoService.esRucValido("2013131295"));
    }

    @Test
    void boletaDesde700ExigeDocumentoYFacturaExigeRucYRazonSocial() {
        BigDecimal alto = new BigDecimal("700.00");
        BigDecimal bajo = new BigDecimal("50.00");

        assertThatThrownBy(() -> PagoService.validarDocumento("BOLETA", "DNI", "", null, alto)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PagoService.validarDocumento("BOLETA", "DNI", "1234567", null, bajo)).isInstanceOf(IllegalArgumentException.class);
        assertEquals("DNI", PagoService.validarDocumento("BOLETA", "DNI", "12345678", null, alto)[0]);
        assertEquals(null, PagoService.validarDocumento("BOLETA", null, null, null, bajo)[1]);

        assertThatThrownBy(() -> PagoService.validarDocumento("FACTURA", null, "20131312955", "", bajo)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PagoService.validarDocumento("FACTURA", null, "20131312956", "SUNAT", bajo)).isInstanceOf(IllegalArgumentException.class);
        String[] factura = PagoService.validarDocumento("FACTURA", null, "20131312955", "Empresa SAC", bajo);
        assertEquals("RUC", factura[0]);
        assertEquals("Empresa SAC", factura[2]);
    }

    private Cita citaDe(Cliente duenio) {
        Mascota mascota = new Mascota();
        mascota.setNombre("Firulais");
        mascota.setCliente(duenio);
        Cita cita = new Cita();
        cita.setId(5L);
        cita.setEstado("ATENDIDA");
        cita.setMascota(mascota);
        return cita;
    }
    // ---------------- Documento del cliente en la boleta ----------------

    private PagoService.SolicitudPago boletaConDocumento(String tipo, String numero) {
        return new PagoService.SolicitudPago(1L, null, 10L, new BigDecimal("50.00"), "Efectivo",
                null, null, null, null, "BOLETA", tipo, numero, null, null);
    }

    @Test
    void laBoletaUsaElDocumentoRegistradoDelClienteAunqueSeEnvieOtro() {
        cliente.setDocumentoTipo("DNI");
        cliente.setDocumentoNumero("44556677");

        Pago pago = pagoService.registrar(boletaConDocumento("DNI", "11112222"));

        assertEquals("DNI", pago.getDocumentoTipo());
        assertEquals("44556677", pago.getDocumentoNumero());
        assertEquals("44556677", cliente.getDocumentoNumero(), "el documento del cliente no cambia");
        verify(clienteRepository, never()).save(any(Cliente.class));
    }

    @Test
    void clienteSinDocumentoQuedaRegistradoConElDeLaBoleta() {
        Pago pago = pagoService.registrar(boletaConDocumento("CE", "ab1234567"));

        assertEquals("CE", pago.getDocumentoTipo());
        assertEquals("AB1234567", pago.getDocumentoNumero());
        assertEquals("CE", cliente.getDocumentoTipo());
        assertEquals("AB1234567", cliente.getDocumentoNumero());
        verify(clienteRepository).save(cliente);
    }

    @Test
    void noPermiteBoletaConDocumentoDeOtroCliente() {
        Cliente otro = new Cliente();
        otro.setId(2L);
        otro.setNombre("Luis Rojas");
        when(clienteRepository.findByDocumentoNumero("12345678")).thenReturn(Optional.of(otro));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> pagoService.registrar(boletaConDocumento("DNI", "12345678")));
        assertTrue(ex.getMessage().contains("Luis Rojas"));
        verify(pagoRepository, never()).saveAndFlush(any());
    }
}
