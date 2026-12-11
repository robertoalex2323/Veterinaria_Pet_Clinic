/* =====================================================================
   Proveedores del farmacéutico
   - Directorio: búsqueda + filtros
   - Formulario: validación, vista previa en vivo y mapa (Leaflet + OSM)
     que escribe la dirección automáticamente al marcar un punto.
   ===================================================================== */

function confirmDelete(nombre, id) {
    Swal.fire({
        title: '¿Eliminar proveedor?',
        text: 'Se eliminará "' + nombre + '". Esta acción no se puede revertir.',
        icon: 'warning',
        showCancelButton: true,
        confirmButtonColor: '#d92d20',
        cancelButtonColor: '#667085',
        confirmButtonText: 'Sí, eliminar',
        cancelButtonText: 'Cancelar',
        reverseButtons: true
    }).then((result) => {
        if (result.isConfirmed) {
            const form = document.createElement('form');
            form.method = 'POST';
            form.action = '/farmaceutico/proveedores/eliminar/' + id;
            document.body.appendChild(form);
            form.submit();
        }
    });
    return false;
}

/* ---------------------------------------------------------------------
   Directorio: texto + filtro (todos / con medicamentos / sin contacto / con mapa)
   --------------------------------------------------------------------- */
function initBuscadorProveedores() {
    const searchInput = document.getElementById('searchProveedor');
    if (!searchInput) return;

    const emptyState = document.getElementById('sinResultadosBusqueda');
    const contadorTotal = document.getElementById('totalProveedoresLabel');
    const cards = Array.from(document.querySelectorAll('#proveedoresGrid [data-search]'));
    const filtros = document.querySelectorAll('[data-filtro-proveedor]');
    let filtroActivo = 'todos';

    function cumpleFiltro(card) {
        switch (filtroActivo) {
            case 'conMeds': return Number(card.dataset.meds || 0) > 0;
            case 'sinContacto': return card.dataset.contacto !== 'si';
            case 'conMapa': return card.dataset.mapa === 'si';
            default: return true;
        }
    }

    function aplicar() {
        const texto = searchInput.value.trim().toLowerCase();
        let visibles = 0;
        cards.forEach((card) => {
            const ok = card.dataset.search.toLowerCase().includes(texto) && cumpleFiltro(card);
            card.hidden = !ok;
            if (ok) visibles++;
        });
        if (emptyState) emptyState.classList.toggle('d-none', visibles !== 0);
        if (contadorTotal) {
            contadorTotal.textContent = (texto || filtroActivo !== 'todos')
                ? visibles + ' de ' + cards.length
                : cards.length;
        }
    }

    searchInput.addEventListener('input', aplicar);
    filtros.forEach((btn) => btn.addEventListener('click', () => {
        filtros.forEach((b) => {
            b.classList.toggle('active', b === btn);
            b.setAttribute('aria-pressed', b === btn ? 'true' : 'false');
        });
        filtroActivo = btn.dataset.filtroProveedor;
        aplicar();
    }));

    const limpiar = document.getElementById('limpiarBusquedaProveedor');
    if (limpiar) limpiar.addEventListener('click', () => {
        searchInput.value = '';
        const todos = document.querySelector('[data-filtro-proveedor="todos"]');
        if (todos) todos.click(); else aplicar();
        searchInput.focus();
    });
}

/* ---------------------------------------------------------------------
   Formulario nuevo / editar proveedor
   --------------------------------------------------------------------- */
function initFormProveedor() {
    const form = document.getElementById('formProveedor');
    if (!form) return;

    const $ = (id) => document.getElementById(id);
    const rucInput = $('rucInput');
    const nombreInput = $('nombreInput');
    const contactoInput = $('contactoInput');
    const telefonoInput = $('telefonoInput');
    const emailInput = $('emailInput');
    const direccionInput = $('direccionInput');
    const latInput = $('latitudInput');
    const lngInput = $('longitudInput');

    const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

    /* ---------- Validación ---------- */
    function validarRuc() {
        if (!rucInput) return true;
        const n = rucInput.value.length;
        const valido = n === 11;
        rucInput.closest('.fx-input').classList.toggle('is-invalid', n > 0 && !valido);
        rucInput.closest('.fx-input').classList.toggle('is-valid', valido);
        const contador = $('rucContador');
        if (contador) contador.textContent = n + '/11';
        return valido;
    }

    function validarEmail(mostrar) {
        if (!emailInput) return true;
        const v = emailInput.value.trim();
        const ok = v === '' || EMAIL_RE.test(v);
        if (mostrar) {
            emailInput.closest('.fx-input').classList.toggle('is-invalid', !ok);
            const err = $('emailError');
            if (err) err.hidden = ok;
        }
        return ok;
    }

    if (rucInput) {
        rucInput.addEventListener('input', function () {
            this.value = this.value.replace(/\D/g, '').slice(0, 11);
            validarRuc();
        });
        validarRuc();
    }
    if (emailInput) {
        emailInput.addEventListener('blur', () => validarEmail(true));
        emailInput.addEventListener('input', () => {
            if (emailInput.closest('.fx-input').classList.contains('is-invalid')) validarEmail(true);
        });
    }

    /* ---------- Vista previa + progreso ---------- */
    function setTexto(el, valor, fallback) {
        if (el) el.textContent = valor && valor.trim() !== '' ? valor.trim() : fallback;
    }

    function marcar(id, ok) {
        const li = $(id);
        if (li) li.classList.toggle('done', !!ok);
    }

    function actualizarPreview() {
        const nombre = nombreInput ? nombreInput.value.trim() : '';
        setTexto($('previewNombre'), nombre, 'Nombre del proveedor');
        setTexto($('previewRuc'), 'RUC: ' + ((rucInput && rucInput.value) || '—'), 'RUC: —');
        setTexto($('previewContacto'), contactoInput && contactoInput.value, 'Sin contacto registrado');
        setTexto($('previewTelefono'), telefonoInput && telefonoInput.value, 'Sin teléfono registrado');
        setTexto($('previewEmail'), emailInput && emailInput.value, 'Sin email registrado');
        setTexto($('previewDireccion'), direccionInput && direccionInput.value, 'Sin dirección registrada');

        const avatar = $('previewAvatar');
        if (avatar) {
            avatar.innerHTML = nombre
                ? '<span>' + nombre.charAt(0).toUpperCase() + '</span>'
                : '<i class="fas fa-building"></i>';
        }

        const checks = [
            ['chkNombre', nombre.length > 0],
            ['chkRuc', !!rucInput && rucInput.value.length === 11],
            ['chkContacto', !!((telefonoInput && telefonoInput.value.trim()) || (emailInput && emailInput.value.trim()))],
            ['chkUbicacion', !!(latInput && latInput.value && lngInput && lngInput.value)]
        ];
        checks.forEach(([id, ok]) => marcar(id, ok));

        const pct = Math.round(checks.filter(([, ok]) => ok).length * 100 / checks.length);
        const relleno = $('progresoRelleno');
        if (relleno) relleno.style.width = pct + '%';
        const barra = $('progresoBarra');
        if (barra) barra.setAttribute('aria-valuenow', pct);
        setTexto($('progresoTexto'), pct + '%', '0%');
    }

    [nombreInput, rucInput, contactoInput, telefonoInput, emailInput].forEach((el) => {
        if (el) el.addEventListener('input', actualizarPreview);
    });

    /* ---------- Envío ---------- */
    form.addEventListener('submit', function (e) {
        let problema = null;
        let foco = null;
        if (!nombreInput || nombreInput.value.trim() === '') {
            problema = 'Escribe la razón social o el nombre comercial.'; foco = nombreInput;
        } else if (!validarRuc()) {
            problema = 'El RUC debe tener exactamente 11 dígitos.'; foco = rucInput;
        } else if (!validarEmail(true)) {
            problema = 'El email no tiene un formato válido.'; foco = emailInput;
        }
        if (!problema) {
            const btn = $('guardarProveedorBtn');
            if (btn) { btn.disabled = true; btn.innerHTML = '<i class="fas fa-spinner fa-spin"></i> Guardando…'; }
            return;
        }
        e.preventDefault();
        if (foco) foco.focus();
        if (window.Swal) {
            Swal.fire({ icon: 'warning', title: 'Revisa el formulario', text: problema, confirmButtonColor: '#1d9e75' });
        }
    });

    initMapaProveedor({ direccionInput, latInput, lngInput, alCambiar: actualizarPreview });
    actualizarPreview();
}

/* ---------------------------------------------------------------------
   Mapa: tocar la dirección abre el modal; al marcar un punto se hace
   geocodificación inversa (Nominatim/OSM) y la dirección se completa sola.
   --------------------------------------------------------------------- */
function initMapaProveedor({ direccionInput, latInput, lngInput, alCambiar }) {
    const modalEl = document.getElementById('mapaModal');
    if (!modalEl || !direccionInput) return;

    const $ = (id) => document.getElementById(id);
    const abrirBtn = $('abrirMapaBtn');
    const textoDir = $('direccionTexto');
    const estadoDir = $('direccionEstado');
    const campoModal = $('mapaDireccion');
    const coordsTxt = $('mapaCoords');
    const cargando = $('mapaCargando');
    const hint = $('mapaHint');
    const buscar = $('mapaBuscar');
    const sugerencias = $('mapaSugerencias');
    const miniWrap = $('miniMapaWrap');

    const NOMINATIM = 'https://nominatim.openstreetmap.org';
    const CENTRO = [-5.1945, -80.6328]; // Piura (sede de la clínica)
    const hayLeaflet = typeof L !== 'undefined';

    let map = null;
    let marker = null;
    let miniMap = null;
    let miniMarker = null;
    let secuencia = 0;       // descarta respuestas de geocodificación viejas
    let secuenciaBusqueda = 0;
    let ultimaPeticion = 0;  // Nominatim: máximo 1 petición por segundo

    const tieneCoords = () => latInput.value !== '' && lngInput.value !== '';
    const coordsActuales = () => [parseFloat(latInput.value), parseFloat(lngInput.value)];

    /* ---------- Estado de la dirección en el formulario ---------- */
    function pintarDireccion() {
        const dir = direccionInput.value.trim();
        textoDir.textContent = dir || 'Elegir ubicación en el mapa';
        abrirBtn.classList.toggle('has-value', dir !== '');
        estadoDir.textContent = tieneCoords()
            ? 'Ubicación marcada en el mapa · toca para cambiarla'
            : (dir ? 'Sin punto en el mapa · toca para marcarlo' : 'Se abrirá el mapa de Piura');
        if (coordsTxt) {
            coordsTxt.textContent = tieneCoords()
                ? 'Lat ' + coordsActuales()[0].toFixed(5) + ' · Lng ' + coordsActuales()[1].toFixed(5)
                : '';
        }
        actualizarMiniMapa();
        if (alCambiar) alCambiar();
    }

    function setDireccion(texto, desdeCampoModal) {
        direccionInput.value = (texto || '').slice(0, 200);
        if (!desdeCampoModal && campoModal) campoModal.value = direccionInput.value;
        pintarDireccion();
    }

    function setCoords(latlng) {
        latInput.value = latlng ? latlng.lat.toFixed(6) : '';
        lngInput.value = latlng ? latlng.lng.toFixed(6) : '';
    }

    /* ---------- Nominatim ---------- */
    async function esperarTurno() {
        const espera = 1000 - (Date.now() - ultimaPeticion);
        if (espera > 0) await new Promise((r) => setTimeout(r, espera));
        ultimaPeticion = Date.now();
    }

    async function pedir(url) {
        await esperarTurno();
        const res = await fetch(url, { headers: { 'Accept': 'application/json' } });
        if (!res.ok) throw new Error('Nominatim ' + res.status);
        return res.json();
    }

    function formatear(data) {
        const a = data.address || {};
        const via = a.road || a.pedestrian || a.footway || a.residential || '';
        const calle = [via, a.house_number].filter(Boolean).join(' ');
        const zona = a.neighbourhood || a.suburb || a.quarter || a.hamlet || '';
        const ciudad = a.city || a.town || a.village || a.county || '';
        const region = a.state && a.state !== ciudad ? a.state : '';
        // Sin repetir (p. ej. distrito y ciudad con el mismo nombre: "Castilla, Castilla")
        const partes = [calle, zona, ciudad, region].filter((v, i, arr) => v && arr.indexOf(v) === i);
        return (partes.length ? partes.join(', ') : (data.display_name || '')).slice(0, 200);
    }

    /* ---------- Mapa grande (modal) ---------- */
    const icono = hayLeaflet ? L.divIcon({
        className: 'fp-marker',
        html: '<i class="fas fa-location-dot"></i>',
        iconSize: [36, 36],
        iconAnchor: [18, 34]
    }) : null;

    function ponerMarcador(latlng) {
        if (!marker) {
            marker = L.marker(latlng, { draggable: true, icon: icono, keyboard: true, title: 'Arrastra para ajustar' }).addTo(map);
            marker.on('dragend', () => ubicar(marker.getLatLng()));
        } else {
            marker.setLatLng(latlng);
        }
        if (hint) hint.hidden = true;
    }

    /** Coloca el marcador y escribe la dirección automáticamente. */
    async function ubicar(latlng, direccionConocida) {
        ponerMarcador(latlng);
        setCoords(latlng);
        if (direccionConocida) { setDireccion(direccionConocida); return; }

        const mia = ++secuencia;
        cargando.hidden = false;
        pintarDireccion();
        try {
            const data = await pedir(`${NOMINATIM}/reverse?format=jsonv2&addressdetails=1&accept-language=es&lat=${latlng.lat}&lon=${latlng.lng}`);
            if (mia !== secuencia) return;
            setDireccion(formatear(data) || 'Ubicación sin nombre de calle');
        } catch (err) {
            if (mia !== secuencia) return;
            if (!direccionInput.value) setDireccion('Punto marcado en el mapa');
            if (campoModal) campoModal.focus();
        } finally {
            if (mia === secuencia) cargando.hidden = true;
        }
    }

    function crearMapa() {
        const contenedor = $('mapaProveedor');
        if (!hayLeaflet) {
            contenedor.innerHTML = '<div class="fp-map-error"><i class="fas fa-map"></i>'
                + '<p>No se pudo cargar el mapa. Escribe la dirección en el campo de abajo.</p></div>';
            if (hint) hint.hidden = true;
            return;
        }
        map = L.map(contenedor).setView(tieneCoords() ? coordsActuales() : CENTRO, tieneCoords() ? 17 : 13);
        L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
            maxZoom: 19,
            attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        }).addTo(map);
        map.on('click', (e) => ubicar(e.latlng));
        if (tieneCoords()) ponerMarcador(L.latLng(coordsActuales()));
    }

    modalEl.addEventListener('shown.bs.modal', () => {
        if (!map && !modalEl.querySelector('.fp-map-error')) crearMapa();
        if (map) {
            map.invalidateSize();
            if (tieneCoords()) map.setView(coordsActuales(), Math.max(map.getZoom(), 16));
        }
        if (campoModal) campoModal.value = direccionInput.value;
        pintarDireccion();
    });

    modalEl.addEventListener('hidden.bs.modal', () => {
        cerrarSugerencias();
        if (abrirBtn) abrirBtn.focus();
    });

    // Ajuste manual del texto (oficina, referencia…) sin perder el punto
    if (campoModal) campoModal.addEventListener('input', () => setDireccion(campoModal.value, true));

    const limpiarBtn = $('limpiarMapaBtn');
    if (limpiarBtn) limpiarBtn.addEventListener('click', () => {
        secuencia++;
        cargando.hidden = true;
        if (marker) { map.removeLayer(marker); marker = null; }
        if (hint) hint.hidden = false;
        setCoords(null);
        setDireccion('');
        if (map) map.setView(CENTRO, 13);
    });

    const quitarBtn = $('quitarUbicacionBtn');
    if (quitarBtn) quitarBtn.addEventListener('click', () => {
        if (marker && map) { map.removeLayer(marker); marker = null; }
        setCoords(null);
        pintarDireccion();
    });

    /* ---------- Mi ubicación ---------- */
    const miUbicacionBtn = $('miUbicacionBtn');
    if (miUbicacionBtn) miUbicacionBtn.addEventListener('click', () => {
        if (!navigator.geolocation || !map) {
            if (window.Swal) Swal.fire({ icon: 'info', title: 'No disponible', text: 'Tu navegador no permite obtener la ubicación.', confirmButtonColor: '#1d9e75' });
            return;
        }
        miUbicacionBtn.disabled = true;
        navigator.geolocation.getCurrentPosition((pos) => {
            miUbicacionBtn.disabled = false;
            const ll = L.latLng(pos.coords.latitude, pos.coords.longitude);
            map.setView(ll, 17);
            ubicar(ll);
        }, () => {
            miUbicacionBtn.disabled = false;
            if (window.Swal) Swal.fire({ icon: 'info', title: 'Sin permiso de ubicación', text: 'Busca la dirección o márcala tocando el mapa.', confirmButtonColor: '#1d9e75' });
        }, { enableHighAccuracy: true, timeout: 10000 });
    });

    /* ---------- Búsqueda con sugerencias ---------- */
    let temporizador = null;
    let resultados = [];
    let indiceActivo = -1;

    function cerrarSugerencias() {
        if (!sugerencias) return;
        sugerencias.hidden = true;
        sugerencias.innerHTML = '';
        resultados = [];
        indiceActivo = -1;
        if (buscar) buscar.setAttribute('aria-expanded', 'false');
    }

    function elegir(i) {
        const r = resultados[i];
        if (!r || !map) return;
        const ll = L.latLng(parseFloat(r.lat), parseFloat(r.lon));
        map.setView(ll, 17);
        ubicar(ll, formatear(r));
        buscar.value = '';
        cerrarSugerencias();
    }

    function resaltar(i) {
        indiceActivo = i;
        Array.from(sugerencias.children).forEach((li, j) => li.setAttribute('aria-selected', j === i ? 'true' : 'false'));
    }

    async function buscarLugares(q) {
        const mia = ++secuenciaBusqueda;
        try {
            const datos = await pedir(`${NOMINATIM}/search?format=jsonv2&addressdetails=1&accept-language=es&countrycodes=pe&limit=5&q=${encodeURIComponent(q)}`);
            if (mia !== secuenciaBusqueda || buscar.value.trim() !== q) return;
            resultados = datos;
            sugerencias.innerHTML = '';
            if (!datos.length) {
                sugerencias.innerHTML = '<li class="fp-sug-empty">Sin resultados. Prueba con otra calle o toca el mapa.</li>';
            }
            datos.forEach((r, i) => {
                const li = document.createElement('li');
                li.setAttribute('role', 'option');
                li.innerHTML = '<i class="fas fa-location-dot"></i><span><b></b><small></small></span>';
                li.querySelector('b').textContent = formatear(r);
                li.querySelector('small').textContent = r.display_name;
                li.addEventListener('mousedown', (e) => { e.preventDefault(); elegir(i); });
                sugerencias.appendChild(li);
            });
            sugerencias.hidden = false;
            buscar.setAttribute('aria-expanded', 'true');
        } catch (err) {
            sugerencias.innerHTML = '<li class="fp-sug-empty">No se pudo buscar ahora. Toca el mapa directamente.</li>';
            sugerencias.hidden = false;
        }
    }

    if (buscar && sugerencias) {
        buscar.addEventListener('input', () => {
            clearTimeout(temporizador);
            const q = buscar.value.trim();
            if (q.length < 3) { cerrarSugerencias(); return; }
            temporizador = setTimeout(() => buscarLugares(q), 450);
        });
        buscar.addEventListener('keydown', (e) => {
            if (sugerencias.hidden || !resultados.length) return;
            if (e.key === 'ArrowDown') { e.preventDefault(); resaltar((indiceActivo + 1) % resultados.length); }
            else if (e.key === 'ArrowUp') { e.preventDefault(); resaltar((indiceActivo - 1 + resultados.length) % resultados.length); }
            else if (e.key === 'Enter') { e.preventDefault(); elegir(indiceActivo >= 0 ? indiceActivo : 0); }
            else if (e.key === 'Escape') { e.stopPropagation(); cerrarSugerencias(); }
        });
        buscar.addEventListener('blur', () => setTimeout(cerrarSugerencias, 150));
    }

    /* ---------- Mini mapa de solo lectura en el formulario ---------- */
    function actualizarMiniMapa() {
        if (!miniWrap) return;
        miniWrap.hidden = !tieneCoords();
        if (!tieneCoords() || !hayLeaflet) return;
        const ll = coordsActuales();
        if (!miniMap) {
            miniMap = L.map('miniMapa', {
                zoomControl: false, dragging: false, scrollWheelZoom: false, doubleClickZoom: false,
                boxZoom: false, keyboard: false, touchZoom: false, attributionControl: false
            }).setView(ll, 16);
            L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(miniMap);
            miniMarker = L.marker(ll, { icon: icono, interactive: false }).addTo(miniMap);
            $('miniMapa').addEventListener('click', () => bootstrap.Modal.getOrCreateInstance(modalEl).show());
        } else {
            miniMarker.setLatLng(ll);
            miniMap.setView(ll, 16);
        }
        setTimeout(() => miniMap.invalidateSize(), 0);
    }

    pintarDireccion();
}

document.addEventListener('DOMContentLoaded', function () {
    initBuscadorProveedores();
    initFormProveedor();
});
