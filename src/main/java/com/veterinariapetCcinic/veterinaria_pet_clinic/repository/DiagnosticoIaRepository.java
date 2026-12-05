package com.veterinariapetCcinic.veterinaria_pet_clinic.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DiagnosticoIa;

@Repository
public interface DiagnosticoIaRepository extends JpaRepository<DiagnosticoIa, Long> {

    long countByVeterinarioId(Long veterinarioId);

    List<DiagnosticoIa> findTop5ByVeterinarioIdOrderByFechaDesc(Long veterinarioId);
}
