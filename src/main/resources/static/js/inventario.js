/* =====================================================================
   Inventario del farmacéutico
   - Búsqueda en la tabla
   - Modal nuevo/editar: textos, ayudas en vivo (stock y vencimiento),
     vista previa de imagen por URL, archivo o arrastrar y soltar
   - Confirmación de eliminación
   ===================================================================== */

const INV_PLACEHOLDER = '<i class="fas fa-pills"></i>';

function invEscape(valor) {
    return String(valor ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

/* ---------------- Vista previa de imagen ---------------- */
function setImagePreview(src) {
    const preview = document.getElementById('modalImagePreview');
    const quitar = document.getElementById('btnQuitarImagen');
    if (!preview) return;
    if (src) {
        preview.innerHTML = `<img src="${invEscape(src)}" alt="Vista previa del medicamento">`;
        preview.classList.add('has-image');
        const img = preview.querySelector('img');
        img.addEventListener('error', () => {
            preview.innerHTML = INV_PLACEHOLDER + '<small>No se pudo cargar</small>';
            preview.classList.remove('has-image');
        });
    } else {
        preview.innerHTML = INV_PLACEHOLDER;
        preview.classList.remove('has-image');
    }
    if (quitar) quitar.hidden = !src;
}

function previewModalImage(input) {
    if (!input.files || !input.files[0]) return;
    const file = input.files[0];
    if (!file.type.startsWith('image/')) {
        Swal.fire({ icon: 'warning', title: 'Archivo no válido', text: 'Selecciona una imagen (JPG, PNG o WEBP).', confirmButtonColor: '#1d9e75' });
        input.value = '';
        return;
    }
    const reader = new FileReader();
    reader.onload = e => setImagePreview(e.target.result);
    reader.readAsDataURL(file);
}

/* ---------------- Ayudas en vivo ---------------- */
function actualizarAyudas() {
    const stock = document.getElementById('stock');
    const minimo = document.getElementById('stockMinimo');
    const hintStock = document.getElementById('stockHint');
    const fecha = document.getElementById('fechaVencimiento');
    const hintVenc = document.getElementById('vencimientoHint');

    if (hintStock && stock && minimo) {
        const s = stock.value === '' ? null : Number(stock.value);
        const m = minimo.value === '' ? null : Number(minimo.value);
        hintStock.className = 'fx-help span-all fi-hint';
        if (s === null || m === null) {
            hintStock.textContent = 'Recibirás una alerta cuando el stock llegue al mínimo.';
        } else if (s <= 0) {
            hintStock.classList.add('bad');
            hintStock.innerHTML = '<i class="fas fa-circle-exclamation"></i> Sin stock: el medicamento aparecerá como agotado.';
        } else if (s <= m) {
            hintStock.classList.add('bad');
            hintStock.innerHTML = '<i class="fas fa-triangle-exclamation"></i> El stock está por debajo del mínimo: se marcará como «Bajo stock».';
        } else if (s <= m * 1.5) {
            hintStock.classList.add('warn');
            hintStock.innerHTML = '<i class="fas fa-circle-info"></i> Stock cercano al mínimo: se marcará como «Por agotarse».';
        } else {
            hintStock.classList.add('ok');
            hintStock.innerHTML = `<i class="fas fa-circle-check"></i> Stock saludable (${s - m} unidades sobre el mínimo).`;
        }
    }

    if (hintVenc && fecha) {
        hintVenc.className = 'fx-help';
        if (!fecha.value) {
            hintVenc.textContent = 'Opcional';
        } else {
            const hoy = new Date(); hoy.setHours(0, 0, 0, 0);
            const venc = new Date(fecha.value + 'T00:00:00');
            const dias = Math.round((venc - hoy) / 86400000);
            if (dias < 0) { hintVenc.classList.add('bad'); hintVenc.textContent = `Vencido hace ${-dias} día(s)`; }
            else if (dias === 0) { hintVenc.classList.add('bad'); hintVenc.textContent = 'Vence hoy'; }
            else if (dias <= 60) { hintVenc.classList.add('warn'); hintVenc.textContent = `Vence en ${dias} día(s)`; }
            else { hintVenc.classList.add('ok'); hintVenc.textContent = `Vence en ${Math.round(dias / 30)} mes(es)`; }
        }
    }
}

function limpiarValidacion() {
    document.querySelectorAll('#medicamentoForm .is-invalid').forEach(el => el.classList.remove('is-invalid'));
}

/* ---------------- Modal: nuevo / editar ---------------- */
function setTextoGuardar(texto) {
    const btn = document.getElementById('btnGuardarMedicamento');
    if (!btn) return;
    btn.disabled = false;
    btn.innerHTML = '<i class="fas fa-check"></i> <span>' + invEscape(texto) + '</span>';
}

function prepareNewForm() {
    const form = document.getElementById('medicamentoForm');
    if (!form) return;
    form.reset();
    limpiarValidacion();
    document.getElementById('medicamentoId').value = '';
    document.getElementById('modalTitle').innerText = 'Registrar nuevo medicamento';
    document.getElementById('modalSubtitle').innerText = 'Completa los datos para agregarlo al inventario.';
    document.getElementById('modalIcon').innerHTML = '<i class="fas fa-capsules"></i>';
    setTextoGuardar('Guardar medicamento');
    setImagePreview('');
    actualizarAyudas();
}

function prepareEditForm(button) {
    const d = button.dataset;
    const form = document.getElementById('medicamentoForm');
    form.reset();
    limpiarValidacion();
    document.getElementById('modalTitle').innerText = 'Editar medicamento';
    document.getElementById('modalSubtitle').innerText = `Actualiza los datos de «${d.nombre || 'medicamento'}».`;
    document.getElementById('modalIcon').innerHTML = '<i class="fas fa-pen"></i>';
    setTextoGuardar('Guardar cambios');

    document.getElementById('medicamentoId').value = d.id || '';
    document.getElementById('nombre').value = d.nombre || '';
    document.getElementById('presentacion').value = d.presentacion || '';
    document.getElementById('precio').value = d.precio || '';
    document.getElementById('stock').value = d.stock || '';
    document.getElementById('stockMinimo').value = d.stockminimo || '';
    document.getElementById('proveedor').value = d.proveedorid || '';
    document.getElementById('fechaVencimiento').value = d.fechavencimiento || '';

    const imgUrl = d.imagenurl || '';
    document.getElementById('imagenUrl').value = imgUrl;
    setImagePreview(imgUrl);
    actualizarAyudas();
}

/* ---------------- Eliminar ---------------- */
function confirmDelete(id, nombre) {
    Swal.fire({
        title: '¿Eliminar medicamento?',
        html: nombre
            ? `Se eliminará <b>${invEscape(nombre)}</b> del inventario. Esta acción no se puede deshacer.`
            : 'Esta acción eliminará el medicamento del inventario y no se puede deshacer.',
        icon: 'warning',
        showCancelButton: true,
        confirmButtonColor: '#d92d20',
        cancelButtonColor: '#667085',
        confirmButtonText: 'Sí, eliminar',
        cancelButtonText: 'Cancelar',
        reverseButtons: true
    }).then(result => {
        if (!result.isConfirmed) return;
        const form = document.createElement('form');
        form.method = 'POST';
        form.action = `/farmaceutico/inventario/eliminar/${encodeURIComponent(id)}`;
        document.body.appendChild(form);
        form.submit();
    });
}

/* ---------------- Inicialización ---------------- */
document.addEventListener('DOMContentLoaded', function () {
    // Búsqueda
    const searchInput = document.getElementById('searchInput');
    if (searchInput) {
        searchInput.addEventListener('input', function () {
            const filter = this.value.trim().toLowerCase();
            let visibles = 0;
            document.querySelectorAll('#medicamentosTableBody tr').forEach(row => {
                const ok = !filter || row.textContent.toLowerCase().includes(filter);
                row.style.display = ok ? '' : 'none';
                if (ok) visibles++;
            });
            const contador = document.getElementById('inventarioVisibles');
            if (contador) contador.textContent = visibles;
            const vacio = document.getElementById('inventarioSinResultados');
            if (vacio) vacio.hidden = visibles > 0 || !filter;
        });
    }

    // Vista previa desde URL
    const imagenUrlInput = document.getElementById('imagenUrl');
    if (imagenUrlInput) {
        imagenUrlInput.addEventListener('input', function () {
            const file = document.getElementById('imagenFileInput');
            if (file) file.value = '';
            setImagePreview(this.value.trim());
        });
    }

    // Quitar imagen
    document.getElementById('btnQuitarImagen')?.addEventListener('click', () => {
        document.getElementById('imagenUrl').value = '';
        document.getElementById('imagenFileInput').value = '';
        setImagePreview('');
    });

    // Arrastrar y soltar
    const dropzone = document.querySelector('.fi-image');
    const fileInput = document.getElementById('imagenFileInput');
    if (dropzone && fileInput) {
        ['dragenter', 'dragover'].forEach(ev => dropzone.addEventListener(ev, e => {
            e.preventDefault();
            dropzone.classList.add('is-dragging');
        }));
        ['dragleave', 'drop'].forEach(ev => dropzone.addEventListener(ev, e => {
            e.preventDefault();
            dropzone.classList.remove('is-dragging');
        }));
        dropzone.addEventListener('drop', e => {
            const files = e.dataTransfer?.files;
            if (!files || !files.length) return;
            const dt = new DataTransfer();
            dt.items.add(files[0]);
            fileInput.files = dt.files;
            document.getElementById('imagenUrl').value = '';
            previewModalImage(fileInput);
        });
    }

    // Ayudas en vivo
    ['stock', 'stockMinimo', 'fechaVencimiento'].forEach(id => {
        document.getElementById(id)?.addEventListener('input', actualizarAyudas);
    });

    // Validación y envío
    const form = document.getElementById('medicamentoForm');
    if (form) {
        form.addEventListener('input', e => e.target.classList?.remove('is-invalid'));
        form.addEventListener('submit', e => {
            limpiarValidacion();
            const invalidos = Array.from(form.querySelectorAll('input[required], select[required]'))
                .filter(el => !el.checkValidity());
            const stock = document.getElementById('stock');
            const min = document.getElementById('stockMinimo');
            if (Number(stock.value) < 0) invalidos.push(stock);
            if (Number(min.value) < 0) invalidos.push(min);

            if (invalidos.length) {
                e.preventDefault();
                invalidos.forEach(el => el.classList.add('is-invalid'));
                invalidos[0].focus();
                return;
            }
            const btn = document.getElementById('btnGuardarMedicamento');
            btn.disabled = true;
            btn.innerHTML = '<i class="fas fa-spinner fa-spin"></i> Guardando...';
        });
    }

    // Foco en el primer campo al abrir
    document.getElementById('medicamentoModal')?.addEventListener('shown.bs.modal', () => {
        document.getElementById('nombre')?.focus();
    });
});
