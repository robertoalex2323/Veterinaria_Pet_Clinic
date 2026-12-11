package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Tarifa;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.TarifaRepository;

/** Tarifario de servicios (lo administra el ADMIN; recepción cobra con él). */
@Service
public class TarifaService {

    private final TarifaRepository tarifaRepository;
    private final AuditLogService auditLogService;

    public TarifaService(TarifaRepository tarifaRepository, AuditLogService auditLogService) {
        this.tarifaRepository = tarifaRepository;
        this.auditLogService = auditLogService;
    }

    public List<Tarifa> listarActivas() {
        return tarifaRepository.findByActivoTrueOrderByNombreAsc();
    }

    public List<Tarifa> listarTodas() {
        return tarifaRepository.findAllByOrderByActivoDescNombreAsc();
    }

    @Transactional
    public Tarifa guardar(Long id, String nombre, String descripcion, BigDecimal precio) {
        String n = nombre == null ? "" : nombre.trim();
        if (n.length() < 3 || n.length() > 100) {
            throw new IllegalArgumentException("El nombre del servicio debe tener entre 3 y 100 caracteres.");
        }
        if (precio == null || precio.signum() <= 0 || precio.compareTo(PagoService.MONTO_MAXIMO) > 0) {
            throw new IllegalArgumentException("El precio debe ser mayor a cero y como máximo S/ " + PagoService.MONTO_MAXIMO + ".");
        }
        if (precio.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("El precio admite como máximo 2 decimales.");
        }
        boolean duplicado = id == null
                ? tarifaRepository.existsByNombreIgnoreCase(n)
                : tarifaRepository.existsByNombreIgnoreCaseAndIdNot(n, id);
        if (duplicado) {
            throw new IllegalArgumentException("Ya existe un servicio llamado \"" + n + "\".");
        }

        Tarifa tarifa = id == null ? new Tarifa()
                : tarifaRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Tarifa no encontrada."));
        BigDecimal anterior = tarifa.getPrecio();
        tarifa.setNombre(n);
        tarifa.setDescripcion(descripcion == null || descripcion.isBlank() ? null : descripcion.trim());
        tarifa.setPrecio(precio.setScale(2, RoundingMode.UNNECESSARY));
        tarifa.setFechaActualizacion(LocalDateTime.now());
        Tarifa guardada = tarifaRepository.save(tarifa);

        auditLogService.registrarActual(id == null ? "CREAR" : "EDITAR", "Tarifa", guardada.getId(),
                (id == null ? "Creó la tarifa " : "Editó la tarifa ") + n + " · S/ " + guardada.getPrecio()
                + (anterior != null && anterior.compareTo(guardada.getPrecio()) != 0 ? " (antes S/ " + anterior + ")" : ""));
        return guardada;
    }

    /** Las tarifas no se borran (los pagos antiguos las referencian): se desactivan. */
    @Transactional
    public Tarifa cambiarActivo(Long id, boolean activo) {
        Tarifa tarifa = tarifaRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Tarifa no encontrada."));
        tarifa.setActivo(activo);
        tarifa.setFechaActualizacion(LocalDateTime.now());
        auditLogService.registrarActual(activo ? "ACTIVAR" : "DESACTIVAR", "Tarifa", id,
                (activo ? "Activó" : "Desactivó") + " la tarifa " + tarifa.getNombre());
        return tarifaRepository.save(tarifa);
    }

    /**
     * Tarifario inicial si la tabla está vacía. Son precios de referencia (con IGV):
     * el administrador debe revisarlos en Admin > Tarifario.
     */
    @Transactional
    public void crearTarifarioInicialSiVacio() {
        if (tarifaRepository.count() > 0) {
            return;
        }
        tarifaRepository.saveAll(List.of(
                new Tarifa("Consulta general", "Evaluación clínica general", new BigDecimal("50.00")),
                new Tarifa("Control / seguimiento", "Control posterior a tratamiento", new BigDecimal("30.00")),
                new Tarifa("Vacunación", "Aplicación de vacuna (incluye biológico)", new BigDecimal("40.00")),
                new Tarifa("Desparasitación", "Desparasitación interna o externa", new BigDecimal("30.00")),
                new Tarifa("Baño y grooming", "Baño, corte y limpieza", new BigDecimal("45.00")),
                new Tarifa("Emergencia", "Atención de emergencia", new BigDecimal("120.00")),
                new Tarifa("Otros servicios", "Servicio no listado: detallar en observaciones", new BigDecimal("50.00"))));
    }
}
