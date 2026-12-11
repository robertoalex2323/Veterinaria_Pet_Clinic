package com.veterinariapetCcinic.veterinaria_pet_clinic.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.SerieComprobante;

import jakarta.persistence.LockModeType;

@Repository
public interface SerieComprobanteRepository extends JpaRepository<SerieComprobante, String> {

    /** SELECT ... FOR UPDATE: bloquea la serie hasta que termine la transacción del cobro. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SerieComprobante s WHERE s.serie = :serie")
    Optional<SerieComprobante> bloquear(@Param("serie") String serie);
}
