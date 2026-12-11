(() => {
  document.addEventListener('DOMContentLoaded', () => {
    const form = document.getElementById('filtrosForm');
    const input = document.getElementById('busqueda');
    const fechaInicio = document.getElementById('fechaInicio');
    const fechaFin = document.getElementById('fechaFin');
    const listaSugerencias = document.getElementById('listaSugerencias');
    const sugerencias = document.getElementById('sugerencias');

    // Envía el formulario completo (búsqueda + fechas); Enter ya lo hace de forma nativa.
    const enviar = () => {
      if (!form) return;
      if (form.requestSubmit) form.requestSubmit();
      else form.submit();
    };

    // ---------- Rangos rápidos ----------
    const iso = (d) => {
      const m = String(d.getMonth() + 1).padStart(2, '0');
      const day = String(d.getDate()).padStart(2, '0');
      return `${d.getFullYear()}-${m}-${day}`;
    };

    const rangoActual = () => {
      if (!fechaInicio || !fechaFin) return null;
      const hoy = new Date();
      const desde = fechaInicio.value;
      const hasta = fechaFin.value;
      if (!desde && !hasta) return 'todo';
      if (hasta !== iso(hoy)) return null;
      if (desde === iso(hoy)) return 'hoy';
      const hace7 = new Date(hoy); hace7.setDate(hoy.getDate() - 6);
      if (desde === iso(hace7)) return '7';
      if (desde === iso(new Date(hoy.getFullYear(), hoy.getMonth(), 1))) return 'mes';
      return null;
    };

    document.querySelectorAll('.vh-chip[data-rango]').forEach((chip) => {
      chip.classList.toggle('active', chip.dataset.rango === rangoActual());
      chip.addEventListener('click', () => {
        if (!fechaInicio || !fechaFin) return;
        const hoy = new Date();
        let desde = '';
        let hasta = iso(hoy);
        switch (chip.dataset.rango) {
          case 'hoy': desde = iso(hoy); break;
          case '7': { const d = new Date(hoy); d.setDate(hoy.getDate() - 6); desde = iso(d); break; }
          case 'mes': desde = iso(new Date(hoy.getFullYear(), hoy.getMonth(), 1)); break;
          default: desde = ''; hasta = '';
        }
        fechaInicio.value = desde;
        fechaFin.value = hasta;
        enviar();
      });
    });

    // Evita rangos invertidos
    if (fechaInicio && fechaFin) {
      const sincronizar = () => {
        fechaFin.min = fechaInicio.value || '';
        fechaInicio.max = fechaFin.value || '';
      };
      fechaInicio.addEventListener('change', sincronizar);
      fechaFin.addEventListener('change', sincronizar);
      sincronizar();
    }

    // ---------- Sugerencias de clientes ----------
    let debounceTimer = null;

    const ocultarSugerencias = () => {
      if (sugerencias) sugerencias.style.display = 'none';
      if (listaSugerencias) listaSugerencias.innerHTML = '';
    };

    const pintarSugerencias = (items) => {
      if (!listaSugerencias || !sugerencias) return;
      listaSugerencias.innerHTML = '';

      if (!items || items.length === 0) {
        ocultarSugerencias();
        return;
      }

      items.forEach((item) => {
        const li = document.createElement('li');
        li.innerHTML = '<span class="suf-nombre"></span><span class="suf-telefono"></span>';
        li.querySelector('.suf-nombre').textContent = item.nombre || '';
        li.querySelector('.suf-telefono').textContent = item.telefono || '';
        li.addEventListener('click', () => {
          input.value = item.nombre || item.telefono || '';
          ocultarSugerencias();
          enviar();
        });
        listaSugerencias.appendChild(li);
      });

      sugerencias.style.display = 'block';
    };

    const buscarSugerencias = async (q) => {
      if (!q) {
        ocultarSugerencias();
        return;
      }
      try {
        const resp = await fetch('/vendedor/api/clientes/sugerencias?q=' + encodeURIComponent(q));
        if (!resp.ok) {
          ocultarSugerencias();
          return;
        }
        pintarSugerencias(await resp.json());
      } catch (e) {
        console.error('Error al buscar sugerencias:', e);
        ocultarSugerencias();
      }
    };

    if (listaSugerencias && sugerencias && input) {
      input.addEventListener('input', () => {
        clearTimeout(debounceTimer);
        const q = input.value.trim();
        debounceTimer = setTimeout(() => buscarSugerencias(q), 300);
      });

      input.addEventListener('keydown', (e) => {
        if (e.key === 'Escape') ocultarSugerencias();
      });

      document.addEventListener('click', (e) => {
        if (!sugerencias.contains(e.target) && e.target !== input) {
          ocultarSugerencias();
        }
      });
    }
  });
})();
