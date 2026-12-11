package com.veterinariapetCcinic.veterinaria_pet_clinic.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;

@Repository
public interface ClienteRepository extends JpaRepository<Cliente, Long> {

    @Query("SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END FROM Pago p WHERE p.cliente.id = :clienteId")
    boolean tienePagos(@Param("clienteId") Long clienteId);
    
    // ===== BÚSQUEDAS POR CAMPOS =====
    Optional<Cliente> findByTelefono(String telefono);
    
    Optional<Cliente> findByEmail(String email);
    
    // ✅ NUEVO: Buscar cliente por nombre exacto
    Cliente findByNombre(String nombre);
    
    List<Cliente> findByNombreContainingIgnoreCase(String nombre);

    // ===== DOCUMENTO DE IDENTIDAD (DNI / CE) =====
    Optional<Cliente> findByDocumentoNumero(String documentoNumero);

    boolean existsByDocumentoNumero(String documentoNumero);

    /** Búsqueda general: nombre, teléfono, correo o número de documento. */
    @Query("SELECT c FROM Cliente c WHERE LOWER(c.nombre) LIKE LOWER(CONCAT('%', :q, '%'))"
            + " OR c.telefono LIKE CONCAT('%', :q, '%')"
            + " OR LOWER(c.email) LIKE LOWER(CONCAT('%', :q, '%'))"
            + " OR UPPER(c.documentoNumero) LIKE UPPER(CONCAT('%', :q, '%'))"
            + " ORDER BY c.nombre")
    List<Cliente> buscarGeneral(@Param("q") String q);
    
    // ===== CONSULTAS CON FETCH =====
    @Query("SELECT c FROM Cliente c LEFT JOIN FETCH c.mascotas WHERE c.id = :id")
    Optional<Cliente> findByIdWithMascotas(@Param("id") Long id);
    
    @Query("SELECT c FROM Cliente c JOIN c.mascotas m WHERE LOWER(m.nombre) LIKE LOWER(CONCAT('%', :nombreMascota, '%'))")
    List<Cliente> findByMascotasNombre(@Param("nombreMascota") String nombreMascota);
    
    @Query("SELECT c FROM Cliente c LEFT JOIN FETCH c.pagos WHERE c.id = :id")
    Optional<Cliente> findByIdWithPagos(@Param("id") Long id);
    
    // ===== VALIDACIONES =====
    boolean existsByTelefono(String telefono);
    
    // ===== CONTADORES =====
    @Override
    long count();
}