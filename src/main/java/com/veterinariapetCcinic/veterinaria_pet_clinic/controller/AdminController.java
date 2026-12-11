package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Agenda;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.AuditLog;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cita;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Medicamento;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Pago;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.AgendaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.MedicamentoRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.VentaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.AuditLogService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.CitaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ClienteService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MascotaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PagoService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.TarifaService;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final List<String> ROLES = Arrays.asList(
            "ADMIN", "VETERINARIO", "RECEPCIONISTA", "VENDEDOR", "FARMACEUTICO");

    private final AgendaRepository agendaRepository;
    private final CitaService citaService;
    private final ClienteService clienteService;
    private final MascotaService mascotaService;
    private final PagoService pagoService;
    private final UsuarioRepository usuarioRepository;
    private final VentaRepository ventaRepository;
    private final MedicamentoRepository medicamentoRepository;
    private final AuditLogService auditLogService;
    private final BCryptPasswordEncoder passwordEncoder;
    private final TarifaService tarifaService;

    public AdminController(AgendaRepository agendaRepository,
            CitaService citaService,
            ClienteService clienteService,
            MascotaService mascotaService,
            PagoService pagoService,
            UsuarioRepository usuarioRepository,
            VentaRepository ventaRepository,
            MedicamentoRepository medicamentoRepository,
            AuditLogService auditLogService,
            BCryptPasswordEncoder passwordEncoder,
            TarifaService tarifaService) {
        this.tarifaService = tarifaService;
        this.agendaRepository = agendaRepository;
        this.citaService = citaService;
        this.clienteService = clienteService;
        this.mascotaService = mascotaService;
        this.pagoService = pagoService;
        this.usuarioRepository = usuarioRepository;
        this.ventaRepository = ventaRepository;
        this.medicamentoRepository = medicamentoRepository;
        this.auditLogService = auditLogService;
        this.passwordEncoder = passwordEncoder;
    }

    private String getNombreUsuario() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "Administrador";
    }

    @GetMapping({"", "/"})
    public String inicio() {
        return "redirect:/admin/dashboard";
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        LocalDate hoy = LocalDate.now();
        LocalDateTime inicioDia = hoy.atStartOfDay();
        LocalDateTime finDia = hoy.atTime(LocalTime.MAX);
        List<Medicamento> proximosVencer = medicamentoRepository
                .findByFechaVencimientoBetweenOrderByFechaVencimientoAsc(hoy, hoy.plusDays(30));

        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("totalUsuarios", usuarioRepository.count());
        model.addAttribute("totalClientes", clienteService.contarClientes());
        model.addAttribute("totalMascotas", mascotaService.contarMascotas());
        model.addAttribute("totalCitas", citaService.listarTodas().size());
        model.addAttribute("totalPagos", pagoService.contarPagos());
        model.addAttribute("totalAgendas", agendaRepository.count());
        model.addAttribute("ventasDia", valorSeguro(ventaRepository.sumVentasEntreFechas(inicioDia, finDia)));
        model.addAttribute("medicamentosProximosVencer", proximosVencer.size());
        model.addAttribute("listaMedicamentosProximosVencer", proximosVencer.stream().limit(6).toList());
        model.addAttribute("fechaActual", hoy);
        model.addAttribute("estadoSistema", "Operativo");
        model.addAttribute("ultimosUsuarios", usuarioRepository.findAll().stream()
                .sorted(Comparator.comparing(Usuario::getFechaCreacion, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(5)
                .toList());
        model.addAttribute("ultimasMascotas", mascotaService.listarTodosConCliente().stream()
                .sorted(Comparator.comparing(Mascota::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(5)
                .toList());
        model.addAttribute("ultimasCitas", citaService.listarTodas().stream()
                .sorted(Comparator.comparing(Cita::getFechaHora, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(5)
                .toList());
        model.addAttribute("usuariosPorRol", contarUsuariosPorRol(usuarioRepository.findAll()));
        model.addAttribute("citasPorEstado", contarCitasPorEstado(citaService.listarTodas()));
        model.addAttribute("auditoriaReciente", auditLogService.recientes());
        return "admin/dashboard";
    }

    private BigDecimal valorSeguro(BigDecimal valor) {
        return valor != null ? valor : BigDecimal.ZERO;
    }

    private Map<String, Long> contarUsuariosPorRol(List<Usuario> usuarios) {
        return usuarios.stream()
                .collect(Collectors.groupingBy(
                        usuario -> usuario.getRol() != null ? usuario.getRol() : "SIN_ROL",
                        LinkedHashMap::new,
                        Collectors.counting()));
    }

    private Map<String, Long> contarCitasPorEstado(List<Cita> citas) {
        return citas.stream()
                .collect(Collectors.groupingBy(
                        cita -> cita.getEstado() != null ? cita.getEstado() : "SIN_ESTADO",
                        LinkedHashMap::new,
                        Collectors.counting()));
    }

    @GetMapping({"/usuarios", "/usuarios-admin"})
    public String listarUsuarios(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Usuario> usuarios = usuarioRepository.findAll();
        model.addAttribute("usuarios", usuarios != null ? usuarios : new ArrayList<>());
        model.addAttribute("roles", ROLES);
        model.addAttribute("usuarioForm", new Usuario());
        return "admin/usuarios-admin";
    }

    @PostMapping("/usuarios")
    public String crearUsuario(@RequestParam String username,
                               @RequestParam String nombre,
                               @RequestParam(required = false) String email,
                               @RequestParam String rol,
                               @RequestParam String password,
                               RedirectAttributes redirectAttributes) {
        String actor = getNombreUsuario();
        try {
            String user = username != null ? username.trim() : "";
            if (!USERNAME_PATTERN.matcher(user).matches()) {
                throw new IllegalArgumentException("El usuario debe tener entre 3 y 50 caracteres (letras, números, punto, guion o guion bajo).");
            }
            if (usuarioRepository.existsByUsername(user)) {
                throw new IllegalArgumentException("El usuario '" + user + "' ya existe.");
            }
            String nombreLimpio = validarNombre(nombre);
            String correo = validarEmail(email, null);
            validarPassword(password);

            Usuario usuario = new Usuario();
            usuario.setUsername(user);
            usuario.setNombre(nombreLimpio);
            usuario.setEmail(correo);
            usuario.setRol(normalizarRol(rol));
            usuario.setPassword(passwordEncoder.encode(password));
            usuario.setActivo(true);
            usuario.setBloqueado(false);
            usuario.setFechaCreacion(LocalDateTime.now());
            usuario.setCreadoPor(actor);
            usuarioRepository.save(usuario);

            auditLogService.registrar("CREAR", "Usuario", usuario.getId(), actor,
                    "Creó usuario " + usuario.getUsername() + " con rol " + usuario.getRol());
            redirectAttributes.addFlashAttribute("success", "Usuario creado correctamente.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/usuarios";
    }

    @PostMapping("/usuarios/{id}/actualizar")
    public String actualizarUsuario(@PathVariable Long id,
                                    @RequestParam String nombre,
                                    @RequestParam(required = false) String email,
                                    @RequestParam(required = false) String rol,
                                    RedirectAttributes redirectAttributes) {
        String actor = getNombreUsuario();
        try {
            Usuario usuario = usuarioRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
            String nombreLimpio = validarNombre(nombre);
            String correo = validarEmail(email, usuario.getId());

            String rolAnterior = normalizarRol(usuario.getRol());
            String rolNuevo = rol != null && !rol.isBlank() ? normalizarRol(rol) : rolAnterior;
            boolean esUnoMismo = usuario.getUsername().equals(actor);
            if (esUnoMismo && !rolNuevo.equals(rolAnterior)) {
                throw new IllegalArgumentException("No puedes cambiar tu propio rol de administrador.");
            }

            usuario.setNombre(nombreLimpio);
            usuario.setEmail(correo);
            usuario.setRol(rolNuevo);
            usuario.setFechaActualizacion(LocalDateTime.now());
            usuario.setEditadoPor(actor);
            usuarioRepository.save(usuario);
            auditLogService.registrar("EDITAR", "Usuario", usuario.getId(), actor,
                    "Actualizó datos de " + usuario.getUsername()
                    + (rolNuevo.equals(rolAnterior) ? "" : " (rol " + rolAnterior + " → " + rolNuevo + ")"));
            redirectAttributes.addFlashAttribute("success", "Usuario actualizado.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/usuarios";
    }

    @PostMapping("/usuarios/{id}/password")
    public String restablecerPassword(@PathVariable Long id,
                                      @RequestParam String nuevaPassword,
                                      RedirectAttributes redirectAttributes) {
        String actor = getNombreUsuario();
        try {
            validarPassword(nuevaPassword);
            Usuario usuario = usuarioRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
            usuario.setPassword(passwordEncoder.encode(nuevaPassword));
            usuario.setPasswordResetAt(LocalDateTime.now());
            usuario.setFechaActualizacion(LocalDateTime.now());
            usuario.setEditadoPor(actor);
            usuarioRepository.save(usuario);
            auditLogService.registrar("RESTABLECER_PASSWORD", "Usuario", usuario.getId(), actor,
                    "Restableció contraseña de " + usuario.getUsername());
            redirectAttributes.addFlashAttribute("success", "Contraseña restablecida.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/usuarios";
    }

    // ============ Validaciones de usuarios ============
    private static final int PASSWORD_MIN = 6;
    private static final int PASSWORD_MAX = 72; // límite de BCrypt
    private static final java.util.regex.Pattern USERNAME_PATTERN =
            java.util.regex.Pattern.compile("^[a-zA-Z0-9._-]{3,50}$");

    private String validarNombre(String nombre) {
        String limpio = nombre != null ? nombre.trim() : "";
        if (limpio.isEmpty()) {
            throw new IllegalArgumentException("El nombre no puede estar vacío.");
        }
        if (limpio.length() > 100) {
            throw new IllegalArgumentException("El nombre no puede superar los 100 caracteres.");
        }
        return limpio;
    }

    /** Correo opcional: si viene, debe tener formato válido y no pertenecer a otro usuario. */
    private String validarEmail(String email, Long idPropio) {
        if (email == null || email.isBlank()) {
            return null;
        }
        String correo = email.trim();
        if (correo.length() > 100 || !EMAIL_PATTERN.matcher(correo).matches()) {
            throw new IllegalArgumentException("Ingrese un correo electrónico válido (ejemplo: usuario@dominio.com).");
        }
        usuarioRepository.findByEmail(correo).ifPresent(otro -> {
            if (idPropio == null || !otro.getId().equals(idPropio)) {
                throw new IllegalArgumentException("El correo '" + correo + "' ya está registrado por otro usuario.");
            }
        });
        return correo;
    }

    private void validarPassword(String password) {
        if (password == null || password.length() < PASSWORD_MIN) {
            throw new IllegalArgumentException("La contraseña debe tener al menos " + PASSWORD_MIN + " caracteres.");
        }
        if (password.length() > PASSWORD_MAX) {
            throw new IllegalArgumentException("La contraseña no puede superar los " + PASSWORD_MAX + " caracteres.");
        }
        if (password.isBlank()) {
            throw new IllegalArgumentException("La contraseña no puede estar formada solo por espacios.");
        }
    }

    @PostMapping("/usuarios/{id}/bloqueo")
    public String alternarBloqueo(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        String actor = getNombreUsuario();
        usuarioRepository.findById(id).ifPresentOrElse(usuario -> {
            if (usuario.getUsername().equals(actor)) {
                redirectAttributes.addFlashAttribute("error", "No puedes bloquear tu propio usuario.");
                return;
            }
            boolean bloquear = !Boolean.TRUE.equals(usuario.getBloqueado());
            usuario.setBloqueado(bloquear);
            usuario.setActivo(!bloquear);
            usuario.setFechaBloqueo(bloquear ? LocalDateTime.now() : null);
            usuario.setFechaActualizacion(LocalDateTime.now());
            usuario.setEditadoPor(actor);
            usuarioRepository.save(usuario);
            auditLogService.registrar(bloquear ? "BLOQUEAR" : "DESBLOQUEAR", "Usuario", usuario.getId(), actor,
                    (bloquear ? "Bloqueó" : "Desbloqueó") + " usuario " + usuario.getUsername());
            redirectAttributes.addFlashAttribute("success", bloquear ? "Usuario bloqueado." : "Usuario desbloqueado.");
        }, () -> redirectAttributes.addFlashAttribute("error", "Usuario no encontrado."));
        return "redirect:/admin/usuarios";
    }

    @PostMapping("/usuarios/{id}/eliminar")
    public String eliminarUsuario(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        String actor = getNombreUsuario();
        usuarioRepository.findById(id).ifPresentOrElse(usuario -> {
            if (usuario.getUsername().equals(actor)) {
                redirectAttributes.addFlashAttribute("error", "No puedes eliminar tu propio usuario.");
                return;
            }
            String username = usuario.getUsername();
            try {
                usuarioRepository.delete(usuario);
                auditLogService.registrar("ELIMINAR", "Usuario", id, actor, "Eliminó usuario " + username);
                redirectAttributes.addFlashAttribute("success", "Usuario eliminado.");
            } catch (Exception ex) {
                usuario.setActivo(false);
                usuario.setBloqueado(true);
                usuario.setFechaBloqueo(LocalDateTime.now());
                usuario.setFechaActualizacion(LocalDateTime.now());
                usuario.setEditadoPor(actor);
                usuarioRepository.save(usuario);
                auditLogService.registrar("BLOQUEAR", "Usuario", id, actor,
                        "No se pudo eliminar por registros asociados; quedó bloqueado: " + username);
                redirectAttributes.addFlashAttribute("error", "El usuario tiene registros asociados; se bloqueó en lugar de eliminarse.");
            }
        }, () -> redirectAttributes.addFlashAttribute("error", "Usuario no encontrado."));
        return "redirect:/admin/usuarios";
    }

    @GetMapping("/roles")
    public String roles(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Usuario> usuarios = usuarioRepository.findAll();
        model.addAttribute("roles", ROLES);
        model.addAttribute("usuariosPorRol", contarUsuariosPorRol(usuarios));
        return "admin/roles";
    }

    @GetMapping("/auditoria")
    public String auditoria(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<AuditLog> logs = auditLogService.listarTodos();
        model.addAttribute("logs", logs != null ? logs : new ArrayList<>());
        return "admin/auditoria";
    }

    // ============ MI PERFIL ============
    private static final java.util.regex.Pattern EMAIL_PATTERN =
            java.util.regex.Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    @GetMapping("/perfil")
    public String perfil(Model model) {
        usuarioRepository.findByUsername(getNombreUsuario())
                .ifPresent(usuario -> model.addAttribute("usuario", usuario));
        return "admin/perfil";
    }

    @PostMapping("/perfil/actualizar")
    public String actualizarPerfil(@RequestParam String nombre,
                                   @RequestParam String email,
                                   @RequestParam(required = false) String currentPassword,
                                   @RequestParam(required = false) String newPassword,
                                   RedirectAttributes redirectAttributes) {
        String username = getNombreUsuario();
        try {
            if (nombre == null || nombre.isBlank()) {
                throw new IllegalArgumentException("El nombre no puede estar vacío.");
            }
            if (email == null || email.isBlank() || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
                throw new IllegalArgumentException("Ingrese un correo electrónico válido (ejemplo: usuario@dominio.com).");
            }
            Usuario usuario = usuarioRepository.findByUsername(username)
                    .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));

            usuarioRepository.findByEmail(email.trim()).ifPresent(otro -> {
                if (!otro.getId().equals(usuario.getId())) {
                    throw new IllegalArgumentException("El correo '" + email.trim() + "' ya está registrado por otro usuario.");
                }
            });

            usuario.setNombre(nombre.trim());
            usuario.setEmail(email.trim());

            boolean cambioPassword = newPassword != null && !newPassword.isBlank();
            if (cambioPassword) {
                validarPassword(newPassword);
                if (currentPassword == null || !passwordEncoder.matches(currentPassword, usuario.getPassword())) {
                    throw new IllegalArgumentException("La contraseña actual es incorrecta.");
                }
                usuario.setPassword(passwordEncoder.encode(newPassword));
            }

            usuario.setFechaActualizacion(LocalDateTime.now());
            usuario.setEditadoPor(username);
            usuarioRepository.save(usuario);
            auditLogService.registrar("EDITAR", "Usuario", usuario.getId(), username,
                    cambioPassword ? "Actualizó su perfil y contraseña" : "Actualizó su perfil");
            redirectAttributes.addFlashAttribute("success",
                    cambioPassword ? "Perfil y contraseña actualizados correctamente." : "Perfil actualizado correctamente.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/perfil";
    }

    /** Normaliza el rol: "ADMINISTRADOR" y "ROLE_ADMIN" pasan a "ADMIN"; un rol desconocido queda como RECEPCIONISTA. */
    private String normalizarRol(String rol) {
        String normalizado = rol != null ? rol.trim().toUpperCase(java.util.Locale.ROOT) : "";
        if (normalizado.startsWith("ROLE_")) {
            normalizado = normalizado.substring(5);
        }
        if ("ADMINISTRADOR".equals(normalizado)) {
            normalizado = "ADMIN";
        }
        return ROLES.contains(normalizado) ? normalizado : "RECEPCIONISTA";
    }

    @GetMapping({"/clientes", "/clientes-admin"})
    public String listarClientes(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Cliente> clientes = new ArrayList<>(nulo(clienteService.listarTodos()));
        clientes.sort(Comparator.comparing((Cliente c) -> c.getNombre() != null ? c.getNombre().toLowerCase() : "",
                Comparator.naturalOrder()));
        model.addAttribute("clientes", clientes);
        return "admin/cliente-admin";
    }

    @GetMapping({"/mascotas", "/mascotas-admin"})
    public String listarMascotas(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Mascota> mascotas = new ArrayList<>(nulo(mascotaService.listarTodosConCliente()));
        // Activas primero; dentro de cada grupo, por nombre
        mascotas.sort(Comparator.comparing((Mascota m) -> !m.estaActivo())
                .thenComparing(m -> m.getNombre() != null ? m.getNombre().toLowerCase() : ""));
        model.addAttribute("mascotas", mascotas);
        return "admin/mascota-admin";
    }

    @GetMapping({"/citas", "/citas-admin"})
    public String listarCitas(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Cita> citas = new ArrayList<>(nulo(citaService.listarTodas()));
        // Más recientes primero
        citas.sort(Comparator.comparing((Cita c) -> c.getFechaHora(), Comparator.nullsLast(Comparator.reverseOrder())));
        model.addAttribute("citas", citas);
        return "admin/cita-admin";
    }

    @GetMapping({"/agenda", "/agenda-admin"})
    public String listarAgenda(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Agenda> agendas = new ArrayList<>(nulo(agendaRepository.findAll()));
        // Por fecha y hora de inicio (más recientes primero)
        agendas.sort(Comparator.comparing((Agenda a) -> a.getFecha(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(a -> a.getHoraInicio(), Comparator.nullsLast(Comparator.naturalOrder())));
        model.addAttribute("agendas", agendas);
        return "admin/agenda-admin";
    }

    @GetMapping({"/pagos", "/pagos-admin"})
    public String listarPagos(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        List<Pago> pagos = new ArrayList<>(nulo(pagoService.listarTodos()));
        // Más recientes primero
        pagos.sort(Comparator.comparing((Pago p) -> p.getFechaPago(), Comparator.nullsLast(Comparator.reverseOrder())));
        model.addAttribute("pagos", pagos);
        return "admin/pagos-admin";
    }

    // ============ TARIFARIO ============
    @GetMapping("/tarifas")
    public String tarifas(Model model) {
        model.addAttribute("nombreUsuario", getNombreUsuario());
        model.addAttribute("tarifas", tarifaService.listarTodas());
        return "admin/tarifas";
    }

    @PostMapping("/tarifas/guardar")
    public String guardarTarifa(@RequestParam(required = false) Long id,
            @RequestParam String nombre,
            @RequestParam(required = false) String descripcion,
            @RequestParam BigDecimal precio,
            RedirectAttributes redirectAttributes) {
        try {
            tarifaService.guardar(id, nombre, descripcion, precio);
            redirectAttributes.addFlashAttribute("success", "Tarifa \"" + nombre.trim() + "\" guardada.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/tarifas";
    }

    @PostMapping("/tarifas/{id}/activo")
    public String cambiarActivoTarifa(@PathVariable Long id, @RequestParam boolean activo,
            RedirectAttributes redirectAttributes) {
        try {
            tarifaService.cambiarActivo(id, activo);
            redirectAttributes.addFlashAttribute("success", activo ? "Tarifa activada." : "Tarifa desactivada.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/tarifas";
    }

    private static <T> List<T> nulo(List<T> lista) {
        return lista != null ? lista : List.of();
    }
}
