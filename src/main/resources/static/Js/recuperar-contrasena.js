/* Recuperar contraseña: casillas del código, reenvío con espera, fuerza y confirmación de contraseña. */
(function () {
    'use strict';

    // ===== Paso 2: código de 6 dígitos =====
    var formCodigo = document.getElementById('formCodigo');
    if (formCodigo) {
        var casillas = Array.prototype.slice.call(formCodigo.querySelectorAll('.rc-otp-input'));
        var oculto = document.getElementById('codigo');
        var btnVerificar = document.getElementById('btnVerificar');
        var grupo = formCodigo.querySelector('.rc-otp');

        var actualizar = function () {
            var valor = casillas.map(function (c) { return c.value; }).join('');
            oculto.value = valor;
            btnVerificar.disabled = !/^\d{6}$/.test(valor);
            casillas.forEach(function (c) { c.classList.toggle('filled', c.value !== ''); });
            grupo.classList.remove('error');
            return valor;
        };

        var repartir = function (texto, desde) {
            var digitos = (texto || '').replace(/\D/g, '').slice(0, 6 - desde).split('');
            digitos.forEach(function (d, i) { casillas[desde + i].value = d; });
            var siguiente = Math.min(desde + digitos.length, 5);
            casillas[siguiente].focus();
            if (actualizar().length === 6) {
                formCodigo.requestSubmit ? formCodigo.requestSubmit() : formCodigo.submit();
            }
        };

        casillas.forEach(function (casilla, i) {
            casilla.addEventListener('input', function () {
                var limpio = casilla.value.replace(/\D/g, '');
                if (limpio.length > 1) { // autocompletado del sistema o pegado en una casilla
                    casilla.value = '';
                    repartir(limpio, i);
                    return;
                }
                casilla.value = limpio;
                if (limpio && i < 5) { casillas[i + 1].focus(); }
                if (actualizar().length === 6) {
                    formCodigo.requestSubmit ? formCodigo.requestSubmit() : formCodigo.submit();
                }
            });
            casilla.addEventListener('keydown', function (e) {
                if (e.key === 'Backspace' && !casilla.value && i > 0) {
                    casillas[i - 1].value = '';
                    casillas[i - 1].focus();
                    actualizar();
                    e.preventDefault();
                } else if (e.key === 'ArrowLeft' && i > 0) {
                    casillas[i - 1].focus();
                } else if (e.key === 'ArrowRight' && i < 5) {
                    casillas[i + 1].focus();
                }
            });
            casilla.addEventListener('paste', function (e) {
                e.preventDefault();
                repartir((e.clipboardData || window.clipboardData).getData('text'), i);
            });
            casilla.addEventListener('focus', function () { casilla.select(); });
        });

        formCodigo.addEventListener('submit', function (e) {
            if (!/^\d{6}$/.test(actualizar())) {
                e.preventDefault();
                grupo.classList.add('error');
                return;
            }
            btnVerificar.disabled = true;
            btnVerificar.querySelector('.btn-text').textContent = 'Verificando...';
        });

        if (document.querySelector('.alert-error')) {
            grupo.classList.add('error');
        }
        casillas[0].focus();

        // Reenviar: espera antes de poder pedir otro código
        var btnReenviar = document.getElementById('btnReenviar');
        if (btnReenviar) {
            var restante = parseInt(btnReenviar.getAttribute('data-segundos'), 10) || 60;
            var textoOriginal = btnReenviar.textContent;
            btnReenviar.disabled = true;
            var tick = function () {
                if (restante <= 0) {
                    btnReenviar.disabled = false;
                    btnReenviar.textContent = textoOriginal;
                    return;
                }
                btnReenviar.textContent = textoOriginal + ' (' + restante + ' s)';
                restante -= 1;
                setTimeout(tick, 1000);
            };
            tick();
        }
    }

    // ===== Paso 3: nueva contraseña =====
    var formNueva = document.getElementById('formNueva');
    if (formNueva) {
        var pass = document.getElementById('password');
        var conf = document.getElementById('confirmacion');
        var barra = document.getElementById('barraFuerza');
        var textoFuerza = document.getElementById('textoFuerza');
        var errorConf = document.getElementById('errorConfirmacion');

        document.querySelectorAll('[data-toggle]').forEach(function (btn) {
            btn.addEventListener('click', function () {
                var input = document.getElementById(btn.getAttribute('data-toggle'));
                var mostrar = input.type === 'password';
                input.type = mostrar ? 'text' : 'password';
                btn.querySelector('i').className = mostrar ? 'fa-regular fa-eye-slash' : 'fa-regular fa-eye';
                btn.setAttribute('aria-label', mostrar ? 'Ocultar contraseña' : 'Mostrar contraseña');
            });
        });

        var niveles = [
            { ancho: '0%', color: 'transparent', texto: '' },
            { ancho: '25%', color: '#DC2626', texto: 'Débil' },
            { ancho: '50%', color: '#F59E0B', texto: 'Aceptable' },
            { ancho: '75%', color: '#10B981', texto: 'Buena' },
            { ancho: '100%', color: '#059669', texto: 'Fuerte' }
        ];
        pass.addEventListener('input', function () {
            var v = pass.value;
            var puntos = 0;
            if (v.length >= 6) puntos++;
            if (v.length >= 10) puntos++;
            if (/[A-Z]/.test(v) && /[a-z]/.test(v)) puntos++;
            if (/\d/.test(v) && /[^A-Za-z0-9]/.test(v)) puntos++;
            var nivel = v ? Math.max(1, puntos) : 0;
            barra.style.width = niveles[nivel].ancho;
            barra.style.background = niveles[nivel].color;
            textoFuerza.textContent = v.length > 0 && v.length < 6
                ? 'Mínimo 6 caracteres'
                : (niveles[nivel].texto ? 'Seguridad: ' + niveles[nivel].texto : '');
        });

        var revisar = function () {
            errorConf.textContent = conf.value && conf.value !== pass.value ? 'Las contraseñas no coinciden.' : '';
        };
        conf.addEventListener('input', revisar);
        pass.addEventListener('input', function () { if (conf.value) revisar(); });

        formNueva.addEventListener('submit', function (e) {
            if (pass.value.length < 6) {
                e.preventDefault();
                textoFuerza.textContent = 'Mínimo 6 caracteres';
                pass.focus();
            } else if (pass.value !== conf.value) {
                e.preventDefault();
                revisar();
                conf.focus();
            }
        });
    }
})();
