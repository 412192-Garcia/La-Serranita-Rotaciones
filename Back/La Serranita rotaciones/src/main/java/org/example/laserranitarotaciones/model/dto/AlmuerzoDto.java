package org.example.laserranitarotaciones.model.dto;

import java.util.List;

/**
 * Cómo es el almuerzo: en qué turnos está cerrada la cantina (los que no trajeron comida almuerzan en uno con la
 * cantina abierta; si está cerrada en todos, en el último) y qué puestos no pueden almorzar en ciertos horarios (Baños
 * y Cajero, de 12 a 13: comen más tarde y mientras tanto siguen en su puesto). turnos: en qué medias horas se almuerza,
 * aunque no sean seguidas (12:00 y 13:30). cantinaCerrada: los turnos con la cantina cerrada ("12:00"); los de antes
 * traen sólo cantinaAbierta (false: cerrada en todos). Lo de siempre se guarda en Configuración; al generar el día se
 * puede cambiar.
 */
public record AlmuerzoDto(Boolean cantinaAbierta, List<Bloqueo> bloqueos, List<String> turnos, List<String> cantinaCerrada) {

    public AlmuerzoDto(Boolean cantinaAbierta, List<Bloqueo> bloqueos) {
        this(cantinaAbierta, bloqueos, null, null);
    }

    public AlmuerzoDto(Boolean cantinaAbierta, List<Bloqueo> bloqueos, List<String> turnos) {
        this(cantinaAbierta, bloqueos, turnos, null);
    }

    /**
     * Esos puestos no almuerzan en esos turnos (Baños y Cajero, de 12 a 13) o, con soloAlmuerzan, almuerzan sólo en
     * esos (más tarde, para cubrir mientras tanto). turnos: las medias horas ("12:00", "12:30"); si no vienen, salen de
     * desde a hasta (hasta no incluido).
     */
    public record Bloqueo(List<String> puestos, String desde, String hasta, Boolean soloAlmuerzan, List<String> turnos) {

        public Bloqueo(List<String> puestos, String desde, String hasta) {
            this(puestos, desde, hasta, false, null);
        }

        public boolean solo() {
            return soloAlmuerzan != null && soloAlmuerzan;
        }

        /** Si en ese horario ("12:30") esos puestos no pueden almorzar. */
        public boolean bloquea(String hora) {
            boolean enTurno = turnos != null && turnos.contains(hora);
            return solo() != enTurno;
        }
    }

    /** Abierta en general: los de antes. Con turnos cerrados elegidos, manda cerradaEn. */
    public boolean cantina() {
        return cantinaAbierta == null || cantinaAbierta;
    }

    /** Si a esa hora ("12:30") la cantina está cerrada. */
    public boolean cerradaEn(String hora) {
        if (cantinaCerrada != null && !cantinaCerrada.isEmpty()) return cantinaCerrada.contains(hora);
        return !cantina();
    }

    /** Los turnos elegidos ("12:00", "13:30"); vacío: los de la franja de siempre (de 12 a 13:30). */
    public List<String> turnosOVacio() {
        return turnos == null ? List.of() : turnos;
    }

    public List<Bloqueo> bloqueosOVacio() {
        return bloqueos == null ? List.of() : bloqueos;
    }
}
