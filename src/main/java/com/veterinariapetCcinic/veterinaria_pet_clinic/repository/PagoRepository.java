package com.veterinariapetCcinic.veterinaria_pet_clinic.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Pago;

@Repository
public interface PagoRepository extends JpaRepository<Pago, Long> {
    
    List<Pago> findByEstado(String estado);
    
    List<Pago> findByClienteId(Long clienteId);
    
    List<Pago> findByMetodoPago(String metodoPago);

    @Query("SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END FROM Pago p WHERE p.cita.id = :citaId AND p.estado = 'PAGADO'")
    boolean existsPagoPagadoPorCita(@Param("citaId") Long citaId);


    
    @Query("SELECT p FROM Pago p WHERE p.fechaPago BETWEEN :inicio AND :fin")
    List<Pago> findPagosByFechaRange(@Param("inicio") LocalDateTime inicio, @Param("fin") LocalDateTime fin);
    
    @Query("SELECT COALESCE(SUM(p.monto), 0) FROM Pago p WHERE p.estado = 'PAGADO'")
    BigDecimal sumTotalPagos();
    
    @Query("SELECT COALESCE(SUM(p.monto), 0) FROM Pago p WHERE p.estado = 'PAGADO' AND p.fechaPago BETWEEN :inicio AND :fin")
    BigDecimal sumPagosByFechaRange(@Param("inicio") LocalDateTime inicio, @Param("fin") LocalDateTime fin);

    boolean existsByCitaId(Long citaId);

    boolean existsByClienteId(Long clienteId);

    /** Último comprobante emitido con el prefijo de serie (ej. "B001-"); el correlativo tiene ancho fijo. */
    Optional<Pago> findTopByComprobanteStartingWithOrderByComprobanteDesc(String prefijo);
    
    long countByEstado(String estado);
}

