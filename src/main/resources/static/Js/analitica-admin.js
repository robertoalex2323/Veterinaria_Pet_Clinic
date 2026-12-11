/* =========================================================
   Administrador - Analítica e IA
   - Monitor del modelo de triaje:  GET /admin/api/ml/metricas
   - Demanda, pronóstico y anomalías: GET /admin/api/analitica/demanda?dias=N
   ========================================================= */
(function () {
    'use strict';

    // Roles de color (mismos valores que .viz-root en analitica-admin.css)
    var C = {
        serie: '#257de0',
        serieSuave: 'rgba(37, 125, 224, .14)',
        critico: '#dc3c3d',
        texto: '#1F2937',
        texto2: '#6B7280',
        grid: '#EEF2F7',
        superficie: '#FFFFFF'
    };
    // Escala secuencial azul (claro -> oscuro) para la matriz de confusión
    var SECUENCIAL = ['#cce3fd', '#b6d5f8', '#9dc8f7', '#84b9f3', '#6aabf1', '#519ced', '#338ced', '#257de0', '#2370cd', '#1b64be'];
    var DIAS_MODELO_ANTIGUO = 30;

    var NOMBRES_CLASE = {
        CONSULTA_GENERAL: 'Consulta general',
        PRIORIDAD_MEDIA: 'Prioridad media',
        URGENCIA_ALTA: 'Urgencia alta',
        EMERGENCIA_CRITICA: 'Emergencia crítica'
    };

    var fmtEntero = new Intl.NumberFormat('es-PE', { maximumFractionDigits: 0 });
    var fmtSoles = new Intl.NumberFormat('es-PE', { style: 'currency', currency: 'PEN', maximumFractionDigits: 0 });
    var fmtSolesExacto = new Intl.NumberFormat('es-PE', { style: 'currency', currency: 'PEN', minimumFractionDigits: 2 });

    function esc(v) {
        return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) {
            return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
        });
    }
    function pct(v, dec) {
        return (typeof v === 'number' && isFinite(v)) ? (v * 100).toFixed(dec == null ? 1 : dec) + ' %' : '—';
    }
    function nombreClase(c) { return NOMBRES_CLASE[c] || String(c).replace(/_/g, ' '); }
    function fechaCorta(iso) {
        var p = String(iso).split('-');
        return p.length === 3 ? p[2] + '/' + p[1] : iso;
    }
    function fechaLarga(iso) {
        var d = new Date(iso + 'T00:00:00');
        return d.toLocaleDateString('es-PE', { weekday: 'short', day: '2-digit', month: 'short', year: 'numeric' });
    }
    function kpi(label, valor, sub) {
        return '<div class="ana-kpi"><span class="ana-kpi-label">' + esc(label) + '</span>' +
            '<span class="ana-kpi-value">' + esc(valor) + '</span>' +
            (sub ? '<span class="ana-kpi-sub">' + sub + '</span>' : '') + '</div>';
    }
    function placeholder(icono, texto) {
        return '<div class="ana-placeholder"><i class="fas ' + icono + '"></i>' + esc(texto) + '</div>';
    }

    function obtenerJson(url) {
        return fetch(url, { headers: { 'Accept': 'application/json' } }).then(function (r) {
            return r.json().catch(function () { return {}; }).then(function (data) {
                if (!r.ok) {
                    var err = new Error(data.error || ('Error ' + r.status));
                    err.data = data;
                    throw err;
                }
                return data;
            });
        });
    }

    var charts = {};
    function crearChart(id, config) {
        if (charts[id]) charts[id].destroy();
        var canvas = document.getElementById(id);
        if (!canvas || !window.Chart) return null;
        charts[id] = new Chart(canvas, config);
        return charts[id];
    }

    var ejes = {
        ticks: { color: C.texto2, font: { size: 11 } },
        grid: { color: C.grid, drawTicks: false },
        border: { display: false }
    };
    var tooltipBase = {
        backgroundColor: '#111827',
        titleColor: '#fff',
        bodyColor: '#E5E7EB',
        padding: 10,
        cornerRadius: 8,
        displayColors: false
    };

    // ======================================================
    // 1) MONITOR DEL MODELO
    // ======================================================
    var mlEstado = document.getElementById('mlEstado');
    var mlContenido = document.getElementById('mlContenido');

    function estado(tipo, icono, texto) {
        mlEstado.className = 'ana-status is-' + tipo;
        mlEstado.innerHTML = '<i class="fas ' + icono + '"></i> ' + esc(texto);
    }

    function cargarModelo() {
        estado('info', 'fa-spinner fa-spin', 'Cargando…');
        obtenerJson('/admin/api/ml/metricas')
            .then(renderModelo)
            .catch(function (e) {
                estado('critical', 'fa-circle-xmark', 'Servicio no disponible');
                mlContenido.innerHTML = placeholder('fa-plug-circle-xmark', e.message) +
                    (e.data && e.data.url ? '<p class="ana-note"><i class="fas fa-circle-info"></i>URL configurada: ' + esc(e.data.url) + '</p>' : '');
            });
    }

    function composicion(m) {
        var cd = m.composicion_datos;
        if (cd) return cd;
        // Métricas generadas por versiones anteriores de train_model.py
        var reales = (m.casos_reales && m.casos_reales.total) || 0;
        var regReales = m.casos_reales ? ((m.casos_reales.entrenamiento || 0) * 3 + (m.casos_reales.evaluacion || 0)) : 0;
        return {
            casos_redactados: (m.casos_base || 0) - reales,
            casos_reales: reales,
            registros_sinteticos: (m.total_muestras || 0) - regReales,
            registros_reales: regReales
        };
    }

    function renderModelo(m) {
        // Frescura del entrenamiento
        var fecha = m.timestamp ? new Date(m.timestamp) : null;
        var dias = fecha ? Math.floor((Date.now() - fecha.getTime()) / 86400000) : null;
        if (dias == null) {
            estado('warning', 'fa-circle-question', 'Fecha de entrenamiento desconocida');
        } else if (dias > DIAS_MODELO_ANTIGUO) {
            estado('warning', 'fa-triangle-exclamation', 'Entrenado hace ' + dias + ' días: conviene reentrenar');
        } else {
            estado('good', 'fa-circle-check', 'En línea · entrenado hace ' + (dias === 0 ? 'menos de 1 día' : dias + (dias === 1 ? ' día' : ' días')));
        }

        var cd = composicion(m);
        var dif = m.diferencial || {};
        var vit = m.aporte_signos_vitales || {};
        var reales = m.casos_reales || {};

        var html = '<div class="ana-kpis">' +
            kpi('Exactitud del triaje', pct(m.accuracy), esc(fmtEntero.format(m.muestras_evaluacion || 0)) + ' registros no vistos en el entrenamiento') +
            kpi('Diagnóstico diferencial', pct(dif.accuracy_top1), 'Top-3: ' + pct(dif.accuracy_top3) + ' · ' + ((dif.grupos || []).length) + ' grupos') +
            kpi('Aporte de signos vitales', (typeof vit.aporte_puntos === 'number' ? (vit.aporte_puntos >= 0 ? '+' : '') + vit.aporte_puntos.toFixed(1) + ' pts' : '—'),
                'Sin vitales: ' + pct(vit.accuracy_sin_vitales)) +
            kpi('Exactitud en casos reales', reales.accuracy != null ? pct(reales.accuracy) : '—',
                reales.accuracy != null ? esc(reales.evaluacion) + ' consultas reales evaluadas' : 'Aún sin casos reales suficientes') +
            kpi('Último entrenamiento', fecha ? fecha.toLocaleDateString('es-PE', { day: '2-digit', month: 'short', year: 'numeric' }) : '—',
                fecha ? esc(fecha.toLocaleTimeString('es-PE', { hour: '2-digit', minute: '2-digit' })) : '') +
            '</div>';

        // Composición del dataset
        html += '<div class="ana-kpis">' +
            kpi('Casos clínicos redactados', fmtEntero.format(cd.casos_redactados || 0), 'Base de conocimiento escrita a mano') +
            kpi('Registros sintéticos', fmtEntero.format(cd.registros_sinteticos || 0), 'Variantes generadas (terminología y signos vitales)') +
            kpi('Casos reales', fmtEntero.format(cd.casos_reales || 0), fmtEntero.format(cd.registros_reales || 0) + ' registros en el dataset') +
            '</div>';

        html += '<div class="ana-grid">' +
            '<div class="ana-card"><h4>Exactitud del triaje por especie</h4>' +
            '<p class="ana-card-sub">Porcentaje de casos de evaluación clasificados correctamente.</p>' +
            '<div class="ana-chart"><canvas id="chartEspecies" role="img" aria-label="Exactitud por especie"></canvas></div></div>' +
            '<div class="ana-card"><h4>Matriz de confusión</h4>' +
            '<p class="ana-card-sub">Filas: nivel real · columnas: nivel predicho. Color = % de la fila; el borde marca los aciertos.</p>' +
            '<div id="matrizConfusion"></div></div>' +
            '</div>';

        html += '<div class="ana-grid mt-3">' +
            '<div class="ana-card"><h4>Rendimiento por nivel de urgencia</h4>' +
            '<p class="ana-card-sub">Precisión: de lo que predijo, cuánto acertó · Sensibilidad: de los casos reales, cuántos detectó.</p>' +
            tablaClases(m) + '</div>' +
            '<div class="ana-card"><h4>Cómo funciona</h4>' + algoritmos(m) + '</div>' +
            '</div>';

        if (m.nota_datos) {
            html += '<p class="ana-note"><i class="fas fa-circle-info"></i>' + esc(m.nota_datos) + '</p>';
        }

        mlContenido.innerHTML = html;
        graficoEspecies(m.accuracy_por_especie || {});
        document.getElementById('matrizConfusion').innerHTML = matriz(m.clases || [], m.matriz_confusion || []);
    }

    function tablaClases(m) {
        var rep = m.reporte_clasificacion || {};
        var filas = (m.clases || []).map(function (c) {
            var r = rep[c] || {};
            return '<tr><td>' + esc(nombreClase(c)) + '</td>' +
                '<td class="num">' + pct(r.precision) + '</td>' +
                '<td class="num">' + pct(r.recall) + '</td>' +
                '<td class="num">' + pct(r['f1-score']) + '</td>' +
                '<td class="num">' + esc(fmtEntero.format(r.support || 0)) + '</td></tr>';
        }).join('');
        if (!filas) return placeholder('fa-table', 'Sin reporte de clasificación.');
        return '<div class="table-responsive"><table class="ana-table"><thead><tr>' +
            '<th>Nivel</th><th class="num">Precisión</th><th class="num">Sensibilidad</th><th class="num">F1</th><th class="num">Casos</th>' +
            '</tr></thead><tbody>' + filas + '</tbody></table></div>';
    }

    function algoritmos(m) {
        var a = m.algoritmos || {};
        var html = '<table class="ana-table"><tbody>' +
            '<tr><td>Triaje</td><td>' + esc(a.triaje || '—') + '</td></tr>' +
            '<tr><td>Diferencial</td><td>' + esc(a.diferencial || '—') + '</td></tr>' +
            '<tr><td>Diagnóstico específico</td><td>' + esc(a.diagnostico_especifico || '—') + '</td></tr>' +
            '</tbody></table>';
        if ((m.variables || []).length) {
            html += '<p class="ana-card-sub mt-3 mb-2">Variables de entrada</p><div class="ana-chips">' +
                m.variables.map(function (v) { return '<span>' + esc(v) + '</span>'; }).join('') + '</div>';
        }
        return html;
    }

    function graficoEspecies(datos) {
        var especies = Object.keys(datos).sort(function (a, b) { return datos[b] - datos[a]; });
        var canvas = document.getElementById('chartEspecies');
        if (!especies.length) {
            canvas.parentElement.innerHTML = placeholder('fa-paw', 'Sin datos por especie.');
            return;
        }
        // Etiqueta directa al final de cada barra (texto en tinta de texto, no del color de la serie)
        var etiquetas = {
            id: 'etiquetasBarras',
            afterDatasetsDraw: function (chart) {
                var ctx = chart.ctx;
                ctx.save();
                ctx.font = '600 11px Inter, sans-serif';
                ctx.fillStyle = C.texto;
                ctx.textBaseline = 'middle';
                chart.getDatasetMeta(0).data.forEach(function (bar, i) {
                    ctx.fillText(pct(datos[especies[i]], 0), bar.x + 6, bar.y);
                });
                ctx.restore();
            }
        };
        crearChart('chartEspecies', {
            type: 'bar',
            data: {
                labels: especies,
                datasets: [{
                    data: especies.map(function (e) { return datos[e]; }),
                    backgroundColor: C.serie,
                    hoverBackgroundColor: '#1b64be',
                    borderRadius: { topRight: 4, bottomRight: 4 },
                    borderSkipped: 'start',
                    barThickness: 18
                }]
            },
            options: {
                indexAxis: 'y',
                responsive: true,
                maintainAspectRatio: false,
                layout: { padding: { right: 44 } },
                scales: {
                    x: Object.assign({}, ejes, { min: 0, max: 1, ticks: { color: C.texto2, callback: function (v) { return (v * 100) + ' %'; }, stepSize: 0.25 } }),
                    y: Object.assign({}, ejes, { grid: { display: false }, ticks: { color: C.texto, font: { size: 12, weight: '600' } } })
                },
                plugins: {
                    legend: { display: false },
                    tooltip: Object.assign({}, tooltipBase, {
                        callbacks: { label: function (c) { return 'Exactitud: ' + pct(c.raw); } }
                    })
                }
            },
            plugins: [etiquetas]
        });
    }

    function matriz(clases, cm) {
        if (!clases.length || !cm.length) return placeholder('fa-table-cells', 'Sin matriz de confusión.');
        var head = '<tr><th></th>' + clases.map(function (c) { return '<th scope="col">' + esc(nombreClase(c)) + '</th>'; }).join('') + '</tr>';
        var body = cm.map(function (fila, i) {
            var total = fila.reduce(function (s, v) { return s + v; }, 0);
            return '<tr><th scope="row">' + esc(nombreClase(clases[i])) + '</th>' + fila.map(function (v, j) {
                var frac = total ? v / total : 0;
                var estilo = '', clase = (i === j ? 'diag' : '');
                if (v > 0) {
                    var paso = Math.min(SECUENCIAL.length - 1, Math.round(frac * (SECUENCIAL.length - 1)));
                    estilo = ' style="background:' + SECUENCIAL[paso] + '"';
                    if (paso >= 6) clase += ' on-dark';
                }
                var titulo = 'Real: ' + nombreClase(clases[i]) + ' · Predicho: ' + nombreClase(clases[j]) + ' · ' + v + ' casos (' + pct(frac, 0) + ' de la fila)';
                return '<td class="' + clase + '"' + estilo + ' title="' + esc(titulo) + '">' + v + '<small>' + pct(frac, 0) + '</small></td>';
            }).join('') + '</tr>';
        }).join('');
        return '<div class="table-responsive"><table class="ana-matrix"><thead>' + head + '</thead><tbody>' + body + '</tbody></table></div>' +
            '<p class="ana-axis-note">Las celdas fuera de la diagonal son confusiones; las que caen hacia niveles menos urgentes son las más delicadas.</p>';
    }

    document.getElementById('mlRecargar').addEventListener('click', cargarModelo);

    // ======================================================
    // 2) DEMANDA, PRONÓSTICO Y ANOMALÍAS
    // ======================================================
    var diasSeleccionados = 90;

    function cargarDemanda() {
        document.getElementById('demandaKpis').innerHTML = '';
        obtenerJson('/admin/api/analitica/demanda?dias=' + diasSeleccionados)
            .then(renderDemanda)
            .catch(function (e) {
                document.getElementById('demandaKpis').innerHTML = placeholder('fa-circle-exclamation', 'No se pudo calcular la analítica: ' + e.message);
                document.getElementById('tablaAnomalias').innerHTML = '';
            });
    }

    function variacion(actual, anterior) {
        if (!anterior) return '';
        var v = (actual - anterior) / anterior * 100;
        var icono = v >= 0 ? 'fa-arrow-trend-up' : 'fa-arrow-trend-down';
        return '<i class="fas ' + icono + '"></i> ' + (v >= 0 ? '+' : '') + v.toFixed(0) + ' % vs últimos 14 días';
    }

    function renderDemanda(d) {
        document.getElementById('demandaPeriodo').textContent =
            'Histórico del ' + fechaLarga(d.desde) + ' al ' + fechaLarga(d.hasta);

        var ci = d.citas, ing = d.ingresos;
        var totalAnomalias = (ci.anomalias || []).length + (ing.anomalias || []).length;
        document.getElementById('demandaKpis').innerHTML =
            kpi('Citas próximas 2 semanas', ci.suficiente ? '≈ ' + fmtEntero.format(ci.totalPronostico) : '—',
                ci.suficiente ? variacion(ci.totalPronostico, ci.totalUltimosDias) : 'Datos insuficientes') +
            kpi('Ingresos próximas 2 semanas', ing.suficiente ? '≈ ' + fmtSoles.format(ing.totalPronostico) : '—',
                ing.suficiente ? variacion(ing.totalPronostico, ing.totalUltimosDias) : 'Datos insuficientes') +
            kpi('Ingresos del periodo', fmtSoles.format(ing.total || 0),
                'Ventas ' + esc(fmtSoles.format(ing.totalVentas || 0)) + ' · Consultas ' + esc(fmtSoles.format(ing.totalPagos || 0))) +
            kpi('Días inusuales', fmtEntero.format(totalAnomalias),
                (ci.anomalias || []).length + ' en citas · ' + (ing.anomalias || []).length + ' en ingresos');

        graficoSerie('chartCitas', d, ci, false);
        graficoSerie('chartIngresos', d, ing, true);
        tablaAnomalias(ci, ing);
    }

    function graficoSerie(id, d, serie, soles) {
        var canvas = document.getElementById(id);
        var pron = serie.pronostico || [];
        var fechas = d.fechas.concat(pron.map(function (p) { return p.fecha; }));
        var n = d.fechas.length;
        var relleno = function (k) { var a = []; for (var i = 0; i < k; i++) a.push(null); return a; };

        var real = serie.valores.concat(relleno(pron.length));
        // El pronóstico arranca en el último día real para que la línea sea continua
        var pronVals = relleno(n - 1).concat([serie.valores[n - 1]], pron.map(function (p) { return p.valor; }));
        var bandaMin = relleno(n).concat(pron.map(function (p) { return p.min; }));
        var bandaMax = relleno(n).concat(pron.map(function (p) { return p.max; }));
        var anom = relleno(fechas.length);
        (serie.anomalias || []).forEach(function (a) { anom[a.indice] = a.real; });
        var porIndice = {};
        (serie.anomalias || []).forEach(function (a) { porIndice[a.indice] = a; });

        var fmt = function (v) { return soles ? fmtSolesExacto.format(v) : fmtEntero.format(v) + (v === 1 ? ' cita' : ' citas'); };
        var muchos = fechas.length > 120;

        crearChart(id, {
            type: 'line',
            data: {
                labels: fechas,
                datasets: [
                    { label: 'Rango min', data: bandaMin, borderWidth: 0, pointRadius: 0, fill: false, spanGaps: false },
                    { label: 'Rango probable', data: bandaMax, borderWidth: 0, pointRadius: 0, backgroundColor: C.serieSuave, fill: '-1', spanGaps: false },
                    { label: 'Real', data: real, borderColor: C.serie, borderWidth: 2, pointRadius: 0, pointHoverRadius: 4, pointHitRadius: 8, tension: 0.25, spanGaps: false },
                    { label: 'Pronóstico', data: pronVals, borderColor: C.serie, borderWidth: 2, borderDash: [6, 4], pointRadius: 0, pointHoverRadius: 4, pointHitRadius: 8, tension: 0.25, spanGaps: false },
                    {
                        label: 'Anomalía', data: anom, showLine: false, pointStyle: 'rectRot', pointRadius: 6, pointHoverRadius: 8,
                        pointBackgroundColor: C.critico, pointBorderColor: C.superficie, pointBorderWidth: 2
                    }
                ]
            },
            options: {
                responsive: true,
                maintainAspectRatio: false,
                interaction: { mode: 'index', intersect: false },
                scales: {
                    x: Object.assign({}, ejes, {
                        grid: { display: false },
                        ticks: {
                            color: C.texto2, maxRotation: 0, autoSkip: true, maxTicksLimit: muchos ? 8 : 10,
                            callback: function (v) { return fechaCorta(this.getLabelForValue(v)); }
                        }
                    }),
                    y: Object.assign({}, ejes, {
                        beginAtZero: true,
                        ticks: {
                            color: C.texto2, precision: soles ? undefined : 0,
                            callback: function (v) { return soles ? fmtSoles.format(v) : fmtEntero.format(v); }
                        }
                    })
                },
                plugins: {
                    legend: { display: false },
                    tooltip: Object.assign({}, tooltipBase, {
                        filter: function (item) {
                            var etiqueta = item.dataset.label;
                            if (item.raw == null || etiqueta === 'Rango min') return false;
                            // En el último día real ambas líneas coinciden: se muestra solo "Real"
                            if (etiqueta === 'Pronóstico' && item.dataIndex < n) return false;
                            if (etiqueta === 'Rango probable') return !!pron[item.dataIndex - n];
                            if (etiqueta === 'Anomalía') return !!porIndice[item.dataIndex];
                            return true;
                        },
                        callbacks: {
                            title: function (items) { return items.length ? fechaLarga(items[0].label) : ''; },
                            label: function (c) {
                                if (c.dataset.label === 'Rango probable') {
                                    var p = pron[c.dataIndex - n];
                                    return 'Rango probable: ' + fmt(p.min) + ' – ' + fmt(p.max);
                                }
                                if (c.dataset.label === 'Anomalía') {
                                    var a = porIndice[c.dataIndex];
                                    return '⚠ ' + (a.tipo === 'PICO' ? 'Pico inusual' : 'Caída inusual') + ' (esperado ≈ ' + fmt(a.esperado) + ')';
                                }
                                return c.dataset.label + ': ' + fmt(c.raw);
                            }
                        }
                    })
                }
            }
        });

        var tarjeta = canvas.parentElement.parentElement;
        if (!serie.suficiente) {
            var aviso = tarjeta.querySelector('.ana-aviso');
            if (!aviso) {
                aviso = document.createElement('p');
                aviso.className = 'ana-note ana-aviso';
                canvas.parentElement.after(aviso);
            }
            aviso.innerHTML = '<i class="fas fa-circle-info"></i>Se necesitan al menos 14 días con actividad para pronosticar y detectar anomalías (hay ' +
                esc(serie.diasConActividad) + ').';
        } else {
            var previo = tarjeta.querySelector('.ana-aviso');
            if (previo) previo.remove();
        }
    }

    function tablaAnomalias(ci, ing) {
        var filas = [];
        (ci.anomalias || []).forEach(function (a) { filas.push({ a: a, serie: 'Citas', soles: false }); });
        (ing.anomalias || []).forEach(function (a) { filas.push({ a: a, serie: 'Ingresos', soles: true }); });
        filas.sort(function (x, y) { return x.a.fecha < y.a.fecha ? 1 : -1; });

        var cont = document.getElementById('tablaAnomalias');
        if (!filas.length) {
            cont.innerHTML = placeholder('fa-circle-check', (ci.suficiente || ing.suficiente)
                ? 'No se detectaron días inusuales en el periodo.'
                : 'Aún no hay datos suficientes para detectar anomalías.');
            return;
        }
        var fmtV = function (v, soles) { return soles ? fmtSolesExacto.format(v) : fmtEntero.format(v); };
        cont.innerHTML = '<div class="table-responsive"><table class="ana-table"><thead><tr>' +
            '<th>Fecha</th><th>Serie</th><th>Tipo</th><th class="num">Real</th><th class="num">Esperado</th><th class="num">Desviación (z)</th>' +
            '</tr></thead><tbody>' + filas.map(function (f) {
                var pico = f.a.tipo === 'PICO';
                return '<tr><td>' + esc(fechaLarga(f.a.fecha)) + '</td><td>' + f.serie + '</td>' +
                    '<td><span class="ana-status is-' + (pico ? 'warning' : 'critical') + '"><i class="fas ' +
                    (pico ? 'fa-arrow-up' : 'fa-arrow-down') + '"></i> ' + (pico ? 'Pico inusual' : 'Caída inusual') + '</span></td>' +
                    '<td class="num">' + esc(fmtV(f.a.real, f.soles)) + '</td>' +
                    '<td class="num">' + esc(fmtV(f.a.esperado, f.soles)) + '</td>' +
                    '<td class="num">' + esc(Number(f.a.z).toFixed(1)) + '</td></tr>';
            }).join('') + '</tbody></table></div>';
    }

    document.querySelectorAll('.ana-range button').forEach(function (btn) {
        btn.addEventListener('click', function () {
            document.querySelectorAll('.ana-range button').forEach(function (b) {
                b.classList.toggle('active', b === btn);
                b.setAttribute('aria-pressed', b === btn ? 'true' : 'false');
            });
            diasSeleccionados = parseInt(btn.dataset.dias, 10);
            cargarDemanda();
        });
    });

    cargarModelo();
    cargarDemanda();
})();
