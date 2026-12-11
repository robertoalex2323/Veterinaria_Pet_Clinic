package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.CodigoRecuperacion;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.CodigoRecuperacionRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;

/**
 * "¿Olvidaste tu contraseña?" con código de verificación por correo, en tres pasos:
 * <ol>
 *   <li>{@link #solicitar}: genera un código de 6 dígitos y lo envía al correo del usuario.</li>
 *   <li>{@link #verificarCodigo}: comprueba el código (máximo {@value #MAX_INTENTOS} intentos).</li>
 *   <li>{@link #restablecer}: guarda la nueva contraseña y anula el código.</li>
 * </ol>
 * Los mensajes no revelan si una cuenta existe.
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    public static final int MINUTOS_VALIDEZ = 10;
    public static final int MAX_INTENTOS = 5;
    public static final int SEGUNDOS_ENTRE_ENVIOS = 60;
    /** Tiempo para escribir la nueva contraseña una vez verificado el código. */
    private static final int MINUTOS_PARA_CAMBIAR = 10;
    private static final int PASSWORD_MIN = 6;
    private static final int PASSWORD_MAX = 72; // límite de BCrypt
    private static final Pattern FORMATO_CODIGO = Pattern.compile("^\\d{6}$");

    public static final String MSG_CODIGO_INVALIDO =
            "El código es incorrecto o ya venció. Revisa tu correo o solicita uno nuevo.";
    public static final String MSG_SESION_VENCIDA =
            "El tiempo para cambiar la contraseña terminó. Solicita un nuevo código.";

    /** Error con un mensaje apto para mostrar al usuario. */
    public static class RecuperacionException extends RuntimeException {
        public RecuperacionException(String mensaje) {
            super(mensaje);
        }
    }

    private final SecureRandom random = new SecureRandom();
    private final UsuarioRepository usuarioRepository;
    private final CodigoRecuperacionRepository codigoRepository;
    private final PasswordEncoder passwordEncoder;
    private final NotificacionService notificacionService;
    private final AuditLogService auditLogService;

    public PasswordResetService(UsuarioRepository usuarioRepository,
                                CodigoRecuperacionRepository codigoRepository,
                                PasswordEncoder passwordEncoder,
                                NotificacionService notificacionService,
                                AuditLogService auditLogService) {
        this.usuarioRepository = usuarioRepository;
        this.codigoRepository = codigoRepository;
        this.passwordEncoder = passwordEncoder;
        this.notificacionService = notificacionService;
        this.auditLogService = auditLogService;
    }

    // ===================== Paso 1: enviar código =====================

    /**
     * Si el usuario o correo pertenece a una cuenta activa con correo registrado, le envía un código nuevo
     * (y anula los anteriores). Si no, no hace nada: el llamador siempre muestra el mismo mensaje.
     */
    @Transactional
    public void solicitar(String usuarioOCorreo) {
        Optional<Usuario> encontrado = buscarCuenta(usuarioOCorreo);
        if (encontrado.isEmpty()) {
            log.info("Recuperación de contraseña: no hay una cuenta habilitada para el dato ingresado.");
            return;
        }
        Usuario usuario = encontrado.get();
        if (usuario.getEmail() == null || usuario.getEmail().isBlank()) {
            log.warn("Recuperación de contraseña: el usuario {} no tiene correo registrado.", usuario.getUsername());
            return;
        }

        LocalDateTime ahora = LocalDateTime.now();
        if (codigoRepository.existsByUsuarioAndCreadoEnAfter(usuario, ahora.minusSeconds(SEGUNDOS_ENTRE_ENVIOS))) {
            log.info("Recuperación de contraseña: el usuario {} pidió otro código hace menos de {} s.",
                    usuario.getUsername(), SEGUNDOS_ENTRE_ENVIOS);
            return;
        }

        anularPendientes(usuario, ahora);

        String codigo = String.format("%06d", random.nextInt(1_000_000));
        LocalDateTime expira = ahora.plusMinutes(MINUTOS_VALIDEZ);
        codigoRepository.save(new CodigoRecuperacion(usuario, passwordEncoder.encode(codigo), ahora, expira));
        auditLogService.registrar("SOLICITAR_CODIGO_RECUPERACION", "Usuario", usuario.getId(), usuario.getUsername(),
                "Solicitó un código para recuperar su contraseña");

        String email = usuario.getEmail();
        String nombre = usuario.getNombre();
        String username = usuario.getUsername();
        // En segundo plano: la respuesta tarda lo mismo exista o no la cuenta.
        CompletableFuture.runAsync(() -> notificacionService.enviarCodigoRecuperacion(
                email, nombre, username, codigo, ahora, expira));
    }

    // ===================== Paso 2: verificar código =====================

    /**
     * Comprueba el código. Si es correcto devuelve el id del código verificado (se guarda en la sesión
     * para el paso 3). Cada fallo suma un intento; al llegar a {@value #MAX_INTENTOS} el código se anula.
     */
    @Transactional(noRollbackFor = RecuperacionException.class)
    public Long verificarCodigo(String usuarioOCorreo, String codigo) {
        String limpio = codigo == null ? "" : codigo.replaceAll("\\s", "");
        if (!FORMATO_CODIGO.matcher(limpio).matches()) {
            throw new RecuperacionException("Ingresa los 6 dígitos del código.");
        }

        LocalDateTime ahora = LocalDateTime.now();
        CodigoRecuperacion registro = buscarCuenta(usuarioOCorreo)
                .flatMap(codigoRepository::findFirstByUsuarioAndUsadoEnIsNullOrderByCreadoEnDesc)
                .filter(c -> c.estaVigente(ahora) && c.getVerificadoEn() == null)
                .orElseThrow(() -> new RecuperacionException(MSG_CODIGO_INVALIDO));

        if (!passwordEncoder.matches(limpio, registro.getCodigoHash())) {
            if (registro.sumarIntento() >= MAX_INTENTOS) {
                registro.setUsadoEn(ahora);
                log.warn("Recuperación de contraseña: código anulado por exceso de intentos (usuario {}).",
                        registro.getUsuario().getUsername());
            }
            codigoRepository.saveAndFlush(registro);
            throw new RecuperacionException(MSG_CODIGO_INVALIDO);
        }

        registro.setVerificadoEn(ahora);
        registro.setExpiraEn(ahora.plusMinutes(MINUTOS_PARA_CAMBIAR));
        codigoRepository.saveAndFlush(registro);
        return registro.getId();
    }

    // ===================== Paso 3: nueva contraseña =====================

    @Transactional(readOnly = true)
    public boolean puedeCambiar(Long codigoId) {
        return buscarVerificado(codigoId, LocalDateTime.now()).isPresent();
    }

    @Transactional
    public void restablecer(Long codigoId, String nuevaPassword, String confirmacion) {
        LocalDateTime ahora = LocalDateTime.now();
        CodigoRecuperacion registro = buscarVerificado(codigoId, ahora)
                .orElseThrow(() -> new RecuperacionException(MSG_SESION_VENCIDA));

        validarPassword(nuevaPassword, confirmacion);

        Usuario usuario = registro.getUsuario();
        if (!cuentaHabilitada(usuario)) {
            throw new RecuperacionException(MSG_SESION_VENCIDA);
        }
        usuario.setPassword(passwordEncoder.encode(nuevaPassword));
        usuario.setPasswordResetAt(ahora);
        usuario.setFechaActualizacion(ahora);
        usuario.setEditadoPor(usuario.getUsername());
        usuarioRepository.save(usuario);

        anularPendientes(usuario, ahora);
        auditLogService.registrar("RECUPERAR_PASSWORD", "Usuario", usuario.getId(), usuario.getUsername(),
                "Restableció su contraseña con un código enviado por correo");
    }

    // ===================== Apoyo =====================

    private Optional<CodigoRecuperacion> buscarVerificado(Long codigoId, LocalDateTime ahora) {
        if (codigoId == null) {
            return Optional.empty();
        }
        return codigoRepository.findById(codigoId)
                .filter(c -> c.getVerificadoEn() != null && c.estaVigente(ahora));
    }

    private Optional<Usuario> buscarCuenta(String usuarioOCorreo) {
        String valor = usuarioOCorreo == null ? "" : usuarioOCorreo.trim();
        if (valor.isEmpty() || valor.length() > 100) {
            return Optional.empty();
        }
        Optional<Usuario> usuario = valor.contains("@")
                ? usuarioRepository.findFirstByEmailIgnoreCase(valor)
                : usuarioRepository.findByUsername(valor);
        return usuario.filter(PasswordResetService::cuentaHabilitada);
    }

    private static boolean cuentaHabilitada(Usuario u) {
        return Boolean.TRUE.equals(u.getActivo()) && !Boolean.TRUE.equals(u.getBloqueado());
    }

    private void anularPendientes(Usuario usuario, LocalDateTime ahora) {
        codigoRepository.findByUsuarioAndUsadoEnIsNull(usuario).forEach(c -> c.setUsadoEn(ahora));
    }

    static void validarPassword(String password, String confirmacion) {
        if (password == null || password.length() < PASSWORD_MIN) {
            throw new RecuperacionException("La contraseña debe tener al menos " + PASSWORD_MIN + " caracteres.");
        }
        if (password.length() > PASSWORD_MAX) {
            throw new RecuperacionException("La contraseña no puede superar los " + PASSWORD_MAX + " caracteres.");
        }
        if (password.isBlank()) {
            throw new RecuperacionException("La contraseña no puede estar formada solo por espacios.");
        }
        if (!password.equals(confirmacion)) {
            throw new RecuperacionException("Las contraseñas no coinciden.");
        }
    }
}
