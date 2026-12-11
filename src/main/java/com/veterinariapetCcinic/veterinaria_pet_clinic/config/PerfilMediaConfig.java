package com.veterinariapetCcinic.veterinaria_pet_clinic.config;

import java.nio.file.Path;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sirve los archivos que suben los usuarios (fotos de perfil, portadas e
 * imágenes de productos/medicamentos). Se guardan fuera del classpath (ver
 * {@link RutasUploads}) para que estén disponibles al instante, sin recompilar,
 * y para que sobrevivan dentro de Docker gracias a un volumen.
 */
@Configuration
public class PerfilMediaConfig implements WebMvcConfigurer {

    public static final Path CARPETA_PERFILES = RutasUploads.PERFILES;

    public static final String URL_PUBLICA = "/uploads/perfiles/";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(URL_PUBLICA + "**")
                .addResourceLocations(RutasUploads.comoUbicacionRecurso(CARPETA_PERFILES));

        // Primero lo subido por los usuarios; si no está, las imágenes que vienen
        // empaquetadas en el .jar (logo, QR, medicamentos de ejemplo, etc.).
        registry.addResourceHandler("/Imagen/**")
                .addResourceLocations(
                        RutasUploads.comoUbicacionRecurso(RutasUploads.IMAGEN),
                        "classpath:/static/Imagen/");
    }
}
