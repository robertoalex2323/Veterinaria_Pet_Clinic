// Sidebar responsivo: en móvil (<= 768px) el menú lateral se oculta y se abre con el botón ☰.
(function () {
    const MOBILE_QUERY = window.matchMedia('(max-width: 768px)');

    function init() {
        const sidebar = document.querySelector('.sidebar');
        const navbar = document.querySelector('.navbar-custom');
        if (!sidebar || !navbar || document.querySelector('.sidebar-toggle')) return;

        if (!sidebar.id) sidebar.id = 'appSidebar';

        // Botón hamburguesa al inicio de la barra superior
        const toggle = document.createElement('button');
        toggle.type = 'button';
        toggle.className = 'sidebar-toggle';
        toggle.setAttribute('aria-label', 'Abrir menú');
        toggle.setAttribute('aria-controls', sidebar.id);
        toggle.setAttribute('aria-expanded', 'false');
        toggle.innerHTML = '<i class="fas fa-bars"></i>';

        const row = navbar.querySelector('.d-flex') || navbar;
        const titulo = row.firstElementChild;
        if (titulo && row !== navbar) {
            // Agrupa botón + título para que queden juntos a la izquierda
            const grupo = document.createElement('div');
            grupo.className = 'd-flex align-items-center';
            grupo.style.minWidth = '0';
            row.insertBefore(grupo, titulo);
            grupo.appendChild(toggle);
            grupo.appendChild(titulo);
        } else {
            row.insertBefore(toggle, row.firstChild);
        }

        // Fondo oscuro para cerrar al tocar fuera
        const overlay = document.createElement('div');
        overlay.className = 'sidebar-overlay';
        document.body.appendChild(overlay);

        function abrir() {
            document.body.classList.add('sidebar-open');
            toggle.setAttribute('aria-expanded', 'true');
            toggle.setAttribute('aria-label', 'Cerrar menú');
            toggle.innerHTML = '<i class="fas fa-times"></i>';
        }

        function cerrar() {
            document.body.classList.remove('sidebar-open');
            toggle.setAttribute('aria-expanded', 'false');
            toggle.setAttribute('aria-label', 'Abrir menú');
            toggle.innerHTML = '<i class="fas fa-bars"></i>';
        }

        toggle.addEventListener('click', function () {
            document.body.classList.contains('sidebar-open') ? cerrar() : abrir();
        });
        overlay.addEventListener('click', cerrar);
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape') cerrar();
        });
        // Al elegir una opción en móvil se cierra el menú
        sidebar.addEventListener('click', function (e) {
            if (MOBILE_QUERY.matches && e.target.closest('a')) cerrar();
        });
        // Si se agranda la pantalla (girar tablet, etc.) se limpia el estado
        MOBILE_QUERY.addEventListener('change', function (e) {
            if (!e.matches) cerrar();
        });

        // En tablet (barra de iconos) se muestra el nombre de cada opción al pasar el mouse
        sidebar.querySelectorAll('.nav-link').forEach(function (link) {
            const texto = link.querySelector('span');
            if (texto && !link.title) link.title = texto.textContent.trim();
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
