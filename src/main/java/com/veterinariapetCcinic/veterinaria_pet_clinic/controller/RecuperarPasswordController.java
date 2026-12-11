package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PasswordResetService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PasswordResetService.RecuperacionException;

import jakarta.servlet.http.HttpSession;

/**
 * "¿Olvidaste tu contraseña?" (rutas públicas), en tres pasos:
 * 1) /recuperar-contrasena          → usuario o correo
 * 2) /recuperar-contrasena/codigo   → código de 6 dígitos enviado por correo
 * 3) /recuperar-contrasena/nueva    → nueva contraseña
 */
@Controller
@RequestMapping("/recuperar-contrasena")
public class RecuperarPasswordController {

    static final String SESION_CUENTA = "recuperacion.cuenta";
    static final String SESION_CODIGO_VERIFICADO = "recuperacion.codigoVerificado";

    private final PasswordResetService passwordResetService;

    public RecuperarPasswordController(PasswordResetService passwordResetService) {
        this.passwordResetService = passwordResetService;
    }

    // ---------- Paso 1 ----------

    @GetMapping
    public String paso1(Model model) {
        model.addAttribute("paso", 1);
        return "recuperar-contrasena";
    }

    @PostMapping
    public String enviarCodigo(@RequestParam(name = "usuario", required = false) String usuario,
                               HttpSession session, RedirectAttributes redirectAttributes) {
        String valor = usuario == null ? "" : usuario.trim();
        if (valor.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Ingresa tu usuario o tu correo.");
            return "redirect:/recuperar-contrasena";
        }
        if (valor.length() > 100) {
            redirectAttributes.addFlashAttribute("error", "El dato ingresado es demasiado largo.");
            return "redirect:/recuperar-contrasena";
        }
        passwordResetService.solicitar(valor);
        session.setAttribute(SESION_CUENTA, valor);
        session.removeAttribute(SESION_CODIGO_VERIFICADO);
        return "redirect:/recuperar-contrasena/codigo";
    }

    // ---------- Paso 2 ----------

    @GetMapping("/codigo")
    public String paso2(HttpSession session, Model model) {
        if (session.getAttribute(SESION_CUENTA) == null) {
            return "redirect:/recuperar-contrasena";
        }
        prepararPaso2(model);
        return "recuperar-contrasena";
    }

    @PostMapping("/codigo")
    public String verificar(@RequestParam(name = "codigo", required = false) String codigo,
                            HttpSession session, Model model) {
        Object cuenta = session.getAttribute(SESION_CUENTA);
        if (cuenta == null) {
            return "redirect:/recuperar-contrasena";
        }
        try {
            Long codigoId = passwordResetService.verificarCodigo(cuenta.toString(), codigo);
            session.setAttribute(SESION_CODIGO_VERIFICADO, codigoId);
            return "redirect:/recuperar-contrasena/nueva";
        } catch (RecuperacionException e) {
            model.addAttribute("error", e.getMessage());
        } catch (OptimisticLockingFailureException e) {
            // Dos intentos simultáneos sobre el mismo código: se trata como fallido.
            model.addAttribute("error", PasswordResetService.MSG_CODIGO_INVALIDO);
        }
        prepararPaso2(model);
        return "recuperar-contrasena";
    }

    @PostMapping("/reenviar")
    public String reenviar(HttpSession session, RedirectAttributes redirectAttributes) {
        Object cuenta = session.getAttribute(SESION_CUENTA);
        if (cuenta == null) {
            return "redirect:/recuperar-contrasena";
        }
        passwordResetService.solicitar(cuenta.toString());
        redirectAttributes.addFlashAttribute("info",
                "Si la cuenta está habilitada, enviamos un nuevo código. El anterior ya no es válido.");
        return "redirect:/recuperar-contrasena/codigo";
    }

    // ---------- Paso 3 ----------

    @GetMapping("/nueva")
    public String paso3(HttpSession session, Model model, RedirectAttributes redirectAttributes) {
        Long codigoId = (Long) session.getAttribute(SESION_CODIGO_VERIFICADO);
        if (!passwordResetService.puedeCambiar(codigoId)) {
            return reiniciar(session, redirectAttributes, codigoId != null);
        }
        model.addAttribute("paso", 3);
        return "recuperar-contrasena";
    }

    @PostMapping("/nueva")
    public String cambiar(@RequestParam(name = "password", required = false) String password,
                          @RequestParam(name = "confirmacion", required = false) String confirmacion,
                          HttpSession session, Model model, RedirectAttributes redirectAttributes) {
        Long codigoId = (Long) session.getAttribute(SESION_CODIGO_VERIFICADO);
        if (!passwordResetService.puedeCambiar(codigoId)) {
            return reiniciar(session, redirectAttributes, codigoId != null);
        }
        try {
            passwordResetService.restablecer(codigoId, password, confirmacion);
        } catch (RecuperacionException e) {
            model.addAttribute("paso", 3);
            model.addAttribute("error", e.getMessage());
            return "recuperar-contrasena";
        }
        session.removeAttribute(SESION_CUENTA);
        session.removeAttribute(SESION_CODIGO_VERIFICADO);
        return "redirect:/login?reset";
    }

    // ---------- Apoyo ----------

    private void prepararPaso2(Model model) {
        model.addAttribute("paso", 2);
        model.addAttribute("minutosValidez", PasswordResetService.MINUTOS_VALIDEZ);
        model.addAttribute("maxIntentos", PasswordResetService.MAX_INTENTOS);
        model.addAttribute("segundosReenvio", PasswordResetService.SEGUNDOS_ENTRE_ENVIOS);
    }

    private String reiniciar(HttpSession session, RedirectAttributes redirectAttributes, boolean vencido) {
        session.removeAttribute(SESION_CODIGO_VERIFICADO);
        if (vencido) {
            redirectAttributes.addFlashAttribute("error", PasswordResetService.MSG_SESION_VENCIDA);
        }
        return session.getAttribute(SESION_CUENTA) != null
                ? "redirect:/recuperar-contrasena/codigo"
                : "redirect:/recuperar-contrasena";
    }
}
