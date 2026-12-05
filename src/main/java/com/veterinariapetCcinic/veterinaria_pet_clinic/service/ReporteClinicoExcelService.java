package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.AlertaCritica;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Consulta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.SignosVitales;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.VacunaAplicada;

/**
 * Excel clínico del panel veterinario (/veterinaria/reportes/excel).
 * Genera un libro .xlsx con una hoja de resumen y hojas de datos tabulares
 * (consultas, signos vitales, vacunas) según el tipo de reporte, listas para
 * filtrar, ordenar e imprimir.
 */
@Service
public class ReporteClinicoExcelService {

    // Misma paleta que el PDF clínico
    private static final byte[] VERDE = rgb(15, 110, 86);
    private static final byte[] VERDE_CLARO = rgb(225, 245, 238);
    private static final byte[] GRIS_FONDO = rgb(247, 248, 251);
    private static final byte[] GRIS_BORDE = rgb(226, 230, 236);
    private static final byte[] GRIS_TEXTO = rgb(107, 114, 128);
    private static final byte[] TEXTO = rgb(17, 24, 39);
    private static final byte[] ROJO = rgb(185, 28, 28);
    private static final byte[] ROJO_CLARO = rgb(254, 226, 226);
    private static final byte[] AMBAR = rgb(146, 64, 14);
    private static final byte[] AMBAR_CLARO = rgb(255, 244, 214);
    private static final byte[] VERDE_OK = rgb(22, 101, 52);
    private static final byte[] VERDE_OK_CLARO = rgb(220, 252, 231);

    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Estilos del libro: se crean una vez por libro (Excel limita la cantidad de estilos). */
    private static final class Estilos {
        XSSFCellStyle titulo, subtitulo, seccion, label, valor, valorWrap, cabecera,
                texto, textoZebra, wrap, wrapZebra, fecha, fechaZebra, fechaHora, fechaHoraZebra,
                decimal, decimalZebra, entero, enteroZebra, ok, warn, bad, neutro, nota;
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

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Estilos e = crearEstilos(wb);
            wb.getProperties().getCoreProperties().setTitle(titulo + " - " + texto(mascota.getNombre()));
            wb.getProperties().getCoreProperties().setCreator("Veterinaria Pet Clinic");

            hojaResumen(wb, e, titulo, tipo, mascota, consultas, signos, alertas, vacunas, generadoPor);

            if ("consulta".equals(tipo) || "completo".equals(tipo)) {
                hojaConsultas(wb, e, consultas);
            }
            if ("completo".equals(tipo)) {
                hojaSignos(wb, e, signos);
                hojaVacunas(wb, e, vacunas);
            }

            wb.setActiveSheet(0);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo generar el Excel del reporte clínico", ex);
        }
    }

    // ===================== HOJA RESUMEN =====================

    private void hojaResumen(XSSFWorkbook wb, Estilos e, String titulo, String tipo, Mascota m,
                             List<Consulta> consultas, List<SignosVitales> signos, List<AlertaCritica> alertas,
                             List<VacunaAplicada> vacunas, String generadoPor) {
        XSSFSheet s = wb.createSheet("Resumen");
        s.setDisplayGridlines(false);
        int[] anchos = { 22, 30, 4, 22, 30 };
        for (int i = 0; i < anchos.length; i++) s.setColumnWidth(i, anchos[i] * 256);
        configurarImpresion(s, false);

        int r = 0;
        r = filaUnida(s, r, "Veterinaria Pet Clinic", e.titulo, 4, 26);
        r = filaUnida(s, r, titulo + "  ·  " + texto(m.getNombre()), e.subtitulo, 4, 20);
        r = filaUnida(s, r, "Generado el " + LocalDateTime.now().format(FECHA_HORA)
                + (generadoPor != null && !generadoPor.isBlank() ? " por " + generadoPor : ""), e.nota, 4, 16);
        r++;

        // --- Datos del paciente ---
        r = filaUnida(s, r, "DATOS DEL PACIENTE", e.seccion, 4, 20);
        String[][] datos = {
                { "Paciente", texto(m.getNombre()), "Dueño", m.getCliente() != null ? texto(m.getCliente().getNombre()) : "-" },
                { "Especie", texto(m.getEspecie()), "Teléfono", m.getCliente() != null ? texto(m.getCliente().getTelefono()) : "-" },
                { "Raza", texto(m.getRaza()), "Correo", m.getCliente() != null ? texto(m.getCliente().getEmail()) : "-" },
                { "Sexo", texto(m.getSexo()), "Color", texto(m.getColor()) },
                { "Edad", m.getEdad() != null ? m.getEdad() + (m.getEdad() == 1 ? " año" : " años") : "-",
                        "Estado", m.estaActivo() ? "Activo" : "Dado de baja" },
                { "Alergias", texto(m.getAlergias(), "Ninguna registrada"), "ID paciente", String.valueOf(m.getId()) },
        };
        for (String[] fila : datos) {
            Row row = s.createRow(r++);
            row.setHeightInPoints(18);
            celda(row, 0, fila[0], e.label);
            celda(row, 1, fila[1], e.valor);
            celda(row, 3, fila[2], e.label);
            celda(row, 4, fila[3], e.valor);
        }
        r++;

        // --- Indicadores ---
        r = filaUnida(s, r, "INDICADORES", e.seccion, 4, 20);
        LocalDate hoy = LocalDate.now();
        long vencidas = vacunas.stream().filter(v -> v.getProximaDosis() != null && v.getProximaDosis().isBefore(hoy)).count();
        LocalDateTime ultimaConsulta = consultas.stream().map(Consulta::getFechaConsulta).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        LocalDateTime primeraConsulta = consultas.stream().map(Consulta::getFechaConsulta).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        Object[][] kpis = {
                { "Consultas registradas", consultas.size(), "Alertas activas", alertas.size() },
                { "Primera consulta", primeraConsulta, "Vacunas aplicadas", vacunas.size() },
                { "Última consulta", ultimaConsulta, "Refuerzos vencidos", (int) vencidas },
        };
        for (Object[] fila : kpis) {
            Row row = s.createRow(r++);
            row.setHeightInPoints(18);
            celda(row, 0, (String) fila[0], e.label);
            valorGenerico(row, 1, fila[1], e, false);
            celda(row, 3, (String) fila[2], e.label);
            valorGenerico(row, 4, fila[3], e, false);
        }
        r++;

        // --- Últimos signos vitales ---
        SignosVitales u = signos.isEmpty() ? null : signos.get(0);
        r = filaUnida(s, r, "ÚLTIMOS SIGNOS VITALES", e.seccion, 4, 20);
        if (u == null) {
            r = filaUnida(s, r, "Sin triaje registrado.", e.nota, 4, 18);
        } else {
            Row row = s.createRow(r++);
            celda(row, 0, "Fecha de registro", e.label);
            valorGenerico(row, 1, u.getFechaRegistro(), e, false);
            celda(row, 3, "Estado general", e.label);
            celda(row, 4, textoEstado(u.getEstadoGeneral()), estiloEstado(e, u.getEstadoGeneral()));

            row = s.createRow(r++);
            celda(row, 0, "Temperatura (°C)", e.label);
            valorGenerico(row, 1, u.getTemperatura(), e, false);
            celda(row, 3, "Estado temperatura", e.label);
            celda(row, 4, textoEstado(u.getEstadoTemperatura()), estiloEstado(e, u.getEstadoTemperatura()));

            row = s.createRow(r++);
            celda(row, 0, "Frec. cardiaca (bpm)", e.label);
            valorGenerico(row, 1, u.getFrecuenciaCardiaca(), e, false);
            celda(row, 3, "Estado FC", e.label);
            celda(row, 4, textoEstado(u.getEstadoFrecuenciaCardiaca()), estiloEstado(e, u.getEstadoFrecuenciaCardiaca()));

            row = s.createRow(r++);
            celda(row, 0, "Frec. respiratoria (rpm)", e.label);
            valorGenerico(row, 1, u.getFrecuenciaRespiratoria(), e, false);
            celda(row, 3, "Estado FR", e.label);
            celda(row, 4, textoEstado(u.getEstadoFrecuenciaRespiratoria()), estiloEstado(e, u.getEstadoFrecuenciaRespiratoria()));

            row = s.createRow(r++);
            celda(row, 0, "Peso (kg)", e.label);
            valorGenerico(row, 1, u.getPeso(), e, false);

            if (u.getAdvertencia() != null && !u.getAdvertencia().isBlank()) {
                row = s.createRow(r++);
                celda(row, 0, "Advertencia clínica", e.label);
                celda(row, 1, u.getAdvertencia(), e.bad);
                for (int c = 2; c <= 4; c++) celda(row, c, "", e.bad);
                s.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), 1, 4));
            }
        }
        r++;

        // --- Alertas activas ---
        if (!alertas.isEmpty()) {
            r = filaUnida(s, r, "ALERTAS ACTIVAS", e.seccion, 4, 20);
            Row h = s.createRow(r++);
            celda(h, 0, "Prioridad", e.cabecera);
            celda(h, 1, "Descripción", e.cabecera);
            for (int c = 2; c <= 3; c++) celda(h, c, "", e.cabecera);
            celda(h, 4, "Fecha", e.cabecera);
            s.addMergedRegion(new CellRangeAddress(h.getRowNum(), h.getRowNum(), 1, 3));
            for (AlertaCritica a : alertas) {
                Row row = s.createRow(r++);
                celda(row, 0, textoEstado(a.getPrioridad()), estiloEstado(e, a.getPrioridad()));
                celda(row, 1, texto(a.getDescripcion()), e.wrap);
                for (int c = 2; c <= 3; c++) celda(row, c, "", e.wrap);
                s.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), 1, 3));
                valorGenerico(row, 4, a.getFechaCreacion(), e, false);
                row.setHeightInPoints(alturaTexto(a.getDescripcion(), 70));
            }
            r++;
        }

        // --- Plan de tratamiento ---
        if ("tratamiento".equals(tipo) || "completo".equals(tipo)) {
            r = filaUnida(s, r, "PLAN DE TRATAMIENTO E INDICACIONES", e.seccion, 4, 20);
            Consulta ultima = consultas.stream()
                    .filter(c -> c.getFechaConsulta() != null)
                    .max(Comparator.comparing(Consulta::getFechaConsulta))
                    .orElse(consultas.isEmpty() ? null : consultas.get(0));
            if (ultima == null || ultima.getObservaciones() == null || ultima.getObservaciones().isBlank()) {
                filaUnida(s, r, "No hay plan de tratamiento ni indicaciones registradas.", e.nota, 4, 18);
            } else {
                r = filaUnida(s, r, "Según consulta del " + (ultima.getFechaConsulta() != null
                        ? ultima.getFechaConsulta().format(FECHA_HORA) : "-"), e.nota, 4, 16);
                Row row = s.createRow(r);
                celda(row, 0, ultima.getObservaciones().trim(), e.valorWrap);
                for (int c = 1; c <= 4; c++) celda(row, c, "", e.valorWrap);
                s.addMergedRegion(new CellRangeAddress(r, r, 0, 4));
                row.setHeightInPoints(alturaTexto(ultima.getObservaciones(), 105));
            }
        }
    }

    // ===================== HOJAS DE DATOS =====================

    private void hojaConsultas(XSSFWorkbook wb, Estilos e, List<Consulta> consultas) {
        XSSFSheet s = wb.createSheet("Consultas");
        String[] cols = { "Fecha", "Estado", "Motivo", "Peso (kg)", "Temp. (°C)", "FC (bpm)", "FR (rpm)", "Veterinario", "Observaciones / Plan" };
        int[] anchos = { 17, 13, 32, 10, 11, 10, 10, 22, 60 };
        int r = encabezadoTabla(s, e, cols, anchos);

        if (consultas.isEmpty()) {
            filaVacia(s, e, r, cols.length, "El paciente no tiene consultas registradas.");
            return;
        }
        for (Consulta c : consultas) {
            boolean z = r % 2 == 0;
            Row row = s.createRow(r++);
            valorGenerico(row, 0, c.getFechaConsulta(), e, z);
            celda(row, 1, textoEstado(c.getEstado()), estiloEstado(e, c.getEstado()));
            celda(row, 2, texto(c.getMotivoConsulta()), z ? e.wrapZebra : e.wrap);
            valorGenerico(row, 3, c.getPeso(), e, z);
            valorGenerico(row, 4, c.getTemperatura(), e, z);
            valorGenerico(row, 5, c.getFrecuenciaCardiaca(), e, z);
            valorGenerico(row, 6, c.getFrecuenciaRespiratoria(), e, z);
            celda(row, 7, c.getVeterinario() != null ? texto(c.getVeterinario().getNombre()) : "-", z ? e.textoZebra : e.texto);
            celda(row, 8, texto(c.getObservaciones()), z ? e.wrapZebra : e.wrap);
            row.setHeightInPoints(Math.max(alturaTexto(c.getObservaciones(), 62), alturaTexto(c.getMotivoConsulta(), 34)));
        }
        finalizarTabla(s, r, cols.length);
    }

    private void hojaSignos(XSSFWorkbook wb, Estilos e, List<SignosVitales> signos) {
        XSSFSheet s = wb.createSheet("Signos vitales");
        String[] cols = { "Fecha", "Peso (kg)", "Temp. (°C)", "Estado temp.", "FC (bpm)", "Estado FC",
                "FR (rpm)", "Estado FR", "Estado general", "Advertencia" };
        int[] anchos = { 17, 10, 11, 14, 10, 14, 10, 14, 15, 45 };
        int r = encabezadoTabla(s, e, cols, anchos);

        if (signos.isEmpty()) {
            filaVacia(s, e, r, cols.length, "No hay signos vitales registrados.");
            return;
        }
        for (SignosVitales v : signos) {
            boolean z = r % 2 == 0;
            Row row = s.createRow(r++);
            valorGenerico(row, 0, v.getFechaRegistro(), e, z);
            valorGenerico(row, 1, v.getPeso(), e, z);
            valorGenerico(row, 2, v.getTemperatura(), e, z);
            celda(row, 3, textoEstado(v.getEstadoTemperatura()), estiloEstado(e, v.getEstadoTemperatura()));
            valorGenerico(row, 4, v.getFrecuenciaCardiaca(), e, z);
            celda(row, 5, textoEstado(v.getEstadoFrecuenciaCardiaca()), estiloEstado(e, v.getEstadoFrecuenciaCardiaca()));
            valorGenerico(row, 6, v.getFrecuenciaRespiratoria(), e, z);
            celda(row, 7, textoEstado(v.getEstadoFrecuenciaRespiratoria()), estiloEstado(e, v.getEstadoFrecuenciaRespiratoria()));
            celda(row, 8, textoEstado(v.getEstadoGeneral()), estiloEstado(e, v.getEstadoGeneral()));
            celda(row, 9, texto(v.getAdvertencia(), ""), z ? e.wrapZebra : e.wrap);
            row.setHeightInPoints(alturaTexto(v.getAdvertencia(), 48));
        }
        finalizarTabla(s, r, cols.length);
    }

    private void hojaVacunas(XSSFWorkbook wb, Estilos e, List<VacunaAplicada> vacunas) {
        XSSFSheet s = wb.createSheet("Vacunas");
        String[] cols = { "Vacuna", "Fecha aplicación", "Próxima dosis", "Días restantes", "Situación", "Veterinario", "Observaciones" };
        int[] anchos = { 26, 16, 15, 14, 14, 22, 45 };
        int r = encabezadoTabla(s, e, cols, anchos);

        if (vacunas.isEmpty()) {
            filaVacia(s, e, r, cols.length, "No hay vacunas registradas.");
            return;
        }
        LocalDate hoy = LocalDate.now();
        for (VacunaAplicada v : vacunas) {
            boolean z = r % 2 == 0;
            Row row = s.createRow(r++);
            celda(row, 0, v.getVacuna() != null ? texto(v.getVacuna().getNombre()) : "-", z ? e.textoZebra : e.texto);
            valorGenerico(row, 1, v.getFechaAplicacion(), e, z);
            valorGenerico(row, 2, v.getProximaDosis(), e, z);

            String situacion;
            XSSFCellStyle estilo;
            if (v.getProximaDosis() == null) {
                celda(row, 3, "-", z ? e.textoZebra : e.texto);
                situacion = "Sin refuerzo";
                estilo = e.neutro;
            } else {
                long dias = ChronoUnit.DAYS.between(hoy, v.getProximaDosis());
                valorGenerico(row, 3, (int) dias, e, z);
                if (dias < 0) { situacion = "Vencida"; estilo = e.bad; }
                else if (dias <= 7) { situacion = "Próxima"; estilo = e.warn; }
                else { situacion = "Al día"; estilo = e.ok; }
            }
            celda(row, 4, situacion, estilo);
            celda(row, 5, v.getVeterinario() != null ? texto(v.getVeterinario().getNombre()) : "-", z ? e.textoZebra : e.texto);
            celda(row, 6, texto(v.getObservaciones(), ""), z ? e.wrapZebra : e.wrap);
        }
        finalizarTabla(s, r, cols.length);
    }

    // ===================== AYUDANTES DE HOJA =====================

    private int encabezadoTabla(XSSFSheet s, Estilos e, String[] cols, int[] anchos) {
        configurarImpresion(s, true);
        Row h = s.createRow(0);
        h.setHeightInPoints(22);
        for (int i = 0; i < cols.length; i++) {
            celda(h, i, cols[i], e.cabecera);
            s.setColumnWidth(i, anchos[i] * 256);
        }
        s.createFreezePane(0, 1);
        s.setRepeatingRows(new CellRangeAddress(0, 0, -1, -1));
        return 1;
    }

    private void finalizarTabla(XSSFSheet s, int ultimaFilaExclusiva, int columnas) {
        s.setAutoFilter(new CellRangeAddress(0, ultimaFilaExclusiva - 1, 0, columnas - 1));
        s.getWorkbook().setPrintArea(s.getWorkbook().getSheetIndex(s), 0, columnas - 1, 0, ultimaFilaExclusiva - 1);
    }

    private void filaVacia(XSSFSheet s, Estilos e, int r, int columnas, String mensaje) {
        Row row = s.createRow(r);
        for (int c = 0; c < columnas; c++) celda(row, c, c == 0 ? mensaje : "", e.nota);
        s.addMergedRegion(new CellRangeAddress(r, r, 0, columnas - 1));
    }

    private void configurarImpresion(XSSFSheet s, boolean horizontal) {
        PrintSetup ps = s.getPrintSetup();
        ps.setPaperSize(PrintSetup.A4_PAPERSIZE);
        ps.setLandscape(horizontal);
        s.setFitToPage(true);
        ps.setFitWidth((short) 1);
        ps.setFitHeight((short) 0);
        s.setHorizontallyCenter(true);
        s.getFooter().setLeft("Veterinaria Pet Clinic");
        s.getFooter().setRight("Página &P de &N");
    }

    private int filaUnida(XSSFSheet s, int r, String valor, XSSFCellStyle estilo, int ultimaCol, float alto) {
        Row row = s.createRow(r);
        row.setHeightInPoints(alto);
        for (int c = 0; c <= ultimaCol; c++) celda(row, c, c == 0 ? valor : "", estilo);
        s.addMergedRegion(new CellRangeAddress(r, r, 0, ultimaCol));
        return r + 1;
    }

    private void celda(Row row, int col, String valor, XSSFCellStyle estilo) {
        Cell c = row.createCell(col);
        c.setCellValue(valor);
        c.setCellStyle(estilo);
    }

    /** Escribe números y fechas como valores reales de Excel (se pueden ordenar, filtrar y graficar). */
    private void valorGenerico(Row row, int col, Object valor, Estilos e, boolean zebra) {
        Cell c = row.createCell(col);
        if (valor == null) {
            c.setCellValue("-");
            c.setCellStyle(zebra ? e.textoZebra : e.texto);
        } else if (valor instanceof LocalDateTime f) {
            c.setCellValue(f);
            c.setCellStyle(zebra ? e.fechaHoraZebra : e.fechaHora);
        } else if (valor instanceof LocalDate f) {
            c.setCellValue(f);
            c.setCellStyle(zebra ? e.fechaZebra : e.fecha);
        } else if (valor instanceof Double d) {
            c.setCellValue(d);
            c.setCellStyle(zebra ? e.decimalZebra : e.decimal);
        } else if (valor instanceof Number n) {
            c.setCellValue(n.doubleValue());
            c.setCellStyle(zebra ? e.enteroZebra : e.entero);
        } else {
            c.setCellValue(valor.toString());
            c.setCellStyle(zebra ? e.textoZebra : e.texto);
        }
    }

    private float alturaTexto(String texto, int caracteresPorLinea) {
        if (texto == null || texto.isBlank()) return 18;
        int lineas = 0;
        for (String parte : texto.split("\\R")) {
            lineas += Math.max(1, (int) Math.ceil(parte.length() / (double) caracteresPorLinea));
        }
        return Math.min(409, Math.max(18, lineas * 14.5f + 4));
    }

    // ===================== ESTADOS =====================

    private XSSFCellStyle estiloEstado(Estilos e, String estado) {
        if (estado == null || estado.isBlank()) return e.neutro;
        String v = estado.toUpperCase(Locale.ROOT);
        if (v.contains("CRITIC") || v.equals("ALTA") || v.equals("URGENTE")) return e.bad;
        if (v.equals("BAJO") || v.equals("ALTO") || v.contains("ADVERTENCIA") || v.equals("MEDIA") || v.equals("ACTIVA")) return e.warn;
        if (v.equals("NORMAL") || v.equals("FINALIZADA") || v.equals("BAJA")) return e.ok;
        return e.neutro;
    }

    private String textoEstado(String estado) {
        if (estado == null || estado.isBlank()) return "-";
        String t = estado.trim().replace('_', ' ').toLowerCase(Locale.ROOT).replace("critico", "crítico");
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String texto(String v) {
        return texto(v, "-");
    }

    private static String texto(String v, String vacio) {
        return v == null || v.isBlank() ? vacio : v.trim();
    }

    // ===================== ESTILOS =====================

    private Estilos crearEstilos(XSSFWorkbook wb) {
        Estilos e = new Estilos();
        short fFecha = wb.createDataFormat().getFormat("dd/mm/yyyy");
        short fFechaHora = wb.createDataFormat().getFormat("dd/mm/yyyy hh:mm");
        short fDecimal = wb.createDataFormat().getFormat("0.0#");
        short fEntero = wb.createDataFormat().getFormat("0");

        e.titulo = base(wb, fuente(wb, 18, true, VERDE), null, false);
        e.subtitulo = base(wb, fuente(wb, 13, true, TEXTO), null, false);
        e.nota = base(wb, fuente(wb, 9.5, false, GRIS_TEXTO), null, false);
        e.nota.getFont().setItalic(true);

        e.seccion = base(wb, fuente(wb, 10, true, VERDE), VERDE_CLARO, false);
        e.seccion.setVerticalAlignment(VerticalAlignment.CENTER);
        e.seccion.setIndention((short) 1);

        e.label = base(wb, fuente(wb, 9.5, false, GRIS_TEXTO), GRIS_FONDO, true);
        e.label.setIndention((short) 1);
        e.valor = base(wb, fuente(wb, 10.5, true, TEXTO), null, true);
        e.valor.setIndention((short) 1);
        e.valorWrap = base(wb, fuente(wb, 10.5, false, TEXTO), null, true);
        e.valorWrap.setWrapText(true);
        e.valorWrap.setVerticalAlignment(VerticalAlignment.TOP);

        e.cabecera = base(wb, fuente(wb, 10, true, rgb(255, 255, 255)), VERDE, true);
        e.cabecera.setAlignment(HorizontalAlignment.CENTER);
        e.cabecera.setWrapText(true);

        XSSFFont normal = fuente(wb, 10, false, TEXTO);
        e.texto = base(wb, normal, null, true);
        e.textoZebra = base(wb, normal, GRIS_FONDO, true);
        e.wrap = base(wb, normal, null, true);
        e.wrap.setWrapText(true);
        e.wrapZebra = base(wb, normal, GRIS_FONDO, true);
        e.wrapZebra.setWrapText(true);

        e.fecha = numerico(wb, normal, null, fFecha);
        e.fechaZebra = numerico(wb, normal, GRIS_FONDO, fFecha);
        e.fechaHora = numerico(wb, normal, null, fFechaHora);
        e.fechaHoraZebra = numerico(wb, normal, GRIS_FONDO, fFechaHora);
        e.decimal = numerico(wb, normal, null, fDecimal);
        e.decimalZebra = numerico(wb, normal, GRIS_FONDO, fDecimal);
        e.entero = numerico(wb, normal, null, fEntero);
        e.enteroZebra = numerico(wb, normal, GRIS_FONDO, fEntero);

        e.ok = chip(wb, VERDE_OK, VERDE_OK_CLARO);
        e.warn = chip(wb, AMBAR, AMBAR_CLARO);
        e.bad = chip(wb, ROJO, ROJO_CLARO);
        e.neutro = chip(wb, GRIS_TEXTO, GRIS_FONDO);
        return e;
    }

    private XSSFCellStyle base(XSSFWorkbook wb, XSSFFont font, byte[] fondo, boolean borde) {
        XSSFCellStyle st = wb.createCellStyle();
        st.setFont(font);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        if (fondo != null) {
            st.setFillForegroundColor(new XSSFColor(fondo, null));
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        if (borde) {
            XSSFColor gris = new XSSFColor(GRIS_BORDE, null);
            st.setBorderTop(BorderStyle.THIN);
            st.setBorderBottom(BorderStyle.THIN);
            st.setBorderLeft(BorderStyle.THIN);
            st.setBorderRight(BorderStyle.THIN);
            st.setTopBorderColor(gris);
            st.setBottomBorderColor(gris);
            st.setLeftBorderColor(gris);
            st.setRightBorderColor(gris);
        }
        return st;
    }

    private XSSFCellStyle numerico(XSSFWorkbook wb, XSSFFont font, byte[] fondo, short formato) {
        XSSFCellStyle st = base(wb, font, fondo, true);
        st.setDataFormat(formato);
        st.setAlignment(HorizontalAlignment.CENTER);
        return st;
    }

    private XSSFCellStyle chip(XSSFWorkbook wb, byte[] color, byte[] fondo) {
        XSSFCellStyle st = base(wb, fuente(wb, 10, true, color), fondo, true);
        st.setAlignment(HorizontalAlignment.CENTER);
        st.setWrapText(true);
        return st;
    }

    private XSSFFont fuente(XSSFWorkbook wb, double tamano, boolean negrita, byte[] color) {
        XSSFFont f = wb.createFont();
        f.setFontName("Calibri");
        f.setFontHeight(tamano);
        f.setBold(negrita);
        f.setColor(new XSSFColor(color, null));
        return f;
    }

    private static byte[] rgb(int r, int g, int b) {
        return new byte[] { (byte) r, (byte) g, (byte) b };
    }
}
