

class DashboardFarmaceutico {
    constructor() {
        // Gráficos
        this.ventasChart = null;
        this.stockChart = null;

        // Datos que se leen del HTML (Thymeleaf) o de la API
        this.ventasHoy = 0;
        this.bajoStockCount = 0;
        this.stockNormalCount = 0;
        this.recetasPendientes = 0;
        this.totalMedicamentos = 0;
        this.recetasCompletadas = 0;
        this.proveedoresActivos = 0;
        this.eficienciaPorc = 0;

        // Ventas reales para gráfico y tabla
        this.ventas = [];
        this.datosVentas7Dias = { labels: [], datos: [] };

        // Configuración
        this.intervaloRefresco = 60000; // 60s

        // Endpoints
        this.API_VENTAS = '/farmaceutico/api/ventas';
        this.API_STATS  = '/farmaceutico/api/dashboard/estadisticas';
    }

    // ---------- Arranque ----------
    init() {
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', () => this.iniciar());
        } else {
            this.iniciar();
        }
    }

    async iniciar() {
        try {
            this.leerDatosDelHTML();
            this.actualizarHora();
            setInterval(() => this.actualizarHora(), 1000);

            await this.cargarVentas();
            this.calcularVentas7Dias();

            this.crearGraficoVentas();
            this.crearGraficoStock();
            this.renderUltimasVentas();

            this.verificarStockCritico();
            this.animarTarjetas();

            this.configurarRefrescoAutomatico();

            console.log('Dashboard farmaceutico cargado');
        } catch (e) {
            console.error('Error iniciando dashboard:', e);
        }
    }

    // ---------- Lectura de datos renderizados por Thymeleaf ----------
    leerDatosDelHTML() {
        const num = (sel) => {
            const el = document.querySelector(sel);
            if (!el) return 0;
            const limpio = (el.textContent || '').toString().replace(/[^\d.-]/g, '');
            return parseFloat(limpio) || 0;
        };

        this.ventasHoy = num('[data-ventas-hoy]');
        this.bajoStockCount = num('[data-bajo-stock]');
        this.recetasPendientes = num('[data-recetas-pendientes]');

        this.totalMedicamentos = num('[data-kpi="totalMedicamentos"]');
        this.recetasCompletadas = num('[data-kpi="recetasCompletadas"]');
        this.proveedoresActivos = num('[data-kpi="proveedoresActivos"]');
        this.eficienciaPorc = num('[data-kpi="eficienciaPorc"]');

        this.stockNormalCount = Math.max(this.totalMedicamentos - this.bajoStockCount, 0);
    }

    // ---------- Ventas reales desde la API ----------
    async cargarVentas() {
        try {
            const resp = await fetch(this.API_VENTAS, { headers: { 'Accept': 'application/json' } });
            if (!resp.ok) throw new Error('HTTP ' + resp.status);
            const data = await resp.json();
            this.ventas = Array.isArray(data) ? data : [];
        } catch (e) {
            console.warn('No se pudieron cargar las ventas desde la API:', e.message);
            this.ventas = [];
        }
    }

    _fechaVenta(v) {
        const raw = v.fecha || v.fechaVenta || v.createdAt || v.fecha_creacion || null;
        if (!raw) return null;
        const d = new Date(raw);
        return isNaN(d.getTime()) ? null : d;
    }

    _totalVenta(v) {
        const cand = v.total != null ? v.total
            : (v.montoTotal != null ? v.montoTotal
            : (v.monto != null ? v.monto
            : (v.importe != null ? v.importe
            : (v.precioTotal != null ? v.precioTotal : 0))));
        const n = parseFloat(cand);
        return isNaN(n) ? 0 : n;
    }

    _soles(n) {
        return 'S/ ' + Number(n || 0).toLocaleString('es-PE', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    }

    _esc(v) {
        return String(v ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }

    _metodoPago(v) {
        return v.metodoPago || v.metodo_pago || v.metodo || 'Efectivo';
    }

    // ---------- Serie de 7 dias a partir de ventas reales ----------
    calcularVentas7Dias() {
        const dias = ['Dom', 'Lun', 'Mar', 'Mie', 'Jue', 'Vie', 'Sab'];
        const hoy = new Date();
        const labels = [];
        const buckets = [];
        const claves = [];

        for (let i = 6; i >= 0; i--) {
            const f = new Date(hoy);
            f.setDate(hoy.getDate() - i);
            labels.push(dias[f.getDay()]);
            claves.push(f.toISOString().slice(0, 10));
            buckets.push(0);
        }

        this.ventas.forEach(v => {
            const f = this._fechaVenta(v);
            if (!f) return;
            const clave = f.toISOString().slice(0, 10);
            const idx = claves.indexOf(clave);
            if (idx >= 0) buckets[idx] += this._totalVenta(v);
        });

        this.datosVentas7Dias = {
            labels,
            datos: buckets.map(n => Math.round(n * 100) / 100)
        };
        const total = document.getElementById('totalSemana');
        const suma = buckets.reduce((a, b) => a + b, 0);
        if (total) total.textContent = this._soles(suma);
        // Semana sin ventas: un mensaje en vez de un gráfico vacío
        const vacio = document.getElementById('ventasVacio');
        if (vacio) vacio.hidden = suma > 0;
    }

    // ---------- Grafico de ventas (linea) ----------
    crearGraficoVentas() {
        const canvas = document.getElementById('ventasChart');
        if (!canvas || typeof Chart === 'undefined') return;
        if (this.ventasChart) this.ventasChart.destroy();

        this.ventasChart = new Chart(canvas.getContext('2d'), {
            type: 'bar',
            data: {
                labels: this.datosVentas7Dias.labels,
                datasets: [{
                    label: 'Ventas (S/)',
                    data: this.datosVentas7Dias.datos,
                    backgroundColor: this.datosVentas7Dias.datos.map((_, i, arr) => i === arr.length - 1 ? '#0f6e56' : '#1d9e75cc'),
                    hoverBackgroundColor: '#0f6e56',
                    borderRadius: 6,
                    borderSkipped: false,
                    maxBarThickness: 44
                }]
            },
            options: {
                responsive: true,
                maintainAspectRatio: false,
                interaction: { mode: 'index', intersect: false },
                plugins: {
                    legend: { display: false },
                    tooltip: {
                        backgroundColor: '#101828',
                        padding: 10,
                        cornerRadius: 8,
                        displayColors: false,
                        callbacks: { label: c => 'Ventas: ' + this._soles(c.parsed.y) }
                    }
                },
                scales: {
                    y: {
                        beginAtZero: true,
                        ticks: { callback: v => 'S/ ' + v, color: '#667085', font: { size: 11 } },
                        grid: { color: '#eef0f3' },
                        border: { display: false }
                    },
                    x: { ticks: { color: '#667085', font: { size: 11 } }, grid: { display: false }, border: { display: false } }
                }
            }
        });
    }

    // ---------- Grafico de stock (doughnut) ----------
    crearGraficoStock() {
        const canvas = document.getElementById('stockChart');
        if (!canvas || typeof Chart === 'undefined') return;
        if (this.stockChart) this.stockChart.destroy();

        const normal = Math.max(this.stockNormalCount, 0);
        const bajo = Math.max(this.bajoStockCount, 0);

        this.stockChart = new Chart(canvas.getContext('2d'), {
            type: 'doughnut',
            data: {
                labels: ['Stock Normal', 'Stock Bajo'],
                datasets: [{
                    data: [normal, bajo],
                    backgroundColor: ['#1d9e75', '#f04438'],
                    borderColor: '#fff',
                    borderWidth: 3,
                    hoverOffset: 6
                }]
            },
            options: {
                responsive: true,
                maintainAspectRatio: false,
                cutout: '72%',
                plugins: {
                    legend: { display: false },
                    tooltip: {
                        backgroundColor: '#101828',
                        padding: 10,
                        cornerRadius: 8,
                        callbacks: {
                            label: c => {
                                const total = c.dataset.data.reduce((a, b) => a + b, 0) || 1;
                                const pct = ((c.parsed / total) * 100).toFixed(1);
                                return c.label + ': ' + c.parsed + ' (' + pct + '%)';
                            }
                        }
                    }
                }
            }
        });
    }

    // ---------- Tabla de ultimas ventas (reales) ----------
    renderUltimasVentas() {
        const tbody = document.getElementById('tablaUltimasVentas');
        if (!tbody) return;

        if (!this.ventas.length) {
            tbody.innerHTML = '<tr><td colspan="4" class="fd-table-empty">Aún no hay ventas registradas.</td></tr>';
            return;
        }

        const ordenadas = [...this.ventas].sort((a, b) => {
            const fa = this._fechaVenta(a), fb = this._fechaVenta(b);
            return (fb ? fb.getTime() : 0) - (fa ? fa.getTime() : 0);
        }).slice(0, 5);

        tbody.innerHTML = ordenadas.map(v => {
            const id = v.id != null ? '#VTA' + String(v.id).padStart(5, '0') : '-';
            const f = this._fechaVenta(v);
            const fechaTxt = f ? f.toLocaleString('es-PE', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : '-';
            const total = this._totalVenta(v);
            return '<tr>' +
                '<td class="fd-sale-id">' + this._esc(id) + '</td>' +
                '<td class="muted">' + this._esc(fechaTxt) + '</td>' +
                '<td><span class="fx-badge">' + this._esc(this._metodoPago(v)) + '</span></td>' +
                '<td class="right num"><b>' + this._soles(total) + '</b></td>' +
                '</tr>';
        }).join('');
    }

    // ---------- Alerta de stock critico ----------
    verificarStockCritico() {
        const alerta = document.getElementById('alertaStockCritico');
        const texto = document.getElementById('medicamentosAlerta');
        if (!alerta || !texto) return;

        if (this.bajoStockCount > 0) {
            const n = this.bajoStockCount;
            texto.textContent = n === 1
                ? 'Tienes 1 medicamento con stock bajo. Actualiza el inventario.'
                : 'Tienes ' + n + ' medicamentos con stock bajo. Actualiza el inventario.';
            alerta.classList.remove('d-none');
        } else {
            alerta.classList.add('d-none');
        }
    }

    // ---------- Animaciones ----------
    animarTarjetas() {
        document.querySelectorAll('.fx-kpi').forEach((c, i) => {
            c.animate([{ opacity: 0, transform: 'translateY(6px)' }, { opacity: 1, transform: 'none' }],
                { duration: 300, delay: i * 60, easing: 'ease-out', fill: 'backwards' });
        });
    }

    // ---------- Hora ----------
    actualizarHora() {
        const el = document.getElementById('horaActualizacion');
        if (!el) return;
        el.textContent = new Intl.DateTimeFormat('es-PE', {
            hour: '2-digit', minute: '2-digit', second: '2-digit'
        }).format(new Date());
    }

    // ---------- Refresco automatico (estadisticas + ventas) ----------
    configurarRefrescoAutomatico() {
        setInterval(async () => {
            await this.refrescarEstadisticas();
            await this.cargarVentas();
            this.calcularVentas7Dias();
            if (this.ventasChart) {
                this.ventasChart.data.labels = this.datosVentas7Dias.labels;
                this.ventasChart.data.datasets[0].data = this.datosVentas7Dias.datos;
                this.ventasChart.update('none');
            }
            this.renderUltimasVentas();
        }, this.intervaloRefresco);
    }

    async refrescarEstadisticas() {
        try {
            const resp = await fetch(this.API_STATS, { headers: { 'Accept': 'application/json' } });
            if (!resp.ok) return;
            const d = await resp.json();
            if (!d.success) return;

            this.ventasHoy = d.ventasHoy != null ? d.ventasHoy : this.ventasHoy;
            this.bajoStockCount = d.bajoStockCount != null ? d.bajoStockCount : this.bajoStockCount;
            this.stockNormalCount = d.stockNormalCount != null ? d.stockNormalCount : this.stockNormalCount;
            this.recetasPendientes = d.recetasPendientes != null ? d.recetasPendientes : this.recetasPendientes;
            this.totalMedicamentos = d.totalMedicamentos != null ? d.totalMedicamentos : this.totalMedicamentos;
            this.recetasCompletadas = d.recetasCompletadas != null ? d.recetasCompletadas : this.recetasCompletadas;
            this.proveedoresActivos = d.proveedoresActivos != null ? d.proveedoresActivos : this.proveedoresActivos;
            this.eficienciaPorc = d.eficienciaPorc != null ? d.eficienciaPorc : this.eficienciaPorc;

            this.pintarEstadisticas();

            if (this.stockChart) {
                this.stockChart.data.datasets[0].data = [
                    Math.max(this.stockNormalCount, 0),
                    Math.max(this.bajoStockCount, 0)
                ];
                this.stockChart.update('none');
            }
            this.verificarStockCritico();
        } catch (e) {
            console.warn('No se pudieron refrescar las estadisticas:', e.message);
        }
    }

    pintarEstadisticas() {
        const setTxt = (sel, val) => { const el = document.querySelector(sel); if (el) el.textContent = val; };

        setTxt('[data-ventas-hoy]', this._soles(this.ventasHoy));
        setTxt('[data-bajo-stock]', this.bajoStockCount);
        setTxt('[data-recetas-pendientes]', this.recetasPendientes);

        const kpis = {
            totalMedicamentos: this.totalMedicamentos,
            recetasCompletadas: this.recetasCompletadas,
            proveedoresActivos: this.proveedoresActivos,
            eficienciaPorc: this.eficienciaPorc + '%'
        };
        Object.entries(kpis).forEach(([clave, valor]) => {
            const el = document.querySelector(`[data-kpi="${clave}"]`);
            if (el && el.textContent !== String(valor)) { el.textContent = valor; this._flash(el); }
        });
        const barra = document.querySelector('[data-kpi-bar="eficienciaPorc"]');
        if (barra) barra.style.width = Math.min(Math.max(this.eficienciaPorc, 0), 100) + '%';
    }

    _flash(el) {
        el.style.animation = 'none';
        void el.offsetWidth;
        el.style.animation = 'scaleIn .3s ease-out';
    }

    // ---------- Notificaciones toast ----------
    mostrarNotificacion(titulo, mensaje, tipo) {
        tipo = tipo || 'info';
        const toast = document.createElement('div');
        toast.className = 'toast-notif toast-' + tipo;
        toast.innerHTML = '<strong>' + this._esc(titulo) + '</strong><p>' + this._esc(mensaje) + '</p>';
        document.body.appendChild(toast);
        setTimeout(() => {
            toast.style.animation = 'slideOutRight .3s ease-out forwards';
            setTimeout(() => toast.remove(), 300);
        }, 4000);
    }

    // ---------- Exportar CSV ----------
    exportarDatos() {
        try {
            const filas = [
                ['Metrica', 'Valor'],
                ['Fecha', new Date().toLocaleString('es-PE')],
                ['Ventas de hoy (S/)', this.ventasHoy],
                ['Stock bajo', this.bajoStockCount],
                ['Recetas pendientes', this.recetasPendientes],
                ['Total medicamentos', this.totalMedicamentos],
                ['Recetas completadas', this.recetasCompletadas],
                ['Proveedores activos', this.proveedoresActivos],
                ['Eficiencia (%)', this.eficienciaPorc]
            ];
            const csv = filas.map(f => f.join(',')).join('\n');
            const blob = new Blob(['\ufeff' + csv], { type: 'text/csv;charset=utf-8;' });
            const url = URL.createObjectURL(blob);
            const a = document.createElement('a');
            a.href = url;
            a.download = 'dashboard-farmaceutico-' + Date.now() + '.csv';
            a.click();
            URL.revokeObjectURL(url);
            this.mostrarNotificacion('Exportado', 'Los datos se descargaron en CSV.', 'success');
        } catch (e) {
            this.mostrarNotificacion('Error', 'No se pudo exportar: ' + e.message, 'error');
        }
    }

    // ---------- Imprimir ----------
    imprimirDashboard() {
        window.print();
    }
}

// Inicializacion global
const dashboard = new DashboardFarmaceutico();
dashboard.init();
window.dashboard = dashboard;