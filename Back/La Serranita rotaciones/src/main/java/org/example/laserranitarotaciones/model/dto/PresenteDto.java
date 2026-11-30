package org.example.laserranitarotaciones.model.dto;

import java.util.List;

/**
 * Un empleado que vino hoy. puestosHoy: lo que puede hacer hoy; null = todo lo que sabe. trajoComida: si trajo
 * comida (false: come en la cantina; null: trajo).
 */
public record PresenteDto(Long empleadoId, List<String> puestosHoy, Boolean trajoComida) {

    public PresenteDto(Long empleadoId, List<String> puestosHoy) {
        this(empleadoId, puestosHoy, null);
    }

    public boolean trajo() {
        return trajoComida == null || trajoComida;
    }
}
