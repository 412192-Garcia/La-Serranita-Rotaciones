package org.example.laserranitarotaciones.model.dto;

import java.util.List;

/**
 * Cómo es el almuerzo: si la cantina abre (si no, los que no trajeron comida comen en el último turno) y qué puestos
 * no pueden almorzar en ciertos horarios (Baños y Cajero, de 12 a 13: comen más tarde y mientras tanto siguen en su
 * puesto). Lo de siempre se guarda en Configuración; al generar el día se puede cambiar.
 */
public record AlmuerzoDto(Boolean cantinaAbierta, List<Bloqueo> bloqueos) {

    /** De desde a hasta ("12:00" a "13:00", hasta no incluido) esos puestos no almuerzan. */
    public record Bloqueo(List<String> puestos, String desde, String hasta) {
    }

    public boolean cantina() {
        return cantinaAbierta == null || cantinaAbierta;
    }

    public List<Bloqueo> bloqueosOVacio() {
        return bloqueos == null ? List.of() : bloqueos;
    }
}
