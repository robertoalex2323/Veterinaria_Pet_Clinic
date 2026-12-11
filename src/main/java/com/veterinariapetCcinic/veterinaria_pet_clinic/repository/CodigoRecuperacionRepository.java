package com.veterinariapetCcinic.veterinaria_pet_clinic.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.CodigoRecuperacion;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;

public interface CodigoRecuperacionRepository extends JpaRepository<CodigoRecuperacion, Long> {

    Optional<CodigoRecuperacion> findFirstByUsuarioAndUsadoEnIsNullOrderByCreadoEnDesc(Usuario usuario);

    List<CodigoRecuperacion> findByUsuarioAndUsadoEnIsNull(Usuario usuario);

    boolean existsByUsuarioAndCreadoEnAfter(Usuario usuario, LocalDateTime desde);
}
