package org.example.laserranitarotaciones.model.dto;

import org.example.laserranitarotaciones.model.entity.MomentoTarea;

import java.util.List;

/** aviso: lo que no se pudo cumplir (falta gente, nadie sabe hacerla); null si salió bien. */
public record TareaAsignadaDto(Long tareaId, String nombre, int cantidad, List<Long> empleadoIds, String aviso,
                               MomentoTarea momento, String grupo, int prioridad) {

    public TareaAsignadaDto(Long tareaId, String nombre, int cantidad, List<Long> empleadoIds, String aviso) {
        this(tareaId, nombre, cantidad, empleadoIds, aviso, MomentoTarea.APERTURA, null, 2);
    }
}
