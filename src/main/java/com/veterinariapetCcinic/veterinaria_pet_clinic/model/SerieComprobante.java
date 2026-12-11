package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Último correlativo emitido por serie (B001 boletas, F001 facturas).
 * PagoService la lee con bloqueo (SELECT ... FOR UPDATE) dentro de la transacción del cobro,
 * así dos cobros simultáneos, aunque lleguen a servidores distintos, nunca obtienen el mismo número.
 */
@Entity
@Table(name = "series_comprobante")
public class SerieComprobante {

    @Id
    @Column(length = 4)
    private String serie;

    @Column(name = "ultimo_numero", nullable = false)
    private Long ultimoNumero = 0L;

    public SerieComprobante() {
    }

    public SerieComprobante(String serie, Long ultimoNumero) {
        this.serie = serie;
        this.ultimoNumero = ultimoNumero;
    }

    public String getSerie() { return serie; }
    public void setSerie(String serie) { this.serie = serie; }

    public Long getUltimoNumero() { return ultimoNumero; }
    public void setUltimoNumero(Long ultimoNumero) { this.ultimoNumero = ultimoNumero; }
}
