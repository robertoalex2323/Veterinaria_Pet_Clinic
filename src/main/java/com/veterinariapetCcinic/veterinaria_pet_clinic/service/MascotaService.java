package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.MascotaRepository;

@Service
public class MascotaService {

    private final MascotaRepository mascotaRepository;
    private final ClienteRepository clienteRepository;
    private final AuditLogService auditLogService;

    public MascotaService(MascotaRepository mascotaRepository, ClienteRepository clienteRepository,
                          AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
        this.mascotaRepository = mascotaRepository;
        this.clienteRepository = clienteRepository;
    }

    @Transactional
    public Mascota guardar(Mascota mascota) {
        boolean nueva = mascota.getId() == null;
        Mascota guardada = mascotaRepository.save(mascota);
        auditLogService.registrarActual(nueva ? "CREAR" : "EDITAR", "Mascota", guardada.getId(),
                (nueva ? "Registró a la mascota " : "Actualizó a la mascota ") + guardada.getNombre());
        return guardada;
    }

    @Transactional
    public Mascota registrarMascota(Long clienteId, Mascota mascota) {
        Optional<?> optional = clienteRepository.findById(clienteId);
        if (optional.isPresent()) {
            Cliente cliente = (Cliente) optional.get();
            mascota.setCliente(cliente);
            Mascota guardada = mascotaRepository.save(mascota);
            auditLogService.registrarActual("CREAR", "Mascota", guardada.getId(),
                    "Registró a la mascota " + guardada.getNombre() + " del cliente " + cliente.getNombre());
            return guardada;
        }
        throw new RuntimeException("Cliente no encontrado");
    }

    @Transactional
    public Mascota actualizar(Mascota mascota) {
        Mascota existente = buscarPorId(mascota.getId());
        existente.setNombre(mascota.getNombre());
        existente.setEspecie(mascota.getEspecie());
        existente.setRaza(mascota.getRaza());
        existente.setFechaNacimiento(mascota.getFechaNacimiento());
        existente.setSexo(mascota.getSexo());
        existente.setEdad(mascota.getEdad());

        existente.setAlergias(mascota.getAlergias());
        existente.setColor(mascota.getColor());
        existente.setPeso(mascota.getPeso());
        existente.setFotoUrl(mascota.getFotoUrl());
        Mascota guardada = mascotaRepository.save(existente);
        auditLogService.registrarActual("EDITAR", "Mascota", guardada.getId(), "Actualizó a la mascota " + guardada.getNombre());
        return guardada;
    }

    public Mascota buscarPorId(Long id) {
        Optional<?> optional = mascotaRepository.findById(id);
        if (optional.isPresent()) {
            return (Mascota) optional.get();
        }
        throw new RuntimeException("Mascota no encontrada con ID: " + id);
    }

    public Mascota buscarPorIdConCliente(Long id) {
        Optional<?> optional = mascotaRepository.findByIdWithCliente(id);
        if (optional.isPresent()) {
            return (Mascota) optional.get();
        }
        throw new RuntimeException("Mascota no encontrada con ID: " + id);
    }

    public List<Mascota> listarTodos() {
        return mascotaRepository.findAll();
    }

    public List<Mascota> listarTodosConCliente() {
        return mascotaRepository.findAllWithCliente();
    }

    public List<Mascota> buscarPorCliente(Long clienteId) {
        return mascotaRepository.findByClienteId(clienteId);
    }

    public List<Mascota> buscarPorNombre(String nombre) {
        return mascotaRepository.findByNombreContainingIgnoreCase(nombre);
    }

    public long contarMascotas() {
        return mascotaRepository.count();
    }

    public long contarMascotasPorCliente(Long clienteId) {
        return mascotaRepository.countByClienteId(clienteId);
    }

    @Transactional
    public Mascota darDeBaja(Long id) {
        Mascota mascota = buscarPorId(id);
        mascota.setActivo(false);
        mascota.setFechaBaja(LocalDate.now());
        Mascota guardada = mascotaRepository.save(mascota);
        auditLogService.registrarActual("DAR_DE_BAJA", "Mascota", id, "Dio de baja a la mascota " + guardada.getNombre());
        return guardada;
    }

    @Transactional
    public Mascota readmitir(Long id) {
        Mascota mascota = buscarPorId(id);
        mascota.setActivo(true);
        mascota.setFechaBaja(null);
        Mascota guardada = mascotaRepository.save(mascota);
        auditLogService.registrarActual("READMITIR", "Mascota", id, "Readmitió a la mascota " + guardada.getNombre());
        return guardada;
    }

    @Transactional
    public void eliminar(Long id) {
        mascotaRepository.deleteById(id);
        auditLogService.registrarActual("ELIMINAR", "Mascota", id, "Eliminó la mascota");
    }
}
