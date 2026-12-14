package org.example.laserranitarotaciones.service;

import org.example.laserranitarotaciones.model.dto.EmpleadoDto;
import org.example.laserranitarotaciones.model.dto.PedidoTareasDto;
import org.example.laserranitarotaciones.model.dto.PresenteTareaDto;
import org.example.laserranitarotaciones.model.dto.TareaAsignadaDto;
import org.example.laserranitarotaciones.model.dto.TareaDto;
import org.example.laserranitarotaciones.model.dto.TareaHechaDto;
import org.example.laserranitarotaciones.model.entity.MomentoTarea;
import org.example.laserranitarotaciones.repository.EmpleadoRepository;
import org.example.laserranitarotaciones.repository.TareaHechaRepository;
import org.example.laserranitarotaciones.repository.TareaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class TareaServiceTest {

    private static final LocalDate HOY = LocalDate.of(2026, 11, 12);

    @Autowired
    private TareaService tareas;
    @Autowired
    private EmpleadoService empleados;
    @Autowired
    private TareaRepository tareaRepositorio;
    @Autowired
    private TareaHechaRepository hechaRepositorio;
    @Autowired
    private EmpleadoRepository empleadoRepositorio;
    @Autowired
    private org.example.laserranitarotaciones.repository.PuestoParqueRepository puestoRepositorio;

    private TareaDto sopladora;
    private TareaDto plancha;
    private TareaDto ordenar;
    private EmpleadoDto ana;
    private EmpleadoDto beto;
    private EmpleadoDto carla;
    private EmpleadoDto dani;
    private EmpleadoDto juan;

    @BeforeEach
    void cargar() {
        hechaRepositorio.deleteAll();
        tareaRepositorio.deleteAll();
        empleadoRepositorio.deleteAll();
        sopladora = tareas.crear(new TareaDto(null, "Pasar la sopladora", 2, false));
        plancha = tareas.crear(new TareaDto(null, "Pasar la plancha", 1, true));
        ordenar = tareas.crear(new TareaDto(null, "Ordenar juegos", 1, false));
        ana = empleados.crear(new EmpleadoDto(null, "Ana", List.of(), List.of(), false, null, List.of(plancha.id())));
        beto = empleados.crear(new EmpleadoDto(null, "Beto", List.of(), List.of()));
        carla = empleados.crear(new EmpleadoDto(null, "Carla", List.of(), List.of()));
        dani = empleados.crear(new EmpleadoDto(null, "Dani", List.of(), List.of()));
        juan = empleados.crear(new EmpleadoDto(null, "Juan", List.of(), List.of(), true, beto.id()));
    }

    @Test
    void reparteRespetandoQuienSabeYElQueEstaEnEntrenamientoVaConSuAcompanante() {
        // Una tarea más que gente suelta: Beto (con Juan) también tiene una.
        tareas.crear(new TareaDto(null, "Barrer", 1, false));
        Map<String, TareaAsignadaDto> r = repartir(todos());

        assertThat(r.get("Pasar la plancha").empleadoIds()).containsExactly(ana.id());
        // Juan (en entrenamiento) va siempre con Beto.
        assertThat(r.values()).allMatch(t -> !t.empleadoIds().contains(juan.id()) || t.empleadoIds().contains(beto.id()));
        assertThat(r.values().stream().filter(t -> t.empleadoIds().contains(juan.id()))).isNotEmpty();
        assertThat(r.values()).allMatch(t -> t.aviso() == null);
    }

    @Test
    void noRepiteLaTareaDeAyer() {
        tareas.guardarHechas(HOY.minusDays(1), List.of(new TareaHechaDto(ordenar.id(), List.of(carla.id()))));

        assertThat(repartir(todos()).get("Ordenar juegos").empleadoIds()).containsExactly(dani.id());
    }

    @Test
    void siFaltaGenteOMadieSabeAvisa() {
        Map<String, TareaAsignadaDto> soloBeto = repartir(List.of(new PresenteTareaDto(beto.id(), null)));

        assertThat(soloBeto.get("Pasar la plancha").aviso()).isEqualTo("Nadie de los que vinieron sabe hacerla.");
        assertThat(soloBeto.get("Ordenar juegos").empleadoIds()).containsExactly(beto.id());
    }

    @Test
    void validaYAlBorrarSeOlvida() {
        assertThatThrownBy(() -> tareas.crear(new TareaDto(null, "pasar la Sopladora", 1, false)))
                .isInstanceOf(ValidacionException.class).hasMessageContaining("Ya hay");

        tareas.eliminar(plancha.id());
        assertThat(empleados.buscar(List.of(ana.id())).get(0).tareas()).isEmpty();
    }

    @Test
    void lasPesadasLasHacenLosDeComodinYLasDeCierreSeRepartenAparte() {
        TareaDto carretilla = tareas.crear(new TareaDto(null, "Mover la carretilla", 1, false, MomentoTarea.PESADA, "Fondo", 1));
        TareaDto basura = tareas.crear(new TareaDto(null, "Sacar la basura", 1, false, MomentoTarea.CIERRE, "Entrada", 2));

        Map<String, TareaAsignadaDto> r = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of(dani.id()))).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));

        // La pesada, sólo Dani (está en Comodín al abrir); la de cierre, cualquiera (aunque tenga una de apertura).
        assertThat(r.get("Mover la carretilla").empleadoIds()).containsExactly(dani.id());
        assertThat(r.get("Mover la carretilla").momento()).isEqualTo(MomentoTarea.PESADA);
        assertThat(r.get("Sacar la basura").empleadoIds()).hasSize(1);
        assertThat(r.get("Sacar la basura").grupo()).isEqualTo("Entrada");
        // Sin nadie en Comodín, la pesada queda sin hacer y se avisa.
        Map<String, TareaAsignadaDto> sin = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of())).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
        assertThat(sin.get("Mover la carretilla").empleadoIds()).isEmpty();
        assertThat(sin.get("Mover la carretilla").aviso()).isEqualTo("Nadie queda en Comodín al abrir.");
        assertThat(carretilla.id()).isNotNull();
        assertThat(basura.prioridad()).isEqualTo(2);
    }

    @Test
    void sopladoraYPlanchaSonPesadasYLasCategoriasSonFijas() {
        // La Sopladora es siempre de los de Comodín al abrir; la Plancha, siempre antes de abrir.
        TareaDto s = tareas.crear(new TareaDto(null, "Soplar senderos", 1, false, MomentoTarea.APERTURA, "sopladora", 2));
        assertThat(s.grupo()).isEqualTo("Sopladora");
        assertThat(s.momento()).isEqualTo(MomentoTarea.PESADA);
        TareaDto p = tareas.crear(new TareaDto(null, "Planchar canchas", 1, false, MomentoTarea.PESADA, "Plancha", 2));
        assertThat(p.momento()).isEqualTo(MomentoTarea.APERTURA);
        // Si no dice nada, pide saber; sólo si dice que no, la hace cualquiera.
        assertThat(tareas.crear(new TareaDto(null, "Sin aclarar", 1, null, MomentoTarea.APERTURA, "Medio", 2, List.of(), null)).requiereSaber()).isTrue();
        assertThat(tareas.crear(new TareaDto(null, "Cualquiera", 1, false, MomentoTarea.APERTURA, "Medio", 2)).requiereSaber()).isFalse();
        TareaDto m = tareas.crear(new TareaDto(null, "Revisar minigolf", 1, false, MomentoTarea.CIERRE, "Medio", 2));
        assertThat(m.momento()).isEqualTo(MomentoTarea.CIERRE);
        assertThatThrownBy(() -> tareas.crear(new TareaDto(null, "Otra", 1, false, MomentoTarea.APERTURA, "Limpieza", 2)))
                .isInstanceOf(ValidacionException.class);

        Map<String, TareaAsignadaDto> r = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of(dani.id()))).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
        assertThat(r.get("Soplar senderos").empleadoIds()).containsExactly(dani.id());
    }

    @Test
    void cuantosHacenSopladoraYPlanchaSeConfigura() {
        var Tramo = (java.util.function.BiFunction<Integer, Integer, org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto.Tramo>)
                org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto.Tramo::new;
        try {
            // Plancha: 2 desde que vienen 3 (en desorden, se ordena). La Sopladora no viene: queda como estaba.
            var guardado = tareas.guardarCantidades(new org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto(
                    null, List.of(Tramo.apply(3, 2), Tramo.apply(1, 0))));
            assertThat(guardado.plancha()).containsExactly(Tramo.apply(1, 0), Tramo.apply(3, 2));
            assertThat(guardado.sopladora()).isEqualTo(TareaService.SOPLADORA_DE_SIEMPRE);

            // Vinieron 5: con lo de siempre la Plancha no se hacía; ahora la hacen 2.
            tareas.crear(new TareaDto(null, "Planchar", 1, false, MomentoTarea.PESADA, "Plancha", 2));
            Map<String, TareaAsignadaDto> r = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of())).stream()
                    .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
            assertThat(r.get("Planchar").cantidad()).isEqualTo(2);

            assertThatThrownBy(() -> tareas.guardarCantidades(new org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto(
                    List.of(Tramo.apply(1, 1), Tramo.apply(1, 2)), null))).isInstanceOf(ValidacionException.class);
            assertThatThrownBy(() -> tareas.guardarCantidades(new org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto(
                    List.of(), null))).isInstanceOf(ValidacionException.class);
        } finally {
            tareas.guardarCantidades(new org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto(
                    TareaService.SOPLADORA_DE_SIEMPRE, TareaService.PLANCHA_DE_SIEMPRE));
        }
    }

    @Test
    void sopladoraYPlanchaVanSegunCuantosVinieron() {
        assertThat(List.of(TareaService.cantidad("Sopladora", 6), TareaService.cantidad("Sopladora", 8),
                TareaService.cantidad("Sopladora", 20), TareaService.cantidad("Sopladora", 21))).containsExactly(1, 2, 2, 3);
        assertThat(List.of(TareaService.cantidad("Plancha", 6), TareaService.cantidad("Plancha", 7), TareaService.cantidad("Plancha", 9),
                TareaService.cantidad("Plancha", 22))).containsExactly(0, 1, 2, 3);
        assertThat(TareaService.cantidad("Entrada", 23)).isEqualTo(1);

        // Vinieron 5: Plancha ese día no se hace (sin aviso); Sopladora, uno solo.
        tareas.crear(new TareaDto(null, "Planchar", 1, false, MomentoTarea.PESADA, "Plancha", 2));
        tareas.crear(new TareaDto(null, "Soplar", 1, false, MomentoTarea.PESADA, "Sopladora", 2));
        Map<String, TareaAsignadaDto> r = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of(carla.id(), dani.id()))).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
        assertThat(r.get("Planchar").empleadoIds()).isEmpty();
        assertThat(r.get("Planchar").aviso()).isNull();
        assertThat(r.get("Soplar").cantidad()).isEqualTo(1);
        assertThat(r.get("Soplar").empleadoIds()).hasSize(1);

        // Vinieron 8 (Sopladora 2, Plancha 1) y sólo Carla en Comodín: la Plancha la hace otro antes de abrir; la
        // Sopladora queda con Carla sola y avisa.
        List<PresenteTareaDto> ocho = new java.util.ArrayList<>(todos());
        for (long i = 9001; ocho.size() < 8; i++) ocho.add(new PresenteTareaDto(i, null));
        Map<String, TareaAsignadaDto> r8 = tareas.repartir(new PedidoTareasDto(HOY, ocho, List.of(carla.id()))).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
        assertThat(r8.get("Planchar").momento()).isEqualTo(MomentoTarea.APERTURA);
        assertThat(r8.get("Planchar").empleadoIds()).isNotEmpty().doesNotContain(carla.id());
        // Con 3 en Comodín y la Sopladora para 2, la Plancha igual se la dan a uno que no está en Comodín.
        List<Long> tres = List.of(carla.id(), dani.id(), ana.id());
        TareaAsignadaDto plancha = tareas.repartir(new PedidoTareasDto(HOY, ocho, tres)).stream()
                .filter(t -> t.nombre().equals("Planchar")).findFirst().orElseThrow();
        assertThat(plancha.empleadoIds()).isNotEmpty().doesNotContainAnyElementsOf(tres);
        assertThat(r8.get("Soplar").empleadoIds()).containsExactly(carla.id());
        assertThat(r8.get("Soplar").aviso()).isEqualTo("Falta 1 persona en Comodín al abrir.");
    }

    @Test
    void guardaLasSubtareasEnOrden() {
        TareaDto t = tareas.crear(new TareaDto(null, "Abrir Tobogán", 1, false, MomentoTarea.APERTURA, "Fondo", 2,
                List.of("  Destapar el cajón ", "", "Armar conos (7)")));
        assertThat(t.subtareas()).containsExactly("Destapar el cajón", "Armar conos (7)");
        TareaDto cambiada = tareas.actualizar(t.id(), new TareaDto(t.id(), t.nombre(), 1, false, t.momento(), t.grupo(), 2,
                List.of("Armar conos (7)", "Destapar el cajón", "Revisar toboganes")));
        assertThat(cambiada.subtareas()).containsExactly("Armar conos (7)", "Destapar el cajón", "Revisar toboganes");
        assertThat(tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of())).stream()
                .filter(a -> a.nombre().equals("Abrir Tobogán")).findFirst().orElseThrow().subtareas()).hasSize(3);
        assertThatThrownBy(() -> tareas.crear(new TareaDto(null, "Larga", 1, false, MomentoTarea.APERTURA, null, 2, List.of("x".repeat(401)))))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void laDeUnPuestoLaHaceElQueEstaAhi() {
        puestoRepositorio.findByClave("cajero").orElseGet(() -> {
            var p = new org.example.laserranitarotaciones.model.entity.PuestoParque();
            p.setNombre("Cajero");
            p.setClave("cajero");
            p.setPrioridad(org.example.laserranitarotaciones.model.entity.Prioridad.MEDIA);
            return puestoRepositorio.save(p);
        });
        TareaDto abrir = tareas.crear(new TareaDto(null, "Abrir boletería", 1, false, MomentoTarea.APERTURA, "Entrada", 2,
                List.of("Encender luces", "Armar cajas"), "cajero"));
        tareas.crear(new TareaDto(null, "Cerrar boletería", 1, false, MomentoTarea.CIERRE, "Entrada", 2, List.of(), "Cajero"));
        // Sin zona no se puede.
        assertThatThrownBy(() -> tareas.crear(new TareaDto(null, "Y", 1, false, MomentoTarea.APERTURA, null, 2, List.of(), "Cajero")))
                .isInstanceOf(ValidacionException.class);
        assertThat(abrir.puesto()).isEqualTo("Cajero");
        assertThatThrownBy(() -> tareas.crear(new TareaDto(null, "X", 1, false, MomentoTarea.APERTURA, "Entrada", 2, List.of(), "Luna")))
                .isInstanceOf(ValidacionException.class);

        // Carla y Dani en Cajero 1 y 2 al abrir; al cerrar no hay nadie.
        Map<String, TareaAsignadaDto> r = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of(),
                        Map.of("Cajero 1", List.of(carla.id()), "Cajero 2", List.of(dani.id())), Map.of())).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
        assertThat(r.get("Abrir boletería").empleadoIds()).containsExactlyInAnyOrder(carla.id(), dani.id());
        assertThat(r.get("Cerrar boletería").aviso()).isEqualTo("Nadie en Cajero al cerrar.");
        // Ellos no reciben otra de apertura mientras haya otros libres.
        assertThat(r.get("Ordenar juegos").empleadoIds()).doesNotContain(carla.id(), dani.id());
    }

    @Test
    void elQueHaceDosSectoresLosTieneEnLaMismaZona() {
        tareaRepositorio.deleteAll();
        // 4 sectores, 2 de cada zona, para 2 personas (Carla y Dani): cada una, una zona.
        for (String[] s : new String[][]{{"Abrir A", "Entrada"}, {"Abrir B", "Fondo"}, {"Abrir C", "Entrada"}, {"Abrir D", "Fondo"}}) {
            tareas.crear(new TareaDto(null, s[0], 1, false, MomentoTarea.APERTURA, s[1], 2));
        }
        Map<Long, java.util.Set<String>> zonas = new java.util.HashMap<>();
        for (TareaAsignadaDto t : repartir(List.of(new PresenteTareaDto(carla.id(), null), new PresenteTareaDto(dani.id(), null))).values()) {
            t.empleadoIds().forEach(id -> zonas.computeIfAbsent(id, k -> new java.util.HashSet<>()).add(t.grupo()));
        }
        assertThat(zonas.values()).allMatch(z -> z.size() == 1);
        assertThat(zonas).hasSize(2);
    }

    @Test
    void siSobranTareasSeRepartenParejo() {
        // 6 tareas (sopladora, plancha, ordenar y 3 nuevas) para 4 (Juan va con Beto): nadie hace más de 2.
        for (int i = 0; i < 3; i++) tareas.crear(new TareaDto(null, "Abrir sector " + i, 1, false));
        Map<Long, Long> cuantas = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of())).stream()
                .filter(t -> t.momento() == MomentoTarea.APERTURA)
                .flatMap(t -> t.empleadoIds().stream())
                .collect(Collectors.groupingBy(id -> id, Collectors.counting()));
        assertThat(cuantas.values()).allMatch(n -> n <= 2);
    }

    @Test
    void siNoAlcanzaLaGenteQuedanLasDeMenosPrioridad() {
        // Sólo vino Carla: hace la de prioridad 1; la de 3 no se la da como segunda tarea, queda sin hacer.
        tareaRepositorio.deleteAll();
        tareas.crear(new TareaDto(null, "A barrer", 1, false, MomentoTarea.APERTURA, null, 3));
        tareas.crear(new TareaDto(null, "Z abrir caja", 1, false, MomentoTarea.APERTURA, null, 1));

        Map<String, TareaAsignadaDto> r = repartir(List.of(new PresenteTareaDto(carla.id(), null)));

        assertThat(r.get("Z abrir caja").empleadoIds()).containsExactly(carla.id());
        assertThat(r.get("A barrer").empleadoIds()).isEmpty();
        assertThat(r.get("A barrer").aviso()).isEqualTo("Falta 1 persona.");
        assertThat(tareas.historial(carla.id(), 30)).isEmpty();
    }

    @Test
    void elHistorialMuestraLoQueHizoCadaUno() {
        tareas.guardarHechas(HOY.minusDays(1), List.of(new TareaHechaDto(ordenar.id(), List.of(carla.id()))));
        tareas.guardarHechas(HOY.minusDays(2), List.of(new TareaHechaDto(sopladora.id(), List.of(carla.id(), beto.id()))));

        assertThat(tareas.historial(carla.id(), 3650)).extracting(t -> t.nombre()).containsExactly("Ordenar juegos", "Pasar la sopladora");
    }

    private List<PresenteTareaDto> todos() {
        return List.of(
                new PresenteTareaDto(ana.id(), null),
                new PresenteTareaDto(beto.id(), null),
                new PresenteTareaDto(carla.id(), null),
                new PresenteTareaDto(dani.id(), null),
                new PresenteTareaDto(juan.id(), beto.id()));
    }

    private Map<String, TareaAsignadaDto> repartir(List<PresenteTareaDto> presentes) {
        return tareas.repartir(new PedidoTareasDto(HOY, presentes)).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
    }
}
