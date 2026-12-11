package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.config.AppProperties;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cita;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DetalleVenta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Pago;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Venta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CitaRepository;

import jakarta.mail.internet.MimeMessage;

@Service
public class NotificacionService {

    private static final Logger log = LoggerFactory.getLogger(NotificacionService.class);

    private final JavaMailSender mailSender;
    private final CitaRepository citaRepository;
    private final AppProperties appProperties;
    private final SimpMessagingTemplate messagingTemplate;

    // Nota: En Spring 4.3+, si solo hay un constructor, @Autowired es opcional.
    // Mantenemos el calificador required=false solo para el mailSender.
    public NotificacionService(
            @Autowired(required = false) JavaMailSender mailSender,
            CitaRepository citaRepository,
            AppProperties appProperties,
            SimpMessagingTemplate messagingTemplate) {
        this.mailSender = mailSender;
        this.citaRepository = citaRepository;
        this.appProperties = appProperties;
        this.messagingTemplate = messagingTemplate;
    }

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Locale ES = Locale.forLanguageTag("es-PE");
    private static final DateTimeFormatter FECHA_LARGA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", ES);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    // ===================== Estilos de los correos =====================

    /** Color principal, color suave de fondo, ícono y etiqueta de cada tipo de correo. */
    private record Tema(String color, String suave, String icono, String etiqueta) {}

    /** Fila de la tarjeta de detalle (ícono + etiqueta + valor). */
    private record Fila(String icono, String etiqueta, String valor) {}

    private static final Tema TEMA_CONFIRMADA   = new Tema("#16a34a", "#dcfce7", "✅", "Cita confirmada");
    private static final Tema TEMA_CANCELADA    = new Tema("#dc2626", "#fee2e2", "❌", "Cita cancelada");
    private static final Tema TEMA_RECORDATORIO = new Tema("#d97706", "#fef3c7", "🔔", "Recordatorio");
    private static final Tema TEMA_REPROGRAMADA = new Tema("#2563eb", "#dbeafe", "🔁", "Cita reprogramada");
    private static final Tema TEMA_VETERINARIO  = new Tema("#0d9488", "#ccfbf1", "🩺", "Nueva cita asignada");
    private static final Tema TEMA_INFORME      = new Tema("#0284c7", "#e0f2fe", "📋", "Información importante");
    private static final Tema TEMA_PAGO         = new Tema("#059669", "#d1fae5", "💳", "Pago registrado");
    private static final Tema TEMA_ADJUNTO      = new Tema("#1D9E75", "#d1fae5", "📎", "Documento adjunto");
    private static final Tema TEMA_COMPRA       = new Tema("#7c3aed", "#ede9fe", "🛍️", "Compra realizada");

    private byte[] logoCache; // acceso sincronizado en cargarLogo()

    private final List<UINotification> uiNotifications = new CopyOnWriteArrayList<>();

    public record UINotification(String type, String message, String timestamp) {
        public UINotification(String type, String message) {
            this(type, message, LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
        }
    }

    private void addUINotification(String type, String message) {
        UINotification notification = new UINotification(type, message);
        uiNotifications.add(notification);
        if (uiNotifications.size() > 50) { // Keep only the last 50 notifications
            uiNotifications.remove(0); // Remove the oldest notification
        }
        // Enviar notificación en tiempo real vía WebSocket
        messagingTemplate.convertAndSend("/topic/notifications", notification);
    }

    // ===================== Correos de citas =====================

    public void enviarConfirmacionCita(Cita cita) {
        Cliente cliente = cita.getMascota().getCliente();
        String nombreCliente = nombreCliente(cliente);
        String mascota = cita.getMascota().getNombre();

        String mensaje = String.format("""
                Hola %s,

                Hemos agendado su cita exitosamente en Pet Clinic.

                Fecha: %s
                Mascota: %s
                Motivo: %s

                Si necesita modificar o cancelar su cita, contáctenos por este medio.

                Atentamente,
                Veterinaria Pet Clinic
                """,
                nombreCliente,
                cita.getFechaHora().format(FORMATTER),
                mascota,
                cita.getMotivo());

        List<Fila> filas = new ArrayList<>();
        filas.add(new Fila("📅", "Fecha", fechaLarga(cita.getFechaHora())));
        filas.add(new Fila("🕒", "Hora", hora(cita.getFechaHora())));
        filas.add(new Fila("🐾", "Paciente", mascota));
        filas.add(new Fila("📝", "Motivo", cita.getMotivo()));
        if (cita.getVeterinario() != null) {
            filas.add(new Fila("🩺", "Veterinario", cita.getVeterinario().getNombre()));
        }

        String html = plantillaCorreo(TEMA_CONFIRMADA,
                "¡Tu cita está agendada!",
                "Hola " + nombreCliente + ",",
                "Hemos registrado la cita de <strong>" + esc(mascota) + "</strong> en Pet Clínic. ¡Te esperamos!",
                tablaDetalle(filas),
                nota(TEMA_CONFIRMADA, "💡",
                        "Llega 10 minutos antes y trae la cartilla de vacunas de tu mascota. "
                        + "Si necesitas modificar o cancelar la cita, responde a este correo o escríbenos."));

        log.info("📧 Enviando notificación a: {}", cliente.getTelefono());
        log.info("📝 Mensaje:\n{}", mensaje);

        enviarEmail(cliente.getEmail(),
                "Confirmación de Cita Veterinaria - " + mascota,
                mensaje, html);
        addUINotification("success", "Cita agendada: " + mascota + " el " + cita.getFechaHora().format(FORMATTER));

        log.info("--- Notificación enviada ---\n");
    }

    public void enviarCancelacionCita(Cita cita) {
        Cliente cliente = cita.getMascota().getCliente();
        String mascota = cita.getMascota().getNombre();
        String telefono = appProperties.getCancellationPhone();

        String mensaje = String.format("""
                ⚠️ Su cita para el %s ha sido CANCELADA.
                🐕 Mascota: %s

                Para reagendar, comuníquese al %s.""",
                cita.getFechaHora().format(FORMATTER),
                mascota,
                telefono);

        String html = plantillaCorreo(TEMA_CANCELADA,
                "Tu cita fue cancelada",
                "Hola " + nombreCliente(cliente) + ",",
                "Te informamos que la siguiente cita de <strong>" + esc(mascota) + "</strong> ha sido cancelada.",
                tablaDetalle(List.of(
                        new Fila("📅", "Fecha", fechaLarga(cita.getFechaHora())),
                        new Fila("🕒", "Hora", hora(cita.getFechaHora())),
                        new Fila("🐾", "Paciente", mascota))),
                nota(TEMA_CANCELADA, "📞",
                        "¿Quieres reagendar? Comunícate con nosotros"
                        + (estaVacio(telefono) ? "" : " al <strong>" + esc(telefono) + "</strong>")
                        + " y con gusto te buscamos un nuevo horario."));

        log.info("📧 Notificación de cancelación para: {}", cliente.getTelefono());
        log.info("📝 Mensaje:\n{}", mensaje);

        enviarEmail(cliente.getEmail(),
                "Cancelación de Cita Veterinaria - " + mascota,
                mensaje, html);
        addUINotification("warning", "Cita cancelada: " + mascota + " el " + cita.getFechaHora().format(FORMATTER));
    }

    public void enviarRecordatorioCita(Cita cita) {
        Cliente cliente = cita.getMascota().getCliente();
        String mascota = cita.getMascota().getNombre();
        String fechaCorta = cita.getFechaHora().toLocalDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        String mensaje = String.format("""
                🔔 RECORDATORIO: Mañana %s a las %s tiene una cita para su mascota %s.
                Por favor llegar con 10 minutos de anticipación.""",
                fechaCorta,
                cita.getFechaHora().format(HORA),
                mascota);

        String html = plantillaCorreo(TEMA_RECORDATORIO,
                "Mañana tienes una cita",
                "Hola " + nombreCliente(cliente) + ",",
                "Te recordamos que <strong>" + esc(mascota) + "</strong> tiene una cita con nosotros mañana.",
                tablaDetalle(List.of(
                        new Fila("📅", "Fecha", fechaLarga(cita.getFechaHora())),
                        new Fila("🕒", "Hora", hora(cita.getFechaHora())),
                        new Fila("🐾", "Paciente", mascota),
                        new Fila("📝", "Motivo", cita.getMotivo()))),
                nota(TEMA_RECORDATORIO, "⏰",
                        "Por favor llega con <strong>10 minutos de anticipación</strong>. "
                        + "Si no podrás asistir, avísanos para liberar el horario."));

        log.info("📧 Recordatorio para: {}", cliente.getTelefono());
        log.info("📝 Mensaje:\n{}", mensaje);

        enviarEmail(cliente.getEmail(),
                "Recordatorio de Cita Veterinaria - " + mascota,
                mensaje, html);
        addUINotification("info", "Recordatorio enviado para: " + mascota + " mañana " + fechaCorta);
    }

    public void enviarReprogramacionCita(Cita citaOriginal, Cita citaNueva, String motivoReprogramacion) {
        if (citaNueva == null || citaNueva.getMascota() == null) return;
        Cliente cliente = citaNueva.getMascota().getCliente();
        if (cliente == null) return;

        LocalDateTime antes = citaOriginal != null ? citaOriginal.getFechaHora() : null;
        LocalDateTime ahora = citaNueva.getFechaHora();
        String mascota = citaNueva.getMascota().getNombre() != null ? citaNueva.getMascota().getNombre() : "Mascota";
        String motivo = !estaVacio(motivoReprogramacion) ? motivoReprogramacion : "---";

        String mensaje = String.format("""
                🔁 Su cita ha sido REPROGRAMADA.

                Antes:
                Fecha y hora: %s
                Mascota: %s

                Ahora:
                Fecha y hora: %s
                Mascota: %s

                Motivo: %s

                Si desea cancelar o volver a reprogramar, contáctenos por este medio.

                Atentamente,
                Veterinaria Pet Clinic
                """,
                antes != null ? antes.format(FORMATTER) : "---",
                citaOriginal != null && citaOriginal.getMascota() != null ? citaOriginal.getMascota().getNombre() : "---",
                ahora != null ? ahora.format(FORMATTER) : "---",
                mascota,
                motivo);

        String html = plantillaCorreo(TEMA_REPROGRAMADA,
                "Tu cita tiene un nuevo horario",
                "Hola " + nombreCliente(cliente) + ",",
                "La cita de <strong>" + esc(mascota) + "</strong> fue reprogramada. Estos son los cambios:",
                comparacionHorario(TEMA_REPROGRAMADA, antes, ahora)
                        + tablaDetalle(List.of(
                                new Fila("🐾", "Paciente", mascota),
                                new Fila("📝", "Motivo del cambio", motivo))),
                nota(TEMA_REPROGRAMADA, "💬",
                        "Si el nuevo horario no te acomoda, responde a este correo o escríbenos para cancelar o volver a reprogramar."));

        enviarEmail(cliente.getEmail(),
                "Reprogramación de Cita Veterinaria - " + mascota,
                mensaje, html);

        addUINotification("info", "Cita reprogramada: " + mascota);
    }

    public void enviarNotificacionVeterinario(Cita cita) {
        String mascota = cita.getMascota().getNombre();
        String dueno = cita.getMascota().getCliente() != null ? cita.getMascota().getCliente().getNombre() : "---";

        String mensaje = String.format("""
                🏥 Nueva cita asignada:
                📅 Fecha: %s
                🐕 Mascota: %s
                👤 Dueño: %s
                📝 Motivo: %s""",
                cita.getFechaHora().format(FORMATTER),
                mascota,
                dueno,
                cita.getMotivo());
        log.info("📧 Notificando al veterinario ID: {}",
                (cita.getVeterinario() != null ? cita.getVeterinario().getId() : "No asignado"));
        log.info("📝 Mensaje:\n{}", mensaje);

        if (cita.getVeterinario() != null) {
            String especie = cita.getMascota().getEspecie();
            String html = plantillaCorreo(TEMA_VETERINARIO,
                    "Tienes un nuevo paciente agendado",
                    "Hola " + (estaVacio(cita.getVeterinario().getNombre()) ? "doctor(a)" : cita.getVeterinario().getNombre().trim()) + ",",
                    "Se te asignó una nueva cita en la agenda de Pet Clínic.",
                    tablaDetalle(List.of(
                            new Fila("📅", "Fecha", fechaLarga(cita.getFechaHora())),
                            new Fila("🕒", "Hora", hora(cita.getFechaHora())),
                            new Fila("🐾", "Paciente", mascota + (estaVacio(especie) ? "" : " · " + especie)),
                            new Fila("👤", "Propietario", dueno),
                            new Fila("📝", "Motivo", cita.getMotivo()))),
                    null);
            enviarEmail(cita.getVeterinario().getEmail(),
                    "Nueva cita asignada - Pet Clinic", mensaje, html);
        }
        addUINotification("appointment", "Nueva cita asignada: " + mascota
                + " el " + cita.getFechaHora().format(FORMATTER));
    }

    // ===================== Otros correos =====================

    // ===================== Código de recuperación de contraseña =====================

    private static final DateTimeFormatter FECHA_HORA_CORREO =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy, HH:mm", ES);

    /**
     * Correo transaccional con el código de verificación de 6 dígitos para "¿Olvidaste tu contraseña?".
     * Diseño propio (sobrio, sin botones de contacto) porque es un correo de seguridad para el personal.
     */
    public void enviarCodigoRecuperacion(String email, String nombre, String username, String codigo,
                                         LocalDateTime solicitado, LocalDateTime expira) {
        long minutos = java.time.Duration.between(solicitado, expira).toMinutes();
        String saludo = estaVacio(nombre) ? "Hola," : "Hola, " + nombre.trim() + ":";
        String fechaSolicitud = solicitado.format(FECHA_HORA_CORREO);
        String horaVence = expira.format(HORA);

        String texto = saludo + "\n\n"
                + "Recibimos una solicitud para restablecer la contraseña de tu cuenta \"" + username
                + "\" en el sistema de Veterinaria Pet Clínic.\n\n"
                + "Tu código de verificación es: " + codigo + "\n\n"
                + "Vence en " + minutos + " minutos (a las " + horaVence + ") y solo se puede usar una vez.\n\n"
                + "Si no solicitaste este cambio, ignora este mensaje: tu contraseña actual no se modificará.\n"
                + "Nunca compartas este código. El personal de Pet Clínic jamás te lo pedirá.\n\n"
                + "Veterinaria Pet Clínic - Mensaje automático, no respondas a este correo.";

        String html = plantillaCodigoSeguridad(saludo, username, codigo, fechaSolicitud, horaVence, minutos);
        enviarEmail(email, codigo + " es tu código de verificación - Pet Clínic", texto, html);
    }

    private String plantillaCodigoSeguridad(String saludo, String username, String codigo,
                                            String fechaSolicitud, String horaVence, long minutos) {
        final String verde = "#1D9E75";
        final String verdeOscuro = "#0F6E56";
        final String texto = "#111827";
        final String gris = "#6B7280";
        final String borde = "#E5E7EB";
        final String fuente = "font-family:\"Segoe UI\",Roboto,Helvetica,Arial,sans-serif;";
        // Código con un espacio fino entre dígitos para leerlo mejor (el texto copiado sigue siendo el código).
        String codigoVisible = esc(codigo);

        StringBuilder sb = new StringBuilder(7000);
        sb.append("<!DOCTYPE html><html lang='es'><head><meta charset='UTF-8'>")
          .append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
          .append("<meta name='color-scheme' content='light'><meta name='supported-color-schemes' content='light'>")
          .append("<title>Código de verificación</title></head>")
          .append("<body style='margin:0;padding:0;background:#F3F4F6;'>");

        // Vista previa en la bandeja de entrada
        sb.append("<div style='display:none;max-height:0;overflow:hidden;opacity:0;color:transparent;'>")
          .append("Tu código de verificación es ").append(codigoVisible)
          .append(". Vence en ").append(minutos).append(" minutos.</div>");

        sb.append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='background:#F3F4F6;padding:40px 12px;").append(fuente).append("'><tr><td align='center'>");

        // Tarjeta
        sb.append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='").append(fuente).append("max-width:560px;background:#FFFFFF;border:1px solid ").append(borde)
          .append(";border-radius:12px;overflow:hidden;'>");

        // Cabecera: barra de marca + logo
        sb.append("<tr><td style='height:4px;background:").append(verde).append(";font-size:0;line-height:0;'>&nbsp;</td></tr>")
          .append("<tr><td style='padding:28px 40px 20px;border-bottom:1px solid ").append(borde).append(";'>")
          .append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0'><tr>")
          .append("<td align='left' style='vertical-align:middle;'>")
          .append("<img src='cid:logoPetClinic' width='110' alt='Veterinaria Pet Clínic' ")
          .append("style='display:block;width:110px;max-width:110px;height:auto;border:0;'/></td>")
          .append("<td align='right' style='vertical-align:middle;color:").append(gris)
          .append(";font-size:12px;letter-spacing:0.08em;text-transform:uppercase;font-weight:600;'>")
          .append("Seguridad de la cuenta</td>")
          .append("</tr></table></td></tr>");

        // Cuerpo
        sb.append("<tr><td style='padding:32px 40px 8px;color:").append(texto).append(";font-size:15px;line-height:1.6;'>")
          .append("<h1 style='margin:0 0 18px;font-size:22px;line-height:1.3;font-weight:700;color:").append(texto).append(";'>")
          .append("Código de verificación</h1>")
          .append("<p style='margin:0 0 12px;'>").append(esc(saludo)).append("</p>")
          .append("<p style='margin:0 0 24px;color:#374151;'>Recibimos una solicitud para restablecer la contraseña ")
          .append("de tu cuenta del sistema <strong>Veterinaria Pet Clínic</strong>. ")
          .append("Ingresa el siguiente código en la pantalla de recuperación para continuar:</p>")
          .append("</td></tr>");

        // Código
        sb.append("<tr><td style='padding:0 40px;'>")
          .append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='background:#F0FAF6;border:1px solid #BFE6D6;border-radius:10px;'>")
          .append("<tr><td align='center' style='padding:26px 16px 10px;'>")
          .append("<span style=\"font-family:'SFMono-Regular',Consolas,'Liberation Mono',Menlo,monospace;")
          .append("font-size:38px;line-height:1;font-weight:700;letter-spacing:12px;color:").append(verdeOscuro)
          .append(";padding-left:12px;\">").append(codigoVisible).append("</span></td></tr>")
          .append("<tr><td align='center' style='padding:0 16px 22px;color:").append(gris).append(";font-size:13px;'>")
          .append("Válido por <strong style='color:").append(texto).append(";'>").append(minutos)
          .append(" minutos</strong> &middot; Un solo uso</td></tr>")
          .append("</table></td></tr>");

        // Detalle de la solicitud
        sb.append("<tr><td style='padding:24px 40px 4px;'>")
          .append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='font-size:13px;line-height:1.5;border-collapse:collapse;'>")
          .append(filaDetalleSeguridad("Cuenta", esc(username), gris, texto, borde, true))
          .append(filaDetalleSeguridad("Fecha de solicitud", esc(fechaSolicitud), gris, texto, borde, true))
          .append(filaDetalleSeguridad("El código vence a las", esc(horaVence), gris, texto, borde, false))
          .append("</table></td></tr>");

        // Aviso de seguridad
        sb.append("<tr><td style='padding:20px 40px 8px;'>")
          .append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='background:#FFFBEB;border-left:4px solid #F59E0B;border-radius:6px;'>")
          .append("<tr><td style='padding:14px 18px;color:#78350F;font-size:13px;line-height:1.6;'>")
          .append("<strong>¿No fuiste tú?</strong> Ignora este mensaje: tu contraseña actual no se modificará. ")
          .append("Nunca compartas este código; el personal de Pet Clínic jamás te lo pedirá por teléfono, chat ni correo.")
          .append("</td></tr></table></td></tr>");

        // Firma
        sb.append("<tr><td style='padding:24px 40px 32px;color:#374151;font-size:14px;line-height:1.6;'>")
          .append("Atentamente,<br/><strong style='color:").append(texto).append(";'>Equipo de Veterinaria Pet Clínic</strong>")
          .append("</td></tr>");

        // Pie
        sb.append("<tr><td style='background:#F9FAFB;border-top:1px solid ").append(borde)
          .append(";padding:20px 40px;color:#9CA3AF;font-size:12px;line-height:1.7;'>")
          .append("Este es un mensaje automático enviado por el sistema de gestión de Veterinaria Pet Clínic. ")
          .append("Por favor, no respondas a este correo.<br/>")
          .append("&copy; ").append(LocalDate.now().getYear()).append(" Veterinaria Pet Clínic. Todos los derechos reservados.")
          .append("</td></tr>");

        sb.append("</table></td></tr></table></body></html>");
        return sb.toString();
    }

    private static String filaDetalleSeguridad(String etiqueta, String valorEscapado, String gris, String texto,
                                               String borde, boolean conBorde) {
        String lineaInferior = conBorde ? "border-bottom:1px solid " + borde + ";" : "";
        return "<tr>"
                + "<td style='padding:10px 0;color:" + gris + ";" + lineaInferior + "'>" + etiqueta + "</td>"
                + "<td align='right' style='padding:10px 0;color:" + texto + ";font-weight:600;" + lineaInferior + "'>"
                + valorEscapado + "</td></tr>";
    }

    public void enviarInformeCliente(Cliente cliente, String mensaje) {
        String informe = String.format("""
                📋 INFORMACIÓN IMPORTANTE

                Estimado(a) %s,

                %s

                Atentamente,
                Veterinaria Pet Clinic""",
                cliente.getNombre(),
                mensaje);
        log.info("📧 Enviando informe a: {} / {}", cliente.getTelefono(), cliente.getEmail());
        log.info("📝 Mensaje:\n{}", informe);

        String html = plantillaCorreo(TEMA_INFORME,
                "Informe veterinario",
                "Hola " + nombreCliente(cliente) + ",",
                null,
                "<div style='background:#f8fafc;border:1px solid #e2e8f0;border-radius:14px;padding:18px 20px;margin:0 0 20px;'>"
                        + textoAHtml(mensaje) + "</div>",
                null);

        enviarEmail(cliente.getEmail(), "Informe Veterinario", informe, html);
    }

    public void enviarConfirmacionPago(Cliente cliente, Double monto, String metodoPago) {
        enviarConfirmacionPago(cliente, monto, metodoPago, true);
    }

    /**
     * Notifica el pago en la campanita y, si {@code enviarCorreo} es true, envía además
     * el correo de confirmación (sin PDF). Se usa false cuando ya se envió el comprobante con PDF,
     * para que el cliente no reciba dos correos por el mismo pago.
     */
    public void enviarConfirmacionPago(Cliente cliente, Double monto, String metodoPago, boolean enviarCorreo) {
        String nombreCliente = nombreCliente(cliente);
        String metodo = (metodoPago != null && !metodoPago.trim().isEmpty()) ? metodoPago.trim() : "No especificado";
        double montoSafe = Objects.requireNonNullElse(monto, 0.0);

        String mensaje = String.format("""
                Estimado(a) %s,

                Le informamos que hemos registrado su pago en Pet Clinic.

                Detalle del pago
                -----------------
                Monto: S/ %.2f
                Método de pago: %s

                Si tiene alguna consulta, por favor contáctenos.

                Atentamente,
                Veterinaria Pet Clinic
                """,
                nombreCliente,
                montoSafe,
                metodo);
        log.info("📧 Confirmación de pago para: {}", cliente.getTelefono());
        log.info("📝 Mensaje:\n{}", mensaje);

        String html = plantillaCorreo(TEMA_PAGO,
                "¡Gracias por tu pago!",
                "Hola " + nombreCliente + ",",
                "Hemos registrado tu pago en Pet Clínic correctamente.",
                montoDestacado(TEMA_PAGO, "Monto pagado", montoSafe)
                        + tablaDetalle(List.of(
                                new Fila("💳", "Método de pago", metodo),
                                new Fila("📅", "Fecha", fechaLarga(LocalDateTime.now())),
                                new Fila("✅", "Estado", "Pagado"))),
                null);

        if (enviarCorreo) {
            enviarEmail(cliente.getEmail(), "Confirmación de Pago", mensaje, html);
        }
        addUINotification("success", "Pago registrado para " + cliente.getNombre() + ": S/ " + String.format("%.2f", montoSafe));
    }

    // ===================== Envío =====================

    // Spring marca los parámetros de MimeMessageHelper como @NonNull; los valores ya se validan antes.
    @SuppressWarnings("null")
    private void enviarEmail(String email, String asunto, String textoPlano, String html) {
        if (email == null || email.trim().isEmpty()) {
            log.warn("⚠️ Cliente sin email registrado");
            return;
        }
        if (mailSender == null) {
            log.warn("⚠️ Servicio de correo no configurado");
            return;
        }

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setTo(email);
            helper.setSubject(asunto);
            // Texto plano como alternativa para clientes de correo sin HTML
            helper.setText(textoPlano == null ? "" : textoPlano, html);
            adjuntarLogo(helper);

            mailSender.send(mimeMessage);
            log.info("✅ Correo enviado a: {}", email);
        } catch (jakarta.mail.MessagingException | RuntimeException e) {
            log.error("❌ Error al enviar correo a {}: {}", email, e.getMessage());
        }
    }

    public boolean enviarEmailConAdjunto(String email, String asunto, String mensaje, byte[] adjunto, String nombreArchivo) {
        String html = plantillaCorreo(TEMA_ADJUNTO,
                asunto,
                null,
                null,
                "<div style='margin:0 0 20px;'>" + textoAHtml(mensaje) + "</div>"
                        + archivoAdjunto(TEMA_ADJUNTO, nombreArchivo),
                null);
        return enviarConAdjunto(email, asunto, mensaje, html, adjunto, nombreArchivo);
    }

    /** Envía un correo HTML con un PDF adjunto. Devuelve true si el servidor SMTP lo aceptó. */
    // Spring marca los parámetros de MimeMessageHelper como @NonNull; los valores ya se validan antes.
    @SuppressWarnings("null")
    private boolean enviarConAdjunto(String email, String asunto, String textoPlano, String html,
                                     byte[] adjunto, String nombreArchivo) {
        if (email == null || email.trim().isEmpty() || mailSender == null) {
            log.warn("⚠️ No se pudo enviar el correo con adjunto. Email: {}, MailSender configurado: {}",
                    email, (mailSender != null));
            return false;
        }
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setTo(email);
            helper.setSubject(asunto);
            helper.setText(textoPlano == null ? "" : textoPlano, html);
            adjuntarLogo(helper);
            helper.addAttachment(nombreArchivo, new ByteArrayResource(adjunto));

            mailSender.send(mimeMessage);
            log.info("✅ Correo con PDF enviado a: {}", email);
            return true;
        } catch (jakarta.mail.MessagingException | RuntimeException e) {
            log.error("❌ Error al enviar correo con adjunto a {}: {}", email, e.getMessage());
            return false;
        }
    }

    /**
     * Envía al cliente el comprobante PDF de un pago registrado en recepción.
     * @return true si el correo se entregó al servidor SMTP.
     */
    public boolean enviarComprobantePago(Pago pago, byte[] pdf, String nombreArchivo) {
        Cliente cliente = pago.getCliente();
        if (cliente == null || estaVacio(cliente.getEmail())) {
            log.warn("⚠️ No se puede enviar comprobante de pago: el cliente no tiene email.");
            return false;
        }
        String nombre = nombreCliente(cliente);
        // Solo para mostrar en el correo; el importe contable es BigDecimal
        double monto = pago.getMonto() != null ? pago.getMonto().doubleValue() : 0.0;
        String metodo = !estaVacio(pago.getMetodoPago()) ? pago.getMetodoPago().trim() : "No especificado";
        if (!estaVacio(pago.getTarjetaUltimos4())) {
            metodo += " · " + (estaVacio(pago.getTarjetaMarca()) ? "Tarjeta" : pago.getTarjetaMarca()) + " **** " + pago.getTarjetaUltimos4();
        }
        LocalDateTime fecha = pago.getFechaPago() != null ? pago.getFechaPago() : LocalDateTime.now();

        String mascota = null;
        try {
            if (pago.getCita() != null && pago.getCita().getMascota() != null) {
                mascota = pago.getCita().getMascota().getNombre();
            }
        } catch (RuntimeException e) {
            log.debug("No se pudo leer la mascota del pago: {}", e.getMessage());
        }

        String texto = String.format(Locale.US, """
                Estimado(a) %s,

                Le informamos que hemos registrado su pago exitosamente.

                DETALLE DEL PAGO
                --------------------------
                N° Comprobante: %s
                Monto: S/ %.2f
                Método de pago: %s
                Estado: PAGADO

                Adjuntamos su comprobante de pago en formato PDF.

                Gracias por confiar en Veterinaria Pet Clinic.

                Atentamente,
                Veterinaria Pet Clinic
                """, nombre, pago.getComprobante() != null ? pago.getComprobante() : "---", monto, metodo);

        List<Fila> filas = new ArrayList<>();
        filas.add(new Fila("🧾", "N° de comprobante", pago.getComprobante()));
        filas.add(new Fila("💳", "Método de pago", metodo));
        filas.add(new Fila("📅", "Fecha", fechaLarga(fecha) + " · " + hora(fecha)));
        filas.add(new Fila("🐾", "Paciente", mascota));
        filas.add(new Fila("🔖", "N° de operación", pago.getReferenciaOperacion()));
        filas.add(new Fila("✅", "Estado", "Pagado"));

        String html = plantillaCorreo(TEMA_PAGO,
                "¡Gracias por tu pago!",
                "Hola " + nombre + ",",
                "Hemos registrado tu pago en Pet Clínic. Te adjuntamos el comprobante en PDF.",
                montoDestacado(TEMA_PAGO, "Monto pagado", monto)
                        + tablaDetalle(filas)
                        + archivoAdjunto(TEMA_PAGO, nombreArchivo),
                null);

        return enviarConAdjunto(cliente.getEmail(), "Confirmación de Pago - Pet Clinic", texto, html, pdf, nombreArchivo);
    }

    /**
     * Envía el comprobante de una venta al correo del cliente.
     * @return true si el correo realmente se entregó al servidor SMTP, false si falló
     *         (sin email registrado, correo no configurado, o error al enviar).
     */
    public boolean enviarVentaConComprobante(Venta venta, byte[] pdf) {
        if (venta.getCliente() == null || venta.getCliente().getEmail() == null || venta.getCliente().getEmail().isBlank()) {
            log.warn("⚠️ No se puede enviar comprobante: El cliente no tiene un email registrado.");
            addUINotification("warning", "Venta registrada, pero el cliente no tiene email para el comprobante.");
            return false;
        }

        String nombreCliente = venta.getCliente().getNombre();
        String emailCliente = venta.getCliente().getEmail();
        String asunto = "Su comprobante de compra - Pet Clinic";
        String mensaje = String.format("""
                Estimado(a) %s,

                Adjunto encontrará el comprobante de pago por su compra de medicamentos realizada hoy.
                Total pagado: S/ %.2f

                ¡Gracias por confiar en Pet Clinic!
                """, nombreCliente, venta.getTotal());

        String nombreArchivo = "Comprobante_PetClinic_" + venta.getId() + ".pdf";

        double total = venta.getTotal() != null ? venta.getTotal().doubleValue() : 0.0;
        LocalDateTime fecha = venta.getFecha() != null ? venta.getFecha() : LocalDateTime.now();
        String html = plantillaCorreo(TEMA_COMPRA,
                "¡Gracias por tu compra!",
                "Hola " + nombreCliente(venta.getCliente()) + ",",
                "Tu compra en Pet Clínic se registró correctamente. Te adjuntamos el comprobante en PDF.",
                montoDestacado(TEMA_COMPRA, "Total pagado", total)
                        + tablaProductos(venta)
                        + tablaDetalle(List.of(
                                new Fila("🧾", "N° de venta", venta.getId() != null ? "#" + venta.getId() : null),
                                new Fila("📅", "Fecha", fechaLarga(fecha) + " · " + hora(fecha)),
                                new Fila("💳", "Método de pago", venta.getMetodoPago()),
                                new Fila("🔖", "N° de operación", venta.getCodigoOperacion())))
                        + archivoAdjunto(TEMA_COMPRA, nombreArchivo),
                nota(TEMA_COMPRA, "💊", "Sigue las indicaciones del veterinario y consulta con nosotros cualquier duda sobre los productos."));

        boolean enviado = enviarConAdjunto(emailCliente, asunto, mensaje, html, pdf, nombreArchivo);

        if (enviado) {
            addUINotification("success", "Comprobante enviado y entregado al correo de " + nombreCliente + " (" + emailCliente + ")");
        } else {
            addUINotification("error", "No se pudo enviar el comprobante al correo de " + nombreCliente + ". Verifica la configuración de correo e inténtalo nuevamente.");
        }
        return enviado;
    }

    @Scheduled(cron = "0 0 8 * * ?")
    @Transactional
    public void programarRecordatoriosManana() {
        LocalDate manana = LocalDate.now().plusDays(1);
        log.info("⏳ Enviando recordatorios para citas de mañana ({})...", manana);

        List<Cita> citasManana = citaRepository.findCitasPendientesParaRecordatorio(manana);

        if (citasManana.isEmpty()) {
            log.info("✅ No hay citas para recordar mañana.");
            return;
        }

        int exitosos = 0;
        for (Cita cita : citasManana) {
            try {
                enviarRecordatorioCita(cita);
                cita.setRecordatorioEnviado(true);
                citaRepository.save(cita);
                exitosos++;
            } catch (Exception e) {
                log.error("❌ Error en recordatorio cita {}: {}", cita.getId(), e.getMessage());
            }
        }
        log.info("✅ Recordatorios enviados: {}/{}", exitosos, citasManana.size());
    }

    public List<UINotification> getAndClearUINotifications() {
        List<UINotification> currentNotifications = new ArrayList<>(uiNotifications);
        uiNotifications.clear();
        return currentNotifications;
    }

    public void enviarNotificacionUI(String type, String message) {
        addUINotification(type, message);
    }

    public void enviarNotificacionNuevaReceta(String pacienteNombre, String veterinarioNombre, Long recetaId) {
        String mensaje = "📋 Nueva receta #" + recetaId + " creada para " + pacienteNombre + " por " + veterinarioNombre;
        addUINotification("info", mensaje);
        log.info("📋 Notificación de nueva receta: {}", mensaje);
    }

    // ===================== Plantilla HTML =====================

    /**
     * Plantilla común de todos los correos: tarjeta blanca centrada con barra de color,
     * logo, etiqueta del tipo de aviso, título, contenido, botones de contacto y pie.
     * Usa tablas y estilos en línea para verse bien en Gmail, Outlook y móviles.
     */
    private String plantillaCorreo(Tema t, String titulo, String saludo, String introHtml,
                                   String contenidoHtml, String notaHtml) {
        StringBuilder sb = new StringBuilder(6000);
        sb.append("<!DOCTYPE html><html lang='es'><head><meta charset='UTF-8'>")
          .append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
          .append("<title>").append(esc(titulo)).append("</title></head>")
          .append("<body style='margin:0;padding:0;background:#eef2f6;'>");

        // Texto de vista previa (lo que Gmail muestra junto al asunto)
        sb.append("<div style='display:none;max-height:0;overflow:hidden;opacity:0;color:transparent;'>")
          .append(esc(t.etiqueta() + " · " + titulo)).append("</div>");

        sb.append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='background:#eef2f6;padding:32px 12px;font-family:\"Segoe UI\",Roboto,Helvetica,Arial,sans-serif;'>")
          .append("<tr><td align='center'>")
          .append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='max-width:600px;background:#ffffff;border-radius:20px;overflow:hidden;")
          .append("box-shadow:0 10px 30px rgba(15,23,42,0.08);border:1px solid #e2e8f0;'>");

        // Barra de color superior
        sb.append("<tr><td style='height:6px;background:").append(t.color())
          .append(";font-size:0;line-height:0;'>&nbsp;</td></tr>");

        // Logo
        sb.append("<tr><td align='center' style='padding:28px 24px 4px;'>")
          .append("<img src='cid:logoPetClinic' width='130' alt='Pet Clínic' ")
          .append("style='display:block;width:130px;max-width:130px;height:auto;border:0;'/></td></tr>");

        // Etiqueta + título
        sb.append("<tr><td align='center' style='padding:14px 32px 4px;'>")
          .append("<span style='display:inline-block;padding:7px 16px;border-radius:999px;background:")
          .append(t.suave()).append(";color:").append(t.color())
          .append(";font-size:12px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;'>")
          .append(t.icono()).append("&nbsp; ").append(esc(t.etiqueta())).append("</span>")
          .append("<h1 style='margin:16px 0 0;font-size:24px;line-height:1.3;color:#0f172a;font-weight:800;'>")
          .append(esc(titulo)).append("</h1></td></tr>");

        // Cuerpo
        sb.append("<tr><td style='padding:22px 32px 6px;color:#334155;font-size:15px;line-height:1.6;'>");
        if (!estaVacio(saludo)) {
            sb.append("<p style='margin:0 0 6px;font-size:16px;font-weight:700;color:#0f172a;'>")
              .append(esc(saludo)).append("</p>");
        }
        if (!estaVacio(introHtml)) {
            sb.append("<p style='margin:0 0 20px;'>").append(introHtml).append("</p>");
        }
        if (!estaVacio(contenidoHtml)) {
            sb.append(contenidoHtml);
        }
        if (!estaVacio(notaHtml)) {
            sb.append(notaHtml);
        }
        sb.append("</td></tr>");

        // Contacto
        sb.append(botonesContacto(t));

        // Despedida
        sb.append("<tr><td style='padding:4px 32px 28px;color:#475569;font-size:14px;line-height:1.6;'>")
          .append("Con cariño,<br/><strong style='color:#0f172a;'>El equipo de Pet Clínic</strong> 🐾</td></tr>");

        // Pie
        sb.append("<tr><td align='center' style='background:#f8fafc;border-top:1px solid #e2e8f0;")
          .append("padding:20px 32px;color:#94a3b8;font-size:12px;line-height:1.7;'>")
          .append("<strong style='color:#475569;'>Veterinaria Pet Clínic</strong> · Centro Veterinario<br/>")
          .append("Este correo se envió automáticamente. Si tienes alguna consulta, puedes responderlo.<br/>")
          .append("© ").append(LocalDate.now().getYear()).append(" Pet Clínic. Todos los derechos reservados.")
          .append("</td></tr>");

        sb.append("</table></td></tr></table></body></html>");
        return sb.toString();
    }

    /** Tarjeta con filas ícono + etiqueta + valor. Las filas sin valor se omiten. */
    private String tablaDetalle(List<Fila> filas) {
        List<Fila> visibles = filas.stream().filter(f -> !estaVacio(f.valor())).toList();
        if (visibles.isEmpty()) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='background:#f8fafc;border:1px solid #e2e8f0;border-radius:14px;")
          .append("border-collapse:separate;margin:0 0 20px;'>");
        for (int i = 0; i < visibles.size(); i++) {
            Fila f = visibles.get(i);
            String borde = i < visibles.size() - 1 ? "border-bottom:1px solid #e2e8f0;" : "";
            sb.append("<tr><td style='padding:12px 16px;").append(borde).append("'>")
              .append("<table role='presentation' cellpadding='0' cellspacing='0' border='0'><tr>")
              .append("<td width='38' valign='middle'><div style='width:38px;height:38px;border-radius:10px;")
              .append("background:#ffffff;border:1px solid #e2e8f0;text-align:center;line-height:38px;font-size:18px;'>")
              .append(f.icono()).append("</div></td>")
              .append("<td valign='middle' style='padding-left:14px;'>")
              .append("<div style='font-size:11px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;color:#64748b;'>")
              .append(esc(f.etiqueta())).append("</div>")
              .append("<div style='font-size:15px;font-weight:600;color:#0f172a;'>")
              .append(esc(f.valor())).append("</div></td>")
              .append("</tr></table></td></tr>");
        }
        sb.append("</table>");
        return sb.toString();
    }

    /** Lista de productos de una venta con subtotal, descuento, IGV y total. */
    private String tablaProductos(Venta venta) {
        List<DetalleVenta> detalles;
        try {
            detalles = venta.getDetalles() != null ? new ArrayList<>(venta.getDetalles()) : List.of();
        } catch (RuntimeException e) {
            // Detalles no cargados (fuera de transacción): se omite la tabla
            log.debug("No se pudieron leer los detalles de la venta: {}", e.getMessage());
            return "";
        }
        if (detalles.isEmpty()) return "";

        String celda = "padding:10px 14px;border-bottom:1px solid #e2e8f0;font-size:14px;";
        StringBuilder sb = new StringBuilder();
        sb.append("<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' ")
          .append("style='border:1px solid #e2e8f0;border-radius:14px;border-collapse:separate;margin:0 0 20px;overflow:hidden;'>")
          .append("<tr style='background:#f8fafc;'>")
          .append("<td style='").append(celda).append("font-size:11px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;color:#64748b;'>Producto</td>")
          .append("<td align='center' style='").append(celda).append("font-size:11px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;color:#64748b;'>Cant.</td>")
          .append("<td align='right' style='").append(celda).append("font-size:11px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;color:#64748b;'>Importe</td></tr>");
        for (DetalleVenta d : detalles) {
            String nombre = d.getProducto() != null ? d.getProducto().getNombre()
                    : d.getMedicamento() != null ? d.getMedicamento().getNombre() : "Producto";
            int cantidad = Objects.requireNonNullElse(d.getCantidad(), 1);
            double importe = d.getSubtotal() != null ? d.getSubtotal().doubleValue()
                    : (d.getPrecioUnitario() != null ? d.getPrecioUnitario().doubleValue() * cantidad : 0.0);
            sb.append("<tr><td style='").append(celda).append("color:#0f172a;font-weight:600;'>").append(esc(nombre)).append("</td>")
              .append("<td align='center' style='").append(celda).append("color:#475569;'>")
              .append(cantidad).append("</td>")
              .append("<td align='right' style='").append(celda).append("color:#0f172a;'>S/ ")
              .append(String.format(Locale.US, "%.2f", importe)).append("</td></tr>");
        }
        // Precios con IGV incluido: importe - descuento = total; op. gravada + IGV = total
        if (venta.getDescuentoAplicado() != null && venta.getDescuentoAplicado().signum() > 0) {
            sb.append(filaTotal("Importe", venta.getImporteBruto(), false));
            sb.append(filaTotal("Descuento", venta.getDescuentoAplicado().negate(), false));
        }
        sb.append(filaTotal("Op. gravada", venta.getSubtotal(), false));
        if (venta.getIgv() != null && venta.getIgv().signum() > 0) {
            sb.append(filaTotal("IGV (18%)", venta.getIgv(), false));
        }
        sb.append(filaTotal("Total", venta.getTotal(), true));
        sb.append("</table>");
        return sb.toString();
    }

    private String filaTotal(String etiqueta, java.math.BigDecimal valor, boolean fuerte) {
        if (valor == null) return "";
        String estilo = fuerte
                ? "padding:12px 14px;font-size:15px;font-weight:800;color:#0f172a;background:#f8fafc;"
                : "padding:6px 14px;font-size:13px;color:#64748b;";
        return "<tr><td colspan='2' align='right' style='" + estilo + "'>" + esc(etiqueta) + "</td>"
                + "<td align='right' style='" + estilo + "'>S/ " + String.format(Locale.US, "%.2f", valor.doubleValue()) + "</td></tr>";
    }

    /** Recuadro destacado con borde de color para consejos o avisos. */
    private String nota(Tema t, String icono, String html) {
        return "<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' style='margin:0 0 20px;'>"
                + "<tr><td style='background:" + t.suave() + ";border-left:4px solid " + t.color()
                + ";border-radius:10px;padding:14px 16px;font-size:14px;line-height:1.6;color:#334155;'>"
                + icono + "&nbsp; " + html + "</td></tr></table>";
    }

    /** Bloque "Antes → Ahora" para la reprogramación. */
    private String comparacionHorario(Tema t, LocalDateTime antes, LocalDateTime ahora) {
        String etiqueta = "font-size:11px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;margin-bottom:6px;";
        return "<table role='presentation' width='100%' cellpadding='0' cellspacing='0' border='0' style='margin:0 0 16px;'><tr>"
                + "<td width='45%' valign='top' style='background:#f8fafc;border:1px solid #e2e8f0;border-radius:14px;padding:16px;'>"
                + "<div style='" + etiqueta + "color:#94a3b8;'>Antes</div>"
                + "<div style='font-size:15px;font-weight:600;color:#94a3b8;text-decoration:line-through;'>"
                + esc(antes != null ? fechaLarga(antes) : "---") + "</div>"
                + "<div style='font-size:20px;font-weight:800;color:#94a3b8;text-decoration:line-through;margin-top:4px;'>"
                + esc(antes != null ? hora(antes) : "") + "</div></td>"
                + "<td width='10%' align='center' valign='middle' style='font-size:24px;font-weight:700;color:" + t.color() + ";'>&#8594;</td>"
                + "<td width='45%' valign='top' style='background:" + t.suave() + ";border:2px solid " + t.color()
                + ";border-radius:14px;padding:16px;'>"
                + "<div style='" + etiqueta + "color:" + t.color() + ";'>Ahora</div>"
                + "<div style='font-size:15px;font-weight:700;color:#0f172a;'>"
                + esc(ahora != null ? fechaLarga(ahora) : "---") + "</div>"
                + "<div style='font-size:20px;font-weight:800;color:" + t.color() + ";margin-top:4px;'>"
                + esc(ahora != null ? hora(ahora) : "") + "</div></td>"
                + "</tr></table>";
    }

    /** Monto grande y centrado (confirmación de pago). */
    private String montoDestacado(Tema t, String etiqueta, double monto) {
        return "<div style='text-align:center;background:" + t.suave() + ";border-radius:16px;padding:20px;margin:0 0 20px;'>"
                + "<div style='font-size:12px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;color:" + t.color() + ";'>"
                + esc(etiqueta) + "</div>"
                + "<div style='font-size:34px;font-weight:800;color:#0f172a;margin-top:4px;'>S/ "
                + String.format(Locale.US, "%.2f", monto) + "</div></div>";
    }

    /** Ficha del archivo adjunto (PDF). */
    private String archivoAdjunto(Tema t, String nombreArchivo) {
        return "<table role='presentation' cellpadding='0' cellspacing='0' border='0' style='margin:0 0 20px;'><tr>"
                + "<td style='background:#f8fafc;border:1px solid #e2e8f0;border-radius:12px;padding:12px 16px;'>"
                + "<span style='display:inline-block;background:" + t.suave() + ";color:" + t.color()
                + ";border-radius:8px;padding:4px 8px;font-size:12px;font-weight:800;margin-right:10px;'>PDF</span>"
                + "<span style='font-size:14px;font-weight:600;color:#0f172a;'>" + esc(nombreArchivo) + "</span>"
                + "</td></tr></table>";
    }

    /** Botones "Llamar" y "WhatsApp" con el teléfono de la clínica. */
    private String botonesContacto(Tema t) {
        String telefono = appProperties.getCancellationPhone();
        if (estaVacio(telefono)) return "";
        String digitos = telefono.replaceAll("[^0-9]", "");
        String boton = "display:inline-block;padding:11px 20px;border-radius:10px;font-size:14px;font-weight:700;text-decoration:none;margin:4px;";
        return "<tr><td align='center' style='padding:4px 32px 22px;'>"
                + "<div style='font-size:13px;color:#64748b;margin-bottom:8px;'>¿Necesitas ayuda? Estamos para atenderte</div>"
                + "<a href='tel:+" + digitos + "' style='" + boton + "background:" + t.color() + ";color:#ffffff;'>📞 "
                + esc(telefono) + "</a>"
                + "<a href='https://wa.me/" + digitos + "' style='" + boton
                + "background:#ffffff;color:#16a34a;border:1px solid #bbf7d0;'>💬 WhatsApp</a>"
                + "</td></tr>";
    }

    private void adjuntarLogo(MimeMessageHelper helper) throws jakarta.mail.MessagingException {
        byte[] logo = cargarLogo();
        if (logo != null) {
            helper.addInline("logoPetClinic", new ByteArrayResource(logo), "image/png");
        }
    }

    private synchronized byte[] cargarLogo() {
        if (logoCache == null) {
            try (java.io.InputStream is = getClass().getClassLoader()
                    .getResourceAsStream("static/Imagen/Iconos/logo.png")) {
                if (is == null) {
                    log.warn("No se encontró el logo para el correo (static/Imagen/Iconos/logo.png)");
                    return null;
                }
                logoCache = is.readAllBytes();
            } catch (java.io.IOException e) {
                log.warn("No se pudo leer el logo del correo: {}", e.getMessage());
                return null;
            }
        }
        return logoCache;
    }

    // ===================== Utilidades =====================

    private static String nombreCliente(Cliente cliente) {
        return cliente != null && !estaVacio(cliente.getNombre()) ? cliente.getNombre().trim() : "Cliente";
    }

    /** "Miércoles 9 de diciembre de 2026". */
    private static String fechaLarga(LocalDateTime fecha) {
        if (fecha == null) return "---";
        String texto = fecha.format(FECHA_LARGA);
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    private static String hora(LocalDateTime fecha) {
        return fecha == null ? "---" : fecha.format(HORA) + " h";
    }

    private static boolean estaVacio(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** Escapa texto para insertarlo de forma segura en HTML. */
    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /** Convierte texto plano (con saltos de línea) en HTML seguro. */
    private static String textoAHtml(String s) {
        if (s == null) return "";
        return esc(s.strip()).replace("\r\n", "\n").replace("\r", "\n").replace("\n", "<br/>");
    }
}
