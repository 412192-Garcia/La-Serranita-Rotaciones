package org.example.laserranitarotaciones.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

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

    @Column(nullable = false)
    private int cantidad;

    /** Si es true, sólo la hacen los que la tienen marcada en su ficha. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean requiereSaber;

    // Como texto (no enum de la base) para poder agregar valores sin migrar. null: APERTURA (tareas de antes).
    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(10)")
    private MomentoTarea momento = MomentoTarea.APERTURA;

    @Column(length = 40)
    private String grupo;

    /** 1 a 3; null: 2. */
    private Integer prioridad = 2;
}
