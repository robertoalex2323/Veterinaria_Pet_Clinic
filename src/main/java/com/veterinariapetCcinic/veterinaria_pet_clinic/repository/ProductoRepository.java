package com.veterinariapetCcinic.veterinaria_pet_clinic.repository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Producto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface ProductoRepository extends JpaRepository<Producto, Long> {

    // ===== STOCK ATÓMICO =====
    // Un único UPDATE condicional: la base de datos descuenta solo si alcanza el stock, y dos ventas
    // simultáneas (aunque lleguen a instancias distintas de la app) nunca venden la misma unidad.
    // Devuelve 1 si descontó y 0 si no había stock suficiente.

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Producto e SET e.stock = e.stock - :cantidad WHERE e.id = :id AND e.stock >= :cantidad AND :cantidad > 0")
    int descontarStockSiAlcanza(@Param("id") Long id, @Param("cantidad") int cantidad);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Producto e SET e.stock = e.stock + :cantidad WHERE e.id = :id AND :cantidad > 0")
    int devolverStock(@Param("id") Long id, @Param("cantidad") int cantidad);

    /** Stock leído de la base (no de la caché de la sesión), para mensajes de error exactos. */
    @Query("SELECT e.stock FROM Producto e WHERE e.id = :id")
    Integer stockActual(@Param("id") Long id);
    List<Producto> findByActivoTrue();
    List<Producto> findByCategoriaAndActivoTrue(String categoria);
    List<Producto> findByStockGreaterThanAndActivoTrue(Integer stock);
}