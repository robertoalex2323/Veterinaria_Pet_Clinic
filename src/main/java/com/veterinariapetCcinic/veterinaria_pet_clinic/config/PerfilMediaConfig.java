package com.veterinariapetCcinic.veterinaria_pet_clinic.config;

import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sirve las fotos de perfil y portadas que suben los usuarios.
 * Se guardan fuera del classpath (carpeta uploads/perfiles) para que
 * estén disponibles al instante, sin recompilar ni reiniciar.
 */
@Configuration
public class PerfilMediaConfig implements WebMvcConfigurer {

    public static final Path CARPETA_PERFILES =
            Paths.get("uploads", "perfiles").toAbsolutePath().normalize();

    public static final String URL_PUBLICA = "/uploads/perfiles/";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // toUri() solo agrega la "/" final si la carpeta ya existe; sin ella Spring
        // la trataría como un archivo y no serviría nada de su contenido.
        String ubicacion = CARPETA_PERFILES.toUri().toString();
        if (!ubicacion.endsWith("/")) {
            ubicacion += "/";
        }
        registry.addResourceHandler(URL_PUBLICA + "**")
                .addResourceLocations(ubicacion);
    }
}
