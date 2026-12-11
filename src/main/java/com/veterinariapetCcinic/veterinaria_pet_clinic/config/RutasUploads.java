package com.veterinariapetCcinic.veterinaria_pet_clinic.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Carpetas donde se guardan los archivos que suben los usuarios.
 *
 * Todo vive fuera del classpath (por defecto ./uploads, configurable con la
 * variable de entorno UPLOADS_DIR) porque dentro del .jar no existe la carpeta
 * src/ y en Docker se monta un volumen sobre esta ruta para no perder los
 * archivos al recrear el contenedor.
 */
public final class RutasUploads {

    public static final Path BASE = resolverBase();

    public static final Path PERFILES = BASE.resolve("perfiles");
    public static final Path VOUCHERS = BASE.resolve("vouchers-pago");

    /** Se sirve en /Imagen/** junto con las imágenes empaquetadas en static/Imagen. */
    public static final Path IMAGEN = BASE.resolve("Imagen");
    public static final Path MEDICAMENTOS = IMAGEN.resolve("Medicamento");
    public static final Path PRODUCTOS = IMAGEN.resolve("Productos");

    private RutasUploads() {
    }

    private static Path resolverBase() {
        String configurada = System.getenv("UPLOADS_DIR");
        String ruta = (configurada == null || configurada.isBlank()) ? "uploads" : configurada.trim();
        return Paths.get(ruta).toAbsolutePath().normalize();
    }

    /** Crea la carpeta (si falta) y la devuelve como ubicación "file:...//" para un ResourceHandler. */
    public static String comoUbicacionRecurso(Path carpeta) {
        try {
            Files.createDirectories(carpeta);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo crear la carpeta de subidas " + carpeta, e);
        }
        String ubicacion = carpeta.toUri().toString();
        return ubicacion.endsWith("/") ? ubicacion : ubicacion + "/";
    }

    /**
     * Resuelve un nombre de archivo dentro de la carpeta indicada, rechazando
     * cualquier intento de salir de ella (../, rutas absolutas, etc.).
     */
    public static Path resolverDentroDe(Path carpeta, String nombreArchivo) {
        Path ruta = carpeta.resolve(nombreArchivo).normalize();
        if (!ruta.startsWith(carpeta)) {
            throw new IllegalArgumentException("Nombre de archivo inválido.");
        }
        return ruta;
    }
}
