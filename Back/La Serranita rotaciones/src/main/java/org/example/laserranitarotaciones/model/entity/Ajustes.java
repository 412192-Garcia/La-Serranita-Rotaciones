package org.example.laserranitarotaciones.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Los ajustes generales (una sola fila, id 1). */
@Entity
@Table(name = "ajustes")
@Getter
@Setter
public class Ajustes {

    public static final long ID = 1L;

    @Id
    private Long id = ID;

    /** Si se piden refuerzos para lo que nadie puede cubrir. Apagado: queda cerrado y se avisa. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean permitirRefuerzos;

    /** Si la tarjeta muestra las subtareas aunque la tarea la haga uno solo. Apagado: sólo si la comparten. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean subtareasSiempre;

    /** Cuántos hacen la Sopladora según cuántos vinieron: "1:1,8:2,21:3" (desde:personas). null: lo de siempre. */
    @Column(length = 300)
    private String tramosSopladora;

    /** Lo mismo para la Plancha: "1:0,7:1,9:2,22:3". null: lo de siempre. */
    @Column(length = 300)
    private String tramosPlancha;
}
