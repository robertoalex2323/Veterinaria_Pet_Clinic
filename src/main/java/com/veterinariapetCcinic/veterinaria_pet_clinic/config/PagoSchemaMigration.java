package com.veterinariapetCcinic.veterinaria_pet_clinic.config;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.veterinariapetCcinic.veterinaria_pet_clinic.service.TarifaService;

/**
 * Ajustes de esquema de pagos que spring.jpa.hibernate.ddl-auto=update no hace por sí solo
 * (update nunca borra restricciones ni cambia tipos de columna). Es idempotente: se puede
 * ejecutar en cada arranque. Solo actúa sobre PostgreSQL; en los tests (H2) el esquema se crea
 * desde cero con las anotaciones.
 *
 * 1. Quita la restricción UNIQUE(cita_id) que dejó el antiguo @OneToOne: impedía volver a cobrar
 *    una cita cuyo pago se anuló.
 * 2. Crea ux_pagos_cita_pagado: índice único PARCIAL, como máximo un pago PAGADO por cita. Es la
 *    garantía final contra el doble cobro aunque haya varias instancias de la aplicación.
 * 3. Convierte pagos.monto de double precision a numeric(12,2).
 * 4. Inicializa las series B001/F001 con el último número emitido.
 */
@Component
@Order(10)
public class PagoSchemaMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PagoSchemaMigration.class);

    private final JdbcTemplate jdbc;
    private final TarifaService tarifaService;

    public PagoSchemaMigration(JdbcTemplate jdbc, TarifaService tarifaService) {
        this.jdbc = jdbc;
        this.tarifaService = tarifaService;
    }

    @Override
    public void run(ApplicationArguments args) {
        tarifaService.crearTarifarioInicialSiVacio();

        String motor = jdbc.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductName());
        if (motor == null || !motor.toLowerCase().contains("postgres")) {
            return;
        }
        paso("quitar UNIQUE(cita_id) del antiguo @OneToOne", this::quitarUnicoCita);
        paso("índice único de un pago PAGADO por cita", this::indiceUnPagoPorCita);
        paso("pagos.monto a numeric(12,2)", this::montoNumerico);
        paso("índice único de comprobante", this::avisarComprobantesDuplicados);
        paso("series de comprobante", this::inicializarSeries);
    }

    private void paso(String nombre, Runnable accion) {
        try {
            accion.run();
        } catch (RuntimeException e) {
            log.error("Migración de pagos [{}] falló: {}", nombre, e.getMessage());
        }
    }

    private void quitarUnicoCita() {
        // Restricciones UNIQUE cuya única columna es cita_id
        List<String> restricciones = jdbc.queryForList("""
                SELECT con.conname
                  FROM pg_constraint con
                  JOIN pg_attribute att ON att.attrelid = con.conrelid AND att.attnum = ALL (con.conkey)
                 WHERE con.conrelid = 'pagos'::regclass AND con.contype = 'u'
                   AND array_length(con.conkey, 1) = 1 AND att.attname = 'cita_id'
                """, String.class);
        for (String nombre : restricciones) {
            jdbc.execute("ALTER TABLE pagos DROP CONSTRAINT \"" + nombre.replace("\"", "") + "\"");
            log.info("Migración de pagos: eliminada la restricción {} (UNIQUE cita_id)", nombre);
        }
        // Índices únicos sueltos sobre cita_id (sin WHERE), distintos del parcial nuevo
        List<String> indices = jdbc.queryForList("""
                SELECT i.relname
                  FROM pg_index x
                  JOIN pg_class i ON i.oid = x.indexrelid
                  JOIN pg_attribute att ON att.attrelid = x.indrelid AND att.attnum = x.indkey[0]
                 WHERE x.indrelid = 'pagos'::regclass AND x.indisunique AND NOT x.indisprimary
                   AND x.indnatts = 1 AND att.attname = 'cita_id' AND x.indpred IS NULL
                """, String.class);
        for (String nombre : indices) {
            jdbc.execute("DROP INDEX IF EXISTS \"" + nombre.replace("\"", "") + "\"");
            log.info("Migración de pagos: eliminado el índice único {} (cita_id)", nombre);
        }
    }

    private void indiceUnPagoPorCita() {
        List<Long> duplicadas = jdbc.queryForList("""
                SELECT cita_id FROM pagos
                 WHERE estado = 'PAGADO' AND cita_id IS NOT NULL
                 GROUP BY cita_id HAVING COUNT(*) > 1
                """, Long.class);
        if (!duplicadas.isEmpty()) {
            log.error("Migración de pagos: las citas {} tienen más de un pago PAGADO. Anule los duplicados "
                    + "y reinicie para activar la protección contra doble cobro.", duplicadas);
            return;
        }
        jdbc.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS ux_pagos_cita_pagado
                    ON pagos (cita_id) WHERE estado = 'PAGADO' AND cita_id IS NOT NULL
                """);
    }

    private void montoNumerico() {
        String tipo = jdbc.queryForObject("""
                SELECT data_type FROM information_schema.columns
                 WHERE table_name = 'pagos' AND column_name = 'monto'
                """, String.class);
        if ("double precision".equals(tipo) || "real".equals(tipo)) {
            jdbc.execute("ALTER TABLE pagos ALTER COLUMN monto TYPE numeric(12,2) USING round(monto::numeric, 2)");
            log.info("Migración de pagos: monto convertido a numeric(12,2)");
        }
    }

    private void avisarComprobantesDuplicados() {
        List<String> repetidos = jdbc.queryForList("""
                SELECT comprobante FROM pagos WHERE comprobante IS NOT NULL
                 GROUP BY comprobante HAVING COUNT(*) > 1
                """, String.class);
        if (!repetidos.isEmpty()) {
            log.error("Migración de pagos: comprobantes repetidos {}. No se puede crear el índice único de "
                    + "pagos.comprobante hasta corregirlos (los nuevos ya usan series sin repetición).", repetidos);
            return;
        }
        // ddl-auto=update no agrega UNIQUE a una columna que ya existía
        jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS ux_pagos_comprobante ON pagos (comprobante)");
    }

    private void inicializarSeries() {
        for (String serie : List.of("B001", "F001")) {
            jdbc.update("""
                    INSERT INTO series_comprobante (serie, ultimo_numero)
                    SELECT ?, COALESCE(MAX(CAST(substring(comprobante FROM 6) AS BIGINT)), 0)
                      FROM pagos WHERE comprobante ~ ('^' || ? || '-[0-9]+$')
                    ON CONFLICT (serie) DO NOTHING
                    """, serie, serie);
        }
    }
}
