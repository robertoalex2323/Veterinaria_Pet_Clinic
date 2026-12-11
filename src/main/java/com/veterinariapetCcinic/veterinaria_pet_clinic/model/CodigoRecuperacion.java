package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Código de 6 dígitos enviado por correo para "¿Olvidaste tu contraseña?".
 * Solo se guarda el hash BCrypt del código. Tiene un número máximo de intentos y vence a los pocos minutos.
 */
@Entity
@Table(name = "codigo_recuperacion")
public class CodigoRecuperacion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "codigo_hash", nullable = false, length = 100)
    private String codigoHash;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn;

    @Column(name = "expira_en", nullable = false)
    private LocalDateTime expiraEn;

    @Column(name = "intentos", nullable = false)
    private int intentos;

    /** Momento en que el usuario escribió el código correcto (paso 2 completado). */
    @Column(name = "verificado_en")
    private LocalDateTime verificadoEn;

    /** Momento en que se usó para cambiar la contraseña o se anuló. */
    @Column(name = "usado_en")
    private LocalDateTime usadoEn;

    /** Bloqueo optimista: evita que peticiones simultáneas se salten el límite de intentos. */
    @Version
    private Long version;

    public CodigoRecuperacion() {
    }

    public CodigoRecuperacion(Usuario usuario, String codigoHash, LocalDateTime creadoEn, LocalDateTime expiraEn) {
        this.usuario = usuario;
        this.codigoHash = codigoHash;
        this.creadoEn = creadoEn;
        this.expiraEn = expiraEn;
    }

    public boolean estaVigente(LocalDateTime ahora) {
        return usadoEn == null && ahora.isBefore(expiraEn);
    }

    public int sumarIntento() {
        return ++intentos;
    }

    public Long getId() { return id; }
    public Usuario getUsuario() { return usuario; }
    public String getCodigoHash() { return codigoHash; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
    public LocalDateTime getExpiraEn() { return expiraEn; }
    public void setExpiraEn(LocalDateTime expiraEn) { this.expiraEn = expiraEn; }
    public int getIntentos() { return intentos; }
    public LocalDateTime getVerificadoEn() { return verificadoEn; }
    public void setVerificadoEn(LocalDateTime verificadoEn) { this.verificadoEn = verificadoEn; }
    public LocalDateTime getUsadoEn() { return usadoEn; }
    public void setUsadoEn(LocalDateTime usadoEn) { this.usadoEn = usadoEn; }
}
