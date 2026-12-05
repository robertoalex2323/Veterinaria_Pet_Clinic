package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.veterinariapetCcinic.veterinaria_pet_clinic.config.PerfilMediaConfig;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;

/**
 * Foto de perfil y portada del usuario autenticado (cualquier rol).
 *
 *   POST /perfil/media/foto            (archivo)  -> { url }
 *   POST /perfil/media/portada         (archivo)  -> { url }
 *   POST /perfil/media/foto/quitar                -> { url: null }
 *   POST /perfil/media/portada/quitar             -> { url: null }
 *
 * Solo modifica al propio usuario: el username se toma de la sesión.
 */
@RestController
@RequestMapping("/perfil/media")
public class PerfilMediaController {

    private static final long TAMANO_MAXIMO = 5L * 1024 * 1024; // 5 MB
    private static final Set<String> EXTENSIONES = Set.of("jpg", "jpeg", "png", "webp", "gif");

    private final UsuarioRepository usuarioRepository;

    public PerfilMediaController(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @PostMapping("/{tipo}")
    public ResponseEntity<Map<String, Object>> subir(@PathVariable String tipo,
                                                     @RequestParam("archivo") MultipartFile archivo) {
        if (!esTipoValido(tipo)) {
            return error("Tipo de imagen no válido.");
        }
        Usuario usuario = usuarioActual();
        if (usuario == null) {
            return ResponseEntity.status(401).body(Map.of("ok", false, "mensaje", "Sesión no válida."));
        }
        try {
            String url = guardar(archivo, tipo);
            String anterior = "foto".equals(tipo) ? usuario.getFotoUrl() : usuario.getPortadaUrl();
            if ("foto".equals(tipo)) {
                usuario.setFotoUrl(url);
            } else {
                usuario.setPortadaUrl(url);
            }
            usuario.setFechaActualizacion(LocalDateTime.now());
            usuarioRepository.save(usuario);
            borrarArchivo(anterior);
            return ResponseEntity.ok(Map.of("ok", true, "url", url));
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (IOException e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("ok", false, "mensaje", "No se pudo guardar la imagen."));
        }
    }

    @PostMapping("/{tipo}/quitar")
    public ResponseEntity<Map<String, Object>> quitar(@PathVariable String tipo) {
        if (!esTipoValido(tipo)) {
            return error("Tipo de imagen no válido.");
        }
        Usuario usuario = usuarioActual();
        if (usuario == null) {
            return ResponseEntity.status(401).body(Map.of("ok", false, "mensaje", "Sesión no válida."));
        }
        String anterior;
        if ("foto".equals(tipo)) {
            anterior = usuario.getFotoUrl();
            usuario.setFotoUrl(null);
        } else {
            anterior = usuario.getPortadaUrl();
            usuario.setPortadaUrl(null);
        }
        usuario.setFechaActualizacion(LocalDateTime.now());
        usuarioRepository.save(usuario);
        borrarArchivo(anterior);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    // ------------------------------------------------------------------

    private static boolean esTipoValido(String tipo) {
        return "foto".equals(tipo) || "portada".equals(tipo);
    }

    private static ResponseEntity<Map<String, Object>> error(String mensaje) {
        return ResponseEntity.badRequest().body(Map.of("ok", false, "mensaje", mensaje));
    }

    private Usuario usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return null;
        }
        return usuarioRepository.findByUsername(auth.getName()).orElse(null);
    }

    private String guardar(MultipartFile archivo, String tipo) throws IOException {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("Selecciona una imagen.");
        }
        if (archivo.getSize() > TAMANO_MAXIMO) {
            throw new IllegalArgumentException("La imagen supera el tamaño máximo (5 MB).");
        }
        String contentType = archivo.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("image/")) {
            throw new IllegalArgumentException("El archivo debe ser una imagen (JPG, PNG, WEBP o GIF).");
        }
        String original = archivo.getOriginalFilename();
        String extension = original != null && original.contains(".")
                ? original.substring(original.lastIndexOf('.') + 1).toLowerCase()
                : "";
        if (!EXTENSIONES.contains(extension)) {
            throw new IllegalArgumentException("Formato no permitido. Usa JPG, PNG, WEBP o GIF.");
        }
        if (!pareceImagen(archivo)) {
            throw new IllegalArgumentException("El archivo no es una imagen válida.");
        }

        Path carpeta = PerfilMediaConfig.CARPETA_PERFILES;
        Files.createDirectories(carpeta);
        String nombre = tipo + "-" + UUID.randomUUID() + "." + extension;
        Path destino = carpeta.resolve(nombre).normalize();
        if (!destino.startsWith(carpeta)) {
            throw new IllegalArgumentException("Nombre de archivo inválido.");
        }
        try (InputStream in = archivo.getInputStream()) {
            Files.copy(in, destino);
        }
        return PerfilMediaConfig.URL_PUBLICA + nombre;
    }

    /** Comprueba la firma de los primeros bytes (JPG, PNG, GIF, WEBP). */
    private static boolean pareceImagen(MultipartFile archivo) throws IOException {
        byte[] b = new byte[12];
        int n;
        try (InputStream in = archivo.getInputStream()) {
            n = in.readNBytes(b, 0, b.length);
        }
        if (n < 4) return false;
        boolean jpg = (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
        boolean png = (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
        boolean gif = b[0] == 'G' && b[1] == 'I' && b[2] == 'F';
        boolean webp = n >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
        return jpg || png || gif || webp;
    }

    /** Borra el archivo anterior solo si pertenece a la carpeta de perfiles. */
    private static void borrarArchivo(String url) {
        if (url == null || !url.startsWith(PerfilMediaConfig.URL_PUBLICA)) {
            return;
        }
        Path carpeta = PerfilMediaConfig.CARPETA_PERFILES;
        Path archivo = carpeta.resolve(url.substring(PerfilMediaConfig.URL_PUBLICA.length())).normalize();
        if (!archivo.startsWith(carpeta)) {
            return;
        }
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException ignored) {
            // No es crítico: el archivo huérfano no afecta al usuario.
        }
    }
}
