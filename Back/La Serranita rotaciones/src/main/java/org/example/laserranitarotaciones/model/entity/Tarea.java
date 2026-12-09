package org.example.laserranitarotaciones.model.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Algo que se hace sin horario, con cierta cantidad de gente: antes de abrir (pasar la sopladora), apenas abre si es
 * pesada (la hacen los de Comodín) o al cerrar. grupo: para ordenarlas (Limpieza, Chequeo); prioridad 1 a 3 (1 la
 * más importante: si no alcanza la gente, quedan sin hacer las de menos).
 */
@Entity
@Table(name = "tareas")
@Getter
@Setter
public class Tarea {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    private String nombre;

    /** Ya no se usa: siempre 1. Cuántos la hacen se calcula al repartir (TareaService.cantidad). */
    @Column(nullable = false)
    private int cantidad;

    /** Si es true (lo de siempre), sólo la hacen los que la tienen marcada en su ficha; false: la hace cualquiera. */
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean requiereSaber = true;

    // Como texto (no enum de la base) para poder agregar valores sin migrar. null: APERTURA (tareas de antes).
    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(10)")
    private MomentoTarea momento = MomentoTarea.APERTURA;

    /** La categoría: Entrada, Medio, Fondo (zonas), Sopladora o Plancha (pesadas). null: sin categoría. */
    @Column(length = 40)
    private String grupo;

    /**
     * Los pasos de la tarea, en orden ("Destapar el cajón de alfombras", "Armar conos (7)"). Si la hacen dos o más, se
     * los reparten.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "tareas_subtareas", joinColumns = @JoinColumn(name = "id_tarea"))
    @OrderColumn(name = "orden")
    @Column(name = "subtarea", nullable = false, length = 400)
    private List<String> subtareas = new ArrayList<>();

    /**
     * El puesto al que está atada (Cajero, Baños): no se reparte, la hace el que esté en ese puesto al abrir (o al
     * cerrar, si es de cierre). null: se reparte entre todos.
     */
    @Column(length = 100)
    private String puesto;

    /** 1 a 3; null: 2. */
    private Integer prioridad = 2;
}
