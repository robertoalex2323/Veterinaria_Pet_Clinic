package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Agenda;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.AlertaCritica;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cita;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Consulta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.RecetaEstado;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.RecetaMedica;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.SignosVitales;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CitaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.DiagnosticoIaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DiagnosticoIa;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.VacunaAplicada;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.VacunaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ReporteClinicoPdfService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ReporteClinicoExcelService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.VacunaAplicadaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.AgendaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.AlertaCriticaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.CitaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ConsultaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.FarmaceuticoService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MascotaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MedicamentoService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.NotificacionService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PdfReportService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.SeguimientoService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.SignosVitalesService;


@Controller
@RequestMapping("/veterinaria")
public class VeterinariaController {

    private final CitaRepository citaRepository;
    private final CitaService citaService;
    private final MascotaService mascotaService;
    private final ConsultaService consultaService;
    private final SeguimientoService seguimientoService;
    private final AgendaService agendaService;
    private final AlertaCriticaService alertaCriticaService;


    private final SignosVitalesService signosVitalesService;
    private final UsuarioRepository usuarioRepository;
    private final MedicamentoService medicamentoService;
    private final FarmaceuticoService farmaceuticoService;
    private final NotificacionService notificacionService;
    private final PdfReportService pdfReportService;
    private final PasswordEncoder passwordEncoder;
    private final DiagnosticoIaRepository diagnosticoIaRepository;
    private final VacunaService vacunaService;
    private final VacunaAplicadaService vacunaAplicadaService;
    private final ReporteClinicoPdfService reporteClinicoPdfService;
    private final ReporteClinicoExcelService reporteClinicoExcelService;

    public VeterinariaController(CitaRepository citaRepository,
                                  CitaService citaService,
                                  MascotaService mascotaService,
                                  ConsultaService consultaService,
                                  SeguimientoService seguimientoService,
                                  SignosVitalesService signosVitalesService,
                                  UsuarioRepository usuarioRepository,
                                  AgendaService agendaService,
                                  AlertaCriticaService alertaCriticaService,
                                  MedicamentoService medicamentoService,
                                  FarmaceuticoService farmaceuticoService,
                                  NotificacionService notificacionService,
                                  PdfReportService pdfReportService,
                                  PasswordEncoder passwordEncoder,
                                  DiagnosticoIaRepository diagnosticoIaRepository,
                                  VacunaService vacunaService,
                                  VacunaAplicadaService vacunaAplicadaService,
                                  ReporteClinicoPdfService reporteClinicoPdfService,
                                  ReporteClinicoExcelService reporteClinicoExcelService) {
        this.citaRepository = citaRepository;
        this.citaService = citaService;
        this.mascotaService = mascotaService;
        this.consultaService = consultaService;
        this.seguimientoService = seguimientoService;
        this.signosVitalesService = signosVitalesService;
        this.usuarioRepository = usuarioRepository;
        this.agendaService = agendaService;
        this.alertaCriticaService = alertaCriticaService;
        this.medicamentoService = medicamentoService;
        this.farmaceuticoService = farmaceuticoService;
        this.notificacionService = notificacionService;
        this.pdfReportService = pdfReportService;
        this.passwordEncoder = passwordEncoder;
        this.diagnosticoIaRepository = diagnosticoIaRepository;
        this.vacunaService = vacunaService;
        this.vacunaAplicadaService = vacunaAplicadaService;
        this.reporteClinicoPdfService = reporteClinicoPdfService;
        this.reporteClinicoExcelService = reporteClinicoExcelService;
    }

    private String getUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "Veterinario";
    }

    private Usuario getUsuarioActual() {
        return usuarioRepository.findByUsername(getUsername()).orElse(null);
    }

    // ============ DASHBOARD ============
    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        model.addAttribute("currentPage", "dashboard");
        usuarioRepository.findByUsername(getUsername()).ifPresent(u ->
            model.addAttribute("nombreUsuario", u.getNombre()));

        LocalDate hoy = LocalDate.now();
        LocalDateTime inicio = hoy.atStartOfDay();
        LocalDateTime fin = hoy.atTime(LocalTime.MAX);

        List<Mascota> mascotas = filtrarActivas(mascotaService.listarTodosConCliente());
        mascotas.sort((a, b) -> Long.compare(
                b.getId() != null ? b.getId() : 0L,
                a.getId() != null ? a.getId() : 0L));

        List<Cita> citasHoy = citaRepository.findCitasDelDiaConDatos(inicio, fin);
        Map<Long, Cita> citaHoyPorMascota = new HashMap<>();
        for (Cita cita : citasHoy) {
            if (cita.getMascota() != null && cita.getMascota().getId() != null) {
                citaHoyPorMascota.put(cita.getMascota().getId(), cita);
            }
        }

        List<AlertaCritica> alertasCriticas = alertaCriticaService.buscarPendientes().stream()
        .filter(a -> "CRITICA".equalsIgnoreCase(a.getPrioridad()))
        .toList();

    model.addAttribute("alertasCriticas", alertasCriticas);
    model.addAttribute("criticosHoy", alertasCriticas.size());

        // Panel "Vacunas Pendientes": refuerzos vencidos o que vencen en los próximos 30 días
        List<VacunaAplicada> vacunasPendientes = vacunaAplicadaService.listarPendientes(30);
        model.addAttribute("vacunasPendientes", vacunasPendientes.stream().limit(5).toList());
        model.addAttribute("totalVacunasPendientes", vacunasPendientes.size());

        // Notas rápidas / seguimientos pendientes (los atrasados y de hoy primero, luego sin fecha)
        model.addAttribute("seguimientosPendientes", seguimientoService.buscarPorEstado("PENDIENTE").stream()
                .sorted(Comparator.comparing(
                        com.veterinariapetCcinic.veterinaria_pet_clinic.model.Seguimiento::getFechaProgramada,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(6)
                .toList());
        model.addAttribute("hoy", hoy);

        Map<Long, SignosVitales> ultimoSignoPorMascota = new HashMap<>();
        Map<Long, String> estadoPorMascota = new HashMap<>();
        Map<Long, String> prioridadPorMascota = new HashMap<>();
        Map<Long, String> prioridadTextoPorMascota = new HashMap<>();

        int criticos = 0;
        for (Mascota mascota : mascotas) {
            SignosVitales ultimoSigno = null;
            List<SignosVitales> signos = signosVitalesService.ultimosRegistrosDeMascota(mascota.getId(), 1);
            if (signos != null && !signos.isEmpty()) {
                ultimoSigno = signos.get(0);
                ultimoSignoPorMascota.put(mascota.getId(), ultimoSigno);
            }

            Cita citaHoy = citaHoyPorMascota.get(mascota.getId());
            boolean esCritico = esTriajeCritico(ultimoSigno);
            if (esCritico) {
                criticos++;
            }

            estadoPorMascota.put(mascota.getId(), obtenerEstadoPaciente(citaHoy, ultimoSigno, esCritico));
            prioridadPorMascota.put(mascota.getId(), obtenerPrioridadPaciente(citaHoy, ultimoSigno, esCritico));
            prioridadTextoPorMascota.put(mascota.getId(), obtenerPrioridadTexto(citaHoy, ultimoSigno, esCritico));
        }

        long pendientes = citasHoy.stream()
                .filter(c -> "AGENDADA".equalsIgnoreCase(c.getEstado())
                          || "EN_ESPERA".equalsIgnoreCase(c.getEstado()))
                .count();
        long atendidos = citasHoy.stream()
                .filter(c -> "EN_CONSULTA".equalsIgnoreCase(c.getEstado())
                          || "ATENDIDA".equalsIgnoreCase(c.getEstado()))
                .count();

        model.addAttribute("fecha", hoy);
        model.addAttribute("mascotas", mascotas);
        model.addAttribute("medicamentos", medicamentoService.listarTodos());
        model.addAttribute("citaHoyPorMascota", citaHoyPorMascota);
        model.addAttribute("ultimoSignoPorMascota", ultimoSignoPorMascota);
        model.addAttribute("estadoPorMascota", estadoPorMascota);
        model.addAttribute("prioridadPorMascota", prioridadPorMascota);
        model.addAttribute("prioridadTextoPorMascota", prioridadTextoPorMascota);
        model.addAttribute("atendidosHoy", atendidos);
        model.addAttribute("pendientesHoy", pendientes);
        model.addAttribute("criticosHoy", criticos);
        model.addAttribute("totalMascotas", mascotas.size());
        model.addAttribute("solicitudesPendientes", farmaceuticoService.contarRecetasPendientes());
        model.addAttribute("solicitudesTotales", farmaceuticoService.obtenerTodasLasRecetas().size());
        return "Veterinaria/dashboard";
    }

    @PostMapping("/solicitud-medicamentos")
    public String crearSolicitudMedicamentos(@RequestParam Long mascotaId,
                                             @RequestParam(required = false) Long veterinarioId,
                                             @RequestParam("medicamentoIds") List<Long> medicamentoIds,
                                             @RequestParam("cantidades") List<Integer> cantidades,
                                             @RequestParam("dosis") List<String> dosis,
                                             @RequestParam(required = false, name = "frecuencias") List<String> frecuencias,
                                             @RequestParam(required = false, name = "vias") List<String> vias,
                                             @RequestParam(required = false, name = "unidades") List<String> unidades,
                                             @RequestParam(required = false, name = "duraciones") List<String> duraciones,
                                             @RequestParam(required = false, name = "notasItems") List<String> notasItems,
                                             @RequestParam(required = false) String diagnostico,
                                             @RequestParam(required = false) String prioridad,
                                             @RequestParam(required = false) String observaciones,
                                             RedirectAttributes redirectAttributes) {
        try {
            String observacionesClinicas = construirObservacionesReceta(diagnostico, prioridad, observaciones);
            farmaceuticoService.crearSolicitudMedicamentos(
                    mascotaId,
                    veterinarioId,
                    medicamentoIds,
                    cantidades,
                    dosis,
                    frecuencias,
                    vias,
                    unidades,
                    duraciones,
                    notasItems,
                    observacionesClinicas);
            redirectAttributes.addFlashAttribute("success", "Solicitud de medicamentos enviada al módulo de farmacéutico.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo crear la solicitud: " + e.getMessage());
        }
        return "redirect:/veterinaria/solicitudes";
    }

    private String construirObservacionesReceta(String diagnostico, String prioridad, String observaciones) {
        List<String> partes = new ArrayList<>();
        if (diagnostico != null && !diagnostico.isBlank()) {
            partes.add("Dx: " + diagnostico.trim());
        }
        if (prioridad != null && !prioridad.isBlank()) {
            partes.add("Prioridad: " + prioridad.trim());
        }
        if (observaciones != null && !observaciones.isBlank()) {
            partes.add(observaciones.trim());
        }
        return String.join("\n", partes);
    }

    private boolean esTriajeCritico(SignosVitales signo) {
        if (signo == null) {
            return false;
        }
        return (signo.getTemperatura() != null && (signo.getTemperatura() >= 40 || signo.getTemperatura() <= 36))
                || (signo.getFrecuenciaCardiaca() != null && signo.getFrecuenciaCardiaca() > 180)
                || (signo.getFrecuenciaRespiratoria() != null && signo.getFrecuenciaRespiratoria() > 60);
    }

    private String obtenerEstadoPaciente(Cita citaHoy, SignosVitales ultimoSigno, boolean critico) {
        if (critico) {
            return "Triaje critico";
        }
        if (citaHoy != null && "AGENDADA".equalsIgnoreCase(citaHoy.getEstado())) {
            return "Pendiente de triaje";
        }
        if (citaHoy != null && ("EN_CONSULTA".equalsIgnoreCase(citaHoy.getEstado())
                || "ATENDIDA".equalsIgnoreCase(citaHoy.getEstado()))) {
            return "Triaje realizado";
        }
        if (ultimoSigno != null) {
            return "Con triaje registrado";
        }
        return "Registrado desde recepcion";
    }

    private String obtenerPrioridadPaciente(Cita citaHoy, SignosVitales ultimoSigno, boolean critico) {
        if (critico) {
            return "danger";
        }
        if (citaHoy != null && "AGENDADA".equalsIgnoreCase(citaHoy.getEstado())) {
            return "warning";
        }
        if (ultimoSigno != null || (citaHoy != null && "ATENDIDA".equalsIgnoreCase(citaHoy.getEstado()))) {
            return "normal";
        }
        return "warning";
    }

    private String obtenerPrioridadTexto(Cita citaHoy, SignosVitales ultimoSigno, boolean critico) {
        if (critico) {
            return "Alta";
        }
        if (citaHoy != null && "AGENDADA".equalsIgnoreCase(citaHoy.getEstado())) {
            return "Media";
        }
        if (ultimoSigno != null || (citaHoy != null && "ATENDIDA".equalsIgnoreCase(citaHoy.getEstado()))) {
            return "Baja";
        }
        return "Media";
    }

    // ============ PACIENTES — usa JOIN FETCH para evitar LazyInitializationException ============
    @GetMapping("/pacientes")
    public String pacientes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            Model model) {
        model.addAttribute("currentPage", "pacientes");
        usuarioRepository.findByUsername(getUsername()).ifPresent(u ->
            model.addAttribute("nombreUsuario", u.getNombre()));

        if (fecha == null) {
            fecha = LocalDate.now();
        }

        LocalDateTime inicio = fecha.atStartOfDay();
        LocalDateTime fin    = fecha.atTime(LocalTime.MAX);

        // JOIN FETCH trae mascota + cliente en una sola query → sin Lazy problems
       List<Cita> todasHoy = eliminarCitasDuplicadas(citaRepository.findCitasDelDiaConDatos(inicio, fin));

        List<Cita> esperandoTriaje = todasHoy.stream()
                .filter(c -> "AGENDADA".equalsIgnoreCase(c.getEstado())
                          || "EN_ESPERA".equalsIgnoreCase(c.getEstado()))
                .filter(c -> c.getMascota() != null && c.getMascota().estaActivo())
                .collect(Collectors.toList());

        List<Cita> triajeCompletado = todasHoy.stream()
                .filter(c -> "EN_CONSULTA".equalsIgnoreCase(c.getEstado())
                          || "ATENDIDA".equalsIgnoreCase(c.getEstado()))
                .filter(c -> c.getMascota() != null && c.getMascota().estaActivo())
                .collect(Collectors.toList());

        List<Long> mascotasConCitaHoy = todasHoy.stream()
                .filter(c -> c.getMascota() != null && c.getMascota().getId() != null)
                .map(c -> c.getMascota().getId())
                .collect(Collectors.toList());

        List<Mascota> pacientesRegistrados = filtrarActivas(mascotaService.listarTodosConCliente()).stream()
                .filter(m -> m.getId() != null && !mascotasConCitaHoy.contains(m.getId()))
                .collect(Collectors.toList());

        model.addAttribute("esperandoTriaje",  esperandoTriaje);
        model.addAttribute("triajeCompletado", triajeCompletado);
        model.addAttribute("pacientesRegistrados", pacientesRegistrados);
        model.addAttribute("totalPendientes",  esperandoTriaje.size());
        model.addAttribute("totalAtendidos",   triajeCompletado.size());
        model.addAttribute("totalRegistrados", pacientesRegistrados.size());
        model.addAttribute("fecha", fecha);

        return "Veterinaria/pacientes";
    }

    @GetMapping("/solicitudes")
    public String solicitudes(@RequestParam(required = false) Long mascotaId, Model model) {
        model.addAttribute("currentPage", "solicitudes");
        usuarioRepository.findByUsername(getUsername()).ifPresent(u ->
            model.addAttribute("nombreUsuario", u.getNombre()));

        List<Mascota> mascotas = filtrarActivas(mascotaService.listarTodosConCliente());
        model.addAttribute("mascotas", mascotas);
        model.addAttribute("medicamentos", medicamentoService.listarTodos());
        List<RecetaMedica> solicitudes = farmaceuticoService.obtenerTodasLasRecetas().stream()
                .sorted((a, b) -> {
                    LocalDate fechaA = a.getFecha() != null ? a.getFecha() : LocalDate.MIN;
                    LocalDate fechaB = b.getFecha() != null ? b.getFecha() : LocalDate.MIN;
                    return fechaB.compareTo(fechaA);
                })
                .toList();
        model.addAttribute("solicitudes", solicitudes);
        model.addAttribute("totalSolicitudes", solicitudes.size());
        model.addAttribute("solicitudesPendientes", solicitudes.stream()
                .filter(r -> r.getEstado() == RecetaEstado.PENDIENTE)
                .count());
        model.addAttribute("solicitudesDispensadas", solicitudes.stream()
                .filter(r -> r.getEstado() == RecetaEstado.DISPENSADA)
                .count());
        model.addAttribute("solicitudesValidadas", solicitudes.stream()
                .filter(r -> r.getEstado() == RecetaEstado.VALIDADA)
                .count());
        model.addAttribute("solicitudesRechazadas", solicitudes.stream()
                .filter(r -> r.getEstado() == RecetaEstado.RECHAZADA)
                .count());

        // Paciente preseleccionado (p. ej. desde la ficha del Panel Veterinario)
        Long preseleccion = mascotas.stream()
                .map(Mascota::getId)
                .filter(id -> id.equals(mascotaId))
                .findFirst()
                .orElse(mascotas.isEmpty() ? null : mascotas.get(0).getId());
        model.addAttribute("mascotaPreseleccionadaId", preseleccion);

        // Las recetas guardan un "Paciente" (por nombre); se enlaza con la foto de la mascota registrada en recepción
        java.util.Map<String, String> fotoPorNombre = new java.util.HashMap<>();
        mascotas.forEach(m -> {
            if (m.getNombre() != null && m.getFotoUrl() != null && !m.getFotoUrl().isBlank()) {
                fotoPorNombre.putIfAbsent(m.getNombre(), m.getFotoUrl());
            }
        });
        model.addAttribute("fotoPorNombre", fotoPorNombre);
        return "Veterinaria/solicitudes";
    }

    @GetMapping("/solicitudes/detalle/{id}")
    @ResponseBody
    public FarmaceuticoService.ValidacionReceta detalleSolicitud(@PathVariable Long id) {
        return farmaceuticoService.validarReceta(id);
    }

    @GetMapping("/reportes")
public String reportes(
        @RequestParam(required = false) Long mascotaId,
        @RequestParam(required = false, defaultValue = "consulta") String tipo,
        Model model) {
    model.addAttribute("currentPage", "reportes");

    usuarioRepository.findByUsername(getUsername()).ifPresent(u ->
            model.addAttribute("nombreUsuario", u.getNombre()));

    List<Mascota> mascotas = filtrarActivas(mascotaService.listarTodosConCliente());
    model.addAttribute("mascotas", mascotas);
    model.addAttribute("tipoReporte", tipo);

    Mascota mascotaSeleccionada = null;

    if (mascotaId != null) {
        mascotaSeleccionada = mascotaService.buscarPorIdConCliente(mascotaId);
    } else if (!mascotas.isEmpty()) {
        mascotaSeleccionada = mascotas.get(0);
    }

    if (mascotaSeleccionada != null) {
        Long id = mascotaSeleccionada.getId();

        List<Consulta> consultas = new ArrayList<>(consultaService.buscarPorMascota(id));
        consultas.sort(Comparator.comparing(Consulta::getFechaConsulta,
                Comparator.nullsLast(Comparator.reverseOrder())));
        List<SignosVitales> signos = signosVitalesService.ultimosRegistrosDeMascota(id, 10);
        List<AlertaCritica> alertas = alertaCriticaService.buscarPorMascota(id).stream()
                .filter(a -> !"RESUELTA".equalsIgnoreCase(a.getEstado()))
                .toList();

        SignosVitales ultimoSigno = signos != null && !signos.isEmpty() ? signos.get(0) : null;

        if (ultimoSigno != null) {
            if (ultimoSigno.getEstadoTemperatura() == null || ultimoSigno.getEstadoTemperatura().isBlank()
                    || ultimoSigno.getEstadoFrecuenciaCardiaca() == null || ultimoSigno.getEstadoFrecuenciaCardiaca().isBlank()
                    || ultimoSigno.getEstadoFrecuenciaRespiratoria() == null || ultimoSigno.getEstadoFrecuenciaRespiratoria().isBlank()
                    || ultimoSigno.getEstadoGeneral() == null || ultimoSigno.getEstadoGeneral().isBlank()) {
                clasificarYGuardarSignos(ultimoSigno, mascotaSeleccionada, ultimoSigno.getConsulta());
            }

            model.addAttribute("estadoTempTexto", textoEstadoVital(ultimoSigno.getEstadoTemperatura()));
            model.addAttribute("estadoFcTexto", textoEstadoVital(ultimoSigno.getEstadoFrecuenciaCardiaca()));
            model.addAttribute("estadoFrTexto", textoEstadoVital(ultimoSigno.getEstadoFrecuenciaRespiratoria()));
            model.addAttribute("estadoGeneralTexto", textoEstadoVital(ultimoSigno.getEstadoGeneral()));
        }

        model.addAttribute("mascotaSeleccionada", mascotaSeleccionada);
        model.addAttribute("consultas", consultas != null ? consultas : new ArrayList<>());
        model.addAttribute("signos", signos != null ? signos : new ArrayList<>());
        model.addAttribute("ultimoSigno", ultimoSigno);
        model.addAttribute("alertas", alertas);
        model.addAttribute("vacunas", vacunaAplicadaService.historialCompletoMascota(id));
    }

    return "Veterinaria/reportes";
}

    @GetMapping("/reportes/pdf")
    public ResponseEntity<byte[]> descargarReportePdf(@RequestParam Long mascotaId,
                                                      @RequestParam(defaultValue = "consulta") String tipo) {
        DatosReporte d = cargarDatosReporte(mascotaId, tipo);
        byte[] pdf = reporteClinicoPdfService.generar(d.mascota(), d.tipo(), d.consultas(), d.signos(),
                d.alertas(), d.vacunas(), d.generadoPor());
        return archivoDescarga(pdf, nombreArchivoReporte(d, "pdf"), MediaType.APPLICATION_PDF);
    }

    @GetMapping("/reportes/excel")
    public ResponseEntity<byte[]> descargarReporteExcel(@RequestParam Long mascotaId,
                                                        @RequestParam(defaultValue = "consulta") String tipo) {
        DatosReporte d = cargarDatosReporte(mascotaId, tipo);
        byte[] xlsx = reporteClinicoExcelService.generar(d.mascota(), d.tipo(), d.consultas(), d.signos(),
                d.alertas(), d.vacunas(), d.generadoPor());
        return archivoDescarga(xlsx, nombreArchivoReporte(d, "xlsx"),
                MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
    }

    /** Datos comunes de los reportes clínicos descargables (PDF y Excel). */
    private record DatosReporte(Mascota mascota, String tipo, List<Consulta> consultas, List<SignosVitales> signos,
                                List<AlertaCritica> alertas, List<VacunaAplicada> vacunas, String generadoPor) {}

    private DatosReporte cargarDatosReporte(Long mascotaId, String tipo) {
        if (!List.of("consulta", "tratamiento", "completo").contains(tipo)) {
            tipo = "consulta";
        }
        Mascota mascota = mascotaService.buscarPorIdConCliente(mascotaId);
        List<Consulta> consultas = new ArrayList<>(consultaService.buscarPorMascota(mascotaId));
        consultas.sort(Comparator.comparing(Consulta::getFechaConsulta,
                Comparator.nullsLast(Comparator.reverseOrder())));
        List<SignosVitales> signos = signosVitalesService.ultimosRegistrosDeMascota(mascotaId, 10);
        List<AlertaCritica> alertas = alertaCriticaService.buscarPorMascota(mascotaId).stream()
                .filter(alerta -> !"RESUELTA".equalsIgnoreCase(alerta.getEstado()))
                .toList();
        Usuario usuario = getUsuarioActual();
        return new DatosReporte(mascota, tipo, consultas, signos, alertas,
                vacunaAplicadaService.historialCompletoMascota(mascotaId),
                usuario != null ? usuario.getNombre() : null);
    }

    private String nombreArchivoReporte(DatosReporte d, String extension) {
        String nombre = d.mascota().getNombre() != null
                ? java.text.Normalizer.normalize(d.mascota().getNombre(), java.text.Normalizer.Form.NFD)
                        .replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9]+", "-").toLowerCase()
                : "paciente";
        return "reporte-" + d.tipo() + "-" + nombre + "-" + d.mascota().getId() + "-" + LocalDate.now() + "." + extension;
    }

    private ResponseEntity<byte[]> archivoDescarga(byte[] contenido, String nombreArchivo, MediaType tipo) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(tipo);
        headers.setContentDisposition(ContentDisposition.attachment().filename(nombreArchivo).build());
        headers.setContentLength(contenido.length);
        return ResponseEntity.ok().headers(headers).body(contenido);
    }

    // ============ INICIAR TRIAJE ============
    @PostMapping("/pacientes/triaje")
    public String iniciarTriaje(
            @RequestParam Long citaId,
            @RequestParam Double peso,
            @RequestParam Double temperatura,
            @RequestParam Integer frecuenciaCardiaca,
            @RequestParam Integer frecuenciaRespiratoria,
            @RequestParam(required = false) String observaciones,
            @RequestParam(required = false) String planTratamiento,
            @RequestParam(required = false) String planTratamientoPersonalizado,
            @RequestParam(required = false) String triajeMl,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            RedirectAttributes redirectAttributes) {
        try {
            Cita cita = citaService.buscarPorId(citaId);
            Usuario veterinario = getUsuarioActual();

            String planFinal = "Otro".equalsIgnoreCase(planTratamiento)
                    ? planTratamientoPersonalizado
                    : planTratamiento;

            String obsCompleta = (observaciones != null && !observaciones.isBlank() ? observaciones : "");
            if (planFinal != null && !planFinal.isBlank()) {
                obsCompleta += (obsCompleta.isEmpty() ? "" : " | ") + "Plan: " + planFinal;
            }
            // Sugerencia del modelo de Machine Learning, si el veterinario la solicitó en el modal
            if (triajeMl != null && !triajeMl.isBlank()) {
                String ml = triajeMl.trim();
                obsCompleta += (obsCompleta.isEmpty() ? "" : " | ") + "Triaje ML: " + (ml.length() > 150 ? ml.substring(0, 150) : ml);
            }

            // Crear consulta
            Consulta consulta = consultaService.crearConsulta(
                    cita.getMascota().getId(),
                    veterinario != null ? veterinario.getId() : null,
                    cita.getMotivo(),
                    peso, temperatura,
                    frecuenciaCardiaca, frecuenciaRespiratoria,
                    obsCompleta.isEmpty() ? null : obsCompleta
            );

         SignosVitales signos = signosVitalesService.crearSignosVitales(
        cita.getMascota().getId(),
        consulta.getId(),
        peso, temperatura,
        frecuenciaCardiaca, frecuenciaRespiratoria,
        observaciones
);

clasificarYGuardarSignos(signos, cita.getMascota(), consulta);

            // Cambiar estado de la cita
            cita.setEstado("EN_CONSULTA");
            citaService.actualizar(cita);

            redirectAttributes.addFlashAttribute("success",
                    "Triaje iniciado para " + cita.getMascota().getNombre());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error",
                    "Error al iniciar triaje: " + e.getMessage());
        }
        return fecha != null ? "redirect:/veterinaria/pacientes?fecha=" + fecha : "redirect:/veterinaria/pacientes";
    }

    @PostMapping("/pacientes/finalizar-triaje")
    public String finalizarTriaje(
            @RequestParam Long citaId,
            @RequestParam(required = false) String urgencia,
            @RequestParam(required = false) String sintomas,
            @RequestParam(required = false) String diagnostico,
            @RequestParam(required = false) String tratamiento,
            @RequestParam(required = false) String medicacion,
            @RequestParam(required = false) String recomendaciones,
            @RequestParam(required = false) Boolean tieneProximaCita,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate proximaCita,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) java.time.LocalTime proximaHora,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(required = false) Long proximoVeterinarioId,
            RedirectAttributes redirectAttributes) {
        try {
            Cita cita = citaService.buscarPorId(citaId);
            Long mascotaId = cita.getMascota().getId();
            Consulta consulta = obtenerUltimaConsulta(mascotaId);

            // Validar la próxima cita ANTES de cerrar la consulta, para no dejarla a medias si falta algo
            Cita proxima = null;
            if (Boolean.TRUE.equals(tieneProximaCita)) {
                if (proximaCita == null || proximaHora == null || proximoVeterinarioId == null) {
                    throw new IllegalArgumentException("Debes seleccionar fecha y horario disponible para la próxima cita.");
                }
                // Se busca el turno del veterinario elegido (puede haber varios veterinarios a la misma hora)
                Agenda agendaDisponible = agendaService.buscarAgendaDisponible(proximaCita, proximaHora, proximoVeterinarioId);
                if (agendaDisponible == null || agendaDisponible.getVeterinario() == null) {
                    throw new IllegalArgumentException("El horario seleccionado ya no está disponible.");
                }
                proxima = new Cita();
                proxima.setMascota(cita.getMascota());
                proxima.setVeterinario(agendaDisponible.getVeterinario());
                proxima.setMotivo("Control / seguimiento");
                proxima.setEstado("AGENDADA");
                proxima.setFechaHora(LocalDateTime.of(proximaCita, proximaHora));
            }

            if (consulta != null) {
                consulta.setEstado("FINALIZADA");
                consulta.setObservaciones(unirBloques(
                        consulta.getObservaciones(),
                        bloque("Urgencia clasificada", urgencia),
                        bloque("Síntomas observados", sintomas),
                        bloque("Diagnóstico", diagnostico),
                        bloque("Plan de tratamiento", tratamiento),
                        bloque("Medicación prescrita", medicacion),
                        bloque("Recomendaciones y cuidados", recomendaciones)
                ));
                consultaService.actualizar(consulta);
            }

            // Si el veterinario marca que SÍ hay próxima cita, se crea y se bloquea el horario en Agenda.
            if (proxima != null) {
                synchronized (CitaService.LOCK_AGENDAMIENTO) {
                    citaService.guardar(proxima);
                }
            }

            // Actualizar estado de la cita actual
            cita.setEstado("ATENDIDA");
            citaService.actualizar(cita);

            redirectAttributes.addFlashAttribute("success",
                    "Triaje finalizado para " + cita.getMascota().getNombre() + (Boolean.TRUE.equals(tieneProximaCita) ? ". Próxima cita programada." : ". Sin próxima cita programada."));
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error",
                    "Error al finalizar triaje: " + e.getMessage());
        }
        return fecha != null ? "redirect:/veterinaria/pacientes?fecha=" + fecha : "redirect:/veterinaria/pacientes";
    }

    // ============ HISTORIAL CLÍNICO ============
    @GetMapping("/historial")
    public String historial(@RequestParam(required = false, defaultValue = "activos") String estado, Model model) {
        model.addAttribute("currentPage", "historial");
        usuarioRepository.findByUsername(getUsername()).ifPresent(u ->
            model.addAttribute("nombreUsuario", u.getNombre()));

        List<Mascota> todasMascotas = mascotaService.listarTodosConCliente();
        List<Mascota> mascotas = filtrarPorEstadoClinico(todasMascotas, estado);
        cargarResumenHistorial(todasMascotas, estado, model);
        model.addAttribute("mascotas", mascotas != null ? mascotas : new ArrayList<>());
        model.addAttribute("mascotasPorFecha", agruparMascotasPorFecha(mascotas));

        if (mascotas != null && !mascotas.isEmpty()) {
            cargarHistorialMascota(mascotas.get(0).getId(), model);
        }
        return "Veterinaria/historial";
    }

    @GetMapping("/historial/{mascotaId}")
    public String historialMascota(
            @PathVariable Long mascotaId,
            @RequestParam(required = false, defaultValue = "activos") String estado,
            Model model) {
        model.addAttribute("currentPage", "historial");
        usuarioRepository.findByUsername(getUsername()).ifPresent(u ->
            model.addAttribute("nombreUsuario", u.getNombre()));

        List<Mascota> todasMascotas = mascotaService.listarTodosConCliente();
        List<Mascota> mascotas = filtrarPorEstadoClinico(todasMascotas, estado);
        cargarResumenHistorial(todasMascotas, estado, model);
        model.addAttribute("mascotas", mascotas != null ? mascotas : new ArrayList<>());
        model.addAttribute("mascotasPorFecha", agruparMascotasPorFecha(mascotas));
        cargarHistorialMascota(mascotaId, model);
        return "Veterinaria/historial";
    }

    @PostMapping("/historial/{mascotaId}/baja")
    public String darDeBajaPaciente(@PathVariable Long mascotaId, RedirectAttributes redirectAttributes) {
        try {
            Mascota mascota = mascotaService.darDeBaja(mascotaId);
            redirectAttributes.addFlashAttribute("success",
                    mascota.getNombre() + " fue dado de baja del historial activo.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo dar de baja: " + e.getMessage());
        }
        return "redirect:/veterinaria/historial/" + mascotaId + "?estado=baja";
    }

    @PostMapping("/historial/{mascotaId}/readmitir")
    public String readmitirPaciente(@PathVariable Long mascotaId, RedirectAttributes redirectAttributes) {
        try {
            Mascota mascota = mascotaService.readmitir(mascotaId);
            redirectAttributes.addFlashAttribute("success",
                    mascota.getNombre() + " fue readmitido como paciente activo.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo readmitir: " + e.getMessage());
        }
        return "redirect:/veterinaria/historial/" + mascotaId + "?estado=activos";
    }

    private void cargarResumenHistorial(List<Mascota> mascotas, String estado, Model model) {
        List<Mascota> base = mascotas != null ? mascotas : new ArrayList<>();
        long totalActivas = base.stream().filter(Mascota::estaActivo).count();
        long totalBaja = base.stream().filter(m -> !m.estaActivo()).count();

        model.addAttribute("estadoFiltro", normalizarEstadoFiltro(estado));
        model.addAttribute("totalActivas", totalActivas);
        model.addAttribute("totalBaja", totalBaja);
    }

    private List<Cita> eliminarCitasDuplicadas(List<Cita> citas) {
    if (citas == null) {
        return new ArrayList<>();
    }

    Map<String, Cita> unicas = new LinkedHashMap<>();

    for (Cita cita : citas) {
        if (cita == null || cita.getMascota() == null || cita.getFechaHora() == null) {
            continue;
        }

        String clave = cita.getMascota().getId() + "|"
                + cita.getFechaHora().toString() + "|"
                + (cita.getEstado() != null ? cita.getEstado() : "");

        unicas.putIfAbsent(clave, cita);
    }

    return new ArrayList<>(unicas.values());
}

    private List<Mascota> filtrarPorEstadoClinico(List<Mascota> mascotas, String estado) {
        List<Mascota> base = mascotas != null ? mascotas : new ArrayList<>();
        String filtro = normalizarEstadoFiltro(estado);

        if ("baja".equals(filtro)) {
            return base.stream().filter(m -> !m.estaActivo()).collect(Collectors.toList());
        }
        if ("todos".equals(filtro)) {
            return base;
        }
        return base.stream().filter(Mascota::estaActivo).collect(Collectors.toList());
    }

    private List<Mascota> filtrarActivas(List<Mascota> mascotas) {
        if (mascotas == null) {
            return new ArrayList<>();
        }
        return mascotas.stream().filter(Mascota::estaActivo).collect(Collectors.toList());
    }

    private String normalizarEstadoFiltro(String estado) {
        if (estado == null || estado.isBlank()) {
            return "activos";
        }
        String filtro = estado.toLowerCase();
        return ("todos".equals(filtro) || "baja".equals(filtro)) ? filtro : "activos";
    }

    private Map<String, List<Mascota>> agruparMascotasPorFecha(List<Mascota> mascotas) {
        Map<String, List<Mascota>> grupos = new LinkedHashMap<>();
        List<Mascota> ordenadas = new ArrayList<>(mascotas != null ? mascotas : new ArrayList<>());
        ordenadas.sort((a, b) -> {
            LocalDate fechaA = fechaActividadMascota(a);
            LocalDate fechaB = fechaActividadMascota(b);
            if (fechaA == null && fechaB == null) {
                return compararNombres(a, b);
            }
            if (fechaA == null) {
                return 1;
            }
            if (fechaB == null) {
                return -1;
            }
            int comparacionFecha = fechaB.compareTo(fechaA);
            return comparacionFecha != 0 ? comparacionFecha : compararNombres(a, b);
        });

        for (Mascota mascota : ordenadas) {
            String etiqueta = etiquetaFecha(fechaActividadMascota(mascota));
            grupos.computeIfAbsent(etiqueta, key -> new ArrayList<>()).add(mascota);
        }
        return grupos;
    }

    private int compararNombres(Mascota a, Mascota b) {
        String nombreA = a != null && a.getNombre() != null ? a.getNombre() : "";
        String nombreB = b != null && b.getNombre() != null ? b.getNombre() : "";
        return nombreA.compareToIgnoreCase(nombreB);
    }

    private LocalDate fechaActividadMascota(Mascota mascota) {
        if (mascota == null) {
            return null;
        }
        if (!mascota.estaActivo() && mascota.getFechaBaja() != null) {
            return mascota.getFechaBaja();
        }

        Consulta ultimaConsulta = obtenerUltimaConsulta(mascota.getId());
        if (ultimaConsulta != null && ultimaConsulta.getFechaConsulta() != null) {
            return ultimaConsulta.getFechaConsulta().toLocalDate();
        }
        return null;
    }

    private String etiquetaFecha(LocalDate fecha) {
        if (fecha == null) {
            return "Sin atenciones";
        }
        LocalDate hoy = LocalDate.now();
        if (fecha.equals(hoy)) {
            return "Hoy";
        }
        if (fecha.equals(hoy.minusDays(1))) {
            return "Ayer";
        }
        return fecha.toString();
    }

    private Consulta obtenerUltimaConsulta(Long mascotaId) {
        List<Consulta> consultas = consultaService.buscarPorMascota(mascotaId);
        if (consultas == null || consultas.isEmpty()) {
            return null;
        }
        return consultas.stream()
                .max(Comparator.comparing(Consulta::getFechaConsulta,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(null);
    }

    private String bloque(String titulo, String valor) {
        if (valor == null || valor.isBlank()) {
            return "";
        }
        return titulo + ": " + valor.trim();
    }

    private String unirBloques(String... bloques) {
        List<String> limpios = new ArrayList<>();
        if (bloques != null) {
            for (String bloque : bloques) {
                if (bloque != null && !bloque.isBlank()) {
                    limpios.add(bloque.trim());
                }
            }
        }
        return String.join("\n", limpios);
    }

    private void cargarHistorialMascota(Long mascotaId, Model model) {
        try {
            Mascota mascota = mascotaService.buscarPorIdConCliente(mascotaId);
            model.addAttribute("mascotaSeleccionada", mascota);

            List<Consulta> consultas = consultaService.buscarPorMascota(mascotaId);
            model.addAttribute("consultas", consultas != null ? consultas : new ArrayList<>());

            List<SignosVitales> signos = signosVitalesService.ultimosRegistrosDeMascota(mascotaId, 10);
           if (signos != null && !signos.isEmpty()) {
    SignosVitales ultimo = signos.get(0);

    if (ultimo.getEstadoTemperatura() == null || ultimo.getEstadoTemperatura().isBlank()
            || ultimo.getEstadoFrecuenciaCardiaca() == null || ultimo.getEstadoFrecuenciaCardiaca().isBlank()
            || ultimo.getEstadoFrecuenciaRespiratoria() == null || ultimo.getEstadoFrecuenciaRespiratoria().isBlank()
            || ultimo.getEstadoGeneral() == null || ultimo.getEstadoGeneral().isBlank()) {
        clasificarYGuardarSignos(ultimo, mascota, ultimo.getConsulta());
    }

    model.addAttribute("ultimoSigno", ultimo);
    model.addAttribute("estadoTempTexto", textoEstadoVital(ultimo.getEstadoTemperatura()));
    model.addAttribute("estadoFcTexto", textoEstadoVital(ultimo.getEstadoFrecuenciaCardiaca()));
    model.addAttribute("estadoFrTexto", textoEstadoVital(ultimo.getEstadoFrecuenciaRespiratoria()));
    model.addAttribute("estadoGeneralTexto", textoEstadoVital(ultimo.getEstadoGeneral()));
}



            // Seguimientos eliminados del historial (ya no se muestran en el módulo del veterinario)


        } catch (Exception e) {
            model.addAttribute("errorHistorial", "No se pudo cargar el historial: " + e.getMessage());
            model.addAttribute("consultas", new ArrayList<>());
            model.addAttribute("historialSignos", new ArrayList<>());
            model.addAttribute("seguimientos", new ArrayList<>());
            model.addAttribute("pesoFechas", "");
            model.addAttribute("pesoValores", "");
        }
    }

    private String construirFechasPeso(List<SignosVitales> signos) {
        if (signos == null || signos.isEmpty()) {
            return "";
        }

        List<String> fechas = new ArrayList<>();
        for (int i = signos.size() - 1; i >= 0; i--) {
            SignosVitales signo = signos.get(i);
            if (signo.getPeso() != null && signo.getFechaRegistro() != null) {
                fechas.add(signo.getFechaRegistro().toLocalDate().toString());
            }
        }
        return String.join(",", fechas);
    }

    private String construirValoresPeso(List<SignosVitales> signos) {
        if (signos == null || signos.isEmpty()) {
            return "";
        }

        List<String> pesos = new ArrayList<>();
        for (int i = signos.size() - 1; i >= 0; i--) {
            SignosVitales signo = signos.get(i);
            if (signo.getPeso() != null && signo.getFechaRegistro() != null) {
                pesos.add(signo.getPeso().toString());
            }
        }
        return String.join(",", pesos);
    }

private void clasificarYGuardarSignos(SignosVitales signos, Mascota mascota, Consulta consulta) {
    String especie = mascota != null && mascota.getEspecie() != null
            ? mascota.getEspecie().toLowerCase()
            : "";

    String estadoTemp = clasificarTemperatura(especie, signos.getTemperatura());
    String estadoFc = clasificarFrecuenciaCardiaca(especie, signos.getFrecuenciaCardiaca());
    String estadoFr = clasificarFrecuenciaRespiratoria(especie, signos.getFrecuenciaRespiratoria());
    String estadoGeneral = estadoGeneral(estadoTemp, estadoFc, estadoFr);

    signos.setEstadoTemperatura(estadoTemp);
    signos.setEstadoFrecuenciaCardiaca(estadoFc);
    signos.setEstadoFrecuenciaRespiratoria(estadoFr);
    signos.setEstadoGeneral(estadoGeneral);

    signosVitalesService.guardar(signos);

    if ("CRITICO".equals(estadoGeneral)) {
        alertaCriticaService.crearAlerta(
                mascota.getId(),
                consulta != null ? consulta.getId() : null,
                "SIGNOS_VITALES_CRITICOS",
                "Paciente con signos vitales críticos. Temp: " + signos.getTemperatura()
                        + ", FC: " + signos.getFrecuenciaCardiaca()
                        + ", FR: " + signos.getFrecuenciaRespiratoria(),
                "CRITICA"
        );
        notificacionService.enviarNotificacionUI("critical", "Alerta crítica: " + mascota.getNombre()
                + " presenta signos vitales fuera de rango.");
    }
}

private String clasificarTemperatura(String especie, Double temp) {
    if (temp == null) return "SIN_DATOS";

    if (especie.contains("perro")) {
        if (temp < 36.0) return "CRITICO_BAJO";
        if (temp <= 37.9) return "BAJO";
        if (temp <= 39.2) return "NORMAL";
        if (temp <= 40.5) return "ALTO";
        return "CRITICO_ALTO";
    }

    if (especie.contains("gato")) {
        if (temp < 36.5) return "CRITICO_BAJO";
        if (temp <= 37.9) return "BAJO";
        if (temp <= 39.3) return "NORMAL";
        if (temp <= 40.5) return "ALTO";
        return "CRITICO_ALTO";
    }

    if (especie.contains("ave") || especie.contains("loro")) {
        if (temp < 39.0) return "CRITICO_BAJO";
        if (temp <= 40.4) return "BAJO";
        if (temp <= 42.0) return "NORMAL";
        if (temp <= 43.0) return "ALTO";
        return "CRITICO_ALTO";
    }

    if (especie.contains("tortuga")) {
        if (temp < 22.0) return "CRITICO_BAJO";
        if (temp <= 24.0) return "BAJO";
        if (temp <= 30.0) return "NORMAL";
        if (temp <= 33.0) return "ALTO";
        return "CRITICO_ALTO";
    }

    if (especie.contains("camaleon") || especie.contains("camaleón")) {
        if (temp < 20.0) return "CRITICO_BAJO";
        if (temp <= 23.0) return "BAJO";
        if (temp <= 30.0) return "NORMAL";
        if (temp <= 34.0) return "ALTO";
        return "CRITICO_ALTO";
    }

    if (temp < 36.0) return "CRITICO_BAJO";
    if (temp <= 37.9) return "BAJO";
    if (temp <= 39.2) return "NORMAL";
    if (temp <= 40.5) return "ALTO";
    return "CRITICO_ALTO";
}

private String clasificarFrecuenciaCardiaca(String especie, Integer fc) {
    if (fc == null) return "SIN_DATOS";

    if (especie.contains("perro")) {
        if (fc < 50) return "CRITICO_BAJO";
        if (fc <= 69) return "BAJO";
        if (fc <= 160) return "NORMAL";
        if (fc <= 200) return "ALTO";
        return "CRITICO_ALTO";
    }

    if (especie.contains("gato")) {
        if (fc < 100) return "CRITICO_BAJO";
        if (fc <= 139) return "BAJO";
        if (fc <= 220) return "NORMAL";
        if (fc <= 260) return "ALTO";
        return "CRITICO_ALTO";
    }

    return "NORMAL";
}

private String clasificarFrecuenciaRespiratoria(String especie, Integer fr) {
    if (fr == null) return "SIN_DATOS";

    if (especie.contains("perro")) {
        if (fr < 8) return "CRITICO_BAJO";
        if (fr <= 11) return "BAJO";
        if (fr <= 30) return "NORMAL";
        if (fr <= 60) return "ALTO";
        return "CRITICO_ALTO";
    }

    if (especie.contains("gato")) {
        if (fr < 15) return "CRITICO_BAJO";
        if (fr <= 21) return "BAJO";
        if (fr <= 30) return "NORMAL";
        if (fr <= 60) return "ALTO";
        return "CRITICO_ALTO";
    }

    return "NORMAL";
}

private String estadoGeneral(String temp, String fc, String fr) {
    if (esCritico(temp) || esCritico(fc) || esCritico(fr)) {
        return "CRITICO";
    }
    if (esAdvertencia(temp) || esAdvertencia(fc) || esAdvertencia(fr)) {
        return "ADVERTENCIA";
    }
    return "NORMAL";
}

private boolean esCritico(String estado) {
    return "CRITICO_BAJO".equals(estado) || "CRITICO_ALTO".equals(estado);
}

private boolean esAdvertencia(String estado) {
    return "BAJO".equals(estado) || "ALTO".equals(estado);
}

private String textoEstadoVital(String estado) {
    if (estado == null) return "Sin datos";
    return switch (estado) {
        case "CRITICO_BAJO" -> "Crítico bajo";
        case "BAJO" -> "Bajo";
        case "NORMAL" -> "Normal";
        case "ALTO" -> "Alto";
        case "CRITICO_ALTO" -> "Crítico alto";
        case "CRITICO" -> "Crítico";
        case "ADVERTENCIA" -> "Advertencia";
        default -> "Sin datos";
    };
}
    

    // ============ API JSON para historial ============
    @GetMapping("/api/historial/{mascotaId}")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> apiHistorial(@PathVariable Long mascotaId) {
        try {
            Mascota m = mascotaService.buscarPorId(mascotaId);
            List<Consulta> consultas = consultaService.buscarPorMascota(mascotaId);
            List<SignosVitales> signos = signosVitalesService.ultimosRegistrosDeMascota(mascotaId, 10);

            SignosVitales ultimoSigno = (signos != null && !signos.isEmpty()) ? signos.get(0) : null;

            List<Map<String, Object>> pesoData = new ArrayList<>();
            if (signos != null) {
                for (int i = signos.size() - 1; i >= 0; i--) {
                    SignosVitales sv = signos.get(i);
                    if (sv.getPeso() != null) {
                        pesoData.add(Map.of(
                            "fecha", sv.getFechaRegistro().toLocalDate().toString(),
                            "peso",  sv.getPeso()
                        ));
                    }
                }
            }

            Map<String, Object> response = new java.util.HashMap<>();
            response.put("mascota", Map.of(
                "id",      m.getId(),
                "nombre",  m.getNombre(),
                "especie", m.getEspecie() != null  ? m.getEspecie()  : "",
                "raza",    m.getRaza()    != null  ? m.getRaza()     : "",
                "edad",    m.getEdad()    != null  ? m.getEdad()     : 0,
                "dueño",   m.getCliente().getNombre()
            ));
            response.put("ultimoSigno", ultimoSigno != null ? Map.of(
                "peso",                 ultimoSigno.getPeso()                != null ? ultimoSigno.getPeso()                : 0,
                "temperatura",          ultimoSigno.getTemperatura()         != null ? ultimoSigno.getTemperatura()         : 0,
                "frecuenciaCardiaca",   ultimoSigno.getFrecuenciaCardiaca()  != null ? ultimoSigno.getFrecuenciaCardiaca()  : 0,
                "frecuenciaRespiratoria", ultimoSigno.getFrecuenciaRespiratoria() != null ? ultimoSigno.getFrecuenciaRespiratoria() : 0
            ) : null);
            response.put("pesoData",       pesoData);
            response.put("totalConsultas", consultas != null ? consultas.size() : 0);

            String ultimoEstado = (consultas != null && !consultas.isEmpty())
                    ? (consultas.get(0).getEstado() != null ? consultas.get(0).getEstado() : "Sin consultas")
                    : "Sin consultas";
            response.put("ultimoEstado", ultimoEstado);

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ============ Otros endpoints ============
    @GetMapping("/agenda")
public String agenda(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
        Model model) {
    model.addAttribute("currentPage", "agenda");
    usuarioRepository.findByUsername(getUsername()).ifPresent(u ->
            model.addAttribute("nombreUsuario", u.getNombre()));

    if (fecha == null) {
        fecha = LocalDate.now();
    }

    List<Agenda> horarios = agendaService.obtenerHorariosDelDia(fecha);
    horarios.sort(Comparator.comparing(Agenda::getHoraInicio, Comparator.nullsLast(Comparator.naturalOrder())));

    List<Cita> citas = eliminarCitasDuplicadas(citaService.obtenerCitasDelDia(fecha));

    model.addAttribute("fecha", fecha);
    model.addAttribute("horarios", horarios);
    model.addAttribute("citas", citas != null ? citas : new ArrayList<>());
    return "Veterinaria/agenda";
}
 @PostMapping("/historial/signos/{id}/actualizar")
public String actualizarSignosVitales(
        @PathVariable Long id,
        @RequestParam Long mascotaId,
        @RequestParam(required = false) String estado,
        @RequestParam(required = false) Double peso,
        @RequestParam(required = false) Double temperatura,
        @RequestParam(required = false) Integer frecuenciaCardiaca,
        @RequestParam(required = false) Integer frecuenciaRespiratoria,
        @RequestParam(required = false) String advertencia,
        RedirectAttributes redirectAttributes) {
    try {
        SignosVitales signos = signosVitalesService.buscarPorId(id);
        signos.setPeso(peso);
        signos.setTemperatura(temperatura);
        signos.setFrecuenciaCardiaca(frecuenciaCardiaca);
        signos.setFrecuenciaRespiratoria(frecuenciaRespiratoria);
        signos.setAdvertencia(advertencia);

        Mascota mascota = mascotaService.buscarPorId(mascotaId);
        clasificarYGuardarSignos(signos, mascota, signos.getConsulta());

        if (advertencia != null && !advertencia.isBlank()) {
            alertaCriticaService.crearAlerta(
                    mascotaId,
                    signos.getConsulta() != null ? signos.getConsulta().getId() : null,
                    "ADVERTENCIA_CLINICA",
                    advertencia,
                    "ADVERTENCIA"
            );
        }

        redirectAttributes.addFlashAttribute("success", "Signos vitales actualizados correctamente.");
    } catch (Exception e) {
        redirectAttributes.addFlashAttribute("error", "No se pudieron actualizar los signos: " + e.getMessage());
    }

    return "redirect:/veterinaria/historial/" + mascotaId + "?estado=" + (estado != null ? estado : "activos");
} 


@GetMapping("/agenda/api/disponibles")
@ResponseBody
public ResponseEntity<List<Map<String, String>>> horariosDisponiblesVeterinaria(
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("HH:mm");

    List<Map<String, String>> payload = agendaService.obtenerHorariosDisponibles(fecha).stream()
            .filter(a -> a.getVeterinario() != null)
            .sorted(Comparator.comparing(Agenda::getHoraInicio, Comparator.nullsLast(Comparator.naturalOrder())))
            .map(a -> Map.of(
                    "id", String.valueOf(a.getId()),
                    "horaInicio", a.getHoraInicio() != null ? a.getHoraInicio().format(formatter) : "",
                    "horaFin", a.getHoraFin() != null ? a.getHoraFin().format(formatter) : "",
                    "veterinarioId", String.valueOf(a.getVeterinario().getId()),
                    "veterinarioNombre", a.getVeterinario().getNombre() != null ? a.getVeterinario().getNombre() : ""
            ))
            .toList();

    return ResponseEntity.ok(payload);
}    

    // ============ NOTAS RÁPIDAS / SEGUIMIENTOS ============
    @PostMapping("/seguimientos/nota")
    public String guardarNotaRapida(@RequestParam(required = false) Long mascotaId,
                                    @RequestParam String descripcion,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaProgramada,
                                    RedirectAttributes redirectAttributes) {
        try {
            String texto = descripcion != null ? descripcion.trim() : "";
            if (texto.isEmpty()) {
                throw new IllegalArgumentException("La nota no puede estar vacía.");
            }
            if (texto.length() > 255) {
                texto = texto.substring(0, 255);
            }
            // Se asocia a la última consulta del paciente, si existe
            Consulta ultima = mascotaId != null ? obtenerUltimaConsulta(mascotaId) : null;
            seguimientoService.crearSeguimiento(mascotaId, ultima != null ? ultima.getId() : null,
                    texto, "PENDIENTE", fechaProgramada, null);
            redirectAttributes.addFlashAttribute("success", "Nota guardada"
                    + (fechaProgramada != null ? " con recordatorio para el "
                            + fechaProgramada.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "") + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo guardar la nota: " + e.getMessage());
        }
        return "redirect:/veterinaria/dashboard";
    }

    @PostMapping("/seguimientos/{id}/realizado")
    public String marcarSeguimientoRealizado(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            seguimientoService.marcarComoRealizado(id, LocalDate.now());
            redirectAttributes.addFlashAttribute("success", "Seguimiento marcado como realizado.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo actualizar el seguimiento: " + e.getMessage());
        }
        return "redirect:/veterinaria/dashboard";
    }

    @GetMapping("/vacunas")
    public String vacunas(@RequestParam(required = false) Long mascotaId, Model model) {
        model.addAttribute("currentPage", "vacunas");
        vacunaService.asegurarCatalogoBasico();

        LocalDate hoy = LocalDate.now();
        List<VacunaAplicada> pendientes = vacunaAplicadaService.listarPendientes(30);
        long vencidas = pendientes.stream().filter(v -> v.getProximaDosis().isBefore(hoy)).count();
        long aplicadasMes = vacunaAplicadaService
                .buscarPorRangoFechasAplicacion(hoy.withDayOfMonth(1), hoy).size();

        List<VacunaAplicada> historial;
        Mascota mascotaFiltro = null;
        if (mascotaId != null) {
            try {
                mascotaFiltro = mascotaService.buscarPorId(mascotaId);
                historial = vacunaAplicadaService.historialCompletoMascota(mascotaId);
            } catch (Exception e) {
                historial = vacunaAplicadaService.listarRecientes(50);
            }
        } else {
            historial = vacunaAplicadaService.listarRecientes(50);
        }

        model.addAttribute("hoy", hoy);
        model.addAttribute("pendientes", pendientes);
        model.addAttribute("totalVencidas", vencidas);
        model.addAttribute("totalPorVencer", pendientes.size() - vencidas);
        model.addAttribute("aplicadasMes", aplicadasMes);
        model.addAttribute("historial", historial);
        model.addAttribute("mascotaFiltro", mascotaFiltro);
        model.addAttribute("catalogo", vacunaService.listarTodas().stream()
                .sorted(java.util.Comparator.comparing(v -> v.getNombre() != null ? v.getNombre().toLowerCase() : ""))
                .toList());
        model.addAttribute("mascotas", filtrarActivas(mascotaService.listarTodosConCliente()));
        return "Veterinaria/vacunas";
    }

    @PostMapping("/vacunas/registrar")
    public String registrarVacuna(@RequestParam Long mascotaId,
                                  @RequestParam Long vacunaId,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaAplicacion,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate proximaDosis,
                                  @RequestParam(required = false) String observaciones,
                                  @RequestParam(required = false) String volverA,
                                  RedirectAttributes redirectAttributes) {
        try {
            Usuario vet = getUsuarioActual();
            if (vet == null) {
                throw new IllegalStateException("No se pudo identificar al veterinario de la sesión.");
            }
            VacunaAplicada va = vacunaAplicadaService.registrarAplicacion(mascotaId, vacunaId, vet.getId(),
                    fechaAplicacion, proximaDosis, observaciones != null && !observaciones.isBlank() ? observaciones.trim() : null);
            redirectAttributes.addFlashAttribute("success", "Vacuna «" + va.getVacuna().getNombre()
                    + "» registrada para " + va.getMascota().getNombre()
                    + (proximaDosis != null ? ". Próxima dosis: " + proximaDosis.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "."));
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo registrar la vacuna: " + e.getMessage());
        }
        return "mascota".equals(volverA)
                ? "redirect:/veterinaria/vacunas?mascotaId=" + mascotaId
                : "redirect:/veterinaria/vacunas";
    }

    @PostMapping("/vacunas/catalogo")
    public String agregarVacunaCatalogo(@RequestParam String nombre, RedirectAttributes redirectAttributes) {
        try {
            String limpio = nombre != null ? nombre.trim() : "";
            if (limpio.isEmpty()) {
                throw new IllegalArgumentException("El nombre es obligatorio.");
            }
            com.veterinariapetCcinic.veterinaria_pet_clinic.model.Vacuna v = new com.veterinariapetCcinic.veterinaria_pet_clinic.model.Vacuna();
            v.setNombre(limpio);
            vacunaService.guardar(v);
            redirectAttributes.addFlashAttribute("success", "Vacuna «" + limpio + "» agregada al catálogo.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/veterinaria/vacunas";
    }

    @PostMapping("/vacunas/{id}/eliminar")
    public String eliminarVacunaAplicada(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            vacunaAplicadaService.eliminar(id);
            redirectAttributes.addFlashAttribute("success", "Registro de vacuna eliminado.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo eliminar: " + e.getMessage());
        }
        return "redirect:/veterinaria/vacunas";
    }

    @GetMapping("/alertas")
public String alertas(Model model) {
    model.addAttribute("currentPage", "alertas");

    List<AlertaCritica> pendientes = alertaCriticaService.buscarPendientes();

    List<AlertaCritica> criticas = pendientes.stream()
            .filter(a -> "CRITICA".equalsIgnoreCase(a.getPrioridad()))
            .toList();

    List<AlertaCritica> advertencias = pendientes.stream()
            .filter(a -> "ADVERTENCIA".equalsIgnoreCase(a.getPrioridad()))
            .toList();

    model.addAttribute("alertasCriticas", criticas);
    model.addAttribute("advertencias", advertencias);
    model.addAttribute("totalCriticas", criticas.size());
    model.addAttribute("totalAdvertencias", advertencias.size());

    return "Veterinaria/alertas";
}

@PostMapping("/alertas/{id}/resolver")
public String resolverAlerta(@PathVariable Long id, RedirectAttributes redirectAttributes) {
    try {
        Usuario usuario = getUsuarioActual();
        alertaCriticaService.resolverAlerta(id, usuario != null ? usuario.getId() : null, null);
        redirectAttributes.addFlashAttribute("success", "Alerta marcada como resuelta.");
    } catch (Exception e) {
        redirectAttributes.addFlashAttribute("error", "No se pudo resolver la alerta: " + e.getMessage());
    }
    return "redirect:/veterinaria/alertas";
}

    @GetMapping("/diagnostico-ia")
    public String diagnosticoIA(Model model) {
        model.addAttribute("currentPage", "diagnostico");
        model.addAttribute("mascotas", filtrarActivas(mascotaService.listarTodosConCliente()));
        Usuario usuario = getUsuarioActual();
        model.addAttribute("diagnosticosRecientes", usuario != null
                ? diagnosticoIaRepository.findTop5ByVeterinarioIdOrderByFechaDesc(usuario.getId())
                : List.of());
        // El formulario de nueva cita está en /recepcionista/**: solo un administrador puede abrirlo desde aquí
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean puedeAgendar = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_ADMINISTRADOR")
                        || a.getAuthority().equals("ROLE_RECEPCIONISTA"));
        model.addAttribute("puedeAgendar", puedeAgendar);
        return "Veterinaria/diagnostico-ia";
    }

    /** Guarda el resultado que devolvió el microservicio de IA (lo llama diagnostico.js). */
    @PostMapping("/diagnostico-ia/guardar")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> guardarDiagnosticoIA(@RequestBody Map<String, Object> body) {
        try {
            String sintomas = texto(body.get("sintomas"));
            if (sintomas == null || sintomas.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Los síntomas son obligatorios."));
            }
            DiagnosticoIa d = new DiagnosticoIa();
            d.setVeterinario(getUsuarioActual());
            Long mascotaId = numeroLong(body.get("mascotaId"));
            if (mascotaId != null) {
                d.setMascota(mascotaService.buscarPorId(mascotaId));
            }
            d.setEspecie(recortar(texto(body.get("especie")), 30));
            d.setEdad(numeroDouble(body.get("edad")));
            d.setTemperatura(numeroDouble(body.get("temperatura")));
            d.setSintomas(sintomas.trim());
            d.setTitulo(recortar(texto(body.get("titulo")), 200));
            Double confianza = numeroDouble(body.get("confianza"));
            d.setConfianza(confianza != null ? (int) Math.round(confianza) : null);
            d.setJustificacion(texto(body.get("justificacion")));
            Object recs = body.get("recomendaciones");
            if (recs instanceof List<?> lista) {
                d.setRecomendaciones(String.join(System.lineSeparator(), lista.stream().map(String::valueOf).toList()));
            }
            DiagnosticoIa guardado = diagnosticoIaRepository.save(d);
            return ResponseEntity.ok(Map.of("ok", true, "id", guardado.getId()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error",
                    e.getMessage() != null ? e.getMessage() : "No se pudo guardar el diagnóstico."));
        }
    }

    private static String texto(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static String recortar(String s, int max) {
        return s != null && s.length() > max ? s.substring(0, max) : s;
    }

    private static Double numeroDouble(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.doubleValue();
        String s = String.valueOf(o).trim().replace(',', '.');
        if (s.isEmpty()) return null;
        try {
            return Double.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Long numeroLong(Object o) {
        Double d = numeroDouble(o);
        return d != null ? d.longValue() : null;
    }

    @GetMapping("/perfil")
    public String perfil(Model model) {
        model.addAttribute("currentPage", "perfil");
        Usuario usuario = getUsuarioActual();
        model.addAttribute("usuario", usuario);
        if (usuario != null) {
            model.addAttribute("nombreUsuario", usuario.getNombre());
            List<Consulta> consultas = new ArrayList<>(consultaService.buscarPorVeterinario(usuario.getId()));
            consultas.sort(Comparator.comparing(Consulta::getFechaConsulta,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            LocalDate hoy = LocalDate.now();
            model.addAttribute("totalConsultas", consultas.size());
            model.addAttribute("consultasMes", consultas.stream()
                    .filter(c -> c.getFechaConsulta() != null
                            && c.getFechaConsulta().getYear() == hoy.getYear()
                            && c.getFechaConsulta().getMonth() == hoy.getMonth())
                    .count());
            model.addAttribute("pacientesAtendidos", consultas.stream()
                    .filter(c -> c.getMascota() != null)
                    .map(c -> c.getMascota().getId())
                    .distinct()
                    .count());
            model.addAttribute("vacunasAplicadas", vacunaAplicadaService.buscarPorVeterinario(usuario.getId()).size());
            model.addAttribute("diagnosticosIa", diagnosticoIaRepository.countByVeterinarioId(usuario.getId()));
            model.addAttribute("ultimasConsultas", consultas.stream().limit(6).toList());
        } else {
            model.addAttribute("ultimasConsultas", List.of());
        }
        return "Veterinaria/perfil";
    }

    @PostMapping("/perfil")
    public String actualizarPerfil(@RequestParam String nombre,
                                   @RequestParam String email,
                                   RedirectAttributes redirectAttributes) {
        try {
            Usuario usuario = getUsuarioActual();
            if (usuario == null) {
                throw new IllegalStateException("Sesión no válida.");
            }
            String nombreLimpio = nombre != null ? nombre.trim() : "";
            String emailLimpio = email != null ? email.trim().toLowerCase() : "";
            if (nombreLimpio.length() < 3) {
                throw new IllegalArgumentException("El nombre debe tener al menos 3 caracteres.");
            }
            if (!emailLimpio.matches("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$")) {
                throw new IllegalArgumentException("El correo no tiene un formato válido.");
            }
            Usuario conMismoCorreo = usuarioRepository.findByEmail(emailLimpio).orElse(null);
            if (conMismoCorreo != null && !conMismoCorreo.getId().equals(usuario.getId())) {
                throw new IllegalArgumentException("Ese correo ya lo usa otro usuario.");
            }
            usuario.setNombre(nombreLimpio);
            usuario.setEmail(emailLimpio);
            usuario.setFechaActualizacion(LocalDateTime.now());
            usuario.setEditadoPor(usuario.getUsername());
            usuarioRepository.save(usuario);
            redirectAttributes.addFlashAttribute("success", "Perfil actualizado correctamente.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/veterinaria/perfil";
    }

    @GetMapping("/settings")
    public String settings(Model model) {
        model.addAttribute("currentPage", "settings");
        Usuario usuario = getUsuarioActual();
        if (usuario != null) {
            model.addAttribute("nombreUsuario", usuario.getNombre());
            model.addAttribute("usuario", usuario);
            long consultasMes = consultaService.buscarPorVeterinario(usuario.getId()).stream()
                    .filter(c -> c.getFechaConsulta() != null
                            && c.getFechaConsulta().getYear() == LocalDate.now().getYear()
                            && c.getFechaConsulta().getMonth() == LocalDate.now().getMonth())
                    .count();
            model.addAttribute("consultasMes", consultasMes);
        } else {
            model.addAttribute("consultasMes", 0L);
        }
        model.addAttribute("pacientesActivos", filtrarActivas(mascotaService.listarTodosConCliente()).size());
        model.addAttribute("diagnosticosIa", usuario != null
                ? diagnosticoIaRepository.countByVeterinarioId(usuario.getId())
                : diagnosticoIaRepository.count());
        return "Veterinaria/settings";
    }

    @PostMapping("/settings/password")
    public String cambiarPassword(@RequestParam String passwordActual,
                                  @RequestParam String passwordNueva,
                                  @RequestParam String confirmacionPassword,
                                  RedirectAttributes redirectAttributes) {
        Usuario usuario = getUsuarioActual();
        if (usuario == null || !passwordEncoder.matches(passwordActual, usuario.getPassword())) {
            redirectAttributes.addFlashAttribute("error", "La contraseña actual no es correcta.");
        } else if (passwordNueva == null || passwordNueva.length() < 8) {
            redirectAttributes.addFlashAttribute("error", "La nueva contraseña debe tener al menos 8 caracteres.");
        } else if (!passwordNueva.equals(confirmacionPassword)) {
            redirectAttributes.addFlashAttribute("error", "La confirmación de contraseña no coincide.");
        } else {
            usuario.setPassword(passwordEncoder.encode(passwordNueva));
            usuarioRepository.save(usuario);
            redirectAttributes.addFlashAttribute("success", "Contraseña actualizada correctamente.");
        }
        return "redirect:/veterinaria/settings?tab=seguridad";
    }

    @GetMapping("/api/ui-notifications")
    @ResponseBody
    public List<NotificacionService.UINotification> notificacionesUi() {
        return notificacionService.getAndClearUINotifications();
    }
}
