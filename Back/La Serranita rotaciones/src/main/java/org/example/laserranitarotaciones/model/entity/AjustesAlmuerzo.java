package org.example.laserranitarotaciones.model.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** El almuerzo de siempre (una sola fila, id 1): en qué turnos abre la cantina y los puestos que no almuerzan en un horario. */
@Entity
@Table(name = "ajustes_almuerzo")
@Getter
@Setter
public class AjustesAlmuerzo {

    public static final long ID = 1L;

    @Id
    private Long id = ID;

    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean cantinaAbierta = true;

    /** "Baños+Cajero|12:00|13:00": esos puestos no almuerzan de 12 a 13. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "ajustes_almuerzo_bloqueos", joinColumns = @JoinColumn(name = "id_ajustes"))
    @OrderColumn(name = "orden")
    @Column(name = "bloqueo", nullable = false, length = 300)
    private List<String> bloqueos = new ArrayList<>();

    /** "12:00", "13:30": en qué medias horas se almuerza. Vacío: la franja de siempre. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "ajustes_almuerzo_turnos", joinColumns = @JoinColumn(name = "id_ajustes"))
    @OrderColumn(name = "orden")
    @Column(name = "turno", nullable = false, length = 5)
    private List<String> turnos = new ArrayList<>();

    /** "12:00": en qué turnos está cerrada la cantina. Vacío: manda cantinaAbierta (abierta o cerrada en todos). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "ajustes_almuerzo_cantina_cerrada", joinColumns = @JoinColumn(name = "id_ajustes"))
    @OrderColumn(name = "orden")
    @Column(name = "turno", nullable = false, length = 5)
    private List<String> cantinaCerrada = new ArrayList<>();
}
