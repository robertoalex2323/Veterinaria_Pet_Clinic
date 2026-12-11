package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "pagos", indexes = {
        @Index(name = "idx_pagos_fecha_pago", columnList = "fecha_pago"),
        @Index(name = "idx_pagos_estado", columnList = "estado"),
        @Index(name = "idx_pagos_cita", columnList = "cita_id")
})
public class Pago {

    // ---------------- Estados y transiciones permitidas ----------------
    public static final String PENDIENTE = "PENDIENTE";
    public static final String PAGADO = "PAGADO";
    public static final String ANULADO = "ANULADO";

    /** Desde cada estado, a cuáles se puede pasar. ANULADO es definitivo. */
    public static final Map<String, Set<String>> TRANSICIONES = Map.of(
            PENDIENTE, Set.of(PAGADO, ANULADO),
            PAGADO, Set.of(ANULADO),
            ANULADO, Set.of());

    // ---------------- Comprobantes (formato SUNAT) ----------------
    public static final String BOLETA = "BOLETA";
    public static final String FACTURA = "FACTURA";
    public static final BigDecimal IGV_TASA = new BigDecimal("0.18");
    /** SUNAT exige identificar al adquiriente en boletas desde este importe. */
    public static final BigDecimal MONTO_BOLETA_REQUIERE_DOCUMENTO = new BigDecimal("700.00");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Importe total cobrado, con IGV incluido. */
    @Column(precision = 12, scale = 2)
    private BigDecimal monto;

    private String metodoPago;
    private String estado;

    @Column(name = "fecha_pago")
    private LocalDateTime fechaPago;

    /** Serie-correlativo: B001-00000001 (boleta) o F001-00000001 (factura). Pagos antiguos: PET2026-00001. */
    @Column(unique = true, length = 20)
    private String comprobante;

    @Column(name = "tipo_comprobante", length = 10)
    private String tipoComprobante;

    /** DNI, CE o RUC del adquiriente (obligatorio en factura y en boletas desde S/ 700). */
    @Column(name = "documento_tipo", length = 5)
    private String documentoTipo;

    @Column(name = "documento_numero", length = 15)
    private String documentoNumero;

    /** Razón social (solo factura). */
    @Column(name = "razon_social", length = 150)
    private String razonSocial;

    /** Servicio cobrado (nombre de la tarifa al momento del cobro). */
    @Column(length = 150)
    private String concepto;

    @ManyToOne
    @JoinColumn(name = "tarifa_id")
    private Tarifa tarifa;

    /** Precio de la tarifa al momento del cobro (para detectar ajustes manuales). */
    @Column(name = "precio_tarifa", precision = 12, scale = 2)
    private BigDecimal precioTarifa;

    @Column(length = 255)
    private String observaciones;

    // N° de operación de Yape/Plin
    @Column(name = "referencia_operacion", length = 30)
    private String referenciaOperacion;

    // Tarjeta: solo se guardan marca y últimos 4 dígitos (nunca el número completo)
    @Column(name = "tarjeta_marca", length = 20)
    private String tarjetaMarca;

    @Column(name = "tarjeta_ultimos4", length = 4)
    private String tarjetaUltimos4;

    // Transferencia: nombre del archivo del voucher guardado en disco
    @Column(name = "voucher_archivo")
    private String voucherArchivo;

    // Anulación
    @Column(name = "motivo_anulacion", length = 300)
    private String motivoAnulacion;

    @Column(name = "fecha_anulacion")
    private LocalDateTime fechaAnulacion;

    @Column(name = "anulado_por", length = 50)
    private String anuladoPor;

    /**
     * Una cita puede tener varios pagos en su historial (por ejemplo, uno ANULADO y luego el correcto),
     * pero solo uno PAGADO: lo garantiza el índice único parcial ux_pagos_cita_pagado (PagoSchemaMigration).
     */
    @ManyToOne
    @JoinColumn(name = "cita_id")
    private Cita cita;

    @ManyToOne
    @JoinColumn(name = "cliente_id")
    private Cliente cliente;

    public Pago() {
        this.fechaPago = LocalDateTime.now();
        this.estado = PENDIENTE;
    }

    // ---------------- Importes derivados (precio con IGV incluido) ----------------

    /** Operación gravada: total / 1.18. */
    public BigDecimal getBaseImponible() {
        if (monto == null) return BigDecimal.ZERO.setScale(2);
        return monto.divide(BigDecimal.ONE.add(IGV_TASA), 2, RoundingMode.HALF_UP);
    }

    /** IGV contenido en el total (total - base), para que base + IGV cuadre exacto con el total. */
    public BigDecimal getIgv() {
        if (monto == null) return BigDecimal.ZERO.setScale(2);
        return monto.setScale(2, RoundingMode.HALF_UP).subtract(getBaseImponible());
    }

    /** true si el importe cobrado no coincide con el precio de la tarifa. */
    public boolean isAjusteManual() {
        return precioTarifa != null && monto != null && precioTarifa.compareTo(monto) != 0;
    }

    public String getDocumentoTexto() {
        if (documentoNumero == null || documentoNumero.isBlank()) return null;
        return (documentoTipo != null ? documentoTipo + " " : "") + documentoNumero;
    }

    // ---------------- Getters y setters ----------------
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public BigDecimal getMonto() { return monto; }
    public void setMonto(BigDecimal monto) { this.monto = monto; }

    public String getMetodoPago() { return metodoPago; }
    public void setMetodoPago(String metodoPago) { this.metodoPago = metodoPago; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }

    public LocalDateTime getFechaPago() { return fechaPago; }
    public void setFechaPago(LocalDateTime fechaPago) { this.fechaPago = fechaPago; }

    public String getComprobante() { return comprobante; }
    public void setComprobante(String comprobante) { this.comprobante = comprobante; }

    public String getTipoComprobante() { return tipoComprobante; }
    public void setTipoComprobante(String tipoComprobante) { this.tipoComprobante = tipoComprobante; }

    public String getDocumentoTipo() { return documentoTipo; }
    public void setDocumentoTipo(String documentoTipo) { this.documentoTipo = documentoTipo; }

    public String getDocumentoNumero() { return documentoNumero; }
    public void setDocumentoNumero(String documentoNumero) { this.documentoNumero = documentoNumero; }

    public String getRazonSocial() { return razonSocial; }
    public void setRazonSocial(String razonSocial) { this.razonSocial = razonSocial; }

    public String getConcepto() { return concepto; }
    public void setConcepto(String concepto) { this.concepto = concepto; }

    public Tarifa getTarifa() { return tarifa; }
    public void setTarifa(Tarifa tarifa) { this.tarifa = tarifa; }

    public BigDecimal getPrecioTarifa() { return precioTarifa; }
    public void setPrecioTarifa(BigDecimal precioTarifa) { this.precioTarifa = precioTarifa; }

    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }

    public String getReferenciaOperacion() { return referenciaOperacion; }
    public void setReferenciaOperacion(String referenciaOperacion) { this.referenciaOperacion = referenciaOperacion; }

    public String getTarjetaMarca() { return tarjetaMarca; }
    public void setTarjetaMarca(String tarjetaMarca) { this.tarjetaMarca = tarjetaMarca; }

    public String getTarjetaUltimos4() { return tarjetaUltimos4; }
    public void setTarjetaUltimos4(String tarjetaUltimos4) { this.tarjetaUltimos4 = tarjetaUltimos4; }

    public String getVoucherArchivo() { return voucherArchivo; }
    public void setVoucherArchivo(String voucherArchivo) { this.voucherArchivo = voucherArchivo; }

    public String getMotivoAnulacion() { return motivoAnulacion; }
    public void setMotivoAnulacion(String motivoAnulacion) { this.motivoAnulacion = motivoAnulacion; }

    public LocalDateTime getFechaAnulacion() { return fechaAnulacion; }
    public void setFechaAnulacion(LocalDateTime fechaAnulacion) { this.fechaAnulacion = fechaAnulacion; }

    public String getAnuladoPor() { return anuladoPor; }
    public void setAnuladoPor(String anuladoPor) { this.anuladoPor = anuladoPor; }

    public Cita getCita() { return cita; }
    public void setCita(Cita cita) { this.cita = cita; }

    public Cliente getCliente() { return cliente; }
    public void setCliente(Cliente cliente) { this.cliente = cliente; }
}
