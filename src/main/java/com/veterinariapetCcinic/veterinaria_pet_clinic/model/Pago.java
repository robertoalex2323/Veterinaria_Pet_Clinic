package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "pagos")
public class Pago {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    private Double monto;
    private String metodoPago; 
    private String estado;     
    
    @Column(name = "fecha_pago")
    private LocalDateTime fechaPago;
    
    private String comprobante;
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

    @OneToOne
    @JoinColumn(name = "cita_id")
    private Cita cita;
    
    @ManyToOne
    @JoinColumn(name = "cliente_id")
    private Cliente cliente;
    
    public Pago() {
        this.fechaPago = LocalDateTime.now();
        this.estado = "PENDIENTE";
    }
    
    // Getters y Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    
    public Double getMonto() { return monto; }
    public void setMonto(Double monto) { this.monto = monto; }
    
    public String getMetodoPago() { return metodoPago; }
    public void setMetodoPago(String metodoPago) { this.metodoPago = metodoPago; }
    
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    
    public LocalDateTime getFechaPago() { return fechaPago; }
    public void setFechaPago(LocalDateTime fechaPago) { this.fechaPago = fechaPago; }
    
    public String getComprobante() { return comprobante; }
    public void setComprobante(String comprobante) { this.comprobante = comprobante; }
    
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

    public Cita getCita() { return cita; }
    public void setCita(Cita cita) { this.cita = cita; }
    
    public Cliente getCliente() { return cliente; }
    public void setCliente(Cliente cliente) { this.cliente = cliente; }
}