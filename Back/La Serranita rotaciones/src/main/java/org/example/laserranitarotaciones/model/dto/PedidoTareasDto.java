package org.example.laserranitarotaciones.model.dto;

import java.time.LocalDate;
import java.util.List;

/** comodinIds: los que están en Comodín apenas abre (hacen las tareas pesadas); puede ser null. */
public record PedidoTareasDto(LocalDate fecha, List<PresenteTareaDto> presentes, List<Long> comodinIds) {

    public PedidoTareasDto(LocalDate fecha, List<PresenteTareaDto> presentes) {
        this(fecha, presentes, null);
    }
}
