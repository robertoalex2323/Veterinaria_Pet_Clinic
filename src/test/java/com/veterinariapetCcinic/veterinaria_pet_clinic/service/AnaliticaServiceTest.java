package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class AnaliticaServiceTest {

    /** Lunes: así el índice i corresponde al día (i % 7) de la semana. */
    private static final LocalDate INICIO = LocalDate.of(2026, 9, 7);

    /** 10 citas entre semana, 4 los fines de semana, con un pequeño ruido determinista. */
    private static double[] serieSemanal(int dias) {
        double[] y = new double[dias];
        for (int i = 0; i < dias; i++) {
            boolean finDeSemana = i % 7 >= 5;
            y[i] = (finDeSemana ? 4 : 10) + ((i * 7) % 3 - 1);
        }
        return y;
    }

    @Test
    @SuppressWarnings("unchecked")
    void pronosticaElPatronSemanal() {
        Map<String, Object> r = AnaliticaService.analizar(serieSemanal(84), INICIO, true);

        assertEquals(true, r.get("suficiente"));
        List<Map<String, Object>> pron = (List<Map<String, Object>>) r.get("pronostico");
        assertEquals(AnaliticaService.HORIZONTE, pron.size());
        // Día 84 = lunes, día 89 = sábado
        long lunes = ((Number) pron.get(0).get("valor")).longValue();
        long sabado = ((Number) pron.get(5).get("valor")).longValue();
        assertTrue(lunes >= 9 && lunes <= 11, "lunes ~10, fue " + lunes);
        assertTrue(sabado >= 3 && sabado <= 5, "sábado ~4, fue " + sabado);
        assertTrue(((List<?>) r.get("anomalias")).isEmpty(), "una serie regular no debe tener anomalías");
    }

    @Test
    @SuppressWarnings("unchecked")
    void detectaPicoYCaida() {
        double[] y = serieSemanal(84);
        y[30] = 40; // miércoles con pico
        y[44] = 0;  // miércoles sin citas
        Map<String, Object> r = AnaliticaService.analizar(y, INICIO, true);

        List<Map<String, Object>> anom = (List<Map<String, Object>>) r.get("anomalias");
        assertTrue(anom.stream().anyMatch(a -> a.get("indice").equals(30) && a.get("tipo").equals("PICO")));
        assertTrue(anom.stream().anyMatch(a -> a.get("indice").equals(44) && a.get("tipo").equals("CAIDA")));
        assertEquals(2, anom.size());
    }

    @Test
    void conPocosDatosNoPronostica() {
        double[] y = new double[60];
        for (int i = 0; i < 5; i++) y[i * 7] = 3;
        Map<String, Object> r = AnaliticaService.analizar(y, INICIO, true);

        assertEquals(false, r.get("suficiente"));
        assertTrue(((List<?>) r.get("pronostico")).isEmpty());
        assertFalse(((List<?>) r.get("valores")).isEmpty(), "el histórico se devuelve igual");
    }
}
