/* =====================================================================
   Dashboard del vendedor
   Lee /vendedor/api/dashboard-metrics y pinta indicadores y gráficos.
   Gráficos de una sola serie: un solo color (esmeralda del módulo).
   ===================================================================== */
(function () {
  const COLOR = '#059669';
  const COLOR_HOVER = '#047857';
  const TEXTO = '#64748B';
  const GRID = '#EEF2F6';
  const soles = new Intl.NumberFormat('es-PE', { style: 'currency', currency: 'PEN' });

  async function fetchMetrics() {
    try {
      const response = await fetch('/vendedor/api/dashboard-metrics', { headers: { 'Accept': 'application/json' } });
      if (!response.ok) throw new Error('HTTP ' + response.status);
      return await response.json();
    } catch (error) {
      console.error('Error al cargar las métricas del dashboard:', error);
      return null;
    }
  }

  const setText = (id, v) => {
    const el = document.getElementById(id);
    if (el) el.textContent = String(v);
  };

  function updateStats(data) {
    setText('ventasHoy', data.ventasHoy ?? 0);
    setText('promosActivas', data.promosActivas ?? 0);
    setText('boletasEmitidas', data.boletasEmitidas ?? 0);
    setText('recomendacionesGeneradas', data.recomendacionesGeneradas ?? 0);
    setText('ingresosHoy', soles.format(Number(data.ingresosHoy || 0)).replace('PEN', 'S/'));
  }

  /** La API solo devuelve los días con ventas: se completan los 7 días con 0. */
  function completarSemana(data7) {
    const porFecha = new Map((data7 || []).map(d => [String(d.label), Number(d.value) || 0]));
    const dias = [];
    const hoy = new Date();
    for (let i = 6; i >= 0; i--) {
      const d = new Date(hoy.getFullYear(), hoy.getMonth(), hoy.getDate() - i);
      const iso = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
      const corto = d.toLocaleDateString('es-PE', { weekday: 'short' }).replace('.', '');
      dias.push({
        label: i === 0 ? 'Hoy' : corto.charAt(0).toUpperCase() + corto.slice(1) + ' ' + d.getDate(),
        titulo: d.toLocaleDateString('es-PE', { weekday: 'long', day: 'numeric', month: 'long' }),
        value: porFecha.get(iso) || 0
      });
    }
    return dias;
  }

  const tooltip = {
    backgroundColor: '#0F172A',
    padding: 10,
    cornerRadius: 8,
    displayColors: false,
    titleFont: { size: 12, weight: '600' },
    bodyFont: { size: 12 }
  };

  function drawVentas7Dias(data7) {
    const canvas = document.getElementById('ventas7diasChart');
    if (!canvas || typeof Chart === 'undefined') return;

    const dias = completarSemana(data7);
    const total = dias.reduce((a, d) => a + d.value, 0);
    setText('total7dias', total);
    const vacio = document.getElementById('ventas7diasVacio');
    if (vacio) vacio.hidden = total > 0;

    new Chart(canvas.getContext('2d'), {
      type: 'bar',
      data: {
        labels: dias.map(d => d.label),
        datasets: [{
          label: 'Ventas',
          data: dias.map(d => d.value),
          backgroundColor: COLOR,
          hoverBackgroundColor: COLOR_HOVER,
          borderRadius: { topLeft: 4, topRight: 4 },
          borderSkipped: 'bottom',
          maxBarThickness: 40
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
          tooltip: {
            ...tooltip,
            callbacks: {
              title: items => dias[items[0].dataIndex].titulo,
              label: c => c.parsed.y === 1 ? '1 venta' : c.parsed.y + ' ventas'
            }
          }
        },
        scales: {
          x: { grid: { display: false }, border: { display: false }, ticks: { color: TEXTO, font: { size: 11 } } },
          y: {
            beginAtZero: true,
            suggestedMax: 4,
            grid: { color: GRID },
            border: { display: false },
            ticks: { color: TEXTO, font: { size: 11 }, precision: 0 }
          }
        }
      }
    });
  }

  function drawCategorias(categorias) {
    const canvas = document.getElementById('ventasPorCategoriaChart');
    if (!canvas || typeof Chart === 'undefined') return;

    // Mayor a menor; más de 8 categorías se agrupan en "Otras"
    const ordenadas = (categorias || [])
      .map(c => ({ label: String(c.label), value: Number(c.value) || 0 }))
      .sort((a, b) => b.value - a.value);
    let filas = ordenadas;
    if (ordenadas.length > 8) {
      const resto = ordenadas.slice(7).reduce((a, c) => a + c.value, 0);
      filas = ordenadas.slice(0, 7).concat([{ label: 'Otras', value: resto }]);
    }

    const vacio = document.getElementById('categoriasVacio');
    if (vacio) vacio.hidden = filas.length > 0;
    if (!filas.length) return;

    new Chart(canvas.getContext('2d'), {
      type: 'bar',
      data: {
        labels: filas.map(f => f.label),
        datasets: [{
          label: 'Productos',
          data: filas.map(f => f.value),
          backgroundColor: COLOR,
          hoverBackgroundColor: COLOR_HOVER,
          borderRadius: { topRight: 4, bottomRight: 4 },
          borderSkipped: 'left',
          maxBarThickness: 22
        }]
      },
      options: {
        indexAxis: 'y',
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
          tooltip: {
            ...tooltip,
            callbacks: { label: c => c.parsed.x === 1 ? '1 producto' : c.parsed.x + ' productos' }
          }
        },
        scales: {
          x: {
            beginAtZero: true,
            grid: { color: GRID },
            border: { display: false },
            ticks: { color: TEXTO, font: { size: 11 }, precision: 0 }
          },
          y: { grid: { display: false }, border: { display: false }, ticks: { color: '#334155', font: { size: 12 } } }
        }
      }
    });
  }

  async function boot() {
    const data = await fetchMetrics() || {};
    updateStats(data);
    drawVentas7Dias(data.ventas7dias);
    drawCategorias(data.categorias);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
