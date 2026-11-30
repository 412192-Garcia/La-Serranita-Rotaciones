package org.example.laserranitarotaciones.model.dto;

import java.time.LocalDate;

/** Una tarea que hizo un empleado un día (para su historial). nombre: null si la tarea ya no existe. */
public record TareaHistorialDto(LocalDate fecha, Long tareaId, String nombre) {
}
