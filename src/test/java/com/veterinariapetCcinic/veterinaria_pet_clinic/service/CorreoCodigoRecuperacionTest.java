package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.veterinariapetCcinic.veterinaria_pet_clinic.config.AppProperties;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CitaRepository;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;

/** Arma el correo real del código de recuperación y revisa su contenido. */
class CorreoCodigoRecuperacionTest {

    @Test
    void elCorreoLlevaElCodigoLosDatosYElAvisoDeSeguridad() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());
        NotificacionService servicio = new NotificacionService(mailSender, mock(CitaRepository.class),
                new AppProperties(), mock(SimpMessagingTemplate.class));

        LocalDateTime solicitado = LocalDateTime.of(2026, 12, 10, 16, 40);
        servicio.enviarCodigoRecuperacion("ana@example.com", "Ana <Pérez>", "ana_recep", "482913",
                solicitado, solicitado.plusMinutes(10));

        ArgumentCaptor<MimeMessage> enviado = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(enviado.capture());
        MimeMessage mensaje = enviado.getValue();
        mensaje.saveChanges();

        assertEquals("482913 es tu código de verificación - Pet Clínic", mensaje.getSubject());
        String html = buscar(mensaje, "text/html");
        String texto = buscar(mensaje, "text/plain");

        assertTrue(html.contains(">482913<"), "el código se ve en el HTML");
        assertTrue(html.contains("ana_recep"));
        assertTrue(html.contains("10 minutos"));
        assertTrue(html.contains("16:50"), "hora de vencimiento");
        assertTrue(html.contains("Ana &lt;Pérez&gt;"), "el nombre se escapa");
        assertTrue(html.contains("cid:logoPetClinic"));
        assertTrue(texto.contains("Tu código de verificación es: 482913"));

        // Vista previa para revisar el diseño en el navegador: target/correo-codigo-recuperacion.html
        Files.writeString(Path.of("target", "correo-codigo-recuperacion.html"),
                html.replace("cid:logoPetClinic", "../src/main/resources/static/Imagen/Iconos/logo.png"),
                StandardCharsets.UTF_8);
    }

    private static String buscar(Part parte, String tipo) throws Exception {
        if (parte.isMimeType(tipo)) {
            return parte.getContent().toString();
        }
        if (parte.isMimeType("multipart/*")) {
            Multipart mp = (Multipart) parte.getContent();
            for (int i = 0; i < mp.getCount(); i++) {
                BodyPart bp = mp.getBodyPart(i);
                String r = buscar(bp, tipo);
                if (r != null) return r;
            }
        }
        return null;
    }
}
