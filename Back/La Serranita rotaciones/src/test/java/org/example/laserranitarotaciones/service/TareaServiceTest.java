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
        Map<String, TareaAsignadaDto> r = repartir(todos());

        assertThat(r.get("Pasar la plancha").empleadoIds()).containsExactly(ana.id());
        assertThat(r.get("Pasar la sopladora").empleadoIds()).containsExactly(beto.id(), juan.id());
        assertThat(r.get("Ordenar juegos").empleadoIds()).containsExactly(carla.id());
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
        assertThat(soloBeto.get("Pasar la sopladora").aviso()).isEqualTo("Falta 1 persona.");
        assertThat(soloBeto.get("Ordenar juegos").empleadoIds()).containsExactly(beto.id());
    }

    @Test
    void validaYAlBorrarSeOlvida() {
        assertThatThrownBy(() -> tareas.crear(new TareaDto(null, "pasar la Sopladora", 1, false)))
                .isInstanceOf(ValidacionException.class).hasMessageContaining("Ya hay");
        assertThatThrownBy(() -> tareas.crear(new TareaDto(null, "Barrer", 0, false)))
                .isInstanceOf(ValidacionException.class);

        tareas.eliminar(plancha.id());
        assertThat(empleados.buscar(List.of(ana.id())).get(0).tareas()).isEmpty();
    }

    @Test
    void lasPesadasLasHacenLosDeComodinYLasDeCierreSeRepartenAparte() {
        TareaDto carretilla = tareas.crear(new TareaDto(null, "Mover la carretilla", 1, false, MomentoTarea.PESADA, "Mantenimiento", 1));
        TareaDto basura = tareas.crear(new TareaDto(null, "Sacar la basura", 1, false, MomentoTarea.CIERRE, "Limpieza", 2));

        Map<String, TareaAsignadaDto> r = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of(dani.id()))).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));

        // La pesada, sólo Dani (está en Comodín al abrir); la de cierre, cualquiera (aunque tenga una de apertura).
        assertThat(r.get("Mover la carretilla").empleadoIds()).containsExactly(dani.id());
        assertThat(r.get("Mover la carretilla").momento()).isEqualTo(MomentoTarea.PESADA);
        assertThat(r.get("Sacar la basura").empleadoIds()).hasSize(1);
        assertThat(r.get("Sacar la basura").grupo()).isEqualTo("Limpieza");
        // Sin nadie en Comodín, la pesada queda sin hacer y se avisa.
        Map<String, TareaAsignadaDto> sin = tareas.repartir(new PedidoTareasDto(HOY, todos(), List.of())).stream()
                .collect(Collectors.toMap(TareaAsignadaDto::nombre, t -> t));
        assertThat(sin.get("Mover la carretilla").empleadoIds()).isEmpty();
        assertThat(sin.get("Mover la carretilla").aviso()).isEqualTo("Nadie queda en Comodín al abrir.");
        assertThat(carretilla.id()).isNotNull();
        assertThat(basura.prioridad()).isEqualTo(2);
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
