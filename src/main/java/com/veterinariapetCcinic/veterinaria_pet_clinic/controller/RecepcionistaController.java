package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cita;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DocumentoIdentidad;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Pago;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;

import com.veterinariapetCcinic.veterinaria_pet_clinic.service.AgendaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.CitaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ClienteService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ComprobantePagoPdfService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MascotaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.NotificacionService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PagoService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.TarifaService;

@Controller
@RequestMapping("/recepcionista")
public class RecepcionistaController {

    private static final Logger log = LoggerFactory.getLogger(RecepcionistaController.class);

    // Regex para validación de formato de correo electrónico
    private static final String EMAIL_REGEX = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$";
    private static final Pattern EMAIL_PATTERN = Pattern.compile(EMAIL_REGEX);

    // Regex para validación de teléfono (solo dígitos)
    private static final String PHONE_REGEX = "^[0-9]+$";
    private static final Pattern PHONE_PATTERN = Pattern.compile(PHONE_REGEX);
    
    // Longitud mínima para el teléfono
    private static final int MIN_PHONE_LENGTH = 9;

    private final ClienteService clienteService;
    private final MascotaService mascotaService;
    private final CitaService citaService;
    private final PagoService pagoService;
    private final AgendaService agendaService;
    private final NotificacionService notificacionService;
    private final UsuarioRepository usuarioRepository;
    private final org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder passwordEncoder;
    private final ComprobantePagoPdfService comprobantePagoPdfService;
    private final TarifaService tarifaService;

    // Constructor con inyección de dependencias
    public RecepcionistaController(ClienteService clienteService,
                                   MascotaService mascotaService,
                                   CitaService citaService,
                                   PagoService pagoService,
                                   AgendaService agendaService,
                                   NotificacionService notificacionService,
                                   UsuarioRepository usuarioRepository,
                                   org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder passwordEncoder,
                                   ComprobantePagoPdfService comprobantePagoPdfService,
                                   TarifaService tarifaService) {
        this.comprobantePagoPdfService = comprobantePagoPdfService;
        this.tarifaService = tarifaService;


        this.clienteService = clienteService;
        this.mascotaService = mascotaService;
        this.citaService = citaService;
        this.pagoService = pagoService;
        this.agendaService = agendaService;
        this.notificacionService = notificacionService;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    private String getNombreUsuario() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "Recepcionista";
    }

    /**
     * Muestra el mensaje al usuario (alerta + campanita con sonido) y lo difunde
     * en tiempo real al resto de usuarios conectados.
     */
    private void notificar(RedirectAttributes ra, String tipo, String mensaje) {
        String flash = "error".equals(tipo) ? "error" : ("info".equals(tipo) || "warning".equals(tipo) ? "info" : "success");
        ra.addFlashAttribute(flash, mensaje);
        if (!"error".equals(tipo)) {
            try {
                notificacionService.enviarNotificacionUI(tipo, mensaje);
            } catch (Exception e) {
                log.warn("No se pudo difundir la notificación: {}", e.getMessage());
            }
        }
    }

    /** Valida los datos del cliente. Devuelve el mensaje de error o null si todo es correcto. */
    private String validarCliente(Cliente cliente) {
        if (cliente.getNombre() == null || cliente.getNombre().trim().length() < 3) {
            return "El nombre completo debe tener al menos 3 caracteres.";
        }
        if (cliente.getEmail() != null && !cliente.getEmail().isBlank() && !isValidEmail(cliente.getEmail())) {
            return "Formato de correo electrónico inválido. Por favor, ingrese un email válido.";
        }
        String telefono = cliente.getTelefono();
        if (telefono == null || telefono.trim().isEmpty()) {
            return "El teléfono no puede estar vacío.";
        }
        if (!PHONE_PATTERN.matcher(telefono.trim()).matches()) {
            return "El teléfono solo debe contener números.";
        }
        if (telefono.trim().length() < MIN_PHONE_LENGTH) {
            return "El teléfono debe tener al menos " + MIN_PHONE_LENGTH + " dígitos.";
        }
        return null;
    }

    private void normalizarCliente(Cliente cliente) {
        if (cliente.getNombre() != null) cliente.setNombre(cliente.getNombre().trim().replaceAll("\\s+", " "));
        if (cliente.getTelefono() != null) cliente.setTelefono(cliente.getTelefono().trim());
        if (cliente.getEmail() != null) {
            String email = cliente.getEmail().trim().toLowerCase();
            cliente.setEmail(email.isEmpty() ? null : email);
        }
        if (cliente.getDireccion() != null) {
            String dir = cliente.getDireccion().trim();
            cliente.setDireccion(dir.isEmpty() ? null : dir);
        }
        cliente.setDocumentoTipo(DocumentoIdentidad.normalizarTipo(cliente.getDocumentoTipo()));
        cliente.setDocumentoNumero(DocumentoIdentidad.normalizarNumero(cliente.getDocumentoNumero()));
    }

    private boolean isValidEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            return false;
        }
        return EMAIL_PATTERN.matcher(email.trim()).matches();
    }

    private boolean isValidPhone(String telefono) {
        // Validar que no sea null o vacío
        if (telefono == null || telefono.trim().isEmpty()) {
            return false;
        }
        
        String phoneTrimmed = telefono.trim();
        
        // Validar que solo contenga números
        if (!PHONE_PATTERN.matcher(phoneTrimmed).matches()) {
            return false;
        }
        
        // Validar longitud mínima
        return phoneTrimmed.length() >= MIN_PHONE_LENGTH;
    }

    // ============ DASHBOARD ============
    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        String username = getNombreUsuario();
        model.addAttribute("nombreUsuario", username);

        usuarioRepository.findByUsername(username).ifPresent(usuario -> {
            model.addAttribute("nombreCompleto", usuario.getNombre());
        });

        try {
            model.addAttribute("totalClientes", clienteService.contarClientes());
            model.addAttribute("totalMascotas", mascotaService.contarMascotas());
            model.addAttribute("citasHoy", citaService.contarCitasHoy());

            BigDecimal ingresosHoy = pagoService.getTotalPagosDelDia();
            model.addAttribute("ingresosHoy", ingresosHoy != null ? ingresosHoy : BigDecimal.ZERO);

            List<Cita> proximasCitas = citaService.obtenerCitasDelDia(LocalDate.now());
            // Inicializar relaciones para evitar LazyInitializationException
            if (proximasCitas != null) {
                for (Cita c : proximasCitas) {
                    if (c.getMascota() != null) {
                        c.getMascota().getNombre();
                        if (c.getMascota().getCliente() != null) {
                            c.getMascota().getCliente().getNombre();
                        }
                    }
                }
            }
            model.addAttribute("proximasCitas", proximasCitas != null ? proximasCitas : new ArrayList<>());

            List<Pago> ultimosPagos = pagoService.obtenerPagosDelDia();
            model.addAttribute("ultimosPagos", ultimosPagos != null ? ultimosPagos : new ArrayList<>());
        } catch (Exception e) {
            log.error("Error al cargar dashboard: {}", e.getMessage(), e);
            model.addAttribute("error", "Error al cargar datos del dashboard: " + e.getMessage());
            model.addAttribute("totalClientes", 0L);
            model.addAttribute("totalMascotas", 0L);
            model.addAttribute("citasHoy", 0L);
            model.addAttribute("ingresosHoy", 0.0);
            model.addAttribute("proximasCitas", new ArrayList<>());
            model.addAttribute("ultimosPagos", new ArrayList<>());
        }

        return "Recepcionista/dashboard";
    }

    // ============ GESTIÓN DE CLIENTES ============
    @GetMapping("/clientes")
    public String listarClientes(@RequestParam(required = false) String buscar, Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());

        List<Cliente> clientes;
        if (buscar != null && !buscar.isEmpty()) {
            clientes = clienteService.buscarClientes(buscar);
        } else {
            clientes = clienteService.listarTodos();
        }
        model.addAttribute("clientes", clientes != null ? clientes : new ArrayList<>());
        model.addAttribute("buscar", buscar);
        return "Recepcionista/clientes";
    }

    @GetMapping("/clientes/nuevo")
    public String nuevoClienteForm(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("cliente", new Cliente());
        model.addAttribute("documentoBloqueado", false);
        return "Recepcionista/cliente-form";
    }

    /** Aviso en vivo del formulario: ¿ese DNI/CE ya pertenece a otro cliente? */
    @GetMapping("/clientes/verificar-documento")
    @ResponseBody
    public Map<String, Object> verificarDocumento(@RequestParam(required = false) String numero,
                                                  @RequestParam(required = false) Long excluirId) {
        Map<String, Object> respuesta = new HashMap<>();
        clienteService.buscarPorDocumento(numero)
                .filter(c -> excluirId == null || !c.getId().equals(excluirId))
                .ifPresentOrElse(c -> {
                    respuesta.put("existe", true);
                    respuesta.put("id", c.getId());
                    respuesta.put("nombre", c.getNombre());
                }, () -> respuesta.put("existe", false));
        return respuesta;
    }

    @PostMapping("/clientes/guardar")
    public String guardarCliente(@ModelAttribute Cliente cliente, Model model, RedirectAttributes redirectAttributes) {
        normalizarCliente(cliente);
        String error = validarCliente(cliente);
        if (error == null) {
            try {
                clienteService.guardar(cliente);
                log.info("Cliente guardado exitosamente con teléfono: {}", cliente.getTelefono());
                notificar(redirectAttributes, "success", "Cliente «" + cliente.getNombre() + "» registrado correctamente");
                return "redirect:/recepcionista/clientes";
            } catch (Exception e) {
                log.error("Error al guardar cliente: {}", e.getMessage(), e);
                error = e.getMessage();
            }
        }
        // Se vuelve a mostrar el formulario con los datos ingresados para no perderlos
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("cliente", cliente);
        model.addAttribute("documentoBloqueado", false);
        model.addAttribute("error", error);
        return "Recepcionista/cliente-form";
    }

    @GetMapping("/clientes/editar/{id}")
    public String editarClienteForm(@PathVariable Long id, Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        try {
            Cliente cliente = clienteService.buscarPorId(id);
            model.addAttribute("cliente", cliente);
            model.addAttribute("documentoBloqueado", cliente.isTieneDocumento());
        } catch (Exception e) {
            log.error("Error al editar cliente {}: {}", id, e.getMessage(), e);
            model.addAttribute("error", "Cliente no encontrado");
            return "redirect:/recepcionista/clientes";
        }
        return "Recepcionista/cliente-form";
    }

    @PostMapping("/clientes/actualizar/{id}")
    public String actualizarCliente(@PathVariable Long id, @ModelAttribute Cliente cliente, Model model,
            RedirectAttributes redirectAttributes) {
        cliente.setId(id);
        normalizarCliente(cliente);
        String error = validarCliente(cliente);
        if (error == null) {
            try {
                clienteService.actualizar(cliente);
                log.info("Cliente actualizado exitosamente con teléfono: {}", cliente.getTelefono());
                notificar(redirectAttributes, "success", "Cliente «" + cliente.getNombre() + "» actualizado correctamente");
                return "redirect:/recepcionista/clientes";
            } catch (Exception e) {
                log.error("Error al actualizar cliente {}: {}", id, e.getMessage(), e);
                error = e.getMessage();
            }
        }
        // El documento ya registrado se vuelve a mostrar tal como está guardado (bloqueado)
        boolean bloqueado = false;
        try {
            Cliente guardado = clienteService.buscarPorId(id);
            bloqueado = guardado.isTieneDocumento();
            if (bloqueado) {
                cliente.setDocumentoTipo(guardado.getDocumentoTipo());
                cliente.setDocumentoNumero(guardado.getDocumentoNumero());
            }
        } catch (Exception ignored) {
            // si no existe, el formulario se muestra igual con el mensaje de error
        }
        model.addAttribute("documentoBloqueado", bloqueado);
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("cliente", cliente);
        model.addAttribute("error", error);
        return "Recepcionista/cliente-form";
    }

    @GetMapping("/clientes/eliminar/{id}")
    public String eliminarCliente(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            String nombre = clienteService.buscarPorId(id).getNombre();
            clienteService.eliminar(id);
            notificar(redirectAttributes, "warning", "Cliente «" + nombre + "» eliminado");
        } catch (Exception e) {
            log.error("Error al eliminar cliente {}: {}", id, e.getMessage(), e);
            notificar(redirectAttributes, "error", "No se pudo eliminar el cliente: " + e.getMessage());
        }
        return "redirect:/recepcionista/clientes";
    }

    @GetMapping("/clientes/ver/{id}")
    public String verCliente(@PathVariable Long id, Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        try {
            Cliente cliente = clienteService.obtenerClienteConMascotas(id);
            model.addAttribute("cliente", cliente);
        } catch (Exception e) {
            log.error("Error al ver cliente {}: {}", id, e.getMessage(), e);
            model.addAttribute("error", "Cliente no encontrado");
            return "redirect:/recepcionista/clientes";
        }
        return "Recepcionista/cliente-detalle";
    }

    // ============ GESTIÓN DE MASCOTAS ============
    @GetMapping("/mascotas")
    public String listarMascotas(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Mascota> mascotas = mascotaService.listarTodos();
        model.addAttribute("mascotas", mascotas != null ? mascotas : new ArrayList<>());
        return "Recepcionista/mascotas";
    }

    @GetMapping("/mascotas/nuevo")
    public String nuevaMascotaForm(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("mascota", new Mascota());
        model.addAttribute("clientes", clienteService.listarTodos());
        return "Recepcionista/mascota-form";
    }

    @PostMapping("/mascotas/guardar")
    public String guardarMascota(@ModelAttribute Mascota mascota, @RequestParam Long clienteId,
            RedirectAttributes redirectAttributes) {
        try {
            mascotaService.registrarMascota(clienteId, mascota);
            notificar(redirectAttributes, "success", "Mascota «" + mascota.getNombre() + "» registrada correctamente");
        } catch (Exception e) {
            log.error("Error al guardar mascota: {}", e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/recepcionista/mascotas";
    }

    @GetMapping("/mascotas/editar/{id}")
    public String editarMascotaForm(@PathVariable Long id, Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        try {
            Mascota mascota = mascotaService.buscarPorId(id);
            model.addAttribute("mascota", mascota);
            model.addAttribute("clientes", clienteService.listarTodos());
        } catch (Exception e) {
            log.error("Error al editar mascota {}: {}", id, e.getMessage(), e);
            model.addAttribute("error", "Mascota no encontrada");
            return "redirect:/recepcionista/mascotas";
        }
        return "Recepcionista/mascota-form";
    }

    @PostMapping("/mascotas/actualizar/{id}")
    public String actualizarMascota(@PathVariable Long id, @ModelAttribute Mascota mascota,
            RedirectAttributes redirectAttributes) {
        try {
            mascota.setId(id);
            mascotaService.actualizar(mascota);
            notificar(redirectAttributes, "success", "Mascota «" + mascota.getNombre() + "» actualizada correctamente");
        } catch (Exception e) {
            log.error("Error al actualizar mascota {}: {}", id, e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/recepcionista/mascotas";
    }

    @GetMapping("/mascotas/eliminar/{id}")
    public String eliminarMascota(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            String nombreMascota = mascotaService.buscarPorId(id).getNombre();
            mascotaService.eliminar(id);
            notificar(redirectAttributes, "warning", "Mascota «" + nombreMascota + "» eliminada");
        } catch (Exception e) {
            log.error("Error al eliminar mascota {}: {}", id, e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/recepcionista/mascotas";
    }

    // ============ GESTIÓN DE CITAS ============
    @GetMapping("/citas")
    public String listarCitas(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());

        if (fecha == null) {
            fecha = LocalDate.now();
        }

        List<Cita> citas = citaService.obtenerCitasDelDia(fecha);
        // Inicializar relaciones
        if (citas != null) {
            for (Cita c : citas) {
                if (c.getMascota() != null) {
                    c.getMascota().getNombre();
                    if (c.getMascota().getCliente() != null) {
                        c.getMascota().getCliente().getNombre();
                    }
                }
            }
        }
        model.addAttribute("citas", citas != null ? citas : new ArrayList<>());
        model.addAttribute("fecha", fecha);
        model.addAttribute("colaEspera", false);
        model.addAttribute("currentPage", "citas");
        return "Recepcionista/citas";
    }

    @GetMapping("/cola-espera")
    public String listarColaEspera(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("colaEspera", true);

        if (fecha == null) {
            fecha = LocalDate.now();
        }

        List<Cita> citas = citaService.obtenerCitasDelDia(fecha).stream()
                .filter(cita -> "AGENDADA".equalsIgnoreCase(cita.getEstado())
                        || "CONFIRMADA".equalsIgnoreCase(cita.getEstado())
                        || "EN_ESPERA".equalsIgnoreCase(cita.getEstado()))
                .toList();
        model.addAttribute("citas", citas);
        model.addAttribute("fecha", fecha);
        model.addAttribute("currentPage", "cola-espera");
        return "Recepcionista/citas";
    }

    @GetMapping("/citas/nueva")
    public String nuevaCitaForm(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("cita", new Cita());
        model.addAttribute("mascotas", mascotaService.listarTodos());
        return "Recepcionista/cita-form";
    }

    @PostMapping("/citas/guardar")
    public String guardarCita(@RequestParam Long mascotaId,
            @RequestParam String fecha,
            @RequestParam String hora,
            @RequestParam(required = false) Long veterinarioId,
            @RequestParam(required = false) String motivo,
            @RequestParam(required = false) Long reprogramarDesdeId,
            @RequestParam(required = false) String motivoReprogramacion,
            RedirectAttributes redirectAttributes) {
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
            LocalDateTime nuevaFechaHora = LocalDateTime.parse(fecha + " " + hora, formatter);

            // --- Flujo de reprogramación ---
            if (reprogramarDesdeId != null) {
                if (motivoReprogramacion == null || motivoReprogramacion.isBlank()) {
                    motivoReprogramacion = "Reprogramada por recepcionista";
                }
                Cita nueva;
                // Evita que un doble clic reprograme dos veces la misma cita
                synchronized (CitaService.LOCK_AGENDAMIENTO) {
                    nueva = citaService.reprogramarCita(reprogramarDesdeId, nuevaFechaHora, motivoReprogramacion);
                }
                // Mismo texto que difunde NotificacionService (la campanita lo deduplica)
                redirectAttributes.addFlashAttribute("info", "Cita reprogramada: "
                        + (nueva.getMascota() != null ? nueva.getMascota().getNombre() : "Mascota"));
                return "redirect:/recepcionista/citas";
            }

            // --- Flujo normal de agendar ---
            Mascota mascota = mascotaService.buscarPorId(mascotaId);

            Cita cita = new Cita();
            cita.setMascota(mascota);
            cita.setMotivo(motivo);
            cita.setEstado("AGENDADA");
            cita.setFechaHora(nuevaFechaHora);

            if (veterinarioId == null) {
                throw new RuntimeException("Debe seleccionar un horario que tenga veterinario asignado.");
            }
            Usuario veterinario = usuarioRepository.findById(veterinarioId)
                    .orElseThrow(() -> new RuntimeException("Veterinario no encontrado."));
            cita.setVeterinario(veterinario);

            // Se valida el turno del veterinario elegido (varios veterinarios pueden atender a la misma hora)
            com.veterinariapetCcinic.veterinaria_pet_clinic.model.Agenda agendaDisponible = agendaService
                    .buscarAgendaDisponible(nuevaFechaHora.toLocalDate(), nuevaFechaHora.toLocalTime(), veterinarioId);
            if (agendaDisponible == null) {
                throw new RuntimeException("El horario seleccionado ya no está disponible para " + veterinario.getNombre() + ".");
            }

            Cita guardada;
            // Evita citas duplicadas por doble clic: la validación y el guardado se hacen de a uno
            synchronized (CitaService.LOCK_AGENDAMIENTO) {
                guardada = citaService.guardar(cita);
            }
            // Mismo texto que difunde NotificacionService.enviarConfirmacionCita (la campanita lo deduplica)
            redirectAttributes.addFlashAttribute("success", "Cita agendada: " + mascota.getNombre() + " el "
                    + guardada.getFechaHora().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
            return "redirect:/recepcionista/citas?fecha=" + guardada.getFechaHora().toLocalDate();
        } catch (Exception e) {
            log.error("Error al guardar cita: {}", e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", "Error al agendar cita: " + e.getMessage());
            return "redirect:/recepcionista/citas/nueva";
        }
    }

    @GetMapping("/citas/editar/{id}")
    public String editarCitaForm(@PathVariable Long id, Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        try {
            Cita cita = citaService.buscarPorId(id);
            model.addAttribute("cita", cita);
            model.addAttribute("mascotas", mascotaService.listarTodos());
            return "Recepcionista/cita-form";
        } catch (Exception e) {
            log.error("Error al editar cita {}: {}", id, e.getMessage(), e);
            model.addAttribute("error", "Cita no encontrada");
            return "redirect:/recepcionista/citas";
        }
    }

    @PostMapping("/citas/actualizar/{id}")
    public String actualizarCita(@PathVariable Long id,
            @RequestParam String fecha,
            @RequestParam String hora,
            @RequestParam(required = false) String motivo,
            @RequestParam(required = false) Long veterinarioId,
            RedirectAttributes redirectAttributes) {
        try {
            Cita cita = citaService.buscarPorId(id);
            cita.setMotivo(motivo);

            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
            LocalDateTime fechaHora = LocalDateTime.parse(fecha + " " + hora, formatter);
            cita.setFechaHora(fechaHora);

            if (veterinarioId != null) {
                Usuario vet = usuarioRepository.findById(veterinarioId).orElse(null);
                cita.setVeterinario(vet);
            }

            citaService.actualizar(cita);
            notificar(redirectAttributes, "success", "Cita de «" + (cita.getMascota() != null ? cita.getMascota().getNombre() : "mascota")
                    + "» actualizada correctamente");
        } catch (Exception e) {
            log.error("Error al actualizar cita {}: {}", id, e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", "Error al actualizar cita: " + e.getMessage());
        }
        return "redirect:/recepcionista/citas";
    }

    @GetMapping("/citas/cancelar/{id}")
    public String cancelarCita(@PathVariable Long id, @RequestParam(required = false) String motivo,
            RedirectAttributes redirectAttributes) {
        try {
            String motivoCancelacion = motivo != null ? motivo : "Cancelada por recepcionista";
            citaService.cancelarCita(id, motivoCancelacion);
            Cita cancelada = citaService.buscarPorId(id);
            // Mismo texto que difunde NotificacionService.enviarCancelacionCita (la campanita lo deduplica)
            redirectAttributes.addFlashAttribute("info", "Cita cancelada: "
                    + (cancelada.getMascota() != null ? cancelada.getMascota().getNombre() : "Mascota") + " el "
                    + cancelada.getFechaHora().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
        } catch (Exception e) {
            log.error("Error al cancelar cita {}: {}", id, e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/recepcionista/citas";
    }

    @PostMapping("/citas/{id}/espera")
    public String marcarCitaEnEspera(@PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(required = false) String origen,
            RedirectAttributes redirectAttributes) {
        try {
            Cita cita = citaService.marcarEnSalaDeEspera(id);
            if (fecha == null && cita.getFechaHora() != null) {
                fecha = cita.getFechaHora().toLocalDate();
            }
            notificar(redirectAttributes, "info", "Paciente «"
                    + (cita.getMascota() != null ? cita.getMascota().getNombre() : "") + "» en sala de espera");
        } catch (Exception e) {
            log.error("Error al registrar llegada de cita {}: {}", id, e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        String destino = "cola-espera".equals(origen) ? "/recepcionista/cola-espera" : "/recepcionista/citas";
        return "redirect:" + destino + (fecha != null ? "?fecha=" + fecha : "");
    }

    // ============ GESTIÓN DE AGENDA ============
    @GetMapping("/agenda")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public String verAgenda(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            Model model) {
        log.info("==> Entrando a verAgenda con fecha: {}", fecha);

        // Atributos para el fragmento
        String username = getNombreUsuario();
        model.addAttribute("nombreUsuario", username);

        usuarioRepository.findByUsername(username).ifPresent(usuario -> {
            model.addAttribute("nombreCompleto", usuario.getNombre());
            model.addAttribute("usuario", usuario);
            model.addAttribute("nombre", usuario.getNombre());
        });

        // Atributos de la página
        if (fecha == null) {
            fecha = LocalDate.now();
        }
        model.addAttribute("fecha", fecha);

        try {
            List<Cita> citasDelDia = citaService.obtenerCitasDelDia(fecha);
            if (citasDelDia == null) {
                citasDelDia = new ArrayList<>();
            }

            for (Cita c : citasDelDia) {
                if (c == null) {
                    continue;
                }

                if (c.getMascota() != null) {
                    c.getMascota().getNombre();
                    c.getMascota().getEspecie();

                    if (c.getMascota().getCliente() != null) {
                        c.getMascota().getCliente().getNombre();
                        c.getMascota().getCliente().getTelefono();
                    }
                }

                if (c.getVeterinario() != null) {
                    c.getVeterinario().getNombre();
                }

                // Forzar defaults para que Thymeleaf no choque con nulls
                if (c.getFechaHora() == null) {
                    log.warn("Cita ID {} tiene fechaHora null, se asignará now()", c.getId());
                    c.setFechaHora(LocalDateTime.now());
                }

                if (c.getEstado() == null) {
                    log.warn("Cita ID {} tiene estado null, se asignará 'AGENDADA'", c.getId());
                    c.setEstado("AGENDADA");
                }

                if (c.getMotivo() == null) {
                    c.setMotivo("");
                }

                if (c.getObservaciones() == null) {
                    c.setObservaciones("");
                }

                // tocar getters para inicializar relaciones (si aplica)
                c.getMotivo();
                c.getObservaciones();
            }

            model.addAttribute("citas", citasDelDia);
        } catch (Exception e) {
            log.error("Error al obtener citas", e);
            model.addAttribute("citas", new ArrayList<>());
            model.addAttribute("error", "Error al cargar citas: " + e.getMessage());
        }

        log.info("<== Saliendo de verAgenda");
        return "Recepcionista/agenda";
    }

    // ============ GESTIÓN DE PAGOS ============
    @GetMapping("/pagos")
    public String listarPagos(@RequestParam(required = false) Long citaId,
            @RequestParam(required = false) String nuevo,
            @RequestParam(required = false) Long clienteId, Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("abrirModalPago", nuevo != null);
        // Cobro iniciado desde la ficha del cliente: el modal se abre con el cliente elegido
        if (clienteId != null) {
            model.addAttribute("citaPreCliente", clienteId);
        }

        // Cobro iniciado desde una cita: el modal se abre con los datos precargados
        if (citaId != null) {
            try {
                if (pagoService.estaPagadaLaCita(citaId)) {
                    model.addAttribute("error", "La cita #" + citaId + " ya fue pagada.");
                } else {
                    Cita cita = citaService.buscarPorId(citaId);
                    model.addAttribute("citaPreId", citaId);
                    model.addAttribute("abrirModalPago", true);
                    model.addAttribute("citaPreMascota", cita.getMascota() != null ? cita.getMascota().getNombre() : "-");
                    model.addAttribute("citaPreCliente", cita.getMascota() != null && cita.getMascota().getCliente() != null
                            ? cita.getMascota().getCliente().getId() : null);
                    model.addAttribute("citaPreFecha", cita.getFechaHora() != null
                            ? cita.getFechaHora().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "-");
                }
            } catch (Exception e) {
                model.addAttribute("error", "No se encontró la cita #" + citaId);
            }
        }

        try {
            List<Pago> pagos = pagoService.listarTodos();
            model.addAttribute("pagos", pagos != null ? pagos : new ArrayList<>());

            model.addAttribute("totalPagos", pagoService.getTotalPagos());
            model.addAttribute("totalHoy", pagoService.getTotalPagosDelDia());
            model.addAttribute("pendientes", pagoService.contarPagosPendientes());

            model.addAttribute("clientes", clienteService.listarTodos());
            model.addAttribute("tarifas", tarifaService.listarActivas());
            model.addAttribute("montoBoletaConDocumento", Pago.MONTO_BOLETA_REQUIERE_DOCUMENTO);

        } catch (Exception e) {
            log.error("Error al listar pagos: {}", e.getMessage(), e);
            model.addAttribute("error", "Error al cargar los pagos: " + e.getMessage());
            model.addAttribute("pagos", new ArrayList<>());
            model.addAttribute("totalPagos", BigDecimal.ZERO);
            model.addAttribute("totalHoy", BigDecimal.ZERO);
            model.addAttribute("tarifas", List.of());
            model.addAttribute("pendientes", 0L);
        }

        return "Recepcionista/pagos";
    }

    @GetMapping("/pagos/nuevo")
    public String nuevoPagoForm(@RequestParam(required = false) Long citaId) {
        // El registro de pagos se hace desde el modal de la lista de pagos
        return "redirect:/recepcionista/pagos" + (citaId != null ? "?citaId=" + citaId : "?nuevo=1");
    }

    @GetMapping("/pagos/estado-cita/{citaId}")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> estadoCitaPagada(@PathVariable Long citaId) {
        Map<String, Object> resp = new HashMap<>();
        try {
            boolean pagada = pagoService.estaPagadaLaCita(citaId);
            resp.put("ok", true);
            resp.put("pagada", pagada);
        } catch (Exception e) {
            resp.put("ok", false);
            resp.put("error", e.getMessage());
        }
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/pagos/info-cita/{citaId}")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> infoCita(@PathVariable Long citaId) {

        Map<String, Object> info = new HashMap<>();
        try {
            Cita cita = citaService.buscarPorId(citaId);
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
            info.put("mascota", cita.getMascota() != null ? cita.getMascota().getNombre() : "-");
            info.put("cliente", cita.getMascota() != null && cita.getMascota().getCliente() != null
                    ? cita.getMascota().getCliente().getNombre() : "-");
            info.put("fechaHora", cita.getFechaHora() != null ? cita.getFechaHora().format(fmt) : "-");
            info.put("motivo", cita.getMotivo() != null ? cita.getMotivo() : "-");
            info.put("estado", cita.getEstado());
            // Dueño de la mascota: el formulario selecciona a este cliente (el servidor lo vuelve a validar)
            if (cita.getMascota() != null && cita.getMascota().getCliente() != null) {
                info.put("clienteId", cita.getMascota().getCliente().getId());
            }
            info.put("ok", true);
        } catch (Exception e) {
            info.put("ok", false);
            info.put("error", "Cita no encontrada con ID: " + citaId);
        }
        return ResponseEntity.ok(info);
    }
  
    @PostMapping("/pagos/guardar")
    public String guardarPago(@RequestParam(required = false) Long clienteId,
            @RequestParam(required = false) BigDecimal monto,
            @RequestParam(required = false) String metodoPago,
            @RequestParam(required = false) Long citaId,
            @RequestParam(required = false) Long tarifaId,
            @RequestParam(required = false) String observaciones,
            @RequestParam(required = false) String tipoComprobante,
            @RequestParam(required = false) String documentoTipo,
            @RequestParam(required = false) String documentoNumero,
            @RequestParam(required = false) String razonSocial,
            @RequestParam(required = false) String numeroComprobanteYape,
            @RequestParam(required = false) String numeroTarjeta,
            @RequestParam(required = false) MultipartFile voucherTransferencia,
            RedirectAttributes redirectAttributes) {

        String voucherGuardado = null;
        try {
            // Validaciones propias de cada método (las reglas del cobro están en PagoService.registrar)
            if ("Yape/Plin".equals(metodoPago) && (numeroComprobanteYape == null || numeroComprobanteYape.isBlank())) {
                throw new IllegalArgumentException("El N° de operación de Yape/Plin es obligatorio.");
            }
            // Tarjeta: solo se conservan marca y últimos 4 dígitos
            String digitosTarjeta = numeroTarjeta != null ? numeroTarjeta.replaceAll("\\D", "") : "";
            if ("Tarjeta".equals(metodoPago) && (digitosTarjeta.length() < 13 || digitosTarjeta.length() > 19)) {
                throw new IllegalArgumentException("Ingrese un número de tarjeta válido.");
            }
            if ("Transferencia".equals(metodoPago)) {
                if (voucherTransferencia == null || voucherTransferencia.isEmpty()) {
                    throw new IllegalArgumentException("Adjunte el voucher de la transferencia.");
                }
                voucherGuardado = guardarVoucherTransferencia(voucherTransferencia);
            }
            boolean esTarjeta = "Tarjeta".equals(metodoPago);

            Pago pago = pagoService.registrar(new PagoService.SolicitudPago(
                    clienteId, citaId, tarifaId, monto, metodoPago,
                    "Yape/Plin".equals(metodoPago) ? numeroComprobanteYape : null,
                    esTarjeta ? detectarMarcaTarjeta(digitosTarjeta) : null,
                    esTarjeta ? digitosTarjeta.substring(digitosTarjeta.length() - 4) : null,
                    voucherGuardado,
                    tipoComprobante, documentoTipo, documentoNumero, razonSocial, observaciones));
            Cliente cliente = pago.getCliente();

            // Enviar UN solo correo al cliente: el comprobante con el PDF adjunto.
            // Solo si el PDF no se pudo generar/enviar, se manda la confirmación simple como respaldo.
            boolean comprobanteEnviado = false;
            if (cliente.getEmail() != null && !cliente.getEmail().isBlank()) {
                try {
                    byte[] pdf = comprobantePagoPdfService.generarComprobantePago(pago, getNombreUsuario());
                    comprobanteEnviado = notificacionService.enviarComprobantePago(pago, pdf, pago.getComprobante() + ".pdf");
                } catch (Exception ex) {
                    log.error("Error al enviar comprobante por correo: {}", ex.getMessage(), ex);
                }
            }

            // Notificar UI (WebSocket) para que suene la campanita; el correo simple solo como respaldo
            notificacionService.enviarConfirmacionPago(cliente, pago.getMonto().doubleValue(), pago.getMetodoPago(), !comprobanteEnviado);

            // Mismo texto que difunde enviarConfirmacionPago (la campanita lo deduplica)
            redirectAttributes.addFlashAttribute("success",
                    "Pago registrado para " + cliente.getNombre() + ": S/ " + String.format("%.2f", pago.getMonto()));
            return "redirect:/recepcionista/pagos/ver/" + pago.getId();

        } catch (IllegalArgumentException | IllegalStateException e) {
            borrarVoucher(voucherGuardado);
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        } catch (Exception e) {
            borrarVoucher(voucherGuardado);
            log.error("Error al guardar pago: {}", e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", "Error al registrar el pago: " + e.getMessage());
        }
        // Al volver, se reabre el modal con la cita (si la había) para corregir el dato
        return "redirect:/recepcionista/pagos" + (citaId != null && citaId > 0 ? "?citaId=" + citaId : "?nuevo=1");
    }

    /** Si el cobro falla después de subir el voucher, no se deja el archivo huérfano. */
    private void borrarVoucher(String nombreArchivo) {
        if (nombreArchivo == null) return;
        try {
            Files.deleteIfExists(CARPETA_VOUCHERS.resolve(nombreArchivo).normalize());
        } catch (IOException e) {
            log.warn("No se pudo borrar el voucher {}: {}", nombreArchivo, e.getMessage());
        }
    }

    private static final Path CARPETA_VOUCHERS = com.veterinariapetCcinic.veterinaria_pet_clinic.config.RutasUploads.VOUCHERS;
    private static final Set<String> EXTENSIONES_VOUCHER = Set.of("jpg", "jpeg", "png", "webp", "pdf");
    private static final long TAMANO_MAXIMO_VOUCHER = 5L * 1024 * 1024; // 5 MB

    private static String detectarMarcaTarjeta(String digitos) {
        if (digitos.startsWith("4")) return "Visa";
        if (digitos.startsWith("34") || digitos.startsWith("37")) return "Amex";
        int d2 = Integer.parseInt(digitos.substring(0, 2));
        if (d2 >= 51 && d2 <= 55) return "Mastercard";
        return "Otra";
    }

    // Los vouchers se guardan fuera de /static para que no sean públicos
    private String guardarVoucherTransferencia(MultipartFile archivo) throws IOException {
        if (archivo.getSize() > TAMANO_MAXIMO_VOUCHER) {
            throw new IllegalArgumentException("El voucher supera el tamaño máximo permitido (5 MB).");
        }
        String nombreOriginal = archivo.getOriginalFilename();
        String extension = nombreOriginal != null && nombreOriginal.contains(".")
                ? nombreOriginal.substring(nombreOriginal.lastIndexOf('.') + 1).toLowerCase()
                : "";
        if (!EXTENSIONES_VOUCHER.contains(extension)) {
            throw new IllegalArgumentException("Formato de voucher no permitido. Use JPG, PNG, WEBP o PDF.");
        }
        Files.createDirectories(CARPETA_VOUCHERS);
        String nombreArchivo = UUID.randomUUID() + "." + extension;
        Path destino = CARPETA_VOUCHERS.resolve(nombreArchivo).normalize();
        if (!destino.startsWith(CARPETA_VOUCHERS)) {
            throw new IllegalArgumentException("Nombre de archivo inválido.");
        }
        try (InputStream in = archivo.getInputStream()) {
            Files.copy(in, destino, StandardCopyOption.REPLACE_EXISTING);
        }
        return nombreArchivo;
    }

    @GetMapping("/pagos/{id}/voucher")
    public ResponseEntity<Resource> verVoucher(@PathVariable Long id) {
        Pago pago;
        try {
            pago = pagoService.buscarPorId(id);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
        if (pago.getVoucherArchivo() == null) {
            return ResponseEntity.notFound().build();
        }
        Path ruta = CARPETA_VOUCHERS.resolve(pago.getVoucherArchivo()).normalize();
        if (!ruta.startsWith(CARPETA_VOUCHERS) || !Files.exists(ruta)) {
            return ResponseEntity.notFound().build();
        }
        MediaType tipo = ruta.toString().endsWith(".pdf")
                ? MediaType.APPLICATION_PDF
                : MediaTypeFactory.getMediaType(ruta.getFileName().toString()).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok()
                .contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"voucher_pago_" + id + "\"")
                .body(new FileSystemResource(ruta));
    }

    @GetMapping("/pagos/ver/{id}")
    public String verDetallePago(@PathVariable Long id, Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        usuarioRepository.findByUsername(getNombreUsuario())
                .ifPresent(u -> model.addAttribute("nombreUsuarioCompleto", u.getNombre()));


        try {
            Pago pago = pagoService.buscarPorId(id);
            model.addAttribute("pago", pago);
            return "Recepcionista/pago-detalle";
        } catch (Exception e) {
            log.error("Error al ver pago {}: {}", id, e.getMessage(), e);
            model.addAttribute("error", "Pago no encontrado");
            return "redirect:/recepcionista/pagos";
        }
    }

    @PostMapping("/pagos/actualizar-estado/{id}")
    public String actualizarEstadoPago(@PathVariable Long id,
            @RequestParam String estado,
            @RequestParam(required = false) String motivo,
            RedirectAttributes redirectAttributes) {
        try {
            Pago pago = pagoService.cambiarEstado(id, estado, motivo, getNombreUsuario());
            notificar(redirectAttributes, Pago.ANULADO.equals(pago.getEstado()) ? "warning" : "success",
                    "Pago " + (pago.getComprobante() != null ? pago.getComprobante() : "#" + id) + " actualizado a " + pago.getEstado());
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/recepcionista/pagos/ver/" + id;
        } catch (Exception e) {
            log.error("Error al actualizar estado de pago {}: {}", id, e.getMessage(), e);
            redirectAttributes.addFlashAttribute("error", "Error al actualizar el estado: " + e.getMessage());
        }
        return "redirect:/recepcionista/pagos/ver/" + id;
    }

    // ============ PERFIL ============
    @GetMapping("/perfil")
    public String perfil(Model model) {
        String username = getNombreUsuario();
        model.addAttribute("nombreUsuario", username);

        usuarioRepository.findByUsername(username).ifPresent(usuario -> {
            model.addAttribute("usuario", usuario);
            model.addAttribute("nombreCompleto", usuario.getNombre());
        });

        return "Recepcionista/perfil";
    }

    @PostMapping("/perfil/actualizar")
    public String actualizarPerfil(@RequestParam String nombre,
            @RequestParam String email,
            @RequestParam(required = false) String currentPassword,
            @RequestParam(required = false) String newPassword,
            RedirectAttributes redirectAttributes) {
        String username = getNombreUsuario();
        
        try {
            // ===== VALIDACIONES DE EMAIL =====
            // 1. Validar que el email no esté vacío
            if (email == null || email.trim().isEmpty()) {
                log.warn("Intento de actualizar perfil con email vacío para usuario: {}", username);
                redirectAttributes.addFlashAttribute("error", "El correo electrónico no puede estar vacío. Por favor, ingrese un email válido.");
                return "redirect:/recepcionista/perfil";
            }

            // 2. Validar formato del email usando regex
            if (!isValidEmail(email)) {
                log.warn("Intento de actualizar perfil con email inválido: {} para usuario: {}", email, username);
                redirectAttributes.addFlashAttribute("error", "Formato de correo electrónico inválido. Por favor, ingrese un email válido (ejemplo: usuario@dominio.com).");
                return "redirect:/recepcionista/perfil";
            }

            // 3. Obtener el usuario actual
            Usuario usuario = usuarioRepository.findByUsername(username)
                    .orElseThrow(() -> new RuntimeException("Usuario no encontrado"));

            // 4. Verificar que el email no esté siendo usado por otro usuario
            usuarioRepository.findByEmail(email.trim()).ifPresent(existingUser -> {
                if (!existingUser.getId().equals(usuario.getId())) {
                    throw new RuntimeException("El correo electrónico '" + email.trim() + "' ya está registrado por otro usuario.");
                }
            });

            // 5. Actualizar datos del usuario
            usuario.setNombre(nombre);
            usuario.setEmail(email.trim());

            // 6. Cambio de contraseña (si se proporciona)
            if (newPassword != null && !newPassword.trim().isEmpty()) {
                // Validar longitud mínima de contraseña
                if (newPassword.length() < 6) {
                    throw new RuntimeException("La nueva contraseña debe tener al menos 6 caracteres.");
                }
                
                if (currentPassword == null || !passwordEncoder.matches(currentPassword, usuario.getPassword())) {
                    throw new RuntimeException("La contraseña actual es incorrecta.");
                }
                usuario.setPassword(passwordEncoder.encode(newPassword));
                log.info("Contraseña actualizada para usuario: {}", username);
            }

            // 7. Guardar cambios
            usuarioRepository.save(usuario);
            log.info("Perfil actualizado exitosamente para usuario: {} con email: {}", username, email.trim());
            redirectAttributes.addFlashAttribute("success", "Perfil actualizado correctamente");
            
        } catch (Exception e) {
            log.error("Error al actualizar perfil para usuario {}: {}", username, e.getMessage(), e);
            String errorMessage = e.getMessage();
            if (errorMessage.contains("ya está registrado")) {
                redirectAttributes.addFlashAttribute("error", errorMessage);
            } else if (errorMessage.contains("contraseña")) {
                redirectAttributes.addFlashAttribute("error", "Error de seguridad: " + errorMessage);
            } else if (errorMessage.contains("formato")) {
                redirectAttributes.addFlashAttribute("error", errorMessage);
            } else {
                redirectAttributes.addFlashAttribute("error", "Error al actualizar el perfil. Por favor, verifique los datos ingresados.");
            }
        }
        return "redirect:/recepcionista/perfil";
    }

}