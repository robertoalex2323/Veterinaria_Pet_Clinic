const VET_THEME_STORAGE_KEY = "vetDashboardTheme";
const VET_CLINICAL_SETTINGS_STORAGE_KEY = "vetClinicalSettings";

(function initVeterinaryTheme() {
    const defaults = { mode: "light", color: "lavender", text: "medium" };

    function readTheme() {
        try {
            return { ...defaults, ...JSON.parse(localStorage.getItem(VET_THEME_STORAGE_KEY) || "{}") };
        } catch (error) {
            return { ...defaults };
        }
    }

    function resolveMode(mode) {
        if (mode !== "auto") return mode;
        return window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
    }

    function applyTheme(theme) {
        const next = { ...defaults, ...theme };
        const resolvedMode = resolveMode(next.mode);
        document.documentElement.dataset.vetThemeMode = resolvedMode;
        document.documentElement.dataset.vetThemeChoice = next.mode;
        document.documentElement.dataset.vetThemeColor = next.color;
        document.documentElement.dataset.vetTextSize = next.text;
    }

    window.vetThemeSettings = {
        get: readTheme,
        set(partial) {
            const next = { ...readTheme(), ...partial };
            localStorage.setItem(VET_THEME_STORAGE_KEY, JSON.stringify(next));
            applyTheme(next);
            return next;
        }
    };

    applyTheme(readTheme());

    const media = window.matchMedia("(prefers-color-scheme: dark)");
    if (media.addEventListener) {
        media.addEventListener("change", () => {
            const current = readTheme();
            if (current.mode === "auto") applyTheme(current);
        });
    }
})();

(function initClinicalPreferences() {
    const defaults = { weightUnit: "kg", temperatureUnit: "celsius", defaultPriority: "media", language: "es", region: "PE" };
    const translations = {
        "Configuracion": "Settings", "Preferencias Clinicas": "Clinical Preferences", "Unidad de peso": "Weight unit",
        "Temperatura": "Temperature", "Prioridad por defecto": "Default priority", "Idioma": "Language",
        "Idioma del sistema": "System language", "Region": "Region", "Kilogramos": "Kilograms", "Libras": "Pounds",
        "Media": "Medium", "Alta": "High", "Baja": "Low", "Historial Clinico": "Clinical History", "Historial Clínico": "Clinical History", "Panel Veterinario": "Veterinary Dashboard",
        "Reportes Clinicos": "Clinical Reports", "Peso": "Weight", "Signos Vitales Actuales": "Current Vital Signs",
        "Consultas Anteriores": "Previous Consultations", "Editar": "Edit", "Guardar signos": "Save vital signs",
        "Cancelar": "Cancel", "Seleccionar Paciente": "Select Patient", "Vista Previa": "Preview",
        "Generar Reporte": "Generate Report", "Datos del Paciente": "Patient Information", "Paciente": "Patient",
        "Dueno": "Owner", "Fecha": "Date", "No registrado": "Not registered", "Registrado": "Registered"
    };

    function read() {
        try { return { ...defaults, ...JSON.parse(localStorage.getItem(VET_CLINICAL_SETTINGS_STORAGE_KEY) || "{}") }; }
        catch (error) { return { ...defaults }; }
    }
    function formatNumber(value, digits) {
        return new Intl.NumberFormat(read().language === "en" ? "en-US" : "es-PE", { maximumFractionDigits: digits }).format(value);
    }
    function formatWeight(value) {
        const number = Number(value);
        if (!Number.isFinite(number)) return "-";
        const usePounds = read().weightUnit === "lb";
        return `${formatNumber(usePounds ? number * 2.2046226218 : number, 2)} ${usePounds ? "lb" : "kg"}`;
    }
    function formatTemperature(value) {
        const number = Number(value);
        if (!Number.isFinite(number)) return "-";
        const fahrenheit = read().temperatureUnit === "fahrenheit";
        return `${formatNumber(fahrenheit ? (number * 9 / 5) + 32 : number, 1)} °${fahrenheit ? "F" : "C"}`;
    }
    function translateText(text) {
        return read().language === "en" && translations[text.trim()] ? text.replace(text.trim(), translations[text.trim()]) : text;
    }
    function applyToPage() {
        const settings = read();
        document.documentElement.lang = settings.language;
        const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, {
            acceptNode(node) {
                const parent = node.parentElement;
                return parent && !["SCRIPT", "STYLE", "TEXTAREA", "OPTION"].includes(parent.tagName) ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_REJECT;
            }
        });
        const nodes = [];
        while (walker.nextNode()) nodes.push(walker.currentNode);
        nodes.forEach(node => {
            let text = node.nodeValue;
            text = text.replace(/(-?\d+(?:[.,]\d+)?)\s*kg\b/gi, (_, value) => formatWeight(String(value).replace(",", ".")));
            text = text.replace(/(-?\d+(?:[.,]\d+)?)\s*°?C\b/gi, (_, value) => formatTemperature(String(value).replace(",", ".")));
            node.nodeValue = translateText(text);
        });
    }
    window.vetClinicalSettings = {
        get: read,
        set(partial) {
            const next = { ...read(), ...partial };
            localStorage.setItem(VET_CLINICAL_SETTINGS_STORAGE_KEY, JSON.stringify(next));
            window.dispatchEvent(new CustomEvent("vetClinicalSettingsChanged", { detail: next }));
            return next;
        },
        formatWeight,
        formatTemperature,
        applyToPage
    };
    document.addEventListener("DOMContentLoaded", applyToPage);
    window.addEventListener("vetClinicalSettingsChanged", () => window.location.reload());
})();

document.addEventListener("DOMContentLoaded", () => {
    const lista = document.getElementById("listaPacientes");
    const pacientes = Array.from(document.querySelectorAll(".patient-item"));
    const buscador = document.getElementById("buscarPacienteDashboard");
    const chips = Array.from(document.querySelectorAll(".chip[data-especie]"));

    if (!lista || pacientes.length === 0) {
        return;
    }

    pacientes.forEach(item => {
        item.addEventListener("click", () => seleccionarPaciente(item));
    });

    if (buscador) {
        buscador.addEventListener("input", aplicarFiltros);
    }

    chips.forEach(chip => {
        chip.addEventListener("click", () => {
            chips.forEach(c => c.classList.remove("active"));
            chip.classList.add("active");
            aplicarFiltros();
        });
    });

    seleccionarPaciente(pacientes[0]);
});

function aplicarFiltros() {
    const q = (document.getElementById("buscarPacienteDashboard")?.value || "").toLowerCase().trim();
    const especie = document.querySelector(".chip.active[data-especie]")?.dataset.especie || "todas";
    const pacientes = Array.from(document.querySelectorAll(".patient-item"));

    pacientes.forEach(item => {
        const nombre = (item.dataset.nombre || "").toLowerCase();
        const especiePaciente = (item.dataset.especie || "").toLowerCase();
        const coincideNombre = !q || nombre.includes(q);
        const coincideEspecie = especie === "todas" || especiePaciente.includes(especie);
        item.style.display = coincideNombre && coincideEspecie ? "" : "none";
    });

    const activoVisible = pacientes.some(item => item.classList.contains("active") && item.style.display !== "none");
    if (!activoVisible) {
        const primerVisible = pacientes.find(item => item.style.display !== "none");
        if (primerVisible) {
            seleccionarPaciente(primerVisible);
        }
    }
}

function seleccionarPaciente(item) {
    document.querySelectorAll(".patient-item").forEach(p => p.classList.remove("active"));
    item.classList.add("active");

    const data = item.dataset;
    document.getElementById("pacienteSeleccionadoTitulo").textContent = data.nombre || "-";

    // La nota rápida se guarda para el paciente seleccionado
    const notaMascota = document.getElementById("notaRapidaMascotaId");
    const notaNombre = document.getElementById("notaRapidaPaciente");
    if (notaMascota) notaMascota.value = data.id || "";
    if (notaNombre) notaNombre.textContent = data.nombre || "sin paciente";

    const btnHistorial = document.getElementById("btnHistorialPaciente");
    if (btnHistorial) {
        btnHistorial.href = data.historialUrl || "/veterinaria/historial";
    }

    const btnSolicitud = document.getElementById("btnSolicitudPaciente");
    if (btnSolicitud) {
        btnSolicitud.href = data.id ? `/veterinaria/solicitudes?mascotaId=${encodeURIComponent(data.id)}` : "/veterinaria/solicitudes";
    }

    const inputMascota = document.getElementById("mascotaSolicitudId");
    if (inputMascota) {
        inputMascota.value = data.id || "";
    }

    const inputNombrePaciente = document.getElementById("pacienteSolicitudNombre");
    if (inputNombrePaciente) {
        inputNombrePaciente.value = data.nombre || "";
    }

    mostrarFichaPaciente(data);
}

function mostrarFichaPaciente(p) {
    const ficha = document.getElementById("fichaPaciente");
    if (!ficha) return;

    const iconClass = iconoPorEspecie(p.especie);
    const tieneTriaje = Boolean(p.temperatura || p.fc || p.fr || p.fechaTriaje || p.observaciones);
    const subtitulo = [p.especie, p.raza, p.edad && p.edad !== "No registrada" ? p.edad : ""]
        .filter(Boolean).map(escapeHtml).join(" · ");
    const valor = (texto, vacio) => texto && !/^(no registrad[oa]|sin dueño)$/i.test(texto)
        ? `<dd>${escapeHtml(texto)}</dd>`
        : `<dd class="muted">${escapeHtml(texto || vacio)}</dd>`;
    const nota = (titulo, texto) => texto ? `
        <div class="vx-note"><label>${titulo}</label><p>${escapeHtml(texto)}</p></div>` : "";

    ficha.innerHTML = `
        <div class="vx-ficha-head">
            <div class="vx-avatar lg">
                ${p.foto ? `<img src="${escapeHtml(p.foto)}" alt="Foto de ${escapeHtml(p.nombre || "paciente")}" onerror="this.remove()">` : ""}
                <i class="${iconClass}"></i>
            </div>
            <div class="vx-ficha-id">
                <h3>${escapeHtml(p.nombre || "Paciente")}</h3>
                <p>${subtitulo || "Especie no registrada"}</p>
            </div>
            <span class="vx-badge info">${escapeHtml(p.estado || "Registrado")}</span>
        </div>

        <div class="vx-section-label" style="margin-top:16px">Datos generales</div>
        <dl class="vx-kv">
            <div><dt>Edad</dt>${valor(p.edad, "No registrada")}</div>
            <div><dt>Peso</dt>${valor(formatWeightFromText(p.peso), "No registrado")}</div>
            <div><dt>Color</dt>${valor(p.color, "No registrado")}</div>
            <div><dt>Dueño</dt>${valor(p.dueno, "Sin dueño")}</div>
            <div><dt>Teléfono</dt>${valor(p.telefono, "No registrado")}</div>
            <div><dt>Prioridad</dt>${valor(p.prioridadTexto, "-")}</div>
        </dl>

        <div class="vx-section-label">Triaje</div>
        ${tieneTriaje ? `
            <div class="vx-vitals">
                <div class="vx-vital"><span><i class="fas fa-temperature-half"></i> Temperatura</span><strong>${escapeHtml(formatTemperatureFromText(p.temperatura) || "-")}</strong></div>
                <div class="vx-vital"><span><i class="fas fa-heart-pulse"></i> Frec. cardiaca</span><strong>${escapeHtml(p.fc || "-")}</strong></div>
                <div class="vx-vital"><span><i class="fas fa-lungs"></i> Frec. respiratoria</span><strong>${escapeHtml(p.fr || "-")}</strong></div>
            </div>
            ${p.fechaTriaje ? `<div class="vx-meta"><i class="far fa-clock"></i> Registrado el ${escapeHtml(p.fechaTriaje)}</div>` : ""}
            ${nota("Motivo de la cita", p.citaMotivo)}
            ${nota("Observaciones", p.observaciones)}
        ` : `
            <div class="vx-callout">
                <i class="fas fa-clock"></i>
                <div>
                    <strong>Pendiente de triaje</strong>
                    <p>Los signos vitales aparecerán aquí cuando se registre el triaje desde Pacientes.</p>
                </div>
            </div>
            ${nota("Motivo de la cita", p.citaMotivo)}
        `}
    `;
}

function formatWeightFromText(value) {
    const number = parseFloat(String(value || "").replace(",", "."));
    return Number.isFinite(number) ? window.vetClinicalSettings.formatWeight(number) : value;
}

function formatTemperatureFromText(value) {
    const number = parseFloat(String(value || "").replace(",", "."));
    return Number.isFinite(number) ? window.vetClinicalSettings.formatTemperature(number) : value;
}

function iconoPorEspecie(especie) {
    const valor = (especie || "").toLowerCase();
    if (valor.includes("perro")) return "fas fa-dog";
    if (valor.includes("gato")) return "fas fa-cat";
    if (valor.includes("ave")) return "fas fa-dove";
    if (valor.includes("reptil")) return "fas fa-dragon";
    return "fas fa-paw";
}

function escapeHtml(value) {
    return String(value)
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll('"', "&quot;")
        .replaceAll("'", "&#039;");
}
