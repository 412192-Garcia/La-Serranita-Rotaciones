package org.example.laserranitarotaciones.model.dto;

import org.example.laserranitarotaciones.model.entity.MomentoTarea;

import java.util.List;

/** aviso: lo que no se pudo cumplir (falta gente, nadie sabe hacerla); null si salió bien. */
public record TareaAsignadaDto(Long tareaId, String nombre, int cantidad, List<Long> empleadoIds, String aviso,
                               MomentoTarea momento, String grupo, int prioridad, List<String> subtareas,
                               String puesto) {

    public TareaAsignadaDto(Long tareaId, String nombre, int cantidad, List<Long> empleadoIds, String aviso,
                            MomentoTarea momento, String grupo, int prioridad, List<String> subtareas) {
        this(tareaId, nombre, cantidad, empleadoIds, aviso, momento, grupo, prioridad, subtareas, null);
    }

    public TareaAsignadaDto(Long tareaId, String nombre, int cantidad, List<Long> empleadoIds, String aviso,
                            MomentoTarea momento, String grupo, int prioridad) {
        this(tareaId, nombre, cantidad, empleadoIds, aviso, momento, grupo, prioridad, List.of(), null);
    }

    public TareaAsignadaDto(Long tareaId, String nombre, int cantidad, List<Long> empleadoIds, String aviso) {
        this(tareaId, nombre, cantidad, empleadoIds, aviso, MomentoTarea.APERTURA, null, 2, List.of(), null);
    }
}
