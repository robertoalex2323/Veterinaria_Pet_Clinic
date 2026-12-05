package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.AlertaCritica;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Consulta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.SignosVitales;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.VacunaAplicada;

/**
 * PDF clínico del panel veterinario (/veterinaria/reportes/pdf): reporte de consulta,
 * plan de tratamiento o reporte clínico completo.
 */
@Service
public class ReporteClinicoPdfService {

    private static final Logger log = LoggerFactory.getLogger(ReporteClinicoPdfService.class);

    // Paleta de la clínica
    private static final Color VERDE = new Color(15, 110, 86);
    private static final Color VERDE_MEDIO = new Color(29, 158, 117);
    private static final Color VERDE_CLARO = new Color(225, 245, 238);
    private static final Color GRIS_FONDO = new Color(247, 248, 251);
    private static final Color GRIS_BORDE = new Color(226, 230, 236);
    private static final Color GRIS_TEXTO = new Color(107, 114, 128);
    private static final Color TEXTO = new Color(17, 24, 39);
    private static final Color ROJO = new Color(220, 38, 38);
    private static final Color ROJO_CLARO = new Color(254, 226, 226);
    private static final Color AMBAR = new Color(183, 121, 31);
    private static final Color AMBAR_CLARO = new Color(255, 244, 214);

    private static final Font F_CLINICA = font(FontFactory.HELVETICA_BOLD, 16, VERDE);
    private static final Font F_CLINICA_SUB = font(FontFactory.HELVETICA, 8.5f, GRIS_TEXTO);
    private static final Font F_TITULO_BANDA = font(FontFactory.HELVETICA_BOLD, 13, Color.WHITE);
    private static final Font F_BANDA_SUB = font(FontFactory.HELVETICA, 8.5f, Color.WHITE);
    private static final Font F_SECCION = font(FontFactory.HELVETICA_BOLD, 11, VERDE);
    private static final Font F_LABEL = font(FontFactory.HELVETICA, 7.5f, GRIS_TEXTO);
    private static final Font F_VALOR = font(FontFactory.HELVETICA_BOLD, 9.5f, TEXTO);
    private static final Font F_NORMAL = font(FontFactory.HELVETICA, 9.5f, TEXTO);
    private static final Font F_NORMAL_GRIS = font(FontFactory.HELVETICA_OBLIQUE, 9, GRIS_TEXTO);
    private static final Font F_BOLD = font(FontFactory.HELVETICA_BOLD, 9.5f, TEXTO);
    private static final Font F_TABLA_HEAD = font(FontFactory.HELVETICA_BOLD, 8, Color.WHITE);
    private static final Font F_TABLA = font(FontFactory.HELVETICA, 8.5f, TEXTO);
    private static final Font F_CARD_HEAD = font(FontFactory.HELVETICA_BOLD, 9.5f, VERDE);
    private static final Font F_PIE = font(FontFactory.HELVETICA, 7.5f, GRIS_TEXTO);
    private static final Font F_ALERTA = font(FontFactory.HELVETICA_BOLD, 9, ROJO);

    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static Font font(String nombre, float tamano, Color color) {
        Font f = FontFactory.getFont(nombre, "Cp1252", false, tamano);
        f.setColor(color);
        return f;
    }

    public byte[] generar(Mascota mascota, String tipo, List<Consulta> consultas, List<SignosVitales> signos,
                          List<AlertaCritica> alertas, List<VacunaAplicada> vacunas, String generadoPor) {
        consultas = consultas != null ? consultas : List.of();
        signos = signos != null ? signos : List.of();
        alertas = alertas != null ? alertas : List.of();
        vacunas = vacunas != null ? vacunas : List.of();

        String titulo = switch (tipo) {
            case "tratamiento" -> "Plan de Tratamiento";
            case "completo" -> "Reporte Clínico Completo";
            default -> "Reporte de Consulta";
        };

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 36, 50);
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        writer.setPageEvent(new PiePagina(titulo + " · " + texto(mascota.getNombre())));
        doc.addTitle(titulo + " - " + texto(mascota.getNombre()));
        doc.addAuthor("Veterinaria Pet Clinic");
        doc.open();

        encabezado(doc);
        banda(doc, titulo, mascota);
        fichaPaciente(doc, writer, mascota, signos.isEmpty() ? null : signos.get(0));

        if (!alertas.isEmpty()) {
            alertasActivas(doc, writer, alertas);
        }

        if ("consulta".equals(tipo) || "completo".equals(tipo)) {
            seccion(doc, writer, "Consultas registradas", plural(consultas.size(), "consulta", "consultas"));
            if (consultas.isEmpty()) {
                vacio(doc, "El paciente aún no tiene consultas registradas. Las consultas se generan al iniciar un triaje desde Pacientes.");
            } else {
                for (Consulta c : consultas) {
                    tarjetaConsulta(doc, c);
                }
            }
        }

        if ("tratamiento".equals(tipo) || "completo".equals(tipo)) {
            seccion(doc, writer, "Plan de tratamiento e indicaciones", null);
            Consulta ultima = consultas.stream()
                    .filter(c -> c.getFechaConsulta() != null)
                    .max(Comparator.comparing(Consulta::getFechaConsulta))
                    .orElse(consultas.isEmpty() ? null : consultas.get(0));
            if (ultima == null || ultima.getObservaciones() == null || ultima.getObservaciones().isBlank()) {
                vacio(doc, "No hay plan de tratamiento ni indicaciones registradas para este paciente.");
            } else {
                PdfPTable card = tarjeta();
                PdfPCell celda = celdaTarjeta();
                Paragraph p = new Paragraph("Según consulta del "
                        + (ultima.getFechaConsulta() != null ? ultima.getFechaConsulta().format(FECHA_HORA) : "-"), F_NORMAL_GRIS);
                p.setSpacingAfter(4);
                celda.addElement(p);
                bloquesObservacion(celda, ultima.getObservaciones());
                card.addCell(celda);
                doc.add(card);
            }
        }

        if ("completo".equals(tipo)) {
            seccion(doc, writer, "Evolución de signos vitales", signos.isEmpty() ? null : plural(signos.size(), "registro", "registros"));
            if (signos.isEmpty()) {
                vacio(doc, "No hay signos vitales registrados.");
            } else {
                tablaSignos(doc, signos);
            }

            seccion(doc, writer, "Carnet de vacunas", vacunas.isEmpty() ? null : plural(vacunas.size(), "aplicada", "aplicadas"));
            if (vacunas.isEmpty()) {
                vacio(doc, "No hay vacunas registradas para este paciente.");
            } else {
                tablaVacunas(doc, vacunas);
            }
        }

        firma(doc, generadoPor);
        doc.close();
        return out.toByteArray();
    }

    // ===================== BLOQUES =====================

    private void encabezado(Document doc) {
        PdfPTable t = new PdfPTable(new float[] { 1f, 4.2f });
        t.setWidthPercentage(100);

        PdfPCell logoCell = sinBorde();
        Image logo = logo();
        if (logo != null) {
            logo.scaleToFit(62, 62);
            logoCell.addElement(logo);
        }
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        t.addCell(logoCell);

        PdfPCell info = sinBorde();
        info.setVerticalAlignment(Element.ALIGN_MIDDLE);
        info.addElement(new Paragraph("Veterinaria Pet Clinic", F_CLINICA));
        info.addElement(new Paragraph("Centro veterinario · Urb. Ignacio Merino, Mz. J, Lt. 38, II Etapa - Piura", F_CLINICA_SUB));
        info.addElement(new Paragraph("Generado el " + LocalDateTime.now().format(FECHA_HORA), F_CLINICA_SUB));
        t.addCell(info);
        t.setSpacingAfter(10);
        doc.add(t);
    }

    private void banda(Document doc, String titulo, Mascota mascota) {
        PdfPTable t = new PdfPTable(new float[] { 3f, 1.4f });
        t.setWidthPercentage(100);

        PdfPCell izq = new PdfPCell();
        izq.setBorder(Rectangle.NO_BORDER);
        izq.setBackgroundColor(VERDE);
        izq.setPadding(10);
        izq.addElement(new Paragraph(titulo.toUpperCase(), F_TITULO_BANDA));
        izq.addElement(new Paragraph("Historia clínica de " + texto(mascota.getNombre()), F_BANDA_SUB));
        t.addCell(izq);

        PdfPCell der = new PdfPCell();
        der.setBorder(Rectangle.NO_BORDER);
        der.setBackgroundColor(VERDE_MEDIO);
        der.setPadding(10);
        der.setVerticalAlignment(Element.ALIGN_MIDDLE);
        Paragraph hc = new Paragraph("N° HC", F_BANDA_SUB);
        hc.setAlignment(Element.ALIGN_RIGHT);
        der.addElement(hc);
        Paragraph num = new Paragraph(mascota.getId() != null ? String.format("%06d", mascota.getId()) : "-", F_TITULO_BANDA);
        num.setAlignment(Element.ALIGN_RIGHT);
        der.addElement(num);
        t.addCell(der);

        t.setSpacingAfter(12);
        doc.add(t);
    }

    private void fichaPaciente(Document doc, PdfWriter writer, Mascota m, SignosVitales ultimo) {
        seccion(doc, writer, "Datos del paciente", null);
        PdfPTable t = new PdfPTable(4);
        t.setWidthPercentage(100);

        Double peso = ultimo != null && ultimo.getPeso() != null ? ultimo.getPeso() : m.getPeso();
        dato(t, "Paciente", texto(m.getNombre()));
        dato(t, "Especie", texto(m.getEspecie()));
        dato(t, "Raza", texto(m.getRaza()));
        dato(t, "Sexo", capitalizar(m.getSexo()));
        dato(t, "Edad", m.getEdad() != null ? m.getEdad() + (m.getEdad() == 1 ? " año" : " años") : "-");
        dato(t, "Peso", peso != null ? String.format("%.1f kg", peso) : "-");
        dato(t, "Color", texto(m.getColor()));
        dato(t, "Estado", Boolean.FALSE.equals(m.getActivo()) ? "De baja" : "Activo");

        if (m.getCliente() != null) {
            dato(t, "Propietario", texto(m.getCliente().getNombre()));
            dato(t, "Teléfono", texto(m.getCliente().getTelefono()));
            PdfPCell email = celdaDato("Correo", texto(m.getCliente().getEmail()));
            email.setColspan(2);
            t.addCell(email);
        } else {
            PdfPCell p = celdaDato("Propietario", "-");
            p.setColspan(4);
            t.addCell(p);
        }

        boolean tieneAlergias = tieneDatoReal(m.getAlergias());
        PdfPCell alergias = new PdfPCell();
        alergias.setColspan(4);
        alergias.setBorderColor(GRIS_BORDE);
        alergias.setPadding(7);
        alergias.setBackgroundColor(tieneAlergias ? ROJO_CLARO : GRIS_FONDO);
        Paragraph pa = new Paragraph();
        pa.add(new Chunk("ALERGIAS  ", F_LABEL));
        pa.add(new Chunk(tieneAlergias ? m.getAlergias() : "Ninguna conocida", tieneAlergias ? F_ALERTA : F_NORMAL));
        alergias.addElement(pa);
        t.addCell(alergias);

        t.setSpacingAfter(6);
        doc.add(t);
    }

    private void alertasActivas(Document doc, PdfWriter writer, List<AlertaCritica> alertas) {
        seccion(doc, writer, "Alertas clínicas activas", plural(alertas.size(), "alerta", "alertas"));
        PdfPTable t = new PdfPTable(1);
        t.setWidthPercentage(100);
        for (AlertaCritica a : alertas) {
            boolean critica = "CRITICA".equalsIgnoreCase(a.getPrioridad());
            PdfPCell c = new PdfPCell();
            c.setBorder(Rectangle.LEFT);
            c.setBorderWidthLeft(3);
            c.setBorderColorLeft(critica ? ROJO : AMBAR);
            c.setBackgroundColor(critica ? ROJO_CLARO : AMBAR_CLARO);
            c.setPadding(7);
            Paragraph p = new Paragraph();
            p.add(new Chunk((critica ? "CRÍTICA" : texto(a.getPrioridad()).toUpperCase()) + "  ",
                    font(FontFactory.HELVETICA_BOLD, 8, critica ? ROJO : AMBAR)));
            p.add(new Chunk(texto(a.getDescripcion()), F_NORMAL));
            if (a.getFechaCreacion() != null) {
                p.add(new Chunk("   " + a.getFechaCreacion().format(FECHA_HORA), F_PIE));
            }
            c.addElement(p);
            t.addCell(c);
            PdfPCell sep = sinBorde();
            sep.setFixedHeight(4);
            t.addCell(sep);
        }
        doc.add(t);
    }

    private void tarjetaConsulta(Document doc, Consulta c) {
        PdfPTable card = tarjeta();

        // Cabecera de la tarjeta
        PdfPTable head = new PdfPTable(new float[] { 3f, 2f });
        head.setWidthPercentage(100);
        PdfPCell h1 = sinBorde();
        h1.addElement(new Paragraph((c.getFechaConsulta() != null ? c.getFechaConsulta().format(FECHA_HORA) : "Sin fecha")
                + (c.getVeterinario() != null ? "  ·  " + c.getVeterinario().getNombre() : ""), F_CARD_HEAD));
        head.addCell(h1);
        PdfPCell h2 = sinBorde();
        Paragraph estado = new Paragraph(texto(c.getEstado()).replace('_', ' '), font(FontFactory.HELVETICA_BOLD, 8, GRIS_TEXTO));
        estado.setAlignment(Element.ALIGN_RIGHT);
        h2.addElement(estado);
        head.addCell(h2);
        PdfPCell headCell = new PdfPCell(head);
        headCell.setBorder(Rectangle.BOTTOM);
        headCell.setBorderColor(GRIS_BORDE);
        headCell.setBackgroundColor(VERDE_CLARO);
        headCell.setPadding(6);
        card.addCell(headCell);

        PdfPCell cuerpo = celdaTarjeta();

        // Signos tomados en la consulta
        if (c.getPeso() != null || c.getTemperatura() != null || c.getFrecuenciaCardiaca() != null
                || c.getFrecuenciaRespiratoria() != null) {
            PdfPTable vit = new PdfPTable(4);
            vit.setWidthPercentage(100);
            mini(vit, "Peso", c.getPeso() != null ? String.format("%.1f kg", c.getPeso()) : "-");
            mini(vit, "Temperatura", c.getTemperatura() != null ? String.format("%.1f °C", c.getTemperatura()) : "-");
            mini(vit, "Frec. cardiaca", c.getFrecuenciaCardiaca() != null ? c.getFrecuenciaCardiaca() + " lpm" : "-");
            mini(vit, "Frec. respiratoria", c.getFrecuenciaRespiratoria() != null ? c.getFrecuenciaRespiratoria() + " rpm" : "-");
            vit.setSpacingAfter(6);
            cuerpo.addElement(vit);
        }

        Paragraph motivo = new Paragraph();
        motivo.add(new Chunk("Motivo: ", F_BOLD));
        motivo.add(new Chunk(texto(c.getMotivoConsulta()), F_NORMAL));
        motivo.setSpacingAfter(4);
        cuerpo.addElement(motivo);

        if (c.getObservaciones() != null && !c.getObservaciones().isBlank()) {
            bloquesObservacion(cuerpo, c.getObservaciones());
        }
        card.addCell(cuerpo);
        card.setSpacingAfter(8);
        card.setKeepTogether(true);
        doc.add(card);
    }

    /** Las observaciones se guardan como líneas "Título: valor"; se muestran con el título en negrita. */
    private void bloquesObservacion(PdfPCell celda, String observaciones) {
        // Se separan las líneas y también los bloques "a | b" que guarda el triaje
        for (String linea : observaciones.split("\\r?\\n|\\s\\|\\s")) {
            String l = linea.trim();
            if (l.isEmpty()) continue;
            Paragraph p = new Paragraph();
            int idx = l.indexOf(':');
            if (idx > 0 && idx < 40) {
                p.add(new Chunk(l.substring(0, idx + 1) + " ", F_BOLD));
                p.add(new Chunk(l.substring(idx + 1).trim(), F_NORMAL));
            } else {
                p.add(new Chunk(l, F_NORMAL));
            }
            p.setSpacingAfter(3);
            p.setLeading(12.5f);
            celda.addElement(p);
        }
    }

    private void tablaSignos(Document doc, List<SignosVitales> signos) {
        PdfPTable t = new PdfPTable(new float[] { 2.2f, 1.2f, 1.4f, 1.2f, 1.2f, 1.8f });
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        for (String h : new String[] { "Fecha", "Peso", "Temperatura", "FC (lpm)", "FR (rpm)", "Estado" }) {
            cabecera(t, h);
        }
        boolean alterna = false;
        for (SignosVitales s : signos) {
            Color fondo = alterna ? GRIS_FONDO : Color.WHITE;
            fila(t, s.getFechaRegistro() != null ? s.getFechaRegistro().format(FECHA_HORA) : "-", fondo, F_TABLA);
            fila(t, s.getPeso() != null ? String.format("%.1f kg", s.getPeso()) : "-", fondo, F_TABLA);
            fila(t, s.getTemperatura() != null ? String.format("%.1f °C", s.getTemperatura()) : "-", fondo, F_TABLA);
            fila(t, s.getFrecuenciaCardiaca() != null ? s.getFrecuenciaCardiaca().toString() : "-", fondo, F_TABLA);
            fila(t, s.getFrecuenciaRespiratoria() != null ? s.getFrecuenciaRespiratoria().toString() : "-", fondo, F_TABLA);
            String estado = texto(s.getEstadoGeneral());
            String est = estado.toUpperCase();
            boolean critico = est.contains("CRIT");
            boolean advertencia = est.contains("ADVERT");
            fila(t, critico ? "Crítico" : (advertencia ? "Advertencia" : capitalizar(estado)), fondo,
                    critico ? F_ALERTA : (advertencia ? font(FontFactory.HELVETICA_BOLD, 8.5f, AMBAR) : F_TABLA));
            alterna = !alterna;
        }
        t.setSpacingAfter(6);
        doc.add(t);
    }

    private void tablaVacunas(Document doc, List<VacunaAplicada> vacunas) {
        PdfPTable t = new PdfPTable(new float[] { 1.4f, 2.6f, 1.5f, 2f });
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        for (String h : new String[] { "Aplicación", "Vacuna", "Próxima dosis", "Veterinario" }) {
            cabecera(t, h);
        }
        java.time.LocalDate hoy = java.time.LocalDate.now();
        boolean alterna = false;
        for (VacunaAplicada v : vacunas) {
            Color fondo = alterna ? GRIS_FONDO : Color.WHITE;
            fila(t, v.getFechaAplicacion() != null ? v.getFechaAplicacion().format(FECHA) : "-", fondo, F_TABLA);
            fila(t, v.getVacuna() != null ? texto(v.getVacuna().getNombre()) : "-", fondo, F_TABLA);
            boolean vencida = v.getProximaDosis() != null && v.getProximaDosis().isBefore(hoy);
            fila(t, v.getProximaDosis() != null ? v.getProximaDosis().format(FECHA) + (vencida ? " (vencida)" : "") : "—",
                    fondo, vencida ? F_ALERTA : F_TABLA);
            fila(t, v.getVeterinario() != null ? texto(v.getVeterinario().getNombre()) : "-", fondo, F_TABLA);
            alterna = !alterna;
        }
        t.setSpacingAfter(6);
        doc.add(t);
    }

    private void firma(Document doc, String generadoPor) {
        PdfPTable t = new PdfPTable(new float[] { 1.3f, 1f });
        t.setWidthPercentage(100);
        t.setSpacingBefore(36);
        t.setKeepTogether(true);

        PdfPCell nota = sinBorde();
        Paragraph p = new Paragraph("Este documento resume la información clínica registrada en el sistema y no "
                + "reemplaza la evaluación presencial del médico veterinario.", F_PIE);
        p.setLeading(10);
        nota.addElement(p);
        nota.setVerticalAlignment(Element.ALIGN_BOTTOM);
        t.addCell(nota);

        PdfPCell firma = sinBorde();
        firma.setBorder(Rectangle.TOP);
        firma.setBorderColor(TEXTO);
        firma.setPaddingTop(4);
        Paragraph nombre = new Paragraph(generadoPor != null && !generadoPor.isBlank() ? generadoPor : "Médico veterinario", F_BOLD);
        nombre.setAlignment(Element.ALIGN_CENTER);
        firma.addElement(nombre);
        Paragraph cargo = new Paragraph("Firma y sello del médico veterinario", F_PIE);
        cargo.setAlignment(Element.ALIGN_CENTER);
        firma.addElement(cargo);
        t.addCell(firma);
        doc.add(t);
    }

    // ===================== HELPERS =====================

    private void seccion(Document doc, PdfWriter writer, String titulo, String extra) {
        // Si queda poco espacio en la página, el título pasa a la siguiente junto con su contenido
        if (writer != null && writer.getVerticalPosition(true) - doc.bottom() < 200) {
            doc.newPage();
        }
        PdfPTable t = new PdfPTable(new float[] { 3f, 1f });
        t.setWidthPercentage(100);
        t.setSpacingBefore(10);
        t.setSpacingAfter(6);
        PdfPCell c = new PdfPCell(new Phrase(titulo, F_SECCION));
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(VERDE_MEDIO);
        c.setBorderWidthBottom(1.2f);
        c.setPaddingBottom(4);
        t.addCell(c);
        PdfPCell e = new PdfPCell(new Phrase(extra != null ? extra : "", F_PIE));
        e.setBorder(Rectangle.BOTTOM);
        e.setBorderColor(VERDE_MEDIO);
        e.setBorderWidthBottom(1.2f);
        e.setHorizontalAlignment(Element.ALIGN_RIGHT);
        e.setVerticalAlignment(Element.ALIGN_BOTTOM);
        e.setPaddingBottom(4);
        t.addCell(e);
        doc.add(t);
    }

    private void vacio(Document doc, String mensaje) {
        PdfPTable t = new PdfPTable(1);
        t.setWidthPercentage(100);
        PdfPCell c = new PdfPCell(new Phrase(mensaje, F_NORMAL_GRIS));
        c.setBackgroundColor(GRIS_FONDO);
        c.setBorderColor(GRIS_BORDE);
        c.setPadding(10);
        t.addCell(c);
        t.setSpacingAfter(4);
        doc.add(t);
    }

    private PdfPTable tarjeta() {
        PdfPTable t = new PdfPTable(1);
        t.setWidthPercentage(100);
        return t;
    }

    private PdfPCell celdaTarjeta() {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(GRIS_BORDE);
        c.setPadding(9);
        return c;
    }

    private void dato(PdfPTable t, String label, String valor) {
        t.addCell(celdaDato(label, valor));
    }

    private PdfPCell celdaDato(String label, String valor) {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(GRIS_BORDE);
        c.setPadding(6);
        c.setPaddingTop(4);
        Paragraph l = new Paragraph(label.toUpperCase(), F_LABEL);
        c.addElement(l);
        c.addElement(new Paragraph(valor, F_VALOR));
        return c;
    }

    private void mini(PdfPTable t, String label, String valor) {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setBackgroundColor(GRIS_FONDO);
        c.setPadding(5);
        c.addElement(new Paragraph(label, F_LABEL));
        c.addElement(new Paragraph(valor, F_BOLD));
        t.addCell(c);
    }

    private void cabecera(PdfPTable t, String texto) {
        PdfPCell c = new PdfPCell(new Phrase(texto, F_TABLA_HEAD));
        c.setBackgroundColor(VERDE);
        c.setBorderColor(VERDE);
        c.setPadding(5);
        t.addCell(c);
    }

    private void fila(PdfPTable t, String texto, Color fondo, Font f) {
        PdfPCell c = new PdfPCell(new Phrase(texto, f));
        c.setBackgroundColor(fondo);
        c.setBorderColor(GRIS_BORDE);
        c.setPadding(5);
        t.addCell(c);
    }

    private PdfPCell sinBorde() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0);
        return c;
    }

    private Image logo() {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("static/Imagen/Iconos/logo.png")) {
            if (is != null) {
                return Image.getInstance(is.readAllBytes());
            }
        } catch (Exception e) {
            log.warn("No se pudo cargar el logo para el PDF: {}", e.getMessage());
        }
        return null;
    }

    /** "No", "Ninguna", "No tiene", "-"... se consideran sin dato. */
    private static boolean tieneDatoReal(String valor) {
        if (valor == null) return false;
        String v = java.text.Normalizer.normalize(valor.trim().toLowerCase(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return !(v.isEmpty() || v.equals("-") || v.equals("no") || v.equals("ninguna") || v.equals("ninguno")
                || v.equals("no tiene") || v.equals("sin alergias") || v.equals("ninguna conocida") || v.equals("n/a"));
    }

    private static String plural(int n, String singular, String plural) {
        return n + " " + (n == 1 ? singular : plural);
    }

    private static String capitalizar(String valor) {
        String t = texto(valor);
        return t.equals("-") ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1).toLowerCase();
    }

    private static String texto(String valor) {
        return valor == null || valor.isBlank() ? "-" : valor.trim();
    }

    /** Pie de página con nombre del documento y numeración. */
    private static class PiePagina extends PdfPageEventHelper {
        private final String documento;

        PiePagina(String documento) {
            this.documento = documento;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            float y = document.bottom() - 22;
            cb.setColorStroke(GRIS_BORDE);
            cb.setLineWidth(0.6f);
            cb.moveTo(document.left(), y + 12);
            cb.lineTo(document.right(), y + 12);
            cb.stroke();
            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT,
                    new Phrase("Veterinaria Pet Clinic · " + documento, F_PIE), document.left(), y, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                    new Phrase("Página " + writer.getPageNumber(), F_PIE), document.right(), y, 0);
        }
    }
}
