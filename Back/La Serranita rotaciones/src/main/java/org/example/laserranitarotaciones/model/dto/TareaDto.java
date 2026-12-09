package org.example.laserranitarotaciones.model.dto;

import org.example.laserranitarotaciones.model.entity.MomentoTarea;

import java.util.List;

/**
 * momento: cuándo (null = APERTURA). grupo: la categoría (puede ser null). prioridad: 1 a 3 (null = 2). subtareas: los
 * pasos, en orden (puede ser null). puesto: si está atada a un puesto, lo hace el que esté ahí (null: se reparte).
 */
public record TareaDto(Long id, String nombre, int cantidad, Boolean requiereSaber, MomentoTarea momento, String grupo,
                       Integer prioridad, List<String> subtareas, String puesto) {

    public TareaDto(Long id, String nombre, int cantidad, boolean requiereSaber, MomentoTarea momento, String grupo,
                    Integer prioridad, List<String> subtareas) {
        this(id, nombre, cantidad, requiereSaber, momento, grupo, prioridad, subtareas, null);
    }

    public TareaDto(Long id, String nombre, int cantidad, boolean requiereSaber, MomentoTarea momento, String grupo,
                    Integer prioridad) {
        this(id, nombre, cantidad, requiereSaber, momento, grupo, prioridad, List.of(), null);
    }

    public TareaDto(Long id, String nombre, int cantidad, boolean requiereSaber) {
        this(id, nombre, cantidad, requiereSaber, MomentoTarea.APERTURA, null, 2);
    }
}
