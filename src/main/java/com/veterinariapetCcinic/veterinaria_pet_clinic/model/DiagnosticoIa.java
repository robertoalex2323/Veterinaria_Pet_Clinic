package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import java.time.LocalDateTime;

import jakarta.persistence.*;

/**
 * Resultado de un análisis del asistente de Diagnóstico IA (pantalla /veterinaria/diagnostico-ia).
 * Se guarda para tener historial y para el contador de "Diagnósticos IA" en Configuración.
 */
@Entity
@Table(name = "diagnosticos_ia", indexes = {
    @Index(name = "idx_diag_ia_veterinario", columnList = "veterinario_id"),
    @Index(name = "idx_diag_ia_fecha", columnList = "fecha")
})
public class DiagnosticoIa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mascota_id")
    private Mascota mascota;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "veterinario_id")
    private Usuario veterinario;

    @Column(length = 30)
    private String especie;

    private Double edad;

    private Double temperatura;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String sintomas;

    @Column(length = 200)
    private String titulo;

    private Integer confianza;

    @Column(columnDefinition = "TEXT")
    private String justificacion;

    /** Recomendaciones separadas por salto de línea. */
    @Column(columnDefinition = "TEXT")
    private String recomendaciones;

    @Column(nullable = false)
    private LocalDateTime fecha;

    public DiagnosticoIa() {
        this.fecha = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Mascota getMascota() { return mascota; }
    public void setMascota(Mascota mascota) { this.mascota = mascota; }
    public Usuario getVeterinario() { return veterinario; }
    public void setVeterinario(Usuario veterinario) { this.veterinario = veterinario; }
    public String getEspecie() { return especie; }
    public void setEspecie(String especie) { this.especie = especie; }
    public Double getEdad() { return edad; }
    public void setEdad(Double edad) { this.edad = edad; }
    public Double getTemperatura() { return temperatura; }
    public void setTemperatura(Double temperatura) { this.temperatura = temperatura; }
    public String getSintomas() { return sintomas; }
    public void setSintomas(String sintomas) { this.sintomas = sintomas; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public Integer getConfianza() { return confianza; }
    public void setConfianza(Integer confianza) { this.confianza = confianza; }
    public String getJustificacion() { return justificacion; }
    public void setJustificacion(String justificacion) { this.justificacion = justificacion; }
    public String getRecomendaciones() { return recomendaciones; }
    public void setRecomendaciones(String recomendaciones) { this.recomendaciones = recomendaciones; }
    public LocalDateTime getFecha() { return fecha; }
    public void setFecha(LocalDateTime fecha) { this.fecha = fecha; }
}
