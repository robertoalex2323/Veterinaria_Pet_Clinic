package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cita;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Pago;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.SerieComprobante;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Tarifa;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CitaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.PagoRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.SerieComprobanteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.TarifaRepository;

/**
 * Cobros de recepción. Todas las reglas de negocio del pago viven aquí (no en el controlador)
 * y se ejecutan en una sola transacción: validación, bloqueo de la cita, correlativo y guardado.
 */
@Service
public class PagoService {

    public static final BigDecimal MONTO_MAXIMO = new BigDecimal("50000.00");
    public static final Set<String> METODOS = Set.of("Efectivo", "Tarjeta", "Yape/Plin", "Transferencia");
    public static final String SERIE_BOLETA = "B001";
    public static final String SERIE_FACTURA = "F001";
    private static final int DIGITOS_CORRELATIVO = 8;

    /** Datos del cobro tal como llegan del formulario (ya sin el número completo de tarjeta). */
    public record SolicitudPago(
            Long clienteId,
            Long citaId,
            Long tarifaId,
            BigDecimal monto,
            String metodoPago,
            String referenciaOperacion,
            String tarjetaMarca,
            String tarjetaUltimos4,
            String voucherArchivo,
            String tipoComprobante,
            String documentoTipo,
            String documentoNumero,
            String razonSocial,
            String observaciones) {
    }

    private final PagoRepository pagoRepository;
    private final CitaRepository citaRepository;
    private final ClienteRepository clienteRepository;
    private final TarifaRepository tarifaRepository;
    private final SerieComprobanteRepository serieRepository;
    private final AuditLogService auditLogService;

    public PagoService(PagoRepository pagoRepository, CitaRepository citaRepository,
            ClienteRepository clienteRepository, TarifaRepository tarifaRepository,
            SerieComprobanteRepository serieRepository, AuditLogService auditLogService) {
        this.pagoRepository = pagoRepository;
        this.citaRepository = citaRepository;
        this.clienteRepository = clienteRepository;
        this.tarifaRepository = tarifaRepository;
        this.serieRepository = serieRepository;
        this.auditLogService = auditLogService;
    }

    // =====================================================================
    // Registro del cobro
    // =====================================================================

    @Transactional
    public Pago registrar(SolicitudPago s) {
        BigDecimal monto = validarMonto(s.monto());

        if (s.metodoPago() == null || !METODOS.contains(s.metodoPago())) {
            throw new IllegalArgumentException("Método de pago no válido.");
        }

        Cliente cliente = clienteRepository.findById(s.clienteId() != null ? s.clienteId() : -1L)
                .orElseThrow(() -> new IllegalArgumentException("Seleccione un cliente válido."));

        // ---- Cita: bloqueo de fila + una sola vez PAGADA + dueño correcto ----
        Cita cita = null;
        if (s.citaId() != null && s.citaId() > 0) {
            cita = citaRepository.bloquearPorId(s.citaId())
                    .orElseThrow(() -> new IllegalArgumentException("No existe la cita #" + s.citaId() + "."));
            if ("CANCELADA".equalsIgnoreCase(cita.getEstado())) {
                throw new IllegalStateException("La cita #" + cita.getId() + " está cancelada: no se puede cobrar.");
            }
            if (pagoRepository.existsPagoPagadoPorCita(cita.getId())) {
                throw new IllegalStateException("La cita #" + cita.getId() + " ya fue pagada. No se puede registrar otro pago.");
            }
            Cliente duenio = cita.getMascota() != null ? cita.getMascota().getCliente() : null;
            if (duenio != null && !duenio.getId().equals(cliente.getId())) {
                throw new IllegalArgumentException("La cita #" + cita.getId() + " pertenece a " + duenio.getNombre()
                        + ", no a " + cliente.getNombre() + ". Revise el cliente seleccionado.");
            }
        }

        // ---- Tarifario: concepto obligatorio; si el monto difiere, se exige el motivo ----
        Tarifa tarifa = tarifaRepository.findById(s.tarifaId() != null ? s.tarifaId() : -1L)
                .orElseThrow(() -> new IllegalArgumentException("Seleccione el servicio que se cobra (tarifario)."));
        if (!Boolean.TRUE.equals(tarifa.getActivo())) {
            throw new IllegalArgumentException("El servicio \"" + tarifa.getNombre() + "\" ya no está vigente en el tarifario.");
        }
        String observaciones = limpiar(s.observaciones());
        boolean ajuste = tarifa.getPrecio().compareTo(monto) != 0;
        if (ajuste && (observaciones == null || observaciones.length() < 5)) {
            throw new IllegalArgumentException("El monto (S/ " + monto + ") es distinto a la tarifa de \"" + tarifa.getNombre()
                    + "\" (S/ " + tarifa.getPrecio() + "). Indique el motivo del ajuste.");
        }

        // ---- Comprobante (boleta / factura) y datos del adquiriente ----
        String tipo = s.tipoComprobante() == null || s.tipoComprobante().isBlank()
                ? Pago.BOLETA : s.tipoComprobante().trim().toUpperCase(Locale.ROOT);
        String docTipo = s.documentoTipo();
        String docNumero = s.documentoNumero();
        if (Pago.BOLETA.equals(tipo) && cliente.isTieneDocumento()) {
            // La boleta lleva siempre el documento registrado del cliente: no se puede cambiar al cobrar
            docTipo = cliente.getDocumentoTipo();
            docNumero = cliente.getDocumentoNumero();
        }
        String[] documento = validarDocumento(tipo, docTipo, docNumero, s.razonSocial(), monto);
        if (Pago.BOLETA.equals(tipo) && !cliente.isTieneDocumento() && documento[1] != null) {
            // Cliente sin documento: el de esta boleta queda registrado en su ficha (y desde ahí no se modifica)
            clienteRepository.findByDocumentoNumero(documento[1]).ifPresent(otro -> {
                if (!otro.getId().equals(cliente.getId())) {
                    throw new IllegalArgumentException("El " + documento[0] + " " + documento[1]
                            + " ya está registrado a nombre de " + otro.getNombre() + ". Revise el cliente seleccionado.");
                }
            });
            cliente.setDocumentoTipo(documento[0]);
            cliente.setDocumentoNumero(documento[1]);
            clienteRepository.save(cliente);
        }

        Pago pago = new Pago();
        pago.setCliente(cliente);
        pago.setCita(cita);
        pago.setMonto(monto);
        pago.setMetodoPago(s.metodoPago());
        pago.setEstado(Pago.PAGADO);
        pago.setFechaPago(LocalDateTime.now());
        pago.setTarifa(tarifa);
        pago.setConcepto(tarifa.getNombre());
        pago.setPrecioTarifa(tarifa.getPrecio());
        pago.setObservaciones(observaciones);
        pago.setReferenciaOperacion(limpiar(s.referenciaOperacion()));
        pago.setTarjetaMarca(s.tarjetaMarca());
        pago.setTarjetaUltimos4(s.tarjetaUltimos4());
        pago.setVoucherArchivo(s.voucherArchivo());
        pago.setTipoComprobante(tipo);
        pago.setDocumentoTipo(documento[0]);
        pago.setDocumentoNumero(documento[1]);
        pago.setRazonSocial(documento[2]);
        pago.setComprobante(siguienteComprobante(tipo));

        Pago guardado;
        try {
            // flush aquí para que una violación de índice único se traduzca en un mensaje claro
            guardado = pagoRepository.saveAndFlush(pago);
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException("No se pudo registrar el pago: la cita ya tiene un pago vigente "
                    + "o el número de comprobante ya existe. Actualice la página e intente de nuevo.", e);
        }

        auditLogService.registrarActual("REGISTRAR_PAGO", "Pago", guardado.getId(),
                "Registró " + guardado.getComprobante() + " por S/ " + monto
                + " (" + guardado.getMetodoPago() + ") de " + cliente.getNombre()
                + " · " + tarifa.getNombre()
                + (ajuste ? " · AJUSTE sobre tarifa S/ " + tarifa.getPrecio() + ": " + observaciones : ""));
        return guardado;
    }

    /** Monto > 0, máximo 2 decimales y con tope razonable. */
    static BigDecimal validarMonto(BigDecimal monto) {
        if (monto == null || monto.signum() <= 0) {
            throw new IllegalArgumentException("El monto debe ser mayor a cero.");
        }
        if (monto.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("El monto admite como máximo 2 decimales.");
        }
        if (monto.compareTo(MONTO_MAXIMO) > 0) {
            throw new IllegalArgumentException("El monto supera el máximo permitido por cobro (S/ " + MONTO_MAXIMO + ").");
        }
        return monto.setScale(2, RoundingMode.UNNECESSARY);
    }

    /**
     * Reglas SUNAT del adquiriente. Devuelve {tipoDocumento, numero, razonSocial}.
     * - Factura: RUC válido (11 dígitos con dígito verificador) y razón social.
     * - Boleta: DNI (8 dígitos) o CE (9 a 12 caracteres); obligatorio desde S/ 700.
     */
    static String[] validarDocumento(String tipoComprobante, String docTipo, String docNumero, String razonSocial,
            BigDecimal monto) {
        String numero = docNumero == null ? "" : docNumero.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        String tipoDoc = docTipo == null ? "" : docTipo.trim().toUpperCase(Locale.ROOT);

        if (Pago.FACTURA.equals(tipoComprobante)) {
            if (!esRucValido(numero)) {
                throw new IllegalArgumentException("Para emitir factura ingrese un RUC válido (11 dígitos).");
            }
            String rs = limpiar(razonSocial);
            if (rs == null || rs.length() < 3) {
                throw new IllegalArgumentException("Para emitir factura ingrese la razón social.");
            }
            return new String[] { "RUC", numero, rs };
        }
        if (!Pago.BOLETA.equals(tipoComprobante)) {
            throw new IllegalArgumentException("Tipo de comprobante no válido.");
        }
        if (numero.isEmpty()) {
            if (monto.compareTo(Pago.MONTO_BOLETA_REQUIERE_DOCUMENTO) >= 0) {
                throw new IllegalArgumentException("Desde S/ " + Pago.MONTO_BOLETA_REQUIERE_DOCUMENTO
                        + " la boleta debe identificar al cliente: ingrese su DNI o CE.");
            }
            return new String[] { null, null, null };
        }
        if ("CE".equals(tipoDoc)) {
            if (!numero.matches("[A-Z0-9]{9,12}")) {
                throw new IllegalArgumentException("El carné de extranjería debe tener entre 9 y 12 caracteres.");
            }
            return new String[] { "CE", numero, null };
        }
        if (!numero.matches("\\d{8}")) {
            throw new IllegalArgumentException("El DNI debe tener 8 dígitos.");
        }
        return new String[] { "DNI", numero, null };
    }

    /** RUC: 11 dígitos, prefijo 10/15/16/17/20 y dígito verificador (módulo 11). */
    static boolean esRucValido(String ruc) {
        if (ruc == null || !ruc.matches("(10|15|16|17|20)\\d{9}")) {
            return false;
        }
        int[] pesos = { 5, 4, 3, 2, 7, 6, 5, 4, 3, 2 };
        int suma = 0;
        for (int i = 0; i < 10; i++) {
            suma += (ruc.charAt(i) - '0') * pesos[i];
        }
        int verificador = 11 - (suma % 11);
        if (verificador == 10) verificador = 0;
        if (verificador == 11) verificador = 1;
        return verificador == ruc.charAt(10) - '0';
    }

    /**
     * Siguiente número de la serie con la fila de la serie bloqueada hasta el commit:
     * no se repiten números aunque haya cobros simultáneos o varias instancias de la app.
     */
    private String siguienteComprobante(String tipo) {
        String serie = Pago.FACTURA.equals(tipo) ? SERIE_FACTURA : SERIE_BOLETA;
        SerieComprobante fila = serieRepository.bloquear(serie).orElseGet(() -> {
            // Primera vez: se parte del mayor número ya emitido con esa serie (si lo hubiera)
            long ultimo = pagoRepository.findTopByComprobanteStartingWithOrderByComprobanteDesc(serie + "-")
                    .map(p -> parseCorrelativo(p.getComprobante(), serie))
                    .orElse(0L);
            serieRepository.saveAndFlush(new SerieComprobante(serie, ultimo));
            return serieRepository.bloquear(serie).orElseThrow();
        });
        long siguiente = fila.getUltimoNumero() + 1;
        fila.setUltimoNumero(siguiente);
        serieRepository.save(fila);
        return String.format("%s-%0" + DIGITOS_CORRELATIVO + "d", serie, siguiente);
    }

    private static long parseCorrelativo(String comprobante, String serie) {
        try {
            return Long.parseLong(comprobante.substring(serie.length() + 1));
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    private static String limpiar(String texto) {
        if (texto == null) return null;
        String t = texto.trim();
        return t.isEmpty() ? null : t;
    }

    // =====================================================================
    // Cambios de estado (anulación)
    // =====================================================================

    /**
     * Cambia el estado respetando Pago.TRANSICIONES (ANULADO es definitivo).
     * Anular exige motivo y deja constancia de quién y cuándo.
     */
    @Transactional
    public Pago cambiarEstado(Long id, String nuevoEstado, String motivo, String usuario) {
        Pago pago = buscarPorId(id);
        String destino = nuevoEstado == null ? "" : nuevoEstado.trim().toUpperCase(Locale.ROOT);
        String actual = pago.getEstado() == null ? Pago.PENDIENTE : pago.getEstado();

        if (!Pago.TRANSICIONES.containsKey(destino)) {
            throw new IllegalArgumentException("Estado no válido: " + nuevoEstado);
        }
        if (!Pago.TRANSICIONES.getOrDefault(actual, Set.of()).contains(destino)) {
            throw new IllegalStateException("No se puede pasar un pago de " + actual + " a " + destino + ".");
        }

        String motivoLimpio = limpiar(motivo);
        if (Pago.ANULADO.equals(destino)) {
            if (motivoLimpio == null || motivoLimpio.length() < 5) {
                throw new IllegalArgumentException("Indique el motivo de la anulación.");
            }
            pago.setMotivoAnulacion(motivoLimpio.length() > 300 ? motivoLimpio.substring(0, 300) : motivoLimpio);
            pago.setFechaAnulacion(LocalDateTime.now());
            pago.setAnuladoPor(usuario);
        }
        if (Pago.PAGADO.equals(destino) && pago.getCita() != null
                && pagoRepository.existsPagoPagadoPorCita(pago.getCita().getId())) {
            throw new IllegalStateException("La cita #" + pago.getCita().getId() + " ya tiene otro pago vigente.");
        }

        pago.setEstado(destino);
        Pago guardado = pagoRepository.save(pago);
        auditLogService.registrarActual(Pago.ANULADO.equals(destino) ? "ANULAR_PAGO" : "CAMBIAR_ESTADO", "Pago", id,
                "Cambió " + (pago.getComprobante() != null ? pago.getComprobante() : "el pago") + " de " + actual + " a " + destino
                + (motivoLimpio != null ? " · Motivo: " + motivoLimpio : ""));
        return guardado;
    }

    // =====================================================================
    // Consultas
    // =====================================================================

    public Pago buscarPorId(Long id) {
        return pagoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("Pago no encontrado con ID: " + id));
    }

    public List<Pago> listarTodos() {
        return pagoRepository.findAll();
    }

    public List<Pago> obtenerPagosPendientes() {
        return pagoRepository.findByEstado(Pago.PENDIENTE);
    }

    public List<Pago> obtenerPagosPorCliente(Long clienteId) {
        return pagoRepository.findByClienteId(clienteId);
    }

    public List<Pago> obtenerPagosPorMetodo(String metodoPago) {
        return pagoRepository.findByMetodoPago(metodoPago);
    }

    public List<Pago> obtenerPagosDelDia() {
        LocalDateTime inicio = LocalDate.now().atStartOfDay();
        LocalDateTime fin = LocalDate.now().atTime(LocalTime.MAX);
        return pagoRepository.findPagosByFechaRange(inicio, fin);
    }

    public BigDecimal getTotalPagos() {
        return pagoRepository.sumTotalPagos();
    }

    public BigDecimal getTotalPagosDelDia() {
        LocalDateTime inicio = LocalDate.now().atStartOfDay();
        LocalDateTime fin = LocalDate.now().atTime(LocalTime.MAX);
        return pagoRepository.sumPagosByFechaRange(inicio, fin);
    }

    public long contarPagos() {
        return pagoRepository.count();
    }

    public long contarPagosPendientes() {
        return pagoRepository.countByEstado(Pago.PENDIENTE);
    }

    public boolean estaPagadaLaCita(Long citaId) {
        if (citaId == null) {
            return false;
        }
        return pagoRepository.existsPagoPagadoPorCita(citaId);
    }
}
