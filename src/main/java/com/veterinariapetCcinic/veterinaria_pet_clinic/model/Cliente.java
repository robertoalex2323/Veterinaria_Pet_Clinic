package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clientes")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Cliente {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false, length = 100)
    private String nombre;

    /** Tipo de documento: DNI o CE (carné de extranjería). Ver {@link DocumentoIdentidad}. */
    @Column(name = "documento_tipo", length = 3)
    private String documentoTipo;

    /** Número de documento. Único y no se puede modificar una vez registrado. */
    @Column(name = "documento_numero", unique = true, length = 12)
    private String documentoNumero;
    
    @Column(nullable = false, unique = true, length = 20)
    private String telefono;
    
    @Column(length = 100)
    private String email;
    
    @Column(length = 200)
    private String direccion;
    
    /** Coordenadas de la dirección (seleccionadas en el mapa). */
    private Double latitud;
    private Double longitud;

    @Column(name = "fecha_registro")
    private LocalDateTime fechaRegistro;
    
    @OneToMany(mappedBy = "cliente", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @JsonIgnoreProperties({"cliente", "hibernateLazyInitializer", "handler"})
    private List<Mascota> mascotas = new ArrayList<>();
    
    // Sin cascade: los pagos son registros contables y no se borran junto con el cliente
    @OneToMany(mappedBy = "cliente", fetch = FetchType.LAZY)
    @JsonIgnoreProperties({"cliente", "hibernateLazyInitializer", "handler"})
    private List<Pago> pagos = new ArrayList<>();
    
    public Cliente() {
        this.fechaRegistro = LocalDateTime.now();
    }
    
    // ===== GETTERS Y SETTERS =====
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    
    public String getDocumentoTipo() { return documentoTipo; }
    public void setDocumentoTipo(String documentoTipo) { this.documentoTipo = documentoTipo; }

    public String getDocumentoNumero() { return documentoNumero; }
    public void setDocumentoNumero(String documentoNumero) { this.documentoNumero = documentoNumero; }

    /** true si ya tiene documento registrado (a partir de ahí no se puede cambiar). */
    public boolean isTieneDocumento() {
        return documentoNumero != null && !documentoNumero.isBlank();
    }

    /** "DNI 12345678" / "CE 001234567", o null si no tiene documento. */
    public String getDocumentoTexto() {
        if (!isTieneDocumento()) return null;
        return (documentoTipo != null ? documentoTipo : DocumentoIdentidad.DNI) + " " + documentoNumero;
    }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }
    
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    
    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }
    
    public Double getLatitud() { return latitud; }
    public void setLatitud(Double latitud) { this.latitud = latitud; }

    public Double getLongitud() { return longitud; }
    public void setLongitud(Double longitud) { this.longitud = longitud; }

    public LocalDateTime getFechaRegistro() { return fechaRegistro; }
    public void setFechaRegistro(LocalDateTime fechaRegistro) { this.fechaRegistro = fechaRegistro; }
    
    public List<Mascota> getMascotas() { return mascotas; }
    public void setMascotas(List<Mascota> mascotas) { this.mascotas = mascotas; }
    
    public List<Pago> getPagos() { return pagos; }
    public void setPagos(List<Pago> pagos) { this.pagos = pagos; }
}