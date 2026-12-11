(() => {
  const form = document.getElementById('productoForm');
  if (!form) return;

  const $ = (id) => document.getElementById(id);
  const nombreInput = $('nombreInput') || form.querySelector('input[name="nombre"]');
  const categoriaInput = $('categoriaInput') || form.querySelector('input[name="categoria"]');
  const precioInput = $('precioInput') || form.querySelector('input[name="precio"]');
  const stockInput = $('stockInput') || form.querySelector('input[name="stock"]');
  const descripcionInput = $('descripcionInput');
  const descripcionCounter = $('descripcionCounter');
  const descripcionBar = $('descripcionBar');
  const fotoInput = $('fotoInput');
  const fotoError = $('fotoError');
  const fotoEstado = $('fotoEstado');
  const uploadZone = $('fotoPreviewWrap');
  const fotoPreviewPlaceholder = $('fotoPreviewPlaceholder');
  const eliminarFotoCheck = $('eliminarFotoCheck');
  const btnDeshacerFoto = $('btnDeshacerFoto');
  const btnGuardar = $('btnGuardarProducto');
  const dirtyIndicator = $('pfDirtyIndicator');
  const stockHint = $('stockHint');
  let fotoPreviewImg = $('fotoPreviewImg');

  const previewNombre = $('previewNombre');
  const previewCategoria = $('previewCategoria');
  const previewPrecio = $('previewPrecio');
  const previewStockBadge = $('previewStockBadge');
  const previewDescripcion = $('previewDescripcion');
  const previewImg = $('previewImg');
  const previewImgPlaceholder = $('previewImgPlaceholder');

  const MAX_FOTO_BYTES = 2 * 1024 * 1024; // 2MB
  const TIPOS_VALIDOS = ['image/png', 'image/jpeg', 'image/webp', 'image/gif'];
  const STOCK_BAJO = 5;

  // Foto original (la del servidor) para poder deshacer
  const fotoOriginal = fotoPreviewImg ? fotoPreviewImg.getAttribute('src') : null;
  const estadoOriginalHtml = fotoEstado ? fotoEstado.innerHTML : '';

  // ---------- Vista previa en vivo ----------
  function setPreviewFoto(src) {
    if (!previewImg) return;
    if (src) {
      previewImg.src = src;
      previewImg.classList.remove('d-none');
      if (previewImgPlaceholder) previewImgPlaceholder.classList.add('d-none');
    } else {
      previewImg.removeAttribute('src');
      previewImg.classList.add('d-none');
      if (previewImgPlaceholder) previewImgPlaceholder.classList.remove('d-none');
    }
  }

  function updateLivePreview() {
    if (previewNombre && nombreInput) {
      previewNombre.textContent = nombreInput.value.trim() || 'Nombre del Producto';
    }
    if (previewCategoria && categoriaInput) {
      previewCategoria.textContent = categoriaInput.value.trim() || 'Categoría';
    }
    if (previewDescripcion && descripcionInput) {
      previewDescripcion.textContent = descripcionInput.value.trim() || 'Sin descripción.';
    }
    if (previewPrecio && precioInput) {
      const p = parseFloat(precioInput.value);
      previewPrecio.textContent = !isNaN(p) && p > 0 ? `S/ ${p.toFixed(2)}` : 'S/ 0.00';
    }
    if (stockInput) {
      const s = parseInt(stockInput.value, 10);
      let cls, txt, hint;
      if (isNaN(s) || s <= 0) {
        cls = 'bg-danger-subtle text-danger'; txt = 'Agotado';
        hint = '<i class="fas fa-exclamation-circle text-danger me-1"></i>Sin stock: no se podrá vender.';
      } else if (s <= STOCK_BAJO) {
        cls = 'bg-warning-subtle text-warning-emphasis'; txt = `Stock bajo (${s})`;
        hint = `<i class="fas fa-exclamation-triangle text-warning me-1"></i>Stock bajo (≤ ${STOCK_BAJO} unidades).`;
      } else {
        cls = 'bg-success-subtle text-success'; txt = `En stock (${s})`;
        hint = 'Unidades físicas disponibles para venta inmediata.';
      }
      if (previewStockBadge) {
        previewStockBadge.className = `badge ${cls} rounded-pill px-2 py-1 small text-nowrap`;
        previewStockBadge.textContent = txt;
      }
      if (stockHint) stockHint.innerHTML = hint;
    }
    updateChips();
  }

  // ---------- Chips de categoría ----------
  const chips = document.querySelectorAll('.category-chip');
  function updateChips() {
    const actual = (categoriaInput ? categoriaInput.value : '').trim().toLowerCase();
    chips.forEach(c => c.classList.toggle('active', c.dataset.cat.toLowerCase() === actual));
  }
  chips.forEach(btn => {
    btn.addEventListener('click', () => {
      if (!categoriaInput) return;
      categoriaInput.value = btn.dataset.cat;
      categoriaInput.dispatchEvent(new Event('input', { bubbles: true }));
    });
  });

  // ---------- Stepper de stock ----------
  document.querySelectorAll('.pf-step-btn').forEach(btn => {
    btn.addEventListener('click', () => {
      if (!stockInput) return;
      const actual = parseInt(stockInput.value, 10) || 0;
      stockInput.value = Math.max(0, actual + parseInt(btn.dataset.step, 10));
      stockInput.dispatchEvent(new Event('input', { bubbles: true }));
    });
  });

  // Precio: normalizar a 2 decimales al salir del campo
  if (precioInput) {
    precioInput.addEventListener('blur', () => {
      const p = parseFloat(precioInput.value);
      if (!isNaN(p) && p > 0) precioInput.value = p.toFixed(2);
    });
  }

  function showFieldError(input, show) {
    if (!input) return;
    const feedback = form.querySelector(`[data-error-for="${input.name}"]`);
    if (feedback) feedback.classList.toggle('d-none', !show);
    input.classList.toggle('is-invalid', show);
  }

  // ---------- Descripción ----------
  function updateDescripcionCounter() {
    if (!descripcionInput || !descripcionCounter) return;
    const len = descripcionInput.value.length;
    descripcionCounter.textContent = `${len} / 500`;
    descripcionCounter.classList.toggle('text-danger', len >= 480);
    if (descripcionBar) {
      descripcionBar.style.width = `${Math.min(100, (len / 500) * 100)}%`;
      descripcionBar.classList.toggle('bg-danger', len >= 480);
    }
  }
  if (descripcionInput) {
    updateDescripcionCounter();
    descripcionInput.addEventListener('input', () => { updateDescripcionCounter(); updateLivePreview(); });
  }

  // ---------- Foto ----------
  function ensurePreviewImg() {
    if (fotoPreviewImg) return fotoPreviewImg;
    if (!uploadZone) return null;
    const img = document.createElement('img');
    img.id = 'fotoPreviewImg';
    img.className = 'rounded-3 pf-foto-img';
    img.alt = 'Foto del producto';
    uploadZone.prepend(img);
    fotoPreviewImg = img;
    return img;
  }

  function mostrarFoto(src) {
    if (src) {
      const img = ensurePreviewImg();
      if (img) { img.src = src; img.classList.remove('d-none'); }
      if (fotoPreviewPlaceholder) fotoPreviewPlaceholder.classList.add('d-none');
      if (uploadZone) uploadZone.classList.add('has-img');
    } else {
      if (fotoPreviewImg) fotoPreviewImg.classList.add('d-none');
      if (fotoPreviewPlaceholder) fotoPreviewPlaceholder.classList.remove('d-none');
      if (uploadZone) uploadZone.classList.remove('has-img');
    }
    setPreviewFoto(src);
  }

  function mostrarErrorFoto(msg) {
    if (!fotoError) return;
    fotoError.textContent = msg || '';
    fotoError.classList.toggle('d-none', !msg);
  }

  function formatBytes(b) {
    return b < 1024 * 1024 ? `${Math.round(b / 1024)} KB` : `${(b / 1024 / 1024).toFixed(1)} MB`;
  }

  function procesarArchivo(file) {
    mostrarErrorFoto('');
    if (!file) return;

    if (!TIPOS_VALIDOS.includes(file.type)) {
      mostrarErrorFoto('Formato no permitido. Usa JPG, PNG, WEBP o GIF.');
      fotoInput.value = '';
      return;
    }
    if (file.size > MAX_FOTO_BYTES) {
      mostrarErrorFoto(`La imagen pesa ${formatBytes(file.size)} y supera el límite de 2MB.`);
      fotoInput.value = '';
      return;
    }

    if (eliminarFotoCheck) eliminarFotoCheck.checked = false;

    const reader = new FileReader();
    reader.onload = (e) => mostrarFoto(e.target.result);
    reader.readAsDataURL(file);

    if (fotoEstado) {
      fotoEstado.innerHTML = '<i class="fas fa-image text-primary me-1"></i>';
      fotoEstado.append(`${file.name} · ${formatBytes(file.size)}`);
    }
    if (btnDeshacerFoto) btnDeshacerFoto.classList.remove('d-none');
    marcarCambios();
  }

  function deshacerFoto() {
    if (fotoInput) fotoInput.value = '';
    if (eliminarFotoCheck) eliminarFotoCheck.checked = false;
    mostrarErrorFoto('');
    mostrarFoto(fotoOriginal);
    if (fotoEstado) fotoEstado.innerHTML = estadoOriginalHtml;
    if (btnDeshacerFoto) btnDeshacerFoto.classList.add('d-none');
    marcarCambios();
  }

  if (fotoInput) {
    fotoInput.addEventListener('change', () => procesarArchivo(fotoInput.files && fotoInput.files[0]));
  }
  if (btnDeshacerFoto) btnDeshacerFoto.addEventListener('click', deshacerFoto);

  // Arrastrar y soltar sobre la zona de foto
  if (uploadZone && fotoInput) {
    ['dragenter', 'dragover'].forEach(ev => uploadZone.addEventListener(ev, (e) => {
      e.preventDefault();
      uploadZone.classList.add('dragging');
    }));
    ['dragleave', 'drop'].forEach(ev => uploadZone.addEventListener(ev, (e) => {
      e.preventDefault();
      uploadZone.classList.remove('dragging');
    }));
    uploadZone.addEventListener('drop', (e) => {
      const file = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
      if (!file) return;
      try {
        const dt = new DataTransfer();
        dt.items.add(file);
        fotoInput.files = dt.files;
      } catch (_) { /* navegador sin DataTransfer: solo vista previa */ }
      procesarArchivo(file);
    });
  }

  if (eliminarFotoCheck) {
    eliminarFotoCheck.addEventListener('change', () => {
      if (eliminarFotoCheck.checked) {
        if (fotoInput) fotoInput.value = '';
        mostrarErrorFoto('');
        mostrarFoto(null);
        if (fotoEstado) fotoEstado.innerHTML = '<i class="fas fa-trash-alt text-danger me-1"></i>La foto se quitará al guardar';
        if (btnDeshacerFoto) btnDeshacerFoto.classList.remove('d-none');
      } else {
        deshacerFoto();
      }
      marcarCambios();
    });
  }

  // ---------- Cambios sin guardar ----------
  const campos = [nombreInput, categoriaInput, precioInput, stockInput, descripcionInput].filter(Boolean);
  const valoresIniciales = campos.map(c => c.value);
  let enviando = false;

  function hayCambios() {
    const fotoCambiada = (fotoInput && fotoInput.files && fotoInput.files.length > 0)
      || (eliminarFotoCheck && eliminarFotoCheck.checked);
    return fotoCambiada || campos.some((c, i) => c.value !== valoresIniciales[i]);
  }

  function marcarCambios() {
    if (!dirtyIndicator) return;
    if (hayCambios()) {
      dirtyIndicator.innerHTML = '<i class="fas fa-circle text-warning me-1" style="font-size:.55rem;vertical-align:middle"></i> Tienes cambios sin guardar';
      dirtyIndicator.classList.add('text-warning-emphasis', 'fw-semibold');
    } else {
      dirtyIndicator.innerHTML = '<i class="fas fa-check-circle text-success me-1"></i> Sin cambios';
      dirtyIndicator.classList.remove('text-warning-emphasis', 'fw-semibold');
    }
  }

  window.addEventListener('beforeunload', (e) => {
    if (!enviando && hayCambios()) {
      e.preventDefault();
      e.returnValue = '';
    }
  });

  // ---------- Validación y envío ----------
  form.addEventListener('submit', (e) => {
    let valido = true;

    const nombreOk = nombreInput && nombreInput.value.trim().length > 0;
    showFieldError(nombreInput, !nombreOk);
    valido = valido && nombreOk;

    const categoriaOk = categoriaInput && categoriaInput.value.trim().length > 0;
    showFieldError(categoriaInput, !categoriaOk);
    valido = valido && categoriaOk;

    const precioNum = precioInput ? parseFloat(precioInput.value) : 0;
    const precioOk = precioInput && precioInput.value !== '' && !isNaN(precioNum) && precioNum > 0;
    showFieldError(precioInput, !precioOk);
    valido = valido && precioOk;

    const stockNum = stockInput ? parseInt(stockInput.value, 10) : -1;
    const stockOk = stockInput && stockInput.value !== '' && !isNaN(stockNum) && stockNum >= 0;
    showFieldError(stockInput, !stockOk);
    valido = valido && stockOk;

    if (!valido) {
      e.preventDefault();
      const primerInvalido = form.querySelector('.is-invalid');
      if (primerInvalido) {
        primerInvalido.scrollIntoView({ behavior: 'smooth', block: 'center' });
        primerInvalido.focus({ preventScroll: true });
      }
      return;
    }

    enviando = true;
    if (btnGuardar) {
      btnGuardar.disabled = true;
      btnGuardar.innerHTML = '<span class="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true"></span> Guardando...';
    }
  });

  campos.forEach((input) => {
    input.addEventListener('input', () => {
      showFieldError(input, false);
      updateLivePreview();
      marcarCambios();
    });
  });

  // Ctrl+S / Cmd+S para guardar
  document.addEventListener('keydown', (e) => {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
      e.preventDefault();
      if (btnGuardar && !btnGuardar.disabled) form.requestSubmit ? form.requestSubmit(btnGuardar) : btnGuardar.click();
    }
  });

  if (uploadZone && fotoPreviewImg) uploadZone.classList.add('has-img');
  updateLivePreview();
  marcarCambios();
})();
