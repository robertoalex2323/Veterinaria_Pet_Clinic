package com.veterinariapetCcinic.veterinaria_pet_clinic.service;

import com.veterinariapetCcinic.veterinaria_pet_clinic.model.Producto;
import com.veterinariapetCcinic.veterinaria_pet_clinic.repository.ProductoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class ProductoService {

    private final ProductoRepository productoRepository;

    public ProductoService(ProductoRepository productoRepository) {
        this.productoRepository = productoRepository;
    }

    public List<Producto> listarTodos() {
        return productoRepository.findByActivoTrue();
    }


    public Producto buscarPorId(Long id) {
        return productoRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Producto no encontrado"));
    }

    @Transactional
    public void descontarStock(Long productoId, int cantidad) {
        if (cantidad <= 0) {
            throw new RuntimeException("La cantidad debe ser mayor a cero.");
        }
        // UPDATE condicional atómico (ver ProductoRepository.descontarStockSiAlcanza)
        if (productoRepository.descontarStockSiAlcanza(productoId, cantidad) == 0) {
            Integer disponible = productoRepository.stockActual(productoId);
            if (disponible == null) {
                throw new RuntimeException("Producto no encontrado");
            }
            throw new RuntimeException("Stock insuficiente. Disponible: " + disponible);
        }
    }

    @Transactional
    public Producto guardar(Producto producto) {
        return productoRepository.save(producto);
    }
    
    @Transactional
    public void eliminar(Long id) {
        Producto producto = buscarPorId(id);
        producto.setActivo(false);
        productoRepository.save(producto);
    }
}
