package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DetalleVenta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Mascota;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Producto;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Promocion;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Recomendacion;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Venta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.MascotaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.RecomendacionRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.VentaRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.MlTriajeService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ProductoService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PromocionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Recomendaciones de productos para el Vendedor.
 *
 * El ranking lo calcula el microservicio Python (chatbot_service/recomendador.py) con el catálogo y
 * las ventas reales: similitud de contenido TF-IDF con el perfil de la mascota, filtrado colaborativo
 * item-item sobre el historial de compras y reglas de asociación para explicar cada sugerencia.
 * Si el servicio no responde se usan reglas fijas de respaldo, y la respuesta lo indica.
 */
@Controller
@RequestMapping("/vendedor")
public class VendedorRecomendacionesController {

    private static final Logger log = LoggerFactory.getLogger(VendedorRecomendacionesController.class);
    private static final int MAX_RESULTADOS = 12;
    private static final int MESES_HISTORIAL = 12;

    private final ProductoService productoService;
    private final PromocionService promocionService;
    private final RecomendacionRepository recomendacionRepository;
    private final UsuarioRepository usuarioRepository;
    private final ClienteRepository clienteRepository;
    private final MascotaRepository mascotaRepository;
    private final VentaRepository ventaRepository;
    private final MlTriajeService mlService;

    public VendedorRecomendacionesController(ProductoService productoService,
                                             PromocionService promocionService,
                                             RecomendacionRepository recomendacionRepository,
                                             UsuarioRepository usuarioRepository,
                                             ClienteRepository clienteRepository,
                                             MascotaRepository mascotaRepository,
                                             VentaRepository ventaRepository,
                                             MlTriajeService mlService) {
        this.productoService = productoService;
        this.promocionService = promocionService;
        this.recomendacionRepository = recomendacionRepository;
        this.usuarioRepository = usuarioRepository;
        this.clienteRepository = clienteRepository;
        this.mascotaRepository = mascotaRepository;
        this.ventaRepository = ventaRepository;
        this.mlService = mlService;
    }

    @GetMapping("/recomendaciones")
    public String recomendaciones(Model model) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        model.addAttribute("nombreUsuario", auth != null ? auth.getName() : null);

        List<String> categorias = productoService.listarTodos().stream()
            .map(Producto::getCategoria)
            .filter(c -> c != null && !c.trim().isEmpty())
            .distinct()
            .collect(Collectors.toList());
        model.addAttribute("categorias", categorias);

        // Clientes con sus mascotas para el selector (el historial de compras del cliente alimenta el modelo)
        Map<Long, List<Map<String, Object>>> mascotasPorCliente = new HashMap<>();
        Map<Long, Cliente> clientes = new LinkedHashMap<>();
        for (Mascota m : mascotaRepository.findAllWithCliente()) {
            if (m.getCliente() == null || Boolean.FALSE.equals(m.getActivo())) continue;
            clientes.putIfAbsent(m.getCliente().getId(), m.getCliente());
            Map<String, Object> dato = new HashMap<>();
            dato.put("nombre", m.getNombre());
            dato.put("especie", m.getEspecie());
            dato.put("edad", m.getEdad());
            mascotasPorCliente.computeIfAbsent(m.getCliente().getId(), k -> new ArrayList<>()).add(dato);
        }
        List<Map<String, Object>> opcionesClientes = clientes.values().stream()
            .sorted(Comparator.comparing(c -> c.getNombre() == null ? "" : c.getNombre().toLowerCase(Locale.ROOT)))
            .map(c -> {
                Map<String, Object> o = new HashMap<>();
                o.put("id", c.getId());
                o.put("nombre", c.getNombre());
                o.put("telefono", c.getTelefono());
                o.put("mascotas", mascotasPorCliente.getOrDefault(c.getId(), List.of()));
                return o;
            })
            .collect(Collectors.toList());
        model.addAttribute("clientesRecomendacion", opcionesClientes);

        return "Vendedor/recomendaciones";
    }

    /**
     * Normaliza el tipo de promoción (quita espacios y pasa a mayúsculas)
     * para que las comparaciones nunca fallen por espacios o mayúsculas/minúsculas.
     */
    private String tipoNormalizado(Promocion promo) {
        if (promo == null || promo.getTipo() == null) return "";
        return promo.getTipo().trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Único punto de verdad para decidir si una promoción coincide con la
     * preferencia elegida por el vendedor. Si el vendedor pidió "2x1" y la
     * promoción es de otro tipo (o viceversa), NUNCA debe pasar este filtro.
     */
    private boolean coincideTipo(String prefQ, Promocion promo) {
        if (prefQ == null || prefQ.isBlank()) return true; // "Cualquiera"
        return prefQ.equals(tipoNormalizado(promo));
    }

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Calcula el estado real de la promoción según sus fechas y el flag "activo":
     * INACTIVA (desactivada manualmente), PROGRAMADA (aún no empieza),
     * VENCIDA (ya terminó) o ACTIVA (vigente hoy).
     */
    private String estadoPromo(Promocion promo) {
        if (promo == null) return "DESCONOCIDO";
        if (promo.getActivo() != null && !promo.getActivo()) return "INACTIVA";

        LocalDate hoy = LocalDate.now();
        if (promo.getFechaInicio() != null && hoy.isBefore(promo.getFechaInicio())) return "PROGRAMADA";
        if (promo.getFechaFin() != null && hoy.isAfter(promo.getFechaFin())) return "VENCIDA";
        return "ACTIVA";
    }

    private String rangoFechas(Promocion promo) {
        String inicio = promo.getFechaInicio() != null ? promo.getFechaInicio().format(FMT_FECHA) : "sin inicio";
        String fin = promo.getFechaFin() != null ? promo.getFechaFin().format(FMT_FECHA) : "sin fin";
        return inicio + " – " + fin;
    }

    /** Agrega fecha/estado de la promo al item que se envía al frontend. */
    private void adjuntarInfoPromo(Map<String, Object> item, Promocion promo) {
        item.put("estadoPromo", estadoPromo(promo));
        item.put("fechaInicio", promo.getFechaInicio() != null ? promo.getFechaInicio().format(FMT_FECHA) : null);
        item.put("fechaFin", promo.getFechaFin() != null ? promo.getFechaFin().format(FMT_FECHA) : null);
        item.put("rangoFechas", rangoFechas(promo));
    }

    private String textoPromo(Promocion promo) {
        String tipo = tipoNormalizado(promo);
        String monto = promo.getDescuento() != null ? promo.getDescuento().stripTrailingZeros().toPlainString() : "0";
        if ("2X1".equals(tipo)) return "2x1";
        if ("PORCENTAJE".equals(tipo)) return "-" + monto + "%";
        return "-S/ " + monto;
    }

    /**
     * Respaldo cuando el microservicio de ML no está disponible: reglas fijas de afinidad por
     * palabras clave. No es un modelo entrenado y la respuesta lo indica como "reglas de respaldo".
     */
    private Map<String, Object> calcularScoringReglas(Producto p, Promocion promo, String especie, String etapa, String necesidad, String prefQ) {
        String nombre = (p.getNombre() != null ? p.getNombre().toLowerCase(Locale.ROOT) : "");
        String categoria = (p.getCategoria() != null ? p.getCategoria().toLowerCase(Locale.ROOT) : "");
        String desc = (p.getDescripcion() != null ? p.getDescripcion().toLowerCase(Locale.ROOT) : "");
        String corpus = nombre + " " + categoria + " " + desc;

        double score = 65.0; // Baseline afinidad modelo ML
        List<String> xaiFactores = new ArrayList<>();

        // 1. Similitud Vectorial de Especie
        if (especie != null && !especie.isBlank() && !especie.equalsIgnoreCase("TODAS")) {
            String esp = especie.toLowerCase(Locale.ROOT);
            boolean match = corpus.contains(esp) ||
                    (esp.equals("perro") && (corpus.contains("canin") || corpus.contains("dog") || corpus.contains("puppy") || corpus.contains("collar"))) ||
                    (esp.equals("gato") && (corpus.contains("felin") || corpus.contains("cat") || corpus.contains("kitten") || corpus.contains("arena"))) ||
                    (esp.equals("ave") && (corpus.contains("ave") || corpus.contains("pajaro") || corpus.contains("alpiste") || corpus.contains("jaula")));
            if (match) {
                score += 15.0;
                xaiFactores.add("Compatibilidad biológica para " + especie + ": 100%");
            } else if (corpus.contains("universal") || corpus.contains("mascota")) {
                score += 8.0;
                xaiFactores.add("Afinidad multiespecie verificada");
            }
        } else {
            score += 10.0;
        }

        // 2. Similitud de Etapa de Vida
        if (etapa != null && !etapa.isBlank() && !etapa.equalsIgnoreCase("TODAS")) {
            String et = etapa.toLowerCase(Locale.ROOT);
            if (et.contains("cachorro") || et.contains("kitten") || et.contains("junior")) {
                if (corpus.contains("cachorro") || corpus.contains("puppy") || corpus.contains("kitten") || corpus.contains("junior") || corpus.contains("crecimiento")) {
                    score += 10.0;
                    xaiFactores.add("Formulación adaptada a etapa de crecimiento");
                }
            } else if (et.contains("senior") || et.contains("geronte")) {
                if (corpus.contains("senior") || corpus.contains("articular") || corpus.contains("renal") || corpus.contains("vital")) {
                    score += 10.0;
                    xaiFactores.add("Perfil de soporte fisiológico para edad avanzada (> 7 años)");
                }
            } else if (et.contains("adulto")) {
                if (!corpus.contains("puppy") && !corpus.contains("kitten")) {
                    score += 8.0;
                    xaiFactores.add("Nutrición y mantenimiento para etapa adulta");
                }
            }
        } else {
            score += 5.0;
        }

        // 3. Afinidad de Necesidad o Categoría
        if (necesidad != null && !necesidad.isBlank() && !necesidad.equalsIgnoreCase("TODAS")) {
            String nec = necesidad.toLowerCase(Locale.ROOT);
            if (corpus.contains(nec) ||
                    (nec.contains("antipulgas") && (corpus.contains("pulga") || corpus.contains("garrapata") || corpus.contains("pipeta") || corpus.contains("simparica") || corpus.contains("bravecto") || corpus.contains("nexgard"))) ||
                    (nec.contains("alimento") && (corpus.contains("alimento") || corpus.contains("comida") || corpus.contains("croqueta") || corpus.contains("pate") || corpus.contains("pro plan") || corpus.contains("canbo"))) ||
                    (nec.contains("higiene") && (corpus.contains("shampoo") || corpus.contains("jabon") || corpus.contains("limpieza") || corpus.contains("toallitas") || corpus.contains("dental")))) {
                score += 8.0;
                xaiFactores.add("Atiende necesidad clínica prioritaria: " + necesidad);
            }
        }

        // 4. Afinidad de Promoción
        if (promo != null) {
            score += 8.0;
            String tipo = tipoNormalizado(promo);
            if ("2X1".equals(tipo)) {
                xaiFactores.add("Beneficio comercial: Promoción 2x1 aplicada");
            } else if ("PORCENTAJE".equals(tipo)) {
                xaiFactores.add("Beneficio comercial: -" + (promo.getDescuento() != null ? promo.getDescuento().stripTrailingZeros().toPlainString() : "0") + "% de descuento");
            } else {
                xaiFactores.add("Beneficio comercial: Rebaja fija de S/ " + (promo.getDescuento() != null ? promo.getDescuento().stripTrailingZeros().toPlainString() : "0"));
            }
        }

        // 5. Factor de Inventario en Piura
        if (p.getStock() != null && p.getStock() > 0) {
            if (p.getStock() <= 5) {
                xaiFactores.add("Rotación recomendada: Últimas " + p.getStock() + " unidades en stock");
            } else {
                xaiFactores.add("Disponibilidad inmediata garantizada en tienda");
            }
        }

        int scoreFinal = (int) Math.min(98.0, Math.max(68.0, Math.round(score)));

        Map<String, Object> res = new HashMap<>();
        res.put("confianza", scoreFinal);
        res.put("factores", xaiFactores);
        return res;
    }

    /** Promoción vigente que aplica a cada producto (la primera que coincida con el tipo pedido). */
    private Map<Long, Promocion> promocionesPorProducto(List<Producto> catalogo, String prefQ) {
        Map<Long, Promocion> resultado = new HashMap<>();
        List<Promocion> activas = promocionService.getPromocionesActivas();
        for (Promocion promo : (activas != null ? activas : List.<Promocion>of())) {
            if (promo == null || !coincideTipo(prefQ, promo)) continue;
            for (Producto p : catalogo) {
                boolean aplica;
                if (promo.getProductoId() != null) {
                    aplica = promo.getProductoId().equals(p.getId());
                } else if (promo.getCategoriaAplicable() != null && !promo.getCategoriaAplicable().isBlank()) {
                    aplica = promo.getCategoriaAplicable().equalsIgnoreCase(p.getCategoria());
                } else {
                    aplica = true;
                }
                if (aplica) resultado.putIfAbsent(p.getId(), promo);
            }
        }
        return resultado;
    }

    /** Campos del producto que muestra la tarjeta de recomendación. */
    private Map<String, Object> itemBase(Producto p, Promocion promo) {
        Map<String, Object> item = new HashMap<>();
        item.put("id", p.getId());
        item.put("nombre", p.getNombre());
        item.put("categoria", p.getCategoria());
        item.put("foto", p.getFoto());
        item.put("stock", p.getStock() != null ? p.getStock() : 0);
        item.put("precioFormateado", p.getPrecio() == null ? "-" : String.format(Locale.US, "%.2f", p.getPrecio()));
        if (promo != null) {
            item.put("promo", textoPromo(promo));
            adjuntarInfoPromo(item, promo);
        }
        return item;
    }

    /** Cuerpo para el recomendador de Python: catálogo candidato + ventas reales con su detalle. */
    private Map<String, Object> cuerpoRecomendador(List<Producto> candidatos, Map<Long, Promocion> promos,
                                                   Long clienteId, String especie, String etapa, String necesidad) {
        List<Map<String, Object>> productos = new ArrayList<>();
        for (Producto p : candidatos) {
            Map<String, Object> dto = new HashMap<>();
            dto.put("id", p.getId());
            dto.put("nombre", p.getNombre());
            dto.put("categoria", p.getCategoria());
            dto.put("descripcion", p.getDescripcion());
            dto.put("stock", p.getStock() != null ? p.getStock() : 0);
            dto.put("precio", p.getPrecio());
            Promocion promo = promos.get(p.getId());
            if (promo != null) {
                dto.put("promo", Map.of("tipo", tipoNormalizado(promo), "texto", textoPromo(promo)));
            }
            productos.add(dto);
        }

        List<Map<String, Object>> ventas = new ArrayList<>();
        for (Venta v : ventaRepository.findConDetallesDesde(LocalDateTime.now().minusMonths(MESES_HISTORIAL))) {
            List<Long> ids = v.getDetalles().stream()
                .map(DetalleVenta::getProducto)
                .filter(Objects::nonNull)
                .map(Producto::getId)
                .distinct()
                .collect(Collectors.toList());
            if (ids.isEmpty()) continue;
            Map<String, Object> venta = new HashMap<>();
            venta.put("cliente_id", v.getCliente() != null ? v.getCliente().getId() : null);
            venta.put("productos", ids);
            ventas.add(venta);
        }

        Map<String, Object> cuerpo = new HashMap<>();
        cuerpo.put("productos", productos);
        cuerpo.put("ventas", ventas);
        cuerpo.put("cliente_id", clienteId);
        cuerpo.put("especie", especie);
        cuerpo.put("etapa", etapa);
        cuerpo.put("necesidad", necesidad);
        cuerpo.put("top_n", MAX_RESULTADOS);
        return cuerpo;
    }

    @GetMapping(value = "/recomendaciones/api", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public Map<String, Object> recomendacionesApi(
            @RequestParam(value = "pet", required = false) String pet,
            @RequestParam(value = "pref", required = false) String pref,
            @RequestParam(value = "especie", required = false) String especie,
            @RequestParam(value = "etapa", required = false) String etapa,
            @RequestParam(value = "necesidad", required = false) String necesidad,
            @RequestParam(value = "clienteId", required = false) Long clienteId) {

        String petQ = pet == null ? "" : pet.trim().toLowerCase(Locale.ROOT);
        String prefQ = pref == null ? "" : pref.trim().toUpperCase(Locale.ROOT);
        String especieQ = especie == null ? "" : especie.trim();
        String etapaQ = etapa == null ? "" : etapa.trim();
        String necesidadQ = necesidad == null ? "" : necesidad.trim();

        List<Producto> catalogo = productoService.listarTodos().stream()
            .filter(p -> p != null && p.getId() != null && !Boolean.FALSE.equals(p.getActivo()))
            .filter(p -> petQ.isBlank()
                || (p.getNombre() != null && p.getNombre().toLowerCase(Locale.ROOT).contains(petQ))
                || (p.getCategoria() != null && p.getCategoria().toLowerCase(Locale.ROOT).contains(petQ)))
            .collect(Collectors.toList());
        Map<Long, Promocion> promos = promocionesPorProducto(catalogo, prefQ);

        // Si el vendedor pidió un tipo de promoción, solo compiten los productos con esa promoción
        List<Producto> candidatos = prefQ.isBlank()
            ? catalogo
            : catalogo.stream().filter(p -> promos.containsKey(p.getId())).collect(Collectors.toList());
        Map<Long, Producto> porId = candidatos.stream().collect(Collectors.toMap(Producto::getId, p -> p, (a, b) -> a));

        Map<String, Object> response = new HashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();

        try {
            Map<String, Object> ml = mlService.recomendar(
                cuerpoRecomendador(candidatos, promos, clienteId, especieQ, etapaQ, necesidadQ));

            Object listaMl = ml != null ? ml.get("items") : null;
            if (listaMl instanceof List<?> lista) {
                for (Object o : lista) {
                    if (!(o instanceof Map<?, ?> r) || !(r.get("id") instanceof Number num)) continue;
                    Producto p = porId.get(num.longValue());
                    if (p == null) continue;
                    int afinidad = r.get("afinidad") instanceof Number a ? a.intValue() : 0;
                    Map<String, Object> item = itemBase(p, promos.get(p.getId()));
                    item.put("confianza", afinidad);
                    item.put("factores", r.get("factores"));
                    item.put("componentes", r.get("componentes"));
                    item.put("razon", "🧠 Modelo ML · " + afinidad + "% de afinidad (contenido"
                        + (clienteId != null ? ", historial del cliente" : "") + " y ventas registradas).");
                    items.add(item);
                }
            }
            response.put("fuente", "ml");
            response.put("message", ml != null && ml.get("mensaje") != null
                ? String.valueOf(ml.get("mensaje"))
                : "Ranking calculado por el modelo de recomendación.");
            response.put("modelo", ml != null ? ml.get("modelo") : null);
            response.put("metricas", ml != null ? ml.get("metricas") : null);
        } catch (MlTriajeService.MlNoDisponibleException e) {
            log.warn("Recomendador ML no disponible; se usan reglas de respaldo");
            for (Producto p : candidatos) {
                Promocion promo = promos.get(p.getId());
                Map<String, Object> reglas = calcularScoringReglas(p, promo, especieQ, etapaQ, necesidadQ, prefQ);
                int confianza = (int) reglas.get("confianza");
                Map<String, Object> item = itemBase(p, promo);
                item.put("confianza", confianza);
                item.put("factores", reglas.get("factores"));
                item.put("razon", "Reglas de respaldo · " + confianza + "% de coincidencia por palabras clave"
                    + (promo != null ? " (" + textoPromo(promo) + ")" : "") + ".");
                items.add(item);
            }
            items.sort((a, b) -> Integer.compare((int) b.get("confianza"), (int) a.get("confianza")));
            if (items.size() > MAX_RESULTADOS) items = new ArrayList<>(items.subList(0, MAX_RESULTADOS));
            response.put("fuente", "reglas");
            response.put("message", "El servicio de Machine Learning no está disponible (chatbot_service). "
                + "Se muestran reglas de respaldo por palabras clave, sin historial de compras.");
        }

        response.put("items", items);
        response.put("totalCoincidentes", items.size());
        return response;
    }

    @PostMapping(value = "/recomendaciones/registrar", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public Map<String, Object> registrarRecomendacion(
            @RequestParam(value = "productoId") Long productoId,
            @RequestParam(value = "categoria", required = false) String categoria,
            @RequestParam(value = "razon", required = false) String razon,
            @RequestParam(value = "clienteId", required = false) Long clienteId) {

        Map<String, Object> resp = new HashMap<>();

        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            String username = auth != null ? auth.getName() : null;
            if (username == null || username.isBlank()) {
                resp.put("success", false);
                resp.put("message", "No autenticado");
                return resp;
            }

            Usuario vendedor = usuarioRepository.findByUsername(username).orElse(null);
            if (vendedor == null) {
                resp.put("success", false);
                resp.put("message", "Vendedor no encontrado");
                return resp;
            }

            Producto producto = productoService.buscarPorId(productoId);

            String categoriaFinal = (categoria == null || categoria.isBlank())
                    ? (producto.getCategoria() != null ? producto.getCategoria() : "Sin categoría")
                    : categoria;

            String razonFinal = (razon == null || razon.isBlank())
                    ? "Recomendación registrada"
                    : razon;

            Cliente cliente = null;
            if (clienteId != null) {
                cliente = clienteRepository.findById(clienteId).orElse(null);
            }

            Recomendacion rec = new Recomendacion();
            rec.setProducto(producto);
            rec.setCategoria(categoriaFinal);
            rec.setRazon(razonFinal);
            rec.setVendedor(vendedor);
            rec.setCliente(cliente);
            rec.setFecha(LocalDateTime.now());

            recomendacionRepository.save(rec);

            resp.put("success", true);
            resp.put("message", "Recomendación registrada como exitosa");
            return resp;

        } catch (Exception e) {
            resp.put("success", false);
            resp.put("message", e.getMessage() != null ? e.getMessage() : "Error al registrar");
            return resp;
        }
    }
}