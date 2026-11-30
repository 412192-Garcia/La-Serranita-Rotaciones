package org.example.laserranitarotaciones.model.dto;

import org.example.laserranitarotaciones.model.entity.MomentoTarea;

/** momento: cuándo (null = APERTURA). grupo: para ordenar (puede ser null). prioridad: 1 a 3 (null = 2). */
public record TareaDto(Long id, String nombre, int cantidad, boolean requiereSaber, MomentoTarea momento, String grupo,
                       Integer prioridad) {

    public TareaDto(Long id, String nombre, int cantidad, boolean requiereSaber) {
        this(id, nombre, cantidad, requiereSaber, MomentoTarea.APERTURA, null, 2);
    }
}
