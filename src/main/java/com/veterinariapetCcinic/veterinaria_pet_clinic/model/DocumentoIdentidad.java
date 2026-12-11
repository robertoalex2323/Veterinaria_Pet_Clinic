package com.veterinariapetCcinic.veterinaria_pet_clinic.model;

import java.util.Locale;

/**
 * Reglas del documento de identidad de una persona (cliente / adquiriente de una boleta).
 * <ul>
 *   <li>DNI: 8 dígitos.</li>
 *   <li>CE (carné de extranjería): 9 a 12 caracteres alfanuméricos.</li>
 * </ul>
 * Las comparten el registro de clientes, los cobros de recepción y las ventas.
 */
public final class DocumentoIdentidad {

    public static final String DNI = "DNI";
    public static final String CE = "CE";

    private DocumentoIdentidad() {
    }

    /** Tipo normalizado: "CE" si así se indica; en cualquier otro caso "DNI". */
    public static String normalizarTipo(String tipo) {
        return tipo != null && CE.equals(tipo.trim().toUpperCase(Locale.ROOT)) ? CE : DNI;
    }

    /** Número sin espacios ni guiones y en mayúsculas; null si queda vacío. */
    public static String normalizarNumero(String numero) {
        if (numero == null) {
            return null;
        }
        String limpio = numero.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        return limpio.isEmpty() ? null : limpio;
    }

    /** Devuelve el mensaje de error o null si el número es válido para el tipo indicado. */
    public static String validar(String tipo, String numero) {
        if (numero == null || numero.isBlank()) {
            return "Ingrese el número de documento (DNI o carné de extranjería).";
        }
        if (CE.equals(tipo)) {
            return numero.matches("[A-Z0-9]{9,12}")
                    ? null
                    : "El carné de extranjería debe tener entre 9 y 12 caracteres (letras o números).";
        }
        return numero.matches("\\d{8}") ? null : "El DNI debe tener exactamente 8 dígitos.";
    }

    public static String etiqueta(String tipo) {
        return CE.equals(tipo) ? "Carné de extranjería" : "DNI";
    }
}
