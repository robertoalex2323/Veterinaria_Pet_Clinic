package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cita;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Pago;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Venta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CitaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.PagoRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.VentaRepository;

/**
 * Analítica de demanda e ingresos para el panel del administrador.
 *
 * Para cada serie diaria (citas e ingresos) ajusta un modelo aditivo sencillo:
 *   valor(t) = a + b·t + estacionalidad(día de la semana)
 * con mínimos cuadrados sobre el histórico. Con él:
 *  - pronostica los próximos días, con un intervalo aproximado del 95 % (±1.96·σ de los residuos);
 *  - marca como anomalía cada día cuyo residuo tenga un z-score robusto |z| > 3.5
 *    (z = 0.6745·(r − mediana) / MAD, criterio de Iglewicz y Hoaglin).
 * No necesita librerías externas y es explicable para el usuario final.
 */
@Service
public class AnaliticaService {

    public static final int DIAS_MIN = 30;
    public static final int DIAS_MAX = 365;
    public static final int HORIZONTE = 14;
    /** Por debajo de esto no se pronostica: el patrón semanal necesita al menos dos semanas. */
    static final int DIAS_CON_ACTIVIDAD_MIN = 14;
    static final double UMBRAL_Z = 3.5;

    private final CitaRepository citaRepository;
    private final VentaRepository ventaRepository;
    private final PagoRepository pagoRepository;

    public AnaliticaService(CitaRepository citaRepository, VentaRepository ventaRepository,
                            PagoRepository pagoRepository) {
        this.citaRepository = citaRepository;
        this.ventaRepository = ventaRepository;
        this.pagoRepository = pagoRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> demandaEIngresos(int diasSolicitados) {
        int dias = Math.max(DIAS_MIN, Math.min(DIAS_MAX, diasSolicitados));
        LocalDate hoy = LocalDate.now();
        // El día de hoy aún no termina: se excluye para no confundirlo con una caída.
        LocalDate fin = hoy.minusDays(1);
        LocalDate inicio = fin.minusDays(dias - 1L);
        LocalDateTime desde = inicio.atStartOfDay();
        LocalDateTime hasta = fin.atTime(LocalTime.MAX);

        double[] citas = new double[dias];
        for (Cita c : citaRepository.findByFechaHoraBetween(desde, hasta)) {
            if (c.getFechaHora() == null || "CANCELADA".equalsIgnoreCase(c.getEstado())) continue;
            sumar(citas, inicio, c.getFechaHora().toLocalDate(), 1);
        }

        double[] ventas = new double[dias];
        for (Venta v : ventaRepository.findByFechaBetween(desde, hasta)) {
            if (v.getFecha() == null) continue;
            sumar(ventas, inicio, v.getFecha().toLocalDate(), valor(v.getTotal()));
        }

        double[] pagos = new double[dias];
        for (Pago p : pagoRepository.findPagosByFechaRange(desde, hasta)) {
            if (p.getFechaPago() == null || !"PAGADO".equalsIgnoreCase(p.getEstado())) continue;
            sumar(pagos, inicio, p.getFechaPago().toLocalDate(), valor(p.getMonto()));
        }

        double[] ingresos = new double[dias];
        for (int i = 0; i < dias; i++) {
            ingresos[i] = ventas[i] + pagos[i];
        }

        List<String> fechas = new ArrayList<>(dias);
        for (int i = 0; i < dias; i++) {
            fechas.add(inicio.plusDays(i).toString());
        }

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("desde", inicio.toString());
        resultado.put("hasta", fin.toString());
        resultado.put("dias", dias);
        resultado.put("horizonte", HORIZONTE);
        resultado.put("fechas", fechas);
        resultado.put("citas", analizar(citas, inicio, true));
        Map<String, Object> ing = analizar(ingresos, inicio, false);
        ing.put("totalVentas", redondear(Arrays.stream(ventas).sum()));
        ing.put("totalPagos", redondear(Arrays.stream(pagos).sum()));
        resultado.put("ingresos", ing);
        resultado.put("metodo", "Tendencia lineal + patrón por día de la semana (mínimos cuadrados). "
                + "Anomalía: z-score robusto del residuo |z| > " + UMBRAL_Z + ".");
        return resultado;
    }

    private static void sumar(double[] serie, LocalDate inicio, LocalDate fecha, double cantidad) {
        long idx = fecha.toEpochDay() - inicio.toEpochDay();
        if (idx >= 0 && idx < serie.length) {
            serie[(int) idx] += cantidad;
        }
    }

    private static double valor(BigDecimal b) {
        return b != null ? b.doubleValue() : 0d;
    }

    /** Ajusta el modelo, pronostica y detecta anomalías sobre una serie diaria. */
    static Map<String, Object> analizar(double[] y, LocalDate inicio, boolean entero) {
        int n = y.length;
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("valores", redondearTodo(y, entero));
        r.put("total", redondear(Arrays.stream(y).sum()));

        long diasConActividad = Arrays.stream(y).filter(v -> v > 0).count();
        r.put("diasConActividad", diasConActividad);
        if (diasConActividad < DIAS_CON_ACTIVIDAD_MIN) {
            r.put("suficiente", false);
            r.put("pronostico", List.of());
            r.put("anomalias", List.of());
            return r;
        }
        r.put("suficiente", true);

        // dow[i] = 0..6 (lunes..domingo) de cada día del histórico
        int[] dow = new int[n];
        for (int i = 0; i < n; i++) {
            dow[i] = inicio.plusDays(i).getDayOfWeek().getValue() - 1;
        }

        // 1) Tendencia lineal por mínimos cuadrados
        double mediaT = (n - 1) / 2.0;
        double mediaY = Arrays.stream(y).average().orElse(0);
        double sxy = 0, sxx = 0;
        for (int i = 0; i < n; i++) {
            sxy += (i - mediaT) * (y[i] - mediaY);
            sxx += (i - mediaT) * (i - mediaT);
        }
        double b = sxx == 0 ? 0 : sxy / sxx;
        double a = mediaY - b * mediaT;

        // 2) Estacionalidad semanal: media del residuo de la tendencia por día de la semana
        double[] suma = new double[7];
        int[] cuenta = new int[7];
        for (int i = 0; i < n; i++) {
            suma[dow[i]] += y[i] - (a + b * i);
            cuenta[dow[i]]++;
        }
        double[] estacional = new double[7];
        double mediaEst = 0;
        for (int d = 0; d < 7; d++) {
            estacional[d] = cuenta[d] == 0 ? 0 : suma[d] / cuenta[d];
            mediaEst += estacional[d] / 7.0;
        }
        for (int d = 0; d < 7; d++) {
            estacional[d] -= mediaEst; // centrada: no altera el nivel
        }

        // 3) Residuos del modelo completo
        double[] ajustado = new double[n];
        double[] residuo = new double[n];
        double sse = 0;
        for (int i = 0; i < n; i++) {
            ajustado[i] = a + b * i + estacional[dow[i]];
            residuo[i] = y[i] - ajustado[i];
            sse += residuo[i] * residuo[i];
        }
        double sigma = Math.sqrt(sse / Math.max(1, n - 8)); // 2 de tendencia + 6 estacionales libres

        // 4) Pronóstico con intervalo aproximado del 95 %
        List<Map<String, Object>> pronostico = new ArrayList<>();
        for (int h = 1; h <= HORIZONTE; h++) {
            int t = n - 1 + h;
            LocalDate fecha = inicio.plusDays(t);
            double est = a + b * t + estacional[fecha.getDayOfWeek().getValue() - 1];
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("fecha", fecha.toString());
            p.put("valor", redondear(Math.max(0, est), entero));
            p.put("min", redondear(Math.max(0, est - 1.96 * sigma), entero));
            p.put("max", redondear(Math.max(0, est + 1.96 * sigma), entero));
            pronostico.add(p);
        }
        r.put("pronostico", pronostico);
        double totalPronostico = pronostico.stream().mapToDouble(p -> ((Number) p.get("valor")).doubleValue()).sum();
        r.put("totalPronostico", redondear(totalPronostico));
        // Comparación justa: los últimos HORIZONTE días reales contra los próximos HORIZONTE pronosticados
        double ultimos = 0;
        for (int i = Math.max(0, n - HORIZONTE); i < n; i++) ultimos += y[i];
        r.put("totalUltimosDias", redondear(ultimos));
        r.put("tendenciaPorDia", redondear(b));

        // 5) Anomalías con z-score robusto (mediana y MAD de los residuos)
        double mediana = mediana(residuo);
        double[] desv = new double[n];
        for (int i = 0; i < n; i++) desv[i] = Math.abs(residuo[i] - mediana);
        double mad = mediana(desv);
        List<Map<String, Object>> anomalias = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double z;
            if (mad > 1e-9) {
                z = 0.6745 * (residuo[i] - mediana) / mad;
            } else if (sigma > 1e-9) {
                z = (residuo[i] - mediana) / sigma; // serie casi constante: se usa la desviación estándar
            } else {
                continue;
            }
            if (Math.abs(z) > UMBRAL_Z) {
                Map<String, Object> an = new LinkedHashMap<>();
                an.put("indice", i);
                an.put("fecha", inicio.plusDays(i).toString());
                an.put("real", redondear(y[i], entero));
                an.put("esperado", redondear(Math.max(0, ajustado[i]), entero));
                an.put("z", redondear(z));
                an.put("tipo", z > 0 ? "PICO" : "CAIDA");
                anomalias.add(an);
            }
        }
        r.put("anomalias", anomalias);
        return r;
    }

    private static double mediana(double[] v) {
        double[] c = v.clone();
        Arrays.sort(c);
        int m = c.length / 2;
        return c.length % 2 == 0 ? (c[m - 1] + c[m]) / 2.0 : c[m];
    }

    private static List<Number> redondearTodo(double[] v, boolean entero) {
        List<Number> out = new ArrayList<>(v.length);
        for (double d : v) out.add(redondear(d, entero));
        return out;
    }

    private static Number redondear(double v, boolean entero) {
        return entero ? (Number) Math.round(v) : (Number) redondear(v);
    }

    private static double redondear(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
