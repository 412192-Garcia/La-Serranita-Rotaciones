package org.example.laserranitarotaciones.model.dto;

/**
 * permitirRefuerzos: si se piden refuerzos para lo que nadie puede cubrir. subtareasSiempre: si las tarjetas muestran
 * las subtareas aunque la tarea la haga uno solo (null al guardar: queda como estaba).
 */
public record AjustesDto(boolean permitirRefuerzos, Boolean subtareasSiempre) {

    public AjustesDto(boolean permitirRefuerzos) {
        this(permitirRefuerzos, null);
    }
}
