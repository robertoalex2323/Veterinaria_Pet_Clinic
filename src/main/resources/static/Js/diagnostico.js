document.addEventListener('DOMContentLoaded', function () {

    // Pasa por Spring (VeterinariaMlController), que reenvía al microservicio Python
    var DIAGNOSTIC_ENDPOINT = '/veterinaria/api/ml/diagnostico';

    const form = document.getElementById('iaDiagnosticoForm');
    if (!form) return;


    const mascotaSelect = document.getElementById('mascotaRegistrada');
    if (mascotaSelect) {
        mascotaSelect.addEventListener('change', function () {
            const option = mascotaSelect.options[mascotaSelect.selectedIndex];
            const especie = option ? option.getAttribute('data-especie') : '';
            const edad = option ? option.getAttribute('data-edad') : '';
            const peso = option ? option.getAttribute('data-peso') : '';

            const especieSelect = document.getElementById('especie');
            const edadInput = document.getElementById('edad');

            if (especie && especieSelect) {
                // La especie en BD puede venir como "PERRO"; se busca la opción sin importar mayúsculas
                const opcion = Array.from(especieSelect.options)
                    .find(function (o) { return o.value.toLowerCase() === especie.toLowerCase(); });
                if (opcion) especieSelect.value = opcion.value;
            }
            if (edad && edadInput) {
                edadInput.value = edad;
            }
            const pesoInput = document.getElementById('peso');
            if (peso && pesoInput) {
                pesoInput.value = peso;
            }
            mostrarRangoEspecie();

            // Guardamos la mascota elegida para pre-cargarla al agendar la cita
            window.mascotaIdSeleccionadaIA = mascotaSelect.value || '';
        });
    }

    const especieSel = document.getElementById('especie');
    if (especieSel) especieSel.addEventListener('change', mostrarRangoEspecie);

    form.addEventListener('submit', function (e) {
        e.preventDefault();

        const valor = function (id) { const el = document.getElementById(id); return el ? el.value : ''; };
        const especie = valor('especie');
        const edad = valor('edad');
        const temperatura = valor('temperatura');
        const peso = valor('peso');
        const frecuenciaCardiaca = valor('frecuenciaCardiaca');
        const frecuenciaRespiratoria = valor('frecuenciaRespiratoria');
        const sintomas = valor('sintomas').trim();

        if (!sintomas || !especie) return;

        mostrarEstado('cargando');

        const btn = document.getElementById('btnAnalizar');
        btn.disabled = true;
        btn.innerHTML = '<i class="fas fa-spinner fa-spin me-2"></i> Procesando...';

        fetch(DIAGNOSTIC_ENDPOINT, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                especie: especie,
                edad: edad,
                peso: peso,
                temperatura: temperatura,
                frecuenciaCardiaca: frecuenciaCardiaca,
                frecuenciaRespiratoria: frecuenciaRespiratoria,
                sintomas: sintomas
            })
        })
            .then(function (response) {
                if (!response.ok) {
                    throw new Error('El servicio de IA respondio con error.');
                }
                return response.json();
            })
            .then(function (data) {
                pintarResultado(data);
                mostrarEstado('resultados');
                guardarDiagnostico({
                    mascotaId: window.mascotaIdSeleccionadaIA || null,
                    especie: especie,
                    edad: edad,
                    temperatura: temperatura,
                    sintomas: sintomas,
                    titulo: (data && data.titulo) || null,
                    confianza: (data && data.confianza) || null,
                    justificacion: (data && data.justificacion) || null,
                    recomendaciones: (data && Array.isArray(data.recomendaciones)) ? data.recomendaciones : []
                });
            })
            .catch(function () {
                mostrarError();
            })
            .finally(function () {
                btn.disabled = false;
                btn.innerHTML = '<i class="fas fa-microchip me-2"></i> Analizar con IA';
            });
    });
});

// Guarda el resultado en BD (historial y contador de Configuración)
function guardarDiagnostico(payload) {
    const estado = document.getElementById('estadoGuardado');
    if (estado) estado.textContent = 'Guardando en el historial...';
    fetch('/veterinaria/diagnostico-ia/guardar', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
    })
        .then(function (r) { return r.json().catch(function () { return {}; }); })
        .then(function (res) {
            if (!estado) return;
            estado.innerHTML = res && res.ok
                ? '<i class="fas fa-check-circle" style="color:#059669"></i> Diagnóstico guardado en tu historial.'
                : '<i class="fas fa-exclamation-circle" style="color:#DC2626"></i> No se pudo guardar el diagnóstico.';
        })
        .catch(function () {
            if (estado) estado.textContent = 'No se pudo guardar el diagnóstico.';
        });
}

// Funcion para reiniciar el formulario
window.resetIA = function () {
    document.getElementById('iaDiagnosticoForm').reset();
    window.mascotaIdSeleccionadaIA = '';
    const estado = document.getElementById('estadoGuardado');
    if (estado) estado.textContent = '';
    mostrarRangoEspecie();
    mostrarEstado('inicial');
}

// Rangos normales de referencia por especie (los mismos que usa el modelo en ml_features.py)
var RANGOS_ESPECIE = {
    Perro:   { t: '37.5–39.2 °C', fc: '60–140 lpm',  fr: '10–30 rpm' },
    Gato:    { t: '38.0–39.2 °C', fc: '140–220 lpm', fr: '20–30 rpm' },
    Ave:     { t: '40.0–42.0 °C', fc: '150–350 lpm', fr: '15–45 rpm' },
    Conejo:  { t: '38.5–40.0 °C', fc: '180–300 lpm', fr: '30–60 rpm' },
    Exotico: { t: '36.0–39.5 °C', fc: '100–450 lpm', fr: '20–120 rpm' }
};

function mostrarRangoEspecie() {
    const hint = document.getElementById('rangoEspecie');
    const sel = document.getElementById('especie');
    if (!hint || !sel) return;
    const r = RANGOS_ESPECIE[sel.value];
    hint.innerHTML = r
        ? '<i class="fas fa-circle-info"></i> Rango normal en ' + sel.value.toLowerCase() + ': temperatura ' + r.t +
          ', frecuencia cardiaca ' + r.fc + ', respiratoria ' + r.fr + '.'
        : '<i class="fas fa-circle-info"></i> Los signos vitales son opcionales, pero mejoran el triaje: se comparan con el rango normal de la especie.';
}

function escaparHtml(t) {
    return String(t == null ? '' : t).replace(/[&<>"]/g, function (c) {
        return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c];
    });
}

// Signos vitales fuera de rango y diagnóstico diferencial devueltos por el modelo
function pintarSignosYDiferencial(data) {
    const bloqueSV = document.getElementById('bloqueSignosVitales');
    const listaSV = document.getElementById('signosVitalesLista');
    const alertas = Array.isArray(data.signos_vitales) ? data.signos_vitales : [];
    if (bloqueSV && listaSV) {
        listaSV.innerHTML = alertas.map(function (a) {
            return '<li class="g' + escaparHtml(a.gravedad) + '"><i class="fas fa-heart-pulse"></i>' +
                '<span><strong>' + escaparHtml(a.signo) + ':</strong> ' + escaparHtml(a.valor) + ' · ' + escaparHtml(a.lectura) + '</span>' +
                '<small>Normal: ' + escaparHtml(a.rango) + '</small></li>';
        }).join('');
        bloqueSV.classList.toggle('d-none', alertas.length === 0);
    }

    const bloqueDif = document.getElementById('bloqueDiferencial');
    const listaDif = document.getElementById('diferencialLista');
    const diferencial = Array.isArray(data.diferencial) ? data.diferencial : [];
    if (bloqueDif && listaDif) {
        listaDif.innerHTML = diferencial.map(function (d) {
            const prob = Math.max(0, Math.min(100, Number(d.probabilidad) || 0));
            const diags = Array.isArray(d.diagnosticos) && d.diagnosticos.length
                ? 'Compatible con: ' + d.diagnosticos.map(escaparHtml).join(' · ')
                : '';
            return '<div class="differential-item"><header><span>' + escaparHtml(d.grupo) + '</span><span>' + prob + '%</span></header>' +
                '<div class="ml-barra"><i style="width:' + prob + '%"></i></div>' +
                (diags ? '<p>' + diags + '</p>' : '') + '</div>';
        }).join('');
        bloqueDif.classList.toggle('d-none', diferencial.length === 0);
    }
}

function mostrarEstado(estado) {
    const inicial = document.getElementById('estadoInicial');
    const cargando = document.getElementById('estadoCargando');
    const resultados = document.getElementById('estadoResultados');
    const error = document.getElementById('estadoError');

    [inicial, cargando, resultados, error].forEach(function (el) {
        if (el) el.classList.add('d-none');
    });
    [cargando, error].forEach(function (el) {
        if (el) el.classList.remove('d-flex');
    });

    if (estado === 'inicial' && inicial) {
        inicial.classList.remove('d-none');
        inicial.classList.add('d-flex');
    } else if (estado === 'cargando' && cargando) {
        cargando.classList.remove('d-none');
        cargando.classList.add('d-flex');
    } else if (estado === 'resultados' && resultados) {
        resultados.classList.remove('d-none');
    } else if (estado === 'error' && error) {
        error.classList.remove('d-none');
        error.classList.add('d-flex');
    }
}

function mostrarError() {
    // No inventamos un diagnostico: avisamos que el servicio Python no respondio.
    const error = document.getElementById('estadoError');
    if (error) {
        mostrarEstado('error');
        return;
    }

    // Respaldo si la plantilla aun no tiene el bloque #estadoError:
    // reutilizamos el panel de resultados solo para mostrar el aviso.
    document.getElementById('diagnosticoTitulo').textContent = 'No se pudo conectar con el servicio de IA';
    document.getElementById('confianzaPorcentaje').textContent = '--';
    const circulo = document.getElementById('confianzaCirculo');
    circulo.classList.remove('p-high', 'p-medium', 'p-low');
    document.getElementById('justificacionTexto').textContent =
        'No se logro contactar el microservicio Python (chatbot_service). Verifica que este ' +
        'encendido e intenta nuevamente.';
    document.getElementById('recomendacionesLista').innerHTML =
        '<li class="list-group-item bg-transparent px-0 text-muted">' +
        '<i class="fas fa-angle-right text-danger me-2"></i> Ejecuta "py -3 app.py" en la carpeta chatbot_service y vuelve a intentar.</li>';
    mostrarEstado('resultados');
}

// Pinta en el DOM la respuesta del endpoint /diagnostico
function pintarResultado(data) {
    data = data || {};

    const titulo = data.titulo || 'Patologia indeterminada';
    const confianza = Math.max(0, Math.min(100, Math.round(Number(data.confianza) || 60)));
    const justificacion = data.justificacion ||
        'El sistema requiere una evaluacion clinica presencial para descartar opciones.';
    const recomendaciones = (Array.isArray(data.recomendaciones) && data.recomendaciones.length)
        ? data.recomendaciones
        : ['Agendar cita de revision general.'];

    document.getElementById('diagnosticoTitulo').textContent = titulo;
    document.getElementById('confianzaPorcentaje').textContent = confianza + '%';

    const circulo = document.getElementById('confianzaCirculo');
    circulo.classList.remove('p-high', 'p-medium', 'p-low');
    if (confianza >= 85) circulo.classList.add('p-high');
    else if (confianza >= 70) circulo.classList.add('p-medium');
    else circulo.classList.add('p-low');

    document.getElementById('justificacionTexto').textContent = justificacion;

    // Nivel de triaje y origen del resultado (modelo ML, IA generativa o respaldo)
    const nivelEl = document.getElementById('nivelTriajeIA');
    if (nivelEl) {
        const niveles = {
            EMERGENCIA_CRITICA: ['Nivel 1 · Emergencia crítica', 'danger'],
            URGENCIA_ALTA: ['Nivel 2 · Urgencia alta', 'warning'],
            PRIORIDAD_MEDIA: ['Nivel 3 · Prioridad media', 'info'],
            CONSULTA_GENERAL: ['Nivel 4 · Consulta general', 'normal']
        };
        const nivel = niveles[data.nivel_triaje];
        nivelEl.className = 'tag ' + (nivel ? nivel[1] : 'info');
        nivelEl.textContent = nivel ? nivel[0] : 'Sin nivel de triaje';
    }
    const origenEl = document.getElementById('origenIA');
    if (origenEl) {
        const origenes = {
            'scikit-learn-ml': 'Modelos de Machine Learning (scikit-learn)',
            'scikit-learn-randomforest': 'Modelo de Machine Learning (Random Forest)',
            'gemini': 'IA generativa (Gemini)',
            'local-fallback': 'Reglas clínicas de respaldo',
            'validation': 'Validación del texto ingresado'
        };
        origenEl.textContent = 'Fuente: ' + (origenes[data.provider] || data.provider || 'desconocida');
    }
    const extraEl = document.getElementById('analisisAdicionalIA');
    if (extraEl) {
        extraEl.textContent = data.analisis_adicional || '';
        extraEl.parentElement.classList.toggle('d-none', !data.analisis_adicional);
    }

    pintarSignosYDiferencial(data);

    const ul = document.getElementById('recomendacionesLista');
    ul.innerHTML = '';
    recomendaciones.forEach(function (rec) {
        const li = document.createElement('li');
        li.className = 'list-group-item bg-transparent px-0 border-bottom-dashed text-muted';
        li.innerHTML = '<i class="fas fa-angle-right text-info me-2"></i> ';
        li.appendChild(document.createTextNode(String(rec)));
        ul.appendChild(li);
    });

    let motivoSugerido = 'Diagnostico IA: ' + titulo;
    if (justificacion) {
        motivoSugerido += '. ' + justificacion;
    }

    const btnAgendar = document.getElementById('btnAgendarCitaIA');
    if (btnAgendar) {
        const params = new URLSearchParams();
        if (window.mascotaIdSeleccionadaIA) {
            params.set('mascotaId', window.mascotaIdSeleccionadaIA);
        }
        params.set('motivo', motivoSugerido);
        btnAgendar.href = '/recepcionista/citas/nueva?' + params.toString();
    }
}