package org.example.laserranitarotaciones.service;

import org.example.laserranitarotaciones.model.PlanRotacion;
import org.example.laserranitarotaciones.model.dto.PuestoDto;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OrdenRotacionTest {

    private static final List<List<String>> RUEDA = List.of(List.of("Entrada"), List.of("Canilla"), List.of("Tobogán"));
    private static final String[] TODO = {"entrada", "canilla", "tobogan"};

    private static AsignadorService.Presente q(long id, Set<String> principales, String... sabe) {
        return new AsignadorService.Presente(id, "E" + id, Set.of(sabe), Set.of(sabe), principales);
    }

    private static PuestoDto fila(String nombre, String... celdas) {
        return new PuestoDto(nombre, null, false, List.of(celdas));
    }

    private static int donde(List<PuestoDto> puestos, int n, int k) {
        for (int f = 0; f < puestos.size(); f++) if (PlanRotacion.empleados(puestos.get(f).celdas().get(k)).contains(n)) return f;
        return -1;
    }

    @Test
    void cadaUnoPasaAlSiguienteSinRepetir() {
        // Desordenado: el 1 se queda en Entrada y los otros van y vuelven.
        List<PuestoDto> puestos = List.of(fila("Entrada", "1", "1", "1"), fila("Canilla", "2", "3", "2"), fila("Tobogán", "3", "2", "3"));
        var r = OrdenRotacion.aplicar(puestos, RUEDA, Map.of(1, q(1, Set.of(), TODO), 2, q(2, Set.of(), TODO), 3, q(3, Set.of(), TODO)), Set.of());
        for (int n = 1; n <= 3; n++) {
            for (int k = 1; k < 3; k++) assertThat(donde(r, n, k)).isEqualTo((donde(r, n, k - 1) + 1) % 3);
        }
    }

    @Test
    void nadieVaAUnPuestoQueNoPuedeNiCambiaLaCobertura() {
        List<PuestoDto> puestos = List.of(fila("Entrada", "1", "1"), fila("Canilla", "2", "2"), fila("Tobogán", "Cerrado", "Cerrado"));
        var r = OrdenRotacion.aplicar(puestos, RUEDA, Map.of(1, q(1, Set.of(), "entrada"), 2, q(2, Set.of(), TODO)), Set.of());
        assertThat(r.get(0).celdas()).containsExactly("1", "1");
        assertThat(r.get(1).celdas()).containsExactly("2", "2");
        assertThat(r.get(2).celdas()).containsExactly("Cerrado", "Cerrado");
    }

    @Test
    void laEstrellaYLosQuietosSeQuedan() {
        List<PuestoDto> puestos = List.of(fila("Entrada", "1", "1"), fila("Canilla", "2", "2"), fila("Tobogán", "3", "3"));
        var gente = Map.of(1, q(1, Set.of("entrada"), TODO), 2, q(2, Set.of(), TODO), 3, q(3, Set.of(), TODO));
        var r = OrdenRotacion.aplicar(puestos, RUEDA, gente, Set.of());
        assertThat(r.get(0).celdas()).containsExactly("1", "1");
        assertThat(donde(r, 2, 0)).isNotEqualTo(donde(r, 2, 1));
        assertThat(OrdenRotacion.aplicar(puestos, RUEDA, gente, Set.of("tobogan", "canilla"))).isSameAs(puestos);
    }

    @Test
    void elAlmuerzoNoSeMueve() {
        List<PuestoDto> puestos = List.of(fila("Entrada", "1", "2", "1"), fila("Canilla", "2", "Cerrado", "2"),
                fila("Descanso", "", "1", ""));
        var r = OrdenRotacion.aplicar(puestos, RUEDA, Map.of(1, q(1, Set.of(), TODO), 2, q(2, Set.of(), TODO)), Set.of());
        assertThat(r.get(2).celdas()).containsExactly("", "1", "");
        for (int k = 0; k < 3; k++) for (int n = 1; n <= 2; n++) assertThat(donde(r, n, k)).isNotNegative();
    }
}
