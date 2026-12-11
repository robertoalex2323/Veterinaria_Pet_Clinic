package com.veterinariapetCcinic.veterinaria_pet_clinic.controller;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Cliente;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.DetalleVenta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Producto;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Promocion;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Venta;
import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Usuario;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.NotificacionService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.ProductoService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.PromocionService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.service.VentaService;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.UsuarioRepository;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ClienteRepository;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/vendedor/ventas")
public class VendedorVentaController {

    private final ProductoService productoService;
    private final VentaService ventaService;
    private final NotificacionService notificacionService;
    private final UsuarioRepository usuarioRepository;
    private final ClienteRepository clienteRepository;
    private final PromocionService promocionService;

    public VendedorVentaController(ProductoService productoService,
                                   VentaService ventaService,
                                   NotificacionService notificacionService,
                                   UsuarioRepository usuarioRepository,
                                   ClienteRepository clienteRepository,
                                   PromocionService promocionService) {
        this.productoService = productoService;
        this.ventaService = ventaService;
        this.notificacionService = notificacionService;
        this.usuarioRepository = usuarioRepository;
        this.clienteRepository = clienteRepository;
        this.promocionService = promocionService;
    }

    @GetMapping("/registrar")
    public String registrar(Model model) {
        List<Producto> productos = productoService.listarTodos();
        List<Promocion> promocionesActivas = promocionService.getPromocionesActivas();

        // IDs de producto y categorías con promoción vigente, para resaltarlos en la tabla.
        List<Long> productosConOferta = promocionesActivas.stream()
                .map(Promocion::getProductoId)
                .filter(Objects::nonNull)
                .toList();
        List<String> categoriasConOferta = promocionesActivas.stream()
                .map(Promocion::getCategoriaAplicable)
                .filter(c -> c != null && !c.isBlank())
                .map(String::toLowerCase)
                .toList();

        model.addAttribute("productos", productos);
        model.addAttribute("promocionesActivas", promocionesActivas);
        model.addAttribute("productosConOferta", productosConOferta);
        model.addAttribute("categoriasConOferta", categoriasConOferta);
        model.addAttribute("igvTasa", Venta.IGV_TASA);
        return "Vendedor/registrar";
    }

    @PostMapping("/registrar")
    public String registrarPost(
            @RequestParam String clienteNombre,
            @RequestParam String clienteTelefono,
            @RequestParam(required = false) String clienteEmail,
            @RequestParam(required = false) String clienteDireccion,
            @RequestParam(required = false) String clienteDocumentoTipo,
            @RequestParam(required = false) String clienteDocumentoNumero,
            @RequestParam String metodoPago,
            @RequestParam(required = false) String codigoOperacion,
            @RequestParam String productoIds,
            @RequestParam String cantidades,
            RedirectAttributes redirectAttributes) {

        try {
            List<Long> ids = parseLongList(productoIds);
            List<Integer> cants = parseIntList(cantidades);

            if (ids.isEmpty()) {
                redirectAttributes.addFlashAttribute("error", "Selecciona al menos un producto.");
                return "redirect:/vendedor/ventas/registrar";
            }
            if (ids.size() != cants.size()) {
                redirectAttributes.addFlashAttribute("error", "Datos de productos/cantidades no coinciden.");
                return "redirect:/vendedor/ventas/registrar";
            }

            boolean requiereCodigoOperacion = "Yape".equalsIgnoreCase(metodoPago) || "Plin".equalsIgnoreCase(metodoPago);
            if (requiereCodigoOperacion && (codigoOperacion == null || codigoOperacion.isBlank())) {
                redirectAttributes.addFlashAttribute("error",
                        "Ingresa el código de operación de " + metodoPago + " para continuar.");
                return "redirect:/vendedor/ventas/registrar";
            }

            Venta venta = new Venta();
            venta.setFecha(LocalDateTime.now());
            venta.setMetodoPago(metodoPago);
            venta.setCodigoOperacion(requiereCodigoOperacion ? codigoOperacion.trim() : null);

            // Cliente (VentaService puede reutilizar existente por nombre/teléfono)
            Cliente cliente = new Cliente();
            cliente.setNombre(clienteNombre);
            cliente.setTelefono(clienteTelefono);
            cliente.setEmail(clienteEmail);
            cliente.setDireccion(clienteDireccion);
            cliente.setDocumentoTipo(clienteDocumentoTipo);
            cliente.setDocumentoNumero(clienteDocumentoNumero);
            venta.setCliente(cliente);

            // Usuario actual (opcional para tu lógica, pero Venta model lo tiene)
            Usuario usuario = usuarioRepository
                    .findByUsername(getNombreUsuario())
                    .orElse(null);
            venta.setUsuario(usuario);

            // Detalles: SOLO los productos marcados (checkbox A)
            List<DetalleVenta> detalles = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) {
                int cantidad = cants.get(i);
                if (cantidad <= 0) continue;

                Producto producto = productoService.buscarPorId(ids.get(i));
                DetalleVenta detalle = new DetalleVenta();
                detalle.setProducto(producto);
                detalle.setCantidad(cantidad);
                BigDecimal precioUnitario = producto.getPrecio() != null ? producto.getPrecio() : BigDecimal.ZERO;
                detalle.setPrecioUnitario(precioUnitario);
                detalles.add(detalle);
            }

            venta.setDetalles(detalles);

            Venta ventaGuardada = ventaService.procesarVenta(venta);

            byte[] pdf = ventaService.generarBoletaPDFReal(ventaGuardada.getId());
            boolean tieneEmail = ventaGuardada.getCliente() != null
                    && ventaGuardada.getCliente().getEmail() != null
                    && !ventaGuardada.getCliente().getEmail().isBlank();
            boolean correoEnviado = notificacionService.enviarVentaConComprobante(ventaGuardada, pdf);

            if (!tieneEmail) {
                redirectAttributes.addFlashAttribute("success", "Venta registrada correctamente. El cliente no tiene correo registrado, no se envió comprobante por email.");
            } else if (correoEnviado) {
                redirectAttributes.addFlashAttribute("success", "Venta registrada correctamente. El comprobante fue enviado y entregado al correo del cliente.");
            } else {
                redirectAttributes.addFlashAttribute("error", "Venta registrada, pero no se pudo enviar el comprobante al correo del cliente.");
            }
            return "redirect:/vendedor/ventas/historial";
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage() != null ? e.getMessage() : "Error al registrar la venta");
            return "redirect:/vendedor/ventas/registrar";
        }
    }
/**
     * Calcula el descuento (según promociones activas) SIN guardar nada ni
     * descontar stock. Se usa para mostrar el descuento en vivo en la tabla
     * de "Registrar Venta", antes de presionar "Guardar Venta".
     */
    @PostMapping(value = "/calcular-descuento", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public java.util.Map<String, Object> calcularDescuentoPreview(
            @RequestParam(required = false, defaultValue = "") String productoIds,
            @RequestParam(required = false, defaultValue = "") String cantidades) {

        java.util.Map<String, Object> resp = new java.util.HashMap<>();
        try {
            List<Long> ids = parseLongList(productoIds);
            List<Integer> cants = parseIntList(cantidades);

            Venta preview = new Venta();
            List<DetalleVenta> detalles = new ArrayList<>();
            for (int i = 0; i < ids.size() && i < cants.size(); i++) {
                int cantidad = cants.get(i);
                if (cantidad <= 0) continue;

                Producto producto = productoService.buscarPorId(ids.get(i));
                if (producto == null) continue;

                DetalleVenta detalle = new DetalleVenta();
                detalle.setProducto(producto);
                detalle.setCantidad(cantidad);
                detalle.setPrecioUnitario(producto.getPrecio() != null ? producto.getPrecio() : BigDecimal.ZERO);
                detalles.add(detalle);
            }
            preview.setDetalles(detalles); // dispara recalcularTotales() -> subtotal/igv/total

            BigDecimal descuento = ventaService.calcularDescuentoPrevio(preview);
            // Mismo cálculo que procesarVenta: precio con IGV incluido, descuento sobre el precio final
            preview.setDescuentoAplicado(descuento);
            preview.recalcularTotales();

            resp.put("success", true);
            resp.put("importe", preview.getImporteBruto());
            resp.put("subtotal", preview.getSubtotal());
            resp.put("igv", preview.getIgv());
            resp.put("descuento", preview.getImporteBruto().subtract(preview.getTotal()));
            resp.put("total", preview.getTotal());
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("message", e.getMessage() != null ? e.getMessage() : "No se pudo calcular el descuento");
        }
        return resp;
    }
    
    @GetMapping("/clientes/buscar")
    @ResponseBody
    public List<ClienteSugerencia> buscarClientes(@RequestParam(required = false) String query) {
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) {
            return List.of();
        }

        // Nombre, teléfono, correo o DNI/CE
        List<Cliente> encontrados = clienteRepository.buscarGeneral(q);

        return encontrados.stream()
                .limit(8)
                .map(c -> new ClienteSugerencia(
                        c.getId(),
                        c.getNombre(),
                        c.getTelefono(),
                        c.getEmail(),
                        c.getDireccion(),
                        c.getDocumentoTipo(),
                        c.getDocumentoNumero()))
                .collect(Collectors.toList());
    }

    public record ClienteSugerencia(Long id, String nombre, String telefono, String email, String direccion,
            String documentoTipo, String documentoNumero) {}

    @GetMapping("/emitir")
    public String mostrarEmitirBoleta(Model model) {
        List<Venta> todas = ventaService.listarTodasLasVentas();
        if (todas == null) {
            todas = new ArrayList<>();
        }
        List<Venta> ventasRecientes = todas.stream()
                .sorted((a, b) -> Long.compare(b.getId() != null ? b.getId() : 0L, a.getId() != null ? a.getId() : 0L))
                .limit(20)
                .collect(Collectors.toList());
        model.addAttribute("ventasRecientes", ventasRecientes);

        List<Venta> hoy = ventaService.listarVentasHoy();
        model.addAttribute("totalVentasHoy", hoy != null ? hoy.size() : 0);
        model.addAttribute("montoVentasHoy", ventaService.calcularVentasHoy());
        return "Vendedor/emitir-boletas";
    }

    @PostMapping("/emitir")
    public String emitirBoleta(
            @RequestParam Long ventaId,
            RedirectAttributes redirectAttributes) {

        try {
            if (ventaId == null || ventaId <= 0) {
                redirectAttributes.addFlashAttribute("error", "Venta inválida. Selecciona un ID válido.");
                return "redirect:/vendedor/ventas/emitir";
            }

            Venta venta = ventaService.buscarPorId(ventaId);
            if (venta == null) {
                redirectAttributes.addFlashAttribute("error", "No se encontró la venta con ID: " + ventaId);
                return "redirect:/vendedor/ventas/emitir";
            }

            byte[] pdf = ventaService.generarBoletaPDFReal(ventaId);

            boolean tieneEmail = venta.getCliente() != null
                    && venta.getCliente().getEmail() != null
                    && !venta.getCliente().getEmail().isBlank();
            boolean correoEnviado = notificacionService.enviarVentaConComprobante(venta, pdf);

            if (!tieneEmail) {
                redirectAttributes.addFlashAttribute("advertencia", "Comprobante N° " + venta.getId() + " generado con éxito. El cliente no tiene correo registrado, pero puedes descargarlo o imprimirlo aquí.");
                redirectAttributes.addFlashAttribute("comprobanteGeneradoId", venta.getId());
            } else if (correoEnviado) {
                redirectAttributes.addFlashAttribute("success",
                        "Comprobante N° " + venta.getId() + " generado y enviado exitosamente al correo: " + venta.getCliente().getEmail());
                redirectAttributes.addFlashAttribute("comprobanteGeneradoId", venta.getId());
            } else {
                redirectAttributes.addFlashAttribute("advertencia",
                        "El comprobante N° " + venta.getId() + " se generó correctamente en el sistema. El servicio de correo no pudo enviar el email (" + venta.getCliente().getEmail() + "). Puedes descargarlo o imprimirlo de inmediato aquí abajo.");
                redirectAttributes.addFlashAttribute("comprobanteGeneradoId", venta.getId());
            }
            return "redirect:/vendedor/ventas/emitir";
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error",
                    Objects.requireNonNullElse(e.getMessage(), "Error al emitir la boleta."));
            return "redirect:/vendedor/ventas/emitir";
        }
    }
    
    @GetMapping("/ver/{id}")
    public String verVenta(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        Venta venta = ventaService.buscarPorId(id);
        if (venta == null) {
            redirectAttributes.addFlashAttribute("error", "No se encontró la venta con ID: " + id);
            return "redirect:/vendedor/ventas/historial";
        }
        model.addAttribute("venta", venta);
        return "Vendedor/venta-ver";
    }

    @GetMapping("/{id}/boleta.pdf")
    @ResponseBody
    public ResponseEntity<ByteArrayResource> descargarBoletaPdf(@PathVariable Long id) {
        Venta venta = ventaService.buscarPorId(id);
        if (venta == null) {
            return ResponseEntity.notFound().build();
        }

        byte[] pdf = ventaService.generarBoletaPDFReal(id);

        String filename = "Comprobante_PetClinic_" + id + ".pdf";

        ByteArrayResource resource = new ByteArrayResource(pdf);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("attachment", filename);

        return ResponseEntity.ok().headers(headers).contentLength(pdf.length).body(resource);
    }

    private String getNombreUsuario() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "Vendedor";
    }

    private List<Long> parseLongList(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .toList();
    }

    private List<Integer> parseIntList(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Integer::valueOf)
                .toList();
    }

    @GetMapping("/historial")
    public String historialVentas(
            @RequestParam(required = false, defaultValue = "") String q,
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "10") int size,
            Model model) {

        LocalDateTime inicio = (fechaInicio != null && !fechaInicio.isBlank())
                ? LocalDate.parse(fechaInicio).atStartOfDay() : null;
        LocalDateTime fin = (fechaFin != null && !fechaFin.isBlank())
                ? LocalDate.parse(fechaFin).atTime(23, 59, 59) : null;

        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.max(size, 1));
        Page<Venta> ventas = ventaService.buscarHistorial(q, inicio, fin, pageable);

        model.addAttribute("ventas", ventas.getContent());
        model.addAttribute("page", ventas);
        model.addAttribute("size", size);
        model.addAttribute("q", q);
        model.addAttribute("fechaInicio", fechaInicio);
        model.addAttribute("fechaFin", fechaFin);
        model.addAttribute("pageInfoText", ventas.getTotalElements() == 0 ? "Sin resultados" :
                String.format("Mostrando %d - %d de %d",
                        ventas.getNumber() * ventas.getSize() + 1,
                        Math.min((ventas.getNumber() + 1) * ventas.getSize(), ventas.getTotalElements()),
                        ventas.getTotalElements()));

        return "Vendedor/historial";
    }
}