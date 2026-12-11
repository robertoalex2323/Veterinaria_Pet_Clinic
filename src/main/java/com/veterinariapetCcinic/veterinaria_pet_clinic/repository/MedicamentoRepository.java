package com.veterinariapetCcinic.veterinaria_pet_clinic.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Medicamento;

@Repository
public interface MedicamentoRepository extends JpaRepository<Medicamento, Long> {

    // ===== STOCK ATÓMICO =====
    // Un único UPDATE condicional: la base de datos descuenta solo si alcanza el stock, y dos ventas
    // simultáneas (aunque lleguen a instancias distintas de la app) nunca venden la misma unidad.
    // Devuelve 1 si descontó y 0 si no había stock suficiente.

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Medicamento e SET e.stock = e.stock - :cantidad WHERE e.id = :id AND e.stock >= :cantidad AND :cantidad > 0")
    int descontarStockSiAlcanza(@Param("id") Long id, @Param("cantidad") int cantidad);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Medicamento e SET e.stock = e.stock + :cantidad WHERE e.id = :id AND :cantidad > 0")
    int devolverStock(@Param("id") Long id, @Param("cantidad") int cantidad);

    /** Stock leído de la base (no de la caché de la sesión), para mensajes de error exactos. */
    @Query("SELECT e.stock FROM Medicamento e WHERE e.id = :id")
    Integer stockActual(@Param("id") Long id);
    
    @Query("SELECT m FROM Medicamento m WHERE m.stock <= m.stockMinimo")
    List<Medicamento> findBajoStock();
    
    List<Medicamento> findByNombreContainingIgnoreCase(String nombre);
    
    List<Medicamento> findByStockLessThan(Integer stock);
    
    List<Medicamento> findByPresentacion(String presentacion);

    List<Medicamento> findByFechaVencimientoBetweenOrderByFechaVencimientoAsc(LocalDate inicio, LocalDate fin);
}
