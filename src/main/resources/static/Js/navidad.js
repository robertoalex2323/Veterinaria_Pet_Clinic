/*
 * Decoración navideña temporal (1 de diciembre – 6 de enero).
 * Fuera de esas fechas no hace nada: no hay que quitarla a mano.
 *
 * Uso: <script th:src="@{/Js/navidad.js}"></script>
 *   Siempre: gorro navideño sobre el logo del sidebar (todos los roles) y del login.
 *   data-guirnalda (opcional) agrega la guirnalda de luces a la barra superior.
 *   data-nieve     (opcional) selector del contenedor donde cae nieve.
 *   data-banner    (opcional) selector donde se inserta el saludo descartable.
 *
 * Para probar fuera de temporada: ?navidad=1 (activar) o ?navidad=0 (desactivar)
 * en la URL; se recuerda durante la sesión del navegador.
 */
(function () {
    'use strict';

    var script = document.currentScript;

    function enTemporada(fecha) {
        var mes = fecha.getMonth(), dia = fecha.getDate();
        return (mes === 11 && dia >= 1) || (mes === 0 && dia <= 6);
    }

    function forzado() {
        var p = new URLSearchParams(location.search).get('navidad');
        if (p === '1' || p === '0') sessionStorage.setItem('navidad', p);
        return sessionStorage.getItem('navidad');
    }

    var f = forzado();
    if (f === '0' || (f !== '1' && !enTemporada(new Date()))) return;

    // Año de la temporada (la de dic-2026 a ene-2027 es "2026")
    var hoy = new Date();
    var temporada = hoy.getMonth() === 0 ? hoy.getFullYear() - 1 : hoy.getFullYear();
    var sinMovimiento = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    function iniciar() {
        document.documentElement.classList.add('es-navidad');
        ponerGorros();
        if (script && script.hasAttribute('data-guirnalda')) ponerGuirnaldas();
        ponerSaludoLogin();
        if (script && script.dataset.banner) ponerBanner(script.dataset.banner);
        if (script && script.dataset.nieve && !sinMovimiento) ponerNieve(script.dataset.nieve);
    }

    function crearGorro() {
        var gorro = document.createElement('span');
        gorro.className = 'nav-gorro';
        gorro.setAttribute('aria-hidden', 'true');
        gorro.appendChild(document.createElement('b'));
        return gorro;
    }

    // Gorro sobre el logo de cada sidebar y del login
    function ponerGorros() {
        var logos = [
            '.sidebar-logo img',          // recepcionista, admin, farmacéutico, vendedor
            '.sidebar a.logo > img',      // veterinaria
            '.logo-wrapper .logo'         // login
        ].join(',');
        document.querySelectorAll(logos).forEach(function (img) {
            if (img.parentElement.classList.contains('nav-gorro-wrap')) return;
            var wrap = document.createElement('span');
            wrap.className = 'nav-gorro-wrap';
            img.parentNode.insertBefore(wrap, img);
            wrap.appendChild(img);
            wrap.appendChild(crearGorro());
        });
        // Insignia de la huella en la tarjeta del login
        document.querySelectorAll('.paw-badge').forEach(function (b) {
            if (!b.querySelector('.nav-gorro')) b.appendChild(crearGorro());
        });
    }

    // Saludo festivo en el login, sobre el subtítulo de la marca
    function ponerSaludoLogin() {
        var sub = document.querySelector('.login-left .brand-sub');
        if (!sub || document.querySelector('.nav-pill-fiestas')) return;
        var pill = document.createElement('span');
        pill.className = 'nav-pill-fiestas';
        pill.innerHTML = '<i class="fas fa-snowflake"></i> ¡Felices fiestas! <i class="fas fa-gift"></i>';
        sub.parentNode.insertBefore(pill, sub);
    }

    // Guirnalda de luces bajo la barra superior / arriba del panel del login
    function ponerGuirnaldas() {
        document.querySelectorAll('.navbar-custom, .login-left').forEach(function (cont) {
            if (cont.querySelector('.nav-guirnalda')) return;
            var g = document.createElement('div');
            g.className = 'nav-guirnalda';
            g.setAttribute('aria-hidden', 'true');
            for (var i = 0; i < 40; i++) g.appendChild(document.createElement('i'));
            cont.appendChild(g);
        });
    }

    // Saludo descartable (se oculta por toda la temporada al cerrarlo)
    function ponerBanner(selector) {
        var destino = document.querySelector(selector);
        var clave = 'navidad-banner-' + temporada;
        if (!destino || localStorage.getItem(clave)) return;

        var b = document.createElement('div');
        b.className = 'nav-banner';
        b.setAttribute('role', 'status');
        b.innerHTML =
            '<span class="nav-banner-icon"><i class="fas fa-tree"></i></span>' +
            '<div><strong>¡Felices fiestas de parte de Pet Clinic!</strong>' +
            '<small>Recuerda confirmar con los clientes los horarios especiales de fin de año.</small></div>' +
            '<button type="button" class="nav-banner-close" aria-label="Cerrar saludo"><i class="fas fa-xmark"></i></button>';
        b.querySelector('button').addEventListener('click', function () {
            localStorage.setItem(clave, '1');
            b.classList.add('saliendo');
            setTimeout(function () { b.remove(); }, 250);
        });
        destino.insertBefore(b, destino.firstChild);
    }

    // Nieve ligera en un contenedor (canvas, sin bloquear clics)
    function ponerNieve(selector) {
        var cont = document.querySelector(selector);
        if (!cont) return;

        var canvas = document.createElement('canvas');
        canvas.className = 'nav-nieve';
        canvas.setAttribute('aria-hidden', 'true');
        cont.appendChild(canvas);

        var ctx = canvas.getContext('2d'), copos = [], w = 0, h = 0, dpr = window.devicePixelRatio || 1;

        function medir() {
            w = cont.clientWidth; h = cont.clientHeight;
            canvas.width = w * dpr; canvas.height = h * dpr;
            canvas.style.width = w + 'px'; canvas.style.height = h + 'px';
            ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
        }
        function nuevo(arriba) {
            return {
                x: Math.random() * w,
                y: arriba ? -10 : Math.random() * h,
                r: 1 + Math.random() * 2.4,
                v: .3 + Math.random() * .7,
                fase: Math.random() * Math.PI * 2,
                a: .45 + Math.random() * .5
            };
        }

        medir();
        var cantidad = Math.min(70, Math.round(w * h / 9000));
        for (var i = 0; i < cantidad; i++) copos.push(nuevo(false));
        window.addEventListener('resize', medir);

        function cuadro() {
            if (!document.hidden) {
                ctx.clearRect(0, 0, w, h);
                for (var i = 0; i < copos.length; i++) {
                    var c = copos[i];
                    c.y += c.v;
                    c.fase += .01;
                    c.x += Math.sin(c.fase) * .35;
                    if (c.y > h + 5) copos[i] = nuevo(true);
                    ctx.beginPath();
                    ctx.arc(c.x, c.y, c.r, 0, Math.PI * 2);
                    ctx.fillStyle = 'rgba(255,255,255,' + c.a + ')';
                    ctx.fill();
                }
            }
            requestAnimationFrame(cuadro);
        }
        requestAnimationFrame(cuadro);
    }

    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', iniciar);
    else iniciar();
})();
