/* =====================================================================
   Verificación de recetas (farmacéutico)
   - Filtros por estado y búsqueda
   - Validar / dispensar desde la tabla o desde el modal de detalle
   - Detalle con medicamentos, stock y resultado de la validación
   Endpoints:
     GET  /farmaceutico/recetas/detalle/{id}
     POST /farmaceutico/recetas/validar/{id}
     POST /farmaceutico/recetas/dispensar/{id}
   ===================================================================== */
(function () {
    'use strict';

    const VERDE = '#1d9e75';
    const ROJO = '#d92d20';
    const GRIS = '#667085';

    const ESTADOS = {
        PENDIENTE: { texto: 'Por validar', clase: 'warn' },
        VALIDADA: { texto: 'Por dispensar', clase: 'info' },
        DISPENSADA: { texto: 'Dispensada', clase: 'ok' },
        RECHAZADA: { texto: 'Rechazada', clase: 'bad' }
    };

    let recetaActual = null;
    let modal = null;

    const $ = sel => document.querySelector(sel);
    const $$ = sel => Array.from(document.querySelectorAll(sel));

    function esc(v) {
        return String(v ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }

    function lista(arr) {
        return '<ul>' + arr.map(x => `<li>${esc(x)}</li>`).join('') + '</ul>';
    }

    /* ---------------- Filtros ---------------- */
    let filtroActual = 'TODAS';

    function aplicarFiltros() {
        const q = ($('#searchReceta')?.value || '').trim().toLowerCase();
        let visibles = 0;
        $$('#recetasTableBody tr[data-estado]').forEach(row => {
            const estado = row.dataset.estado;
            const okEstado = filtroActual === 'TODAS'
                || (filtroActual === 'ACCION' && (estado === 'PENDIENTE' || estado === 'VALIDADA'))
                || estado === filtroActual;
            const okTexto = !q || row.textContent.toLowerCase().includes(q);
            row.hidden = !(okEstado && okTexto);
            if (!row.hidden) visibles++;
        });
        const vacio = $('#recetasSinResultados');
        if (vacio) vacio.hidden = visibles > 0;
    }

    // Los botones de la barra y las tarjetas de resumen comparten el mismo filtro
    function seleccionarFiltro(filtro) {
        filtroActual = filtro;
        $$('.fx-filters button[data-filtro]').forEach(b => b.classList.toggle('active', b.dataset.filtro === filtro));
        $$('.fr-kpi').forEach(k => k.classList.toggle('active', k.dataset.filtro === filtro));
        aplicarFiltros();
    }

    /* ---------------- Acciones ---------------- */
    async function postJson(url) {
        const resp = await fetch(url, { method: 'POST', headers: { Accept: 'application/json' } });
        if (!resp.ok) throw new Error('HTTP ' + resp.status);
        return resp.json();
    }

    function bloquear(btn, texto) {
        if (!btn) return () => {};
        const original = btn.innerHTML;
        btn.disabled = true;
        btn.innerHTML = `<i class="fas fa-spinner fa-spin"></i> ${texto}`;
        return () => { btn.disabled = false; btn.innerHTML = original; };
    }

    async function validar(id, btn) {
        const restaurar = bloquear(btn, 'Validando...');
        try {
            const data = await postJson(`/farmaceutico/recetas/validar/${encodeURIComponent(id)}`);
            if (data.valida) {
                modal?.hide();
                await Swal.fire({
                    icon: 'success',
                    title: 'Receta validada',
                    text: 'La receta está lista para dispensar.',
                    confirmButtonColor: VERDE,
                    timer: 1800,
                    timerProgressBar: true
                });
                location.reload();
            } else {
                restaurar();
                let html = '';
                if ((data.errores || []).length) html += '<b>Errores</b>' + lista(data.errores);
                if ((data.advertencias || []).length) html += '<b>Advertencias</b>' + lista(data.advertencias);
                Swal.fire({ icon: 'error', title: 'La receta no es válida', html: `<div class="fr-swal">${html}</div>`, confirmButtonColor: ROJO });
            }
        } catch (e) {
            restaurar();
            Swal.fire({ icon: 'error', title: 'Error', text: 'No se pudo validar la receta. Inténtalo de nuevo.', confirmButtonColor: ROJO });
        }
    }

    async function dispensar(id, btn) {
        const r = await Swal.fire({
            title: '¿Dispensar la receta #' + id + '?',
            text: 'Se descontarán los medicamentos del stock y la receta quedará como dispensada.',
            icon: 'question',
            showCancelButton: true,
            confirmButtonColor: VERDE,
            cancelButtonColor: GRIS,
            confirmButtonText: 'Sí, dispensar',
            cancelButtonText: 'Cancelar',
            reverseButtons: true
        });
        if (!r.isConfirmed) return;

        const restaurar = bloquear(btn, 'Dispensando...');
        try {
            const data = await postJson(`/farmaceutico/recetas/dispensar/${encodeURIComponent(id)}`);
            if (data.dispensado) {
                modal?.hide();
                await Swal.fire({
                    icon: 'success',
                    title: 'Receta dispensada',
                    text: 'Los medicamentos se descontaron del stock.',
                    confirmButtonColor: VERDE,
                    timer: 1800,
                    timerProgressBar: true
                });
                location.reload();
            } else {
                restaurar();
                Swal.fire({
                    icon: 'error',
                    title: 'No se pudo dispensar',
                    html: `<div class="fr-swal">${lista(data.errores || ['Error desconocido'])}</div>`,
                    confirmButtonColor: ROJO
                });
            }
        } catch (e) {
            restaurar();
            Swal.fire({ icon: 'error', title: 'Error', text: 'No se pudo dispensar la receta.', confirmButtonColor: ROJO });
        }
    }

    /* ---------------- Detalle ---------------- */
    function pintarEstado(estado) {
        const info = ESTADOS[estado] || { texto: estado || '-', clase: '' };
        const badge = $('#detalleEstadoBadge');
        badge.className = 'fx-badge dot ' + info.clase;
        badge.textContent = info.texto;
    }

    async function verDetalle(id) {
        const row = $(`#recetasTableBody tr[data-id="${CSS.escape(String(id))}"]`);
        const d = row?.dataset || {};
        recetaActual = { id, estado: d.estado };

        $('#detalleRecetaId').textContent = id;
        $('#detallePaciente').textContent = d.paciente || '-';
        $('#detalleEspecie').textContent = d.especie || '-';
        $('#detalleVeterinario').textContent = d.veterinario || '-';
        $('#detalleFecha').textContent = d.fecha || '-';
        $('#detalleFechaSub').textContent = d.fecha ? '· emitida el ' + d.fecha : '';
        $('#detalleObservaciones').textContent = 'Cargando...';
        $('#detalleItemsCount').textContent = '0';
        $('#detalleItems').innerHTML = '<p class="fr-loading"><i class="fas fa-spinner fa-spin"></i> Cargando medicamentos...</p>';
        $('#validacionResultado').hidden = true;
        $('#btnValidarDesdeModal').hidden = true;
        $('#btnDispensarDesdeModal').hidden = true;
        pintarEstado(d.estado);

        modal = bootstrap.Modal.getOrCreateInstance($('#detalleRecetaModal'));
        modal.show();

        try {
            const resp = await fetch(`/farmaceutico/recetas/detalle/${encodeURIComponent(id)}`, { headers: { Accept: 'application/json' } });
            if (!resp.ok) throw new Error('HTTP ' + resp.status);
            const data = await resp.json();
            const receta = data.receta || {};
            const items = receta.items || [];
            const errores = data.errores || [];
            const advertencias = data.advertencias || [];
            const estado = receta.estado || d.estado;
            recetaActual.estado = estado;
            pintarEstado(estado);

            $('#detalleObservaciones').textContent = receta.observaciones || 'Sin indicaciones adicionales.';
            $('#detalleItemsCount').textContent = items.length;

            $('#detalleItems').innerHTML = items.length ? items.map(item => {
                const med = item.medicamento || {};
                const stock = med.stock ?? 0;
                const cant = item.cantidad ?? 0;
                const ok = stock >= cant;
                const posologia = [
                    [item.dosis, item.unidad].filter(Boolean).join(' '),
                    item.via, item.frecuencia, item.duracion
                ].filter(Boolean).map(esc).join(' · ');
                return `<article class="fr-item ${ok ? '' : 'is-bad'}">
                    <span class="fx-avatar"><i class="fas fa-pills"></i></span>
                    <div class="fr-item-main">
                        <b>${esc(med.nombre || 'Medicamento')}</b>
                        <small>${posologia || 'Sin posología indicada'}</small>
                        ${item.notas ? `<small class="fr-item-note"><i class="far fa-note-sticky"></i> ${esc(item.notas)}</small>` : ''}
                    </div>
                    <div class="fr-item-qty">
                        <b>×${esc(cant)}</b>
                        <span class="fx-badge ${ok ? 'ok' : 'bad'}">${ok ? 'Stock ' + esc(stock) : 'Solo ' + esc(stock)}</span>
                    </div>
                </article>`;
            }).join('') : '<p class="fr-loading">Esta receta no tiene medicamentos.</p>';

            let html = '';
            if (errores.length) html += `<div class="fr-callout bad"><b><i class="fas fa-circle-xmark"></i> Errores</b>${lista(errores)}</div>`;
            if (advertencias.length) html += `<div class="fr-callout warn"><b><i class="fas fa-triangle-exclamation"></i> Advertencias</b>${lista(advertencias)}</div>`;
            if (!html) html = '<div class="fr-callout ok"><b><i class="fas fa-circle-check"></i> Receta válida, sin errores ni advertencias.</b></div>';
            $('#validacionMensajes').innerHTML = html;
            $('#validacionResultado').hidden = false;

            $('#btnValidarDesdeModal').hidden = estado !== 'PENDIENTE';
            $('#btnDispensarDesdeModal').hidden = !(data.valida && estado === 'VALIDADA');
        } catch (e) {
            $('#detalleObservaciones').textContent = '-';
            $('#detalleItems').innerHTML = '<div class="fr-callout bad"><b>No se pudo cargar el detalle.</b> Inténtalo de nuevo.</div>';
        }
    }

    /* ---------------- Inicialización ---------------- */
    document.addEventListener('DOMContentLoaded', () => {
        $('#searchReceta')?.addEventListener('input', aplicarFiltros);

        $$('.fx-filters button[data-filtro]').forEach(b =>
            b.addEventListener('click', () => seleccionarFiltro(b.dataset.filtro)));

        $$('.fr-kpi').forEach(k => k.addEventListener('click', () => {
            seleccionarFiltro(filtroActual === k.dataset.filtro ? 'TODAS' : k.dataset.filtro);
        }));

        document.addEventListener('click', e => {
            const btn = e.target.closest('[data-action]');
            if (!btn) return;
            const id = btn.dataset.id;
            if (btn.dataset.action === 'detalle') verDetalle(id);
            if (btn.dataset.action === 'validar') validar(id, btn);
            if (btn.dataset.action === 'dispensar') dispensar(id, btn);
        });

        $('#btnValidarDesdeModal')?.addEventListener('click', e => recetaActual && validar(recetaActual.id, e.currentTarget));
        $('#btnDispensarDesdeModal')?.addEventListener('click', e => recetaActual && dispensar(recetaActual.id, e.currentTarget));

        // Si hay recetas pendientes, empezar mostrando las que requieren acción
        const requierenAccion = $$('#recetasTableBody tr[data-estado="PENDIENTE"], #recetasTableBody tr[data-estado="VALIDADA"]').length;
        if (requierenAccion > 0) seleccionarFiltro('ACCION');
    });
})();
