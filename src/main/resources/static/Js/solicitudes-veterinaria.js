/* =====================================================================
   Solicitudes de medicamentos — panel veterinario
   - Pestañas (nueva solicitud / mis solicitudes) recordadas en la URL (#historial)
   - Constructor de medicamentos con control de stock en vivo
   - Resumen lateral con avisos antes de enviar
   - Filtros y búsqueda del historial
   - Modal de detalle (consulta /veterinaria/solicitudes/detalle/{id})
   ===================================================================== */
(function () {
    "use strict";

    const $ = (sel, ctx = document) => ctx.querySelector(sel);
    const $$ = (sel, ctx = document) => Array.from(ctx.querySelectorAll(sel));

    function escapeHtml(value) {
        return String(value ?? "")
            .replaceAll("&", "&amp;")
            .replaceAll("<", "&lt;")
            .replaceAll(">", "&gt;")
            .replaceAll('"', "&quot;")
            .replaceAll("'", "&#039;");
    }

    function formatearFecha(valor) {
        if (!valor) return "-";
        if (Array.isArray(valor)) {               // [2026, 12, 5]
            const [a, m, d] = valor;
            return `${String(d).padStart(2, "0")}/${String(m).padStart(2, "0")}/${a}`;
        }
        const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(valor);
        return match ? `${match[3]}/${match[2]}/${match[1]}` : String(valor);
    }

    const ESTADOS = {
        PENDIENTE: { texto: "Pendiente", icono: "far fa-clock" },
        VALIDADA: { texto: "Validada", icono: "fas fa-clipboard-check" },
        DISPENSADA: { texto: "Dispensada", icono: "fas fa-box-open" },
        RECHAZADA: { texto: "Rechazada", icono: "fas fa-ban" }
    };

    /* ------------------------------------------------------------------
       Pestañas
       ------------------------------------------------------------------ */
    function initTabs() {
        const tabs = $$("[data-sq-tab]");
        const vistas = $$("[data-sq-view]");
        if (!tabs.length) return;

        function mostrar(nombre, actualizarUrl = true) {
            tabs.forEach(t => {
                const activa = t.dataset.sqTab === nombre;
                t.classList.toggle("active", activa);
                t.setAttribute("aria-selected", String(activa));
            });
            vistas.forEach(v => { v.hidden = v.dataset.sqView !== nombre; });
            if (actualizarUrl) {
                history.replaceState(null, "", nombre === "historial" ? "#historial" : location.pathname + location.search);
            }
        }

        tabs.forEach(t => t.addEventListener("click", () => mostrar(t.dataset.sqTab)));
        $$("[data-sq-ir]").forEach(b => b.addEventListener("click", () => mostrar(b.dataset.sqIr)));
        if (location.hash === "#historial") mostrar("historial", false);
    }

    /* ------------------------------------------------------------------
       Formulario de nueva solicitud
       ------------------------------------------------------------------ */
    function initFormulario() {
        const form = $("#sqForm");
        const lista = $("#medicationItems");
        const botonAgregar = $("#addMedicationBtn");
        if (!form || !lista || !botonAgregar) return;

        const plantilla = lista.querySelector("[data-medication-item]").cloneNode(true);

        function items() {
            return $$("[data-medication-item]", lista);
        }

        function infoMedicamento(item) {
            const select = item.querySelector('select[name="medicamentoIds"]');
            const opcion = select.options[select.selectedIndex];
            if (!select.value) return null;
            return {
                id: select.value,
                nombre: opcion.dataset.nombre || opcion.textContent.trim(),
                stock: Number(opcion.dataset.stock || 0),
                stockMin: Number(opcion.dataset.stockMin || 0)
            };
        }

        function actualizarStock(item) {
            const med = infoMedicamento(item);
            const cantidad = item.querySelector('input[name="cantidades"]');
            const badge = item.querySelector("[data-stock-badge]");
            const pedido = Number(cantidad.value || 0);

            item.classList.remove("is-error");
            badge.className = "sq-stock";

            if (!med) {
                badge.textContent = "Selecciona un medicamento";
                cantidad.removeAttribute("max");
                return;
            }

            cantidad.max = String(Math.max(med.stock, 0));
            if (med.stock <= 0) {
                badge.classList.add("bad");
                badge.innerHTML = '<i class="fas fa-circle-xmark"></i> Sin stock';
                item.classList.add("is-error");
            } else if (pedido > med.stock) {
                badge.classList.add("bad");
                badge.innerHTML = `<i class="fas fa-circle-exclamation"></i> Solo hay ${med.stock}`;
                item.classList.add("is-error");
            } else if (med.stock <= Math.max(med.stockMin, 5)) {
                badge.classList.add("warn");
                badge.innerHTML = `<i class="fas fa-triangle-exclamation"></i> Stock bajo: ${med.stock}`;
            } else {
                badge.classList.add("ok");
                badge.innerHTML = `<i class="fas fa-circle-check"></i> Stock: ${med.stock}`;
            }
        }

        function renumerar() {
            const todos = items();
            todos.forEach((item, i) => {
                item.querySelector("[data-medication-number]").textContent = i + 1;
                item.querySelector(".remove-medication").disabled = todos.length === 1;
                actualizarStock(item);
            });
            const conteo = $("#sqConteoMedicamentos");
            if (conteo) conteo.textContent = `${todos.length} ${todos.length === 1 ? "medicamento" : "medicamentos"}`;
        }

        botonAgregar.addEventListener("click", () => {
            const nuevo = plantilla.cloneNode(true);
            lista.appendChild(nuevo);
            renumerar();
            actualizarResumen();
            nuevo.querySelector('select[name="medicamentoIds"]').focus();
        });

        lista.addEventListener("click", e => {
            const quitar = e.target.closest(".remove-medication");
            if (!quitar || quitar.disabled) return;
            quitar.closest("[data-medication-item]").remove();
            renumerar();
            actualizarResumen();
        });

        lista.addEventListener("change", e => {
            const item = e.target.closest("[data-medication-item]");
            if (item) actualizarStock(item);
            actualizarResumen();
        });

        lista.addEventListener("input", e => {
            if (e.target.matches('input[name="cantidades"]')) {
                actualizarStock(e.target.closest("[data-medication-item]"));
                actualizarResumen();
            }
        });

        // --- Búsqueda de pacientes ---
        const buscador = $("#sqBuscarPaciente");
        if (buscador) {
            buscador.addEventListener("input", () => {
                const q = buscador.value.trim().toLowerCase();
                let visibles = 0;
                $$(".sq-patient").forEach(p => {
                    const coincide = !q || (p.dataset.search || "").includes(q);
                    p.hidden = !coincide;
                    if (coincide) visibles++;
                });
                const vacio = $("#sqSinCoincidencias");
                if (vacio) vacio.hidden = visibles > 0;
            });
        }

        form.addEventListener("change", e => {
            if (e.target.name === "mascotaId" || e.target.name === "prioridad") actualizarResumen();
        });

        // --- Resumen lateral ---
        function actualizarResumen() {
            const paciente = form.querySelector('input[name="mascotaId"]:checked');
            const nombre = $("#sqResumenPaciente");
            const detalle = $("#sqResumenDetalle");
            const avatar = $("#sqResumenAvatar");
            const alergias = $("#sqResumenAlergias");

            if (paciente) {
                const tarjeta = paciente.closest(".sq-patient");
                nombre.textContent = paciente.dataset.nombre || "Paciente";
                detalle.textContent = paciente.dataset.detalle || "";
                avatar.innerHTML = tarjeta.querySelector(".sq-avatar").innerHTML;
                const textoAlergia = (paciente.dataset.alergias || "").trim();
                const tieneAlergia = textoAlergia && !/^(no|ninguna|no tiene|n\/a|-)$/i.test(textoAlergia);
                alergias.hidden = !tieneAlergia;
                if (tieneAlergia) alergias.querySelector("b").textContent = textoAlergia;
            } else {
                nombre.textContent = "Sin paciente";
                detalle.textContent = "Selecciona un paciente";
                avatar.innerHTML = '<i class="fas fa-paw"></i>';
                alergias.hidden = true;
            }

            const urgente = form.querySelector('input[name="prioridad"]:checked')?.value === "Urgente";
            const pill = $("#sqResumenPrioridad");
            pill.textContent = urgente ? "Urgente" : "Normal";
            pill.classList.toggle("urgent", urgente);

            // Medicamentos, requisitos y avisos
            const intentado = form.dataset.intentado === "1";
            const avisos = [];          // bloquean el envío
            const visibles = [];        // se muestran al usuario
            const vistos = new Set();
            const filas = [];
            const check = { paciente: Boolean(paciente), medicamento: true, dosis: true, stock: true };

            items().forEach((item, i) => {
                const med = infoMedicamento(item);
                const cantidad = Number(item.querySelector('input[name="cantidades"]').value || 0);
                const dosis = item.querySelector('input[name="dosis"]').value.trim();
                if (!med) {
                    check.medicamento = false;
                    avisos.push(`Medicamento ${i + 1}: elige el medicamento.`);
                    if (intentado) visibles.push(avisos[avisos.length - 1]);
                    return;
                }
                const nombre = med.nombre;
                if (vistos.has(med.id)) {
                    check.medicamento = false;
                    avisos.push(`${nombre} está repetido; ajusta la cantidad en una sola fila.`);
                    visibles.push(avisos[avisos.length - 1]);
                }
                vistos.add(med.id);
                if (cantidad < 1 || !dosis) {
                    check.dosis = false;
                    avisos.push(`${nombre}: ${cantidad < 1 ? "la cantidad debe ser al menos 1" : "falta indicar la dosis"}.`);
                    if (intentado) visibles.push(avisos[avisos.length - 1]);
                }
                if (med.stock <= 0 || cantidad > med.stock) {
                    check.stock = false;
                    avisos.push(med.stock <= 0 ? `${nombre}: sin stock disponible.` : `${nombre}: solo hay ${med.stock} en stock.`);
                    visibles.push(avisos[avisos.length - 1]);
                }
                filas.push(`<li><span>${escapeHtml(nombre)}</span><b>×${cantidad || 0}</b></li>`);
            });
            if (!paciente) avisos.unshift("Selecciona un paciente.");
            if (!paciente && intentado) visibles.unshift("Selecciona un paciente.");

            $$("#sqChecklist [data-check]").forEach(li => {
                const ok = check[li.dataset.check];
                li.classList.toggle("ok", ok);
                li.classList.toggle("bad", !ok && intentado);
                li.querySelector("i").className = ok ? "fas fa-circle-check" : "far fa-circle";
            });

            $("#sqResumenMeds").innerHTML = filas.join("") || '<li class="muted">Aún no hay medicamentos seleccionados.</li>';
            $("#sqResumenAvisos").innerHTML = visibles
                .map(a => `<li><i class="fas fa-circle-exclamation"></i> ${escapeHtml(a)}</li>`).join("");

            const enviar = $("#sqEnviar");
            if (enviar && !enviar.dataset.bloqueado) {
                enviar.classList.toggle("is-incomplete", avisos.length > 0);
                enviar.setAttribute("aria-disabled", String(avisos.length > 0));
            }
            return avisos;
        }

        form.addEventListener("submit", e => {
            form.dataset.intentado = "1";
            const avisos = actualizarResumen();
            if (avisos.length) {
                e.preventDefault();
                $("#sqResumenAvisos").scrollIntoView({ behavior: "smooth", block: "center" });
                // Lleva el foco al primer campo pendiente
                const pendiente = !form.querySelector('input[name="mascotaId"]:checked')
                    ? form.querySelector('input[name="mascotaId"]')
                    : items().map(it => [
                        it.querySelector('select[name="medicamentoIds"]'),
                        it.querySelector('input[name="cantidades"]'),
                        it.querySelector('input[name="dosis"]')
                    ]).flat().find(c => !c.value || (c.name === "cantidades" && Number(c.value) < 1));
                pendiente?.focus({ preventScroll: true });
                return;
            }
            const enviar = $("#sqEnviar");
            enviar.dataset.bloqueado = "1";
            enviar.disabled = true;
            enviar.innerHTML = '<i class="fas fa-spinner fa-spin"></i> Enviando...';
        });

        form.addEventListener("reset", () => {
            // Espera a que el navegador restablezca los valores
            setTimeout(() => {
                form.dataset.intentado = "0";
                items().slice(1).forEach(item => item.remove());
                renumerar();
                actualizarResumen();
            });
        });

        renumerar();
        actualizarResumen();
    }

    /* ------------------------------------------------------------------
       Historial: filtros y búsqueda
       ------------------------------------------------------------------ */
    function initHistorial() {
        const tabla = $("#sqTablaSolicitudes");
        if (!tabla) return;
        const buscador = $("#sqBuscarSolicitud");
        const botones = $$("[data-sq-filtro]");
        const vacio = $("#sqSinSolicitudes");

        function filtrar() {
            const estado = botones.find(b => b.classList.contains("active"))?.dataset.sqFiltro || "TODAS";
            const q = (buscador?.value || "").trim().toLowerCase();
            let visibles = 0;
            $$("tbody tr[data-estado]", tabla).forEach(fila => {
                const ok = (estado === "TODAS" || fila.dataset.estado === estado)
                    && (!q || fila.textContent.toLowerCase().includes(q));
                fila.hidden = !ok;
                if (ok) visibles++;
            });
            if (vacio) vacio.hidden = visibles > 0;
        }

        botones.forEach(b => b.addEventListener("click", () => {
            botones.forEach(x => x.classList.toggle("active", x === b));
            filtrar();
        }));
        buscador?.addEventListener("input", filtrar);
    }

    /* ------------------------------------------------------------------
       Modal de detalle
       ------------------------------------------------------------------ */
    function initModal() {
        const modal = $("#solicitudModal");
        if (!modal) return;
        let ultimoFoco = null;

        function cerrar() {
            modal.hidden = true;
            document.body.classList.remove("sq-modal-open");
            ultimoFoco?.focus();
        }

        $("#cerrarSolicitudModal").addEventListener("click", cerrar);
        modal.addEventListener("click", e => { if (e.target === modal) cerrar(); });
        document.addEventListener("keydown", e => { if (e.key === "Escape" && !modal.hidden) cerrar(); });

        document.addEventListener("click", e => {
            const boton = e.target.closest("[data-ver-solicitud]");
            if (boton) {
                ultimoFoco = boton;
                abrir(boton.dataset.id);
            }
        });

        function pintarEstado(estado) {
            const el = $("#modalSolicitudEstado");
            const info = ESTADOS[estado] || { texto: estado, icono: "fas fa-circle" };
            el.className = "sq-state " + String(estado || "").toLowerCase();
            el.innerHTML = `<i class="${info.icono}"></i> ${escapeHtml(info.texto)}`;
        }

        async function abrir(id) {
            modal.hidden = false;
            document.body.classList.add("sq-modal-open");
            $("#solicitudModalTitle").textContent = `Solicitud #${id}`;
            $("#modalSolicitudEstado").className = "sq-state";
            $("#modalSolicitudEstado").textContent = "Cargando...";
            ["modalPaciente", "modalEspecie", "modalVeterinaria", "modalFecha", "modalObservaciones"]
                .forEach(k => { $("#" + k).textContent = "-"; });
            $("#modalItems").innerHTML = '<p class="sq-muted"><i class="fas fa-spinner fa-spin"></i> Cargando medicamentos...</p>';
            $("#modalValidacion").innerHTML = "";
            $("#cerrarSolicitudModal").focus();

            try {
                const resp = await fetch(`/veterinaria/solicitudes/detalle/${encodeURIComponent(id)}`, {
                    headers: { Accept: "application/json" }
                });
                if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
                const data = await resp.json();
                const receta = data.receta || {};
                const paciente = receta.paciente || {};
                const items = receta.items || [];

                pintarEstado(receta.estado || "PENDIENTE");
                $("#modalPaciente").textContent = paciente.nombre || "-";
                $("#modalEspecie").textContent = [paciente.especie, paciente.raza].filter(Boolean).join(" / ") || "-";
                $("#modalVeterinaria").textContent = receta.veterinario?.nombre || "-";
                $("#modalFecha").textContent = formatearFecha(receta.fecha);
                $("#modalObservaciones").textContent = receta.observaciones || "Sin observaciones";

                $("#modalItems").innerHTML = items.map(item => {
                    const med = item.medicamento || {};
                    const stock = med.stock ?? 0;
                    const cantidad = item.cantidad ?? 0;
                    const disponible = stock >= cantidad;
                    const posologia = [
                        [item.dosis, item.unidad].filter(Boolean).join(" "),
                        item.via, item.frecuencia, item.duracion
                    ].filter(Boolean).map(escapeHtml).join(" · ");
                    return `<article class="sq-modal-item">
                        <div class="sq-modal-item-head">
                            <b>${escapeHtml(med.nombre || "Medicamento")}</b>
                            <span class="sq-stock ${disponible ? "ok" : "bad"}">
                                <i class="fas ${disponible ? "fa-circle-check" : "fa-circle-exclamation"}"></i>
                                ${disponible ? "Disponible" : "Stock insuficiente"}
                            </span>
                        </div>
                        <p>${posologia || "Sin posología"}</p>
                        <small>${escapeHtml(cantidad)} unidad(es) solicitadas · stock actual ${escapeHtml(stock)}</small>
                        ${item.notas ? `<small class="note"><i class="far fa-note-sticky"></i> ${escapeHtml(item.notas)}</small>` : ""}
                    </article>`;
                }).join("") || '<p class="sq-muted">Sin medicamentos registrados.</p>';

                const errores = data.errores || [];
                const advertencias = data.advertencias || [];
                const lista = arr => `<ul>${arr.map(x => `<li>${escapeHtml(x)}</li>`).join("")}</ul>`;
                $("#modalValidacion").innerHTML = [
                    errores.length ? `<div class="sq-callout bad"><b><i class="fas fa-circle-xmark"></i> Errores</b>${lista(errores)}</div>` : "",
                    advertencias.length ? `<div class="sq-callout warn"><b><i class="fas fa-triangle-exclamation"></i> Advertencias</b>${lista(advertencias)}</div>` : "",
                    !errores.length && !advertencias.length
                        ? '<div class="sq-callout ok"><b><i class="fas fa-circle-check"></i> Solicitud válida y lista para farmacia.</b></div>' : ""
                ].join("");
            } catch (err) {
                $("#modalSolicitudEstado").textContent = "No se pudo cargar";
                $("#modalItems").innerHTML = '<div class="sq-callout bad"><b>Error al cargar el detalle.</b> Inténtalo de nuevo.</div>';
            }
        }
    }

    document.addEventListener("DOMContentLoaded", () => {
        initTabs();
        initFormulario();
        initHistorial();
        initModal();
    });
})();
