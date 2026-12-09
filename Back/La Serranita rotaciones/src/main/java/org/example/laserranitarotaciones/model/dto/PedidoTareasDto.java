package org.example.laserranitarotaciones.model.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * comodinIds: los que están en Comodín apenas abre (hacen las tareas pesadas); puede ser null. alAbrir / alCerrar: quiénes
 * están en cada puesto (por el nombre de la fila: "Cajero 1") en el primer y en el último horario, para las tareas
 * atadas a un puesto; pueden ser null.
 */
public record PedidoTareasDto(LocalDate fecha, List<PresenteTareaDto> presentes, List<Long> comodinIds,
                              Map<String, List<Long>> alAbrir, Map<String, List<Long>> alCerrar) {

    public PedidoTareasDto(LocalDate fecha, List<PresenteTareaDto> presentes, List<Long> comodinIds) {
        this(fecha, presentes, comodinIds, null, null);
    }

    public PedidoTareasDto(LocalDate fecha, List<PresenteTareaDto> presentes) {
        this(fecha, presentes, null);
    }
}
