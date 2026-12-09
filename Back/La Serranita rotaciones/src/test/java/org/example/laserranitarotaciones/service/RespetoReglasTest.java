package org.example.laserranitarotaciones.service;

import org.example.laserranitarotaciones.model.PlanRotacion;
import org.example.laserranitarotaciones.model.dto.PuestoDto;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RespetoReglasTest {

    private static final Map<String, Integer> PESOS = Map.of("cajero", 1000, "entrada", 300, "pecera", 30, "tirolesa", 1000);

    private static AsignadorService.Presente q(long id, Set<String> principales, String... sabe) {
        return new AsignadorService.Presente(id, "E" + id, Set.of(sabe), Set.of(sabe), principales);
    }

    private static AsignadorService.Presente q(long id, String... sabe) {
        return q(id, Set.of(), sabe);
    }

    private static PuestoDto fila(String nombre, String... celdas) {
        return new PuestoDto(nombre, null, false, List.of(celdas));
    }

    private static RespetoReglas.Regla regla(List<PuestoDto> pedido, List<List<String>> lugares, Map<String, Integer> fijos) {
        return new RespetoReglas.Regla(pedido, lugares, fijos, Map.of(), Map.of(), List.of(), Set.of());
    }

    private static List<String> celdas(List<PuestoDto> puestos, String nombre) {
        return puestos.stream().filter(p -> p.nombre().equals(nombre)).findFirst().orElseThrow().celdas();
    }

    @Test
    void cubreLoDeLaReglaConElDeComodinAunqueHayaQueMoverAOtro() {
        // Entrada quedó cerrada: el de Comodín sólo sabe Pecera, así que va ahí y el de Pecera pasa a Entrada.
        List<PuestoDto> pedido = List.of(fila("Entrada", "1"), fila("Pecera", "2"));
        List<PuestoDto> roto = List.of(fila("Entrada", "Cerrado"), fila("Pecera", "1"), fila(Nombres.LIBRE, "2"));
        var r = RespetoReglas.aplicar(roto, regla(pedido, List.of(List.of("Entrada"), List.of("Pecera")), Map.of()),
                Map.of(1, q(1, "entrada", "pecera"), 2, q(2, "pecera")), PESOS);
        assertThat(celdas(r, "Entrada")).containsExactly("1");
        assertThat(celdas(r, "Pecera")).containsExactly("2");
        assertThat(celdas(r, Nombres.LIBRE)).containsExactly("");
    }

    @Test
    void antesQueDosEnElCajeroUnoEnLaCasa() {
        List<PuestoDto> pedido = List.of(fila("Cajero", "1-2"), fila("Casa", "3"), fila("Descanso", "3"));
        List<PuestoDto> roto = List.of(fila("Cajero", "1-2"), fila("Casa", ""), fila("Descanso", "3"));
        var sabe = Map.of(1, q(1, Set.of("cajero"), "cajero", "casa"), 2, q(2, Set.of("cajero"), "cajero", "casa"), 3, q(3, "casa"));
        var r = RespetoReglas.aplicar(roto, regla(pedido, List.of(), Map.of()), sabe, Map.of("cajero", 1000, "casa", 1000));
        assertThat(PlanRotacion.empleados(celdas(r, "Cajero").get(0))).hasSize(1);
        assertThat(PlanRotacion.empleados(celdas(r, "Casa").get(0))).hasSize(1);
    }

    @Test
    void elAlmuerzoSeCorreSiALas12FaltaYALas13Sobra() {
        // El 2 come a las 12 (y Entrada queda vacía) pero a las 13 está en Comodín: come a las 13.
        List<PuestoDto> pedido = List.of(fila("Entrada", "2", "1"), fila("Pecera", "1", "3"));
        List<PuestoDto> roto = List.of(fila("Entrada", "", "1"), fila("Pecera", "1", "3"), fila(Nombres.LIBRE, "", "2"),
                fila("Descanso", "2-3", ""));
        var sabe = Map.of(1, q(1, "pecera", "entrada"), 2, q(2, "entrada"), 3, q(3, "pecera"));
        var r = RespetoReglas.conAlmuerzos(roto, regla(pedido, List.of(), Map.of()), sabe, PESOS,
                new RespetoReglas.Almuerzo(List.of(0, 1), (n, k) -> true));
        assertThat(celdas(r, "Entrada")).noneMatch(String::isEmpty);
        assertThat(celdas(r, "Pecera")).noneMatch(String::isEmpty).noneMatch(PlanRotacion::esCerrado);
        // Todos almuerzan una vez y nadie está en dos lados.
        for (int n = 1; n <= 3; n++) {
            int comidas = 0;
            for (int k = 0; k < 2; k++) {
                int kk = k, nn = n;
                assertThat(r.stream().filter(p -> PlanRotacion.empleados(p.celdas().get(kk)).contains(nn)).count()).isEqualTo(1);
                if (PlanRotacion.empleados(celdas(r, "Descanso").get(k)).contains(n)) comidas++;
            }
            assertThat(comidas).isEqualTo(n == 1 ? 0 : 1);
        }
    }

    @Test
    void elAlmuerzoNoSeCorreAUnHorarioBloqueado() {
        List<PuestoDto> pedido = List.of(fila("Entrada", "1", "1"));
        List<PuestoDto> roto = List.of(fila("Entrada", "", "1"), fila(Nombres.LIBRE, "", "2"), fila("Descanso", "1-2", ""));
        var sabe = Map.of(1, q(1, "entrada"), 2, q(2, "entrada"));
        var r = RespetoReglas.conAlmuerzos(roto, regla(pedido, List.of(), Map.of()), sabe, PESOS,
                new RespetoReglas.Almuerzo(List.of(0, 1), (n, k) -> k != 1));
        assertThat(celdas(r, "Descanso")).containsExactly("1-2", "");
    }

    @Test
    void elQueEstaEnLosQueVanJuntosSumaElQueQuedoSinNadie() {
        List<PuestoDto> pedido = List.of(fila("Travesía", "1"), fila("Búsqueda", "1"), fila("Laberinto", "2"));
        List<PuestoDto> roto = List.of(fila("Travesía", "1"), fila("Búsqueda", "1"), fila("Laberinto", ""));
        var conJuntos = new RespetoReglas.Regla(pedido, List.of(), Map.of(), Map.of(), Map.of(),
                List.of(Set.of("travesia", "busqueda", "laberinto")), Set.of());
        var r = RespetoReglas.aplicar(roto, conJuntos, Map.of(1, q(1, "travesia", "busqueda", "laberinto")), PESOS);
        assertThat(celdas(r, "Laberinto")).containsExactly("1");
        assertThat(celdas(r, "Travesía")).containsExactly("1");
    }

    private static List<PuestoDto> mitades(List<List<String>> lugares, AsignadorService.Presente segundo) {
        List<PuestoDto> puestos = List.of(fila("Travesía", "2"), fila("Búsqueda", "1"), fila("Laberinto", "1"));
        var regla = new RespetoReglas.Regla(puestos, lugares, Map.of(), Map.of(), Map.of(),
                List.of(Set.of("travesia", "busqueda"), Set.of("laberinto", "busqueda")), Set.of());
        return RespetoReglas.mitades(puestos, regla, Map.of(1, q(1, "busqueda", "laberinto"), 2, segundo));
    }

    @Test
    void conDosParaTresPuestosElDelMedioVaMitadYMitad() {
        var r = mitades(List.of(), q(2, "travesia", "busqueda"));
        assertThat(celdas(r, "Travesía")).containsExactly("2");
        assertThat(celdas(r, "Búsqueda")).containsExactly("1-2");
        assertThat(celdas(r, "Laberinto")).containsExactly("1");
    }

    @Test
    void noVaMitadYMitadSiElOtroNoLoSabeOLaReglaDiceOtraCosa() {
        assertThat(celdas(mitades(List.of(), q(2, "travesia")), "Búsqueda")).containsExactly("1");
        assertThat(celdas(mitades(List.of(List.of("Laberinto", "Búsqueda"), List.of("Travesía")), q(2, "travesia", "busqueda")), "Búsqueda"))
                .containsExactly("1");
    }

    @Test
    void laSopladoraRotaYElQueLeTocaQuedaEnComodinAlAbrir() {
        // Lautaro (1) está en Comodín hasta que abre la Tirolesa y ya hizo la Sopladora; Nancy (2) no, y Rodrigo (3) es
        // el cajero (fijo: no se mueve aunque tampoco la hizo).
        List<PuestoDto> puestos = List.of(fila("Cajero", "3", "3", "3"), fila("Minigolf", "2", "", "1"), fila("Canilla", "", "2", "2"),
                fila("Tirolesa", "", "", "1"), fila(Nombres.LIBRE, "1", "1", ""));
        var regla = new RespetoReglas.Regla(puestos, List.of(), Map.of("cajero", 1), Map.of(), Map.of(), List.of(), Set.of());
        Map<Long, Integer> costo = Map.of(1L, 101, 2L, 0, 3L, 0);
        var gente = Map.of(1, q(1, "minigolf", "canilla", "tirolesa"), 2, q(2, "minigolf", "canilla"), 3, q(3, "cajero"));
        var r = RespetoReglas.sopladoraEnComodin(puestos, 1, costo, regla, gente);
        assertThat(celdas(r, Nombres.LIBRE)).containsExactly("2", "2", "");
        assertThat(celdas(r, "Minigolf")).containsExactly("1", "", "1");
        assertThat(celdas(r, "Canilla")).containsExactly("", "1", "2");
        assertThat(celdas(r, "Cajero")).containsExactly("3", "3", "3");

        // Si Lautaro no sabe lo de Nancy, queda como estaba.
        var noSabe = Map.of(1, q(1, "tirolesa"), 2, q(2, "minigolf", "canilla"), 3, q(3, "cajero"));
        assertThat(RespetoReglas.sopladoraEnComodin(puestos, 1, costo, regla, noSabe)).isEqualTo(puestos);
        // Si nadie la hizo, quedan los que ya estaban en Comodín.
        assertThat(RespetoReglas.sopladoraEnComodin(puestos, 1, Map.of(1L, 0, 2L, 0, 3L, 0), regla, gente)).isEqualTo(puestos);
    }

    @Test
    void elFijoLoHaceSiempreLaMisma() {
        // Evelyn (1) está casi todo el día en Baños; a las 11 lo hace Nancy (2) y Evelyn está en Comodín.
        List<PuestoDto> puestos = List.of(fila("Baños", "2", "1", "1"), fila("Minigolf", "3", "2", "2"), fila(Nombres.LIBRE, "1", "", ""));
        var regla = new RespetoReglas.Regla(puestos, List.of(), Map.of("banos", 1), Map.of(), Map.of(), List.of(), Set.of());
        var r = RespetoReglas.fijosEstables(puestos, regla, Map.of(1, q(1, Set.of("banos"), "banos"), 2, q(2, Set.of("banos"), "banos", "minigolf"),
                3, q(3, "minigolf")));
        assertThat(celdas(r, "Baños")).containsExactly("1", "1", "1");
        assertThat(celdas(r, Nombres.LIBRE).get(0)).isEqualTo("2");
    }

    @Test
    void elQueAlmuerzaEnUnHorarioBloqueadoPasaAOtro() {
        List<PuestoDto> pedido = List.of(fila("Baños", "1", "1"));
        List<PuestoDto> roto = List.of(fila("Baños", "", "1"), fila(Nombres.LIBRE, "2", ""), fila("Descanso", "1", "2"));
        var r = RespetoReglas.conAlmuerzos(roto, regla(pedido, List.of(), Map.of()), Map.of(1, q(1, "banos"), 2, q(2, "banos")), PESOS,
                new RespetoReglas.Almuerzo(List.of(0, 1), (n, k) -> !(n == 1 && k == 0)));
        assertThat(PlanRotacion.empleados(celdas(r, "Descanso").get(0))).doesNotContain(1);
        assertThat(PlanRotacion.empleados(celdas(r, "Descanso").get(1))).contains(1);
    }

    @Test
    void siNoAlcanzaCierraLoMenosImportante() {
        List<PuestoDto> pedido = List.of(fila("Entrada", "1"), fila("Pecera", "2"));
        List<PuestoDto> roto = List.of(fila("Entrada", "2"), fila("Pecera", "1"));
        var r = RespetoReglas.aplicar(roto, regla(pedido, List.of(), Map.of()),
                Map.of(1, q(1, "entrada", "pecera"), 2, q(2, "banos")), PESOS);
        assertThat(celdas(r, "Entrada")).containsExactly("1");
        assertThat(celdas(r, "Pecera")).containsExactly(PlanRotacion.CERRADO);
        assertThat(celdas(r, Nombres.LIBRE)).containsExactly("2");
    }

    @Test
    void siLaReglaSeCumpleNoTocaNada() {
        List<PuestoDto> pedido = List.of(fila("Entrada", "1"), fila("Pecera", "2"));
        List<PuestoDto> bien = List.of(fila("Entrada", "2"), fila("Pecera", "1"));
        var sabe = Map.of(1, q(1, "entrada", "pecera"), 2, q(2, "entrada", "pecera"));
        assertThat(RespetoReglas.aplicar(bien, regla(pedido, List.of(), Map.of()), sabe, PESOS)).isSameAs(bien);
    }

    @Test
    void nadieDesapareceAunqueNoHayaFilaDeComodin() {
        List<PuestoDto> pedido = List.of(fila("Pecera", "1"), fila("Descanso", ""));
        var r = RespetoReglas.aplicar(List.of(fila("Pecera", "Cerrado"), fila("Descanso", "")), regla(pedido, List.of(), Map.of()),
                Map.of(1, q(1, "banos")), PESOS);
        assertThat(celdas(r, Nombres.LIBRE)).containsExactly("1");
    }

    @Test
    void elQueSabeAlgunosDeLosQueVanJuntosHaceSoloEsos() {
        List<PuestoDto> pedido = List.of(fila("Travesía", "1"), fila("Búsqueda", "1"), fila("Laberinto", "1"));
        var r = RespetoReglas.aplicar(pedido, regla(pedido, List.of(List.of("Travesía", "Búsqueda", "Laberinto")), Map.of()),
                Map.of(1, q(1, "travesia", "busqueda")), PESOS);
        assertThat(celdas(r, "Travesía")).containsExactly("1");
        assertThat(celdas(r, "Búsqueda")).containsExactly("1");
        assertThat(celdas(r, "Laberinto")).containsExactly("");
    }

    @Test
    void elEquipoDeLaTirolesaNoRotaNiSeAgranda() {
        List<PuestoDto> pedido = List.of(fila("Tirolesa", "Cerrado", "1", "1"), fila("Entrada", "2", "2", "2"));
        List<PuestoDto> roto = List.of(fila("Tirolesa", "Cerrado", "1-2", "2"), fila("Entrada", "2", "", "1"));
        var r = RespetoReglas.equipoFijo(roto, pedido, new RespetoReglas.Equipo("tirolesa", 1, Set.of()),
                Map.of(1, q(1, Set.of("tirolesa"), "tirolesa", "entrada"), 2, q(2, "tirolesa", "entrada")), PESOS);
        assertThat(celdas(r, "Tirolesa")).containsExactly("Cerrado", "1", "1");
        assertThat(celdas(r, "Entrada").get(2)).isEmpty();
    }
}
