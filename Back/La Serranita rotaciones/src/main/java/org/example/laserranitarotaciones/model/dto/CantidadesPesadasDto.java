package org.example.laserranitarotaciones.model.dto;

import java.util.List;

/**
 * Cuántos hacen la Sopladora y la Plancha según cuántos vinieron: tramos "desde N que vinieron, M personas" (de menor a
 * mayor). Con menos de lo que pide el primer tramo, nadie.
 */
public record CantidadesPesadasDto(List<Tramo> sopladora, List<Tramo> plancha) {

    /** Desde esa cantidad de gente que vino, la hacen esas personas (0: ese día no se hace). */
    public record Tramo(Integer desde, Integer personas) {
    }
}
