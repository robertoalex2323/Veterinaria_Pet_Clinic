document.addEventListener('DOMContentLoaded', function() {
    
    // Funcionalidad para alternar la visibilidad de las contraseñas
    const togglePasswordButtons = document.querySelectorAll('.password-toggle');
    
    togglePasswordButtons.forEach(button => {
        button.addEventListener('click', function() {
            // El input siempre es el elemento anterior al group-text
            const input = this.parentElement.querySelector('input');
            const icon = this.querySelector('i');
            
            if (input.type === 'password') {
                input.type = 'text';
                icon.classList.remove('fa-eye');
                icon.classList.add('fa-eye-slash');
            } else {
                input.type = 'password';
                icon.classList.remove('fa-eye-slash');
                icon.classList.add('fa-eye');
            }
        });
    });

    function setValidityIndicator(indicatorEl, ok) {
        if (!indicatorEl) return;
        indicatorEl.textContent = ok ? '✔' : '✖';
        indicatorEl.classList.toggle('text-success', ok);
        indicatorEl.classList.toggle('text-danger', !ok);
        indicatorEl.setAttribute('aria-label', ok ? 'Cumple' : 'No cumple');
    }

    function ensureRequirementsUI() {
        // Si no existe, creamos el bloque de chequeo debajo de newPassword.
        const newPasswordInput = document.getElementById('newPassword');
        if (!newPasswordInput) return;

        let requirementsBox = document.getElementById('passwordRequirements');
        if (requirementsBox) return;

        requirementsBox = document.createElement('div');
        requirementsBox.id = 'passwordRequirements';
        requirementsBox.className = 'mt-2 small';

        requirementsBox.innerHTML = `
            <div class="fw-bold text-dark mb-1">Fortaleza mínima (para cambiar clave)</div>
            <div class="d-flex gap-2 align-items-center" style="line-height: 1.2;">
                <span id="reqMinLen" class="me-1 text-muted">✖</span>
                <span>Mínimo 6 caracteres</span>
            </div>
            <div class="d-flex gap-2 align-items-center" style="line-height: 1.2;">
                <span id="reqUpper" class="me-1 text-muted">✖</span>
                <span>Al menos una mayúscula</span>
            </div>
            <div class="d-flex gap-2 align-items-center" style="line-height: 1.2;">
                <span id="reqNumber" class="me-1 text-muted">✖</span>
                <span>Al menos un número</span>
            </div>
            <div class="d-flex gap-2 align-items-center" style="line-height: 1.2;">
                <span id="reqSymbol" class="me-1 text-muted">✖</span>
                <span>Al menos un símbolo</span>
            </div>
        `;

        // Inserta justo después del group del newPassword
        // newPasswordInput está dentro del group; lo colocamos después de su contenedor .input-group
        const inputGroup = newPasswordInput.closest('.input-group');
        if (inputGroup && inputGroup.parentElement) {
            inputGroup.parentElement.appendChild(requirementsBox);
        } else {
            newPasswordInput.parentElement.appendChild(requirementsBox);
        }
    }

    function getPasswordChecks(password) {
        const value = password || '';
        const trimmed = value.trim();

        const minLen = trimmed.length >= 6;
        const hasUpper = /[A-Z]/.test(trimmed);
        const hasNumber = /[0-9]/.test(trimmed);
        const hasSymbol = /[^A-Za-z0-9\s]/.test(trimmed);

        return { trimmed, minLen, hasUpper, hasNumber, hasSymbol };
    }

    // UI requirements
    ensureRequirementsUI();

    const newPasswordInput = document.getElementById('newPassword');
    const confirmPasswordInput = document.getElementById('confirmPassword');
    const formSeguridad = document.getElementById('formSeguridad');

    const reqMinLenEl = document.getElementById('reqMinLen');
    const reqUpperEl = document.getElementById('reqUpper');
    const reqNumberEl = document.getElementById('reqNumber');
    const reqSymbolEl = document.getElementById('reqSymbol');

    function updateRequirementsUI(password) {
        const { trimmed, minLen, hasUpper, hasNumber, hasSymbol } = getPasswordChecks(password);

        // Solo mostramos/actualizamos cuando el usuario intenta cambiar (hay contenido real)
        const isChanging = trimmed.length > 0;
        if (!isChanging) {
            setValidityIndicator(reqMinLenEl, false);
            setValidityIndicator(reqUpperEl, false);
            setValidityIndicator(reqNumberEl, false);
            setValidityIndicator(reqSymbolEl, false);
            return;
        }

        setValidityIndicator(reqMinLenEl, minLen);
        setValidityIndicator(reqUpperEl, hasUpper);
        setValidityIndicator(reqNumberEl, hasNumber);
        setValidityIndicator(reqSymbolEl, hasSymbol);
    }

    if (newPasswordInput) {
        newPasswordInput.addEventListener('input', function() {
            updateRequirementsUI(this.value);
        });
    }

    if (confirmPasswordInput) {
        confirmPasswordInput.addEventListener('input', function() {
            // No validamos aquí; el submit maneja.
        });
    }

    // Validación del formulario de contraseña
    if (formSeguridad) {
        formSeguridad.addEventListener('submit', function(e) {
            const currentPass = (document.getElementById('currentPassword')?.value || '');
            const newPass = (newPasswordInput?.value || '');
            const confirmPass = (confirmPasswordInput?.value || '');

            const { trimmed: newTrim, minLen, hasUpper, hasNumber, hasSymbol } = getPasswordChecks(newPass);

            // Si NO se intenta cambiar (vacío o solo espacios), no validamos fortaleza.
            const isChanging = newTrim.length > 0;

            if (isChanging) {
                // Confirmación
                const confirmTrim = (confirmPass || '').trim();
                if (confirmTrim.length === 0) {
                    e.preventDefault();
                    alert('Debes confirmar la nueva contraseña.');
                    if (confirmPasswordInput) confirmPasswordInput.focus();
                    return;
                }

                if (newTrim !== confirmTrim) {
                    e.preventDefault();
                    alert('La nueva contraseña y la confirmación no coinciden.');
                    if (confirmPasswordInput) confirmPasswordInput.focus();
                    return;
                }

                // Fortalezas: mínimas
                if (!minLen) {
                    e.preventDefault();
                    alert('La nueva contraseña debe tener al menos 6 caracteres.');
                    if (newPasswordInput) newPasswordInput.focus();
                    return;
                }

                if (!hasUpper || !hasNumber || !hasSymbol) {
                    e.preventDefault();
                    alert('La nueva contraseña debe incluir al menos una mayúscula, un número y un símbolo.');
                    if (newPasswordInput) newPasswordInput.focus();
                    return;
                }
            } else {
                // Si no se cambia contraseña: validamos confirm igual no usada.
                // No impedimos el submit; el backend decidirá si el currentPassword es requerido.
                // (No cambiamos comportamiento actual del backend).
            }

            // En caso de que todo esté bien, se envía
            // Nota: Copiamos nombre/email en campos ocultos para el endpoint actual.
            const nombreInput = document.getElementById('nombre');
            const emailInput = document.getElementById('email');
            const hiddenNombre = document.getElementById('hiddenNombre');
            const hiddenEmail = document.getElementById('hiddenEmail');

            if (hiddenNombre && nombreInput) hiddenNombre.value = nombreInput.value;
            if (hiddenEmail && emailInput) hiddenEmail.value = emailInput.value;
        });
    }

    initFotoYPortada();
});

/* =====================================================================
   Foto de perfil y portada (estilo red social)
   POST /perfil/media/{foto|portada}          -> { ok, url }
   POST /perfil/media/{foto|portada}/quitar   -> { ok }
   ===================================================================== */
function initFotoYPortada() {
    const inputs = document.querySelectorAll('[data-pf-upload]');
    if (!inputs.length) return;

    const MAX_BYTES = 5 * 1024 * 1024;
    const TIPOS = ['image/jpeg', 'image/png', 'image/webp', 'image/gif'];
    const VERDE = '#1d9e75';

    function avisar(icono, titulo, texto) {
        if (window.Swal) {
            Swal.fire({ icon: icono, title: titulo, text: texto, confirmButtonColor: VERDE });
        } else {
            alert(texto || titulo);
        }
    }

    function toast(texto) {
        if (window.Swal) {
            Swal.fire({ toast: true, position: 'top-end', icon: 'success', title: texto, showConfirmButton: false, timer: 2200, timerProgressBar: true });
        }
    }

    function contenedor(tipo) {
        return document.querySelector(tipo === 'foto' ? '.pf-avatar' : '.pf-cover');
    }

    function imagenDe(tipo) {
        const cont = contenedor(tipo);
        if (!cont) return null;
        let img = cont.querySelector(tipo === 'foto' ? 'img' : '.pf-cover-img');
        if (!img) {
            img = document.createElement('img');
            if (tipo === 'portada') img.className = 'pf-cover-img';
            img.alt = tipo === 'foto' ? 'Foto de perfil' : 'Portada del perfil';
            img.hidden = true;
            cont.prepend(img);
        }
        return img;
    }

    function pintar(tipo, url) {
        const cont = contenedor(tipo);
        const img = imagenDe(tipo);
        if (!cont || !img) return;
        if (url) {
            img.src = url;
            img.hidden = false;
            cont.classList.add('has-image');
        } else {
            img.hidden = true;
            img.removeAttribute('src');
            cont.classList.remove('has-image');
        }
        document.querySelectorAll(`[data-pf-quitar="${tipo}"]`).forEach(b => { b.hidden = !url; });
        const texto = document.querySelector(tipo === 'foto' ? '[data-pf-foto-texto]' : '[data-pf-portada-texto]');
        if (texto) texto.textContent = url
            ? (tipo === 'foto' ? 'Cambiar foto' : 'Cambiar portada')
            : (tipo === 'foto' ? 'Agregar foto' : 'Agregar portada');
    }

    // Si una imagen guardada ya no existe en el servidor, volver a la inicial / degradado
    ['foto', 'portada'].forEach(tipo => {
        const cont = contenedor(tipo);
        const img = cont && cont.querySelector(tipo === 'foto' ? 'img' : '.pf-cover-img');
        if (img) img.addEventListener('error', () => {
            if (img.src && !img.src.startsWith('blob:')) pintar(tipo, null);
        });
    });

    async function enviar(url, datos) {
        const resp = await fetch(url, { method: 'POST', body: datos, headers: { Accept: 'application/json' } });
        let data = {};
        try { data = await resp.json(); } catch (e) { /* respuesta sin JSON */ }
        if (!resp.ok || data.ok === false) throw new Error(data.mensaje || 'No se pudo completar la operación.');
        return data;
    }

    inputs.forEach(input => {
        input.addEventListener('change', async () => {
            const tipo = input.dataset.pfUpload;
            const archivo = input.files && input.files[0];
            input.value = '';
            if (!archivo) return;

            if (!TIPOS.includes(archivo.type)) {
                avisar('warning', 'Formato no válido', 'Selecciona una imagen JPG, PNG, WEBP o GIF.');
                return;
            }
            if (archivo.size > MAX_BYTES) {
                avisar('warning', 'Imagen muy pesada', 'La imagen no debe superar los 5 MB.');
                return;
            }

            const cont = contenedor(tipo);
            const img = imagenDe(tipo);
            const anterior = cont && cont.classList.contains('has-image') ? img.getAttribute('src') : null;
            const vistaPrevia = URL.createObjectURL(archivo);
            pintar(tipo, vistaPrevia);
            cont && cont.classList.add('is-loading');

            try {
                const datos = new FormData();
                datos.append('archivo', archivo);
                const data = await enviar(`/perfil/media/${tipo}`, datos);
                pintar(tipo, data.url);
                toast(tipo === 'foto' ? 'Foto de perfil actualizada' : 'Portada actualizada');
            } catch (e) {
                pintar(tipo, anterior);
                avisar('error', 'No se pudo subir la imagen', e.message);
            } finally {
                cont && cont.classList.remove('is-loading');
                URL.revokeObjectURL(vistaPrevia);
            }
        });
    });

    document.querySelectorAll('[data-pf-quitar]').forEach(boton => {
        boton.addEventListener('click', async () => {
            const tipo = boton.dataset.pfQuitar;
            const nombre = tipo === 'foto' ? 'la foto de perfil' : 'la portada';
            let confirmado;
            if (window.Swal) {
                const r = await Swal.fire({
                    title: `¿Quitar ${nombre}?`,
                    icon: 'question',
                    showCancelButton: true,
                    confirmButtonText: 'Sí, quitar',
                    cancelButtonText: 'Cancelar',
                    confirmButtonColor: '#d92d20',
                    cancelButtonColor: '#667085',
                    reverseButtons: true
                });
                confirmado = r.isConfirmed;
            } else {
                confirmado = confirm(`¿Quitar ${nombre}?`);
            }
            if (!confirmado) return;

            try {
                await enviar(`/perfil/media/${tipo}/quitar`, new FormData());
                pintar(tipo, null);
                toast(tipo === 'foto' ? 'Foto de perfil eliminada' : 'Portada eliminada');
            } catch (e) {
                avisar('error', 'No se pudo quitar la imagen', e.message);
            }
        });
    });
}

