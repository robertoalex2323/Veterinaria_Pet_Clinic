package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DocumentoIdentidad;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.MascotaRepository;

@Service
public class ClienteService {
    
    private final ClienteRepository clienteRepository;
    private final MascotaRepository mascotaRepository;
    private final AuditLogService auditLogService;
    
    public ClienteService(ClienteRepository clienteRepository, MascotaRepository mascotaRepository,
                          AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
        this.clienteRepository = clienteRepository;
        this.mascotaRepository = mascotaRepository;
    }
    
    @Transactional
    public Cliente guardar(Cliente cliente) {
        asignarDocumentoObligatorio(cliente, cliente, null);
        if (clienteRepository.existsByTelefono(cliente.getTelefono())) {
            throw new RuntimeException("Ya existe un cliente con este número de teléfono");
        }
        cliente.setFechaRegistro(LocalDateTime.now());
        Cliente guardado = clienteRepository.save(cliente);
        auditLogService.registrarActual("CREAR", "Cliente", guardado.getId(), "Registró al cliente " + guardado.getNombre());
        return guardado;
    }
    
    @Transactional
    public Cliente registrarClienteConMascota(Cliente cliente, Mascota mascota) {
        Cliente clienteGuardado = guardar(cliente);
        mascota.setCliente(clienteGuardado);
        mascotaRepository.save(mascota);
        return clienteGuardado;
    }
    
    @Transactional
    public Cliente actualizar(Cliente cliente) {
        Cliente existente = buscarPorId(cliente.getId());
        if (cliente.getTelefono() != null && !cliente.getTelefono().equals(existente.getTelefono())
                && clienteRepository.existsByTelefono(cliente.getTelefono())) {
            throw new RuntimeException("Ya existe otro cliente con el teléfono " + cliente.getTelefono());
        }
        if (existente.isTieneDocumento()) {
            // El documento no se puede modificar una vez registrado
            String numeroEnviado = DocumentoIdentidad.normalizarNumero(cliente.getDocumentoNumero());
            if (numeroEnviado != null && !numeroEnviado.equals(existente.getDocumentoNumero())) {
                throw new IllegalArgumentException("El documento de identidad no se puede modificar una vez registrado.");
            }
        } else {
            // Clientes antiguos sin documento: se completa una sola vez
            asignarDocumentoObligatorio(existente, cliente, existente.getId());
        }
        existente.setNombre(cliente.getNombre());
        existente.setTelefono(cliente.getTelefono());
        existente.setEmail(cliente.getEmail());
        existente.setDireccion(cliente.getDireccion());
        existente.setLatitud(cliente.getLatitud());
        existente.setLongitud(cliente.getLongitud());
        Cliente guardado = clienteRepository.save(existente);
        auditLogService.registrarActual("EDITAR", "Cliente", guardado.getId(), "Actualizó al cliente " + guardado.getNombre());
        return guardado;
    }
    
    /**
     * Valida el documento enviado (obligatorio) y lo copia al cliente destino.
     * Lanza IllegalArgumentException si falta, no es válido o pertenece a otro cliente.
     */
    private void asignarDocumentoObligatorio(Cliente destino, Cliente datos, Long idPropio) {
        String tipo = DocumentoIdentidad.normalizarTipo(datos.getDocumentoTipo());
        String numero = DocumentoIdentidad.normalizarNumero(datos.getDocumentoNumero());
        String error = DocumentoIdentidad.validar(tipo, numero);
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        clienteRepository.findByDocumentoNumero(numero).ifPresent(otro -> {
            if (idPropio == null || !otro.getId().equals(idPropio)) {
                throw new IllegalArgumentException("El " + DocumentoIdentidad.etiqueta(tipo) + " " + numero
                        + " ya está registrado a nombre de " + otro.getNombre() + ".");
            }
        });
        destino.setDocumentoTipo(tipo);
        destino.setDocumentoNumero(numero);
    }

    /** Cliente que ya tiene registrado ese número de documento (para avisar en el formulario). */
    public Optional<Cliente> buscarPorDocumento(String numero) {
        String limpio = DocumentoIdentidad.normalizarNumero(numero);
        return limpio == null ? Optional.empty() : clienteRepository.findByDocumentoNumero(limpio);
    }

    @SuppressWarnings("unchecked")
    public Cliente buscarPorId(Long id) {
        Optional<?> optional = clienteRepository.findById(id);
        if (optional.isPresent()) {
            return (Cliente) optional.get();
        }
        throw new RuntimeException("Cliente no encontrado con ID: " + id);
    }
    
    @SuppressWarnings("unchecked")
    public Cliente buscarPorTelefono(String telefono) {
        Optional<?> optional = clienteRepository.findByTelefono(telefono);
        if (optional.isPresent()) {
            return (Cliente) optional.get();
        }
        throw new RuntimeException("Cliente no encontrado con teléfono: " + telefono);
    }
    
    @SuppressWarnings("unchecked")
    public List<Cliente> listarTodos() {
        List<?> resultado = clienteRepository.findAll();
        return (List<Cliente>) resultado;
    }
    
    @SuppressWarnings("unchecked")
    public List<Cliente> buscarClientes(String nombre) {
        if (nombre != null && !nombre.isEmpty()) {
            List<?> resultado = clienteRepository.buscarGeneral(nombre.trim());
            return (List<Cliente>) resultado;
        }
        List<?> resultado = clienteRepository.findAll();
        return (List<Cliente>) resultado;
    }
    
    @SuppressWarnings("unchecked")
    public Cliente obtenerClienteConMascotas(Long id) {
        Optional<?> optional = clienteRepository.findByIdWithMascotas(id);
        if (optional.isPresent()) {
            return (Cliente) optional.get();
        }
        throw new RuntimeException("Cliente no encontrado");
    }
    
    public long contarClientes() {
        return clienteRepository.count();
    }
    
    @Transactional
    public void eliminar(Long id) {
        Cliente cliente = buscarPorId(id);
        String nombre = cliente.getNombre();
        // Los pagos son registros contables: un cliente con pagos no se borra
        if (clienteRepository.tienePagos(id)) {
            throw new IllegalStateException("el cliente tiene pagos registrados y su historial contable debe conservarse.");
        }
        clienteRepository.delete(cliente);
        auditLogService.registrarActual("ELIMINAR", "Cliente", id, "Eliminó al cliente " + nombre);
    }
}