package org.example.laserranitarotaciones.service;

import lombok.RequiredArgsConstructor;
import org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto;
import org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto.Tramo;
import org.example.laserranitarotaciones.model.dto.EmpleadoDto;
import org.example.laserranitarotaciones.model.dto.PedidoTareasDto;
import org.example.laserranitarotaciones.model.dto.PresenteTareaDto;
import org.example.laserranitarotaciones.model.dto.TareaAsignadaDto;
import org.example.laserranitarotaciones.model.dto.TareaDto;
import org.example.laserranitarotaciones.model.dto.TareaHistorialDto;
import org.example.laserranitarotaciones.model.entity.Ajustes;
import org.example.laserranitarotaciones.model.entity.MomentoTarea;
import org.example.laserranitarotaciones.model.dto.TareaHechaDto;
import org.example.laserranitarotaciones.model.entity.Tarea;
import org.example.laserranitarotaciones.model.entity.TareaHecha;
import org.example.laserranitarotaciones.repository.TareaHechaRepository;
import org.example.laserranitarotaciones.repository.TareaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tareas de antes de abrir. Se reparten todas, todos los días, entre los que vinieron: quien está en
 * entrenamiento va con su acompañante y cuenta como uno más. Para no repetir, se mira quién hizo
 * cada tarea en los últimos días (lo que se guarda al imprimir las tarjetas).
 */
@Service
@RequiredArgsConstructor
public class TareaService {

    static final int DIAS_DE_MEMORIA = 14;
    /** Las categorías de tareas: tres zonas del parque y dos tareas pesadas. Se guardan en el campo grupo. */
    static final List<String> CATEGORIAS = List.of("Entrada", "Medio", "Fondo", "Sopladora", "Plancha");
    /** Sopladora y Plancha son pesadas: la cantidad sale de cuántos vinieron y no van atadas a un puesto. */
    static final Set<String> PESADAS = Set.of("Sopladora", "Plancha");
    /** Cuándo se hacen: la Sopladora, los de Comodín apenas abre; la Plancha, entre todos antes de abrir. */
    static final Map<String, MomentoTarea> MOMENTO_FIJO = Map.of("Sopladora", MomentoTarea.PESADA, "Plancha", MomentoTarea.APERTURA);

    /** Lo de siempre (la planilla del parque): Sopladora 1 hasta 7, 2 hasta 20 y 3 desde 21. */
    static final List<Tramo> SOPLADORA_DE_SIEMPRE = List.of(new Tramo(1, 1), new Tramo(8, 2), new Tramo(21, 3));
    /** Plancha: ninguna hasta 6, 1 con 7 u 8, 2 hasta 21 y 3 desde 22. */
    static final List<Tramo> PLANCHA_DE_SIEMPRE = List.of(new Tramo(1, 0), new Tramo(7, 1), new Tramo(9, 2), new Tramo(22, 3));
    /** Lo más que se puede poner en un tramo, de gente que vino y de personas en la tarea. */
    static final int MAXIMO_VINIERON = 60, MAXIMO_PERSONAS = 10;

    /** Cuántas personas hacen la tarea según cuántos vinieron, con lo de siempre. Las que no son pesadas, una. */
    static int cantidad(String grupo, int vinieron) {
        return cantidad(grupo, vinieron, new CantidadesPesadasDto(SOPLADORA_DE_SIEMPRE, PLANCHA_DE_SIEMPRE));
    }

    /** Cuántas personas hacen la tarea según cuántos vinieron, con los tramos configurados. Las que no son pesadas, una. */
    static int cantidad(String grupo, int vinieron, CantidadesPesadasDto tramos) {
        if ("Sopladora".equals(grupo)) return cantidad(tramos.sopladora(), vinieron);
        if ("Plancha".equals(grupo)) return cantidad(tramos.plancha(), vinieron);
        return 1;
    }

    /** El último tramo que empieza en esa cantidad o antes; si ninguno, nadie. */
    static int cantidad(List<Tramo> tramos, int vinieron) {
        int personas = 0;
        for (Tramo t : tramos) if (t.desde() <= vinieron) personas = t.personas();
        return personas;
    }

    /** Cuántos hacen la Sopladora y la Plancha según cuántos vinieron (Configuración → Tareas). */
    @Transactional(readOnly = true)
    public CantidadesPesadasDto cantidades() {
        Ajustes a = ajustes.findById(Ajustes.ID).orElse(null);
        return new CantidadesPesadasDto(
                a == null || a.getTramosSopladora() == null ? SOPLADORA_DE_SIEMPRE : leerTramos(a.getTramosSopladora(), SOPLADORA_DE_SIEMPRE),
                a == null || a.getTramosPlancha() == null ? PLANCHA_DE_SIEMPRE : leerTramos(a.getTramosPlancha(), PLANCHA_DE_SIEMPRE));
    }

    /** Guarda los tramos; una lista que no viene queda como estaba. */
    @Transactional
    public CantidadesPesadasDto guardarCantidades(CantidadesPesadasDto dto) {
        Ajustes a = ajustes.findById(Ajustes.ID).orElseGet(Ajustes::new);
        if (dto != null && dto.sopladora() != null) a.setTramosSopladora(escribirTramos(validarTramos(dto.sopladora(), "Sopladora")));
        if (dto != null && dto.plancha() != null) a.setTramosPlancha(escribirTramos(validarTramos(dto.plancha(), "Plancha")));
        ajustes.save(a);
        return cantidades();
    }

    /** Al menos un tramo, cada uno con números que tienen sentido y sin repetir desde dónde empieza; en orden. */
    static List<Tramo> validarTramos(List<Tramo> tramos, String tarea) {
        java.util.TreeMap<Integer, Integer> porDesde = new java.util.TreeMap<>();
        for (Tramo t : tramos) {
            if (t == null || t.desde() == null || t.personas() == null) throw new ValidacionException("Completá cada fila de " + tarea + ".");
            if (t.desde() < 1 || t.desde() > MAXIMO_VINIERON)
                throw new ValidacionException("En " + tarea + ", \"desde\" tiene que ir de 1 a " + MAXIMO_VINIERON + ".");
            if (t.personas() < 0 || t.personas() > MAXIMO_PERSONAS)
                throw new ValidacionException("En " + tarea + ", las personas tienen que ir de 0 a " + MAXIMO_PERSONAS + ".");
            if (porDesde.put(t.desde(), t.personas()) != null)
                throw new ValidacionException("En " + tarea + " hay dos filas desde " + t.desde() + " que vinieron.");
        }
        if (porDesde.isEmpty()) throw new ValidacionException("Dejá al menos una fila en " + tarea + ".");
        return porDesde.entrySet().stream().map(e -> new Tramo(e.getKey(), e.getValue())).toList();
    }

    private static String escribirTramos(List<Tramo> tramos) {
        return tramos.stream().map(t -> t.desde() + ":" + t.personas()).collect(Collectors.joining(","));
    }

    private static List<Tramo> leerTramos(String texto, List<Tramo> siNo) {
        try {
            List<Tramo> tramos = new ArrayList<>();
            for (String parte : texto.split(",")) {
                String[] dp = parte.split(":");
                tramos.add(new Tramo(Integer.parseInt(dp[0].trim()), Integer.parseInt(dp[1].trim())));
            }
            return validarTramos(tramos, "la tarea");
        } catch (RuntimeException e) {
            return siNo; // uno guardado roto: lo de siempre
        }
    }
    /** Haber hecho la misma tarea ayer cuesta esto; hace DIAS_DE_MEMORIA días, casi nada. */
    private static final int POR_REPETIR = 100;
    /** Para repartir parejo: cada tarea hecha en esos días suma un poco. */
    private static final int POR_TAREA_RECIENTE = 5;

    private final TareaRepository repositorio;
    private final TareaHechaRepository hechas;
    private final EmpleadoService empleados;
    private final org.example.laserranitarotaciones.repository.PuestoParqueRepository puestos;
    private final org.example.laserranitarotaciones.repository.AjustesRepository ajustes;

    @Transactional(readOnly = true)
    public List<TareaDto> listar() {
        return repositorio.findAll().stream()
                .map(TareaService::aDto)
                .sorted(Comparator.comparing(TareaDto::nombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional
    public TareaDto crear(TareaDto dto) {
        Tarea t = new Tarea();
        aplicar(t, dto);
        return aDto(repositorio.save(t));
    }

    @Transactional
    public TareaDto actualizar(Long id, TareaDto dto) {
        Tarea t = buscar(id);
        aplicar(t, dto);
        return aDto(repositorio.save(t));
    }

    @Transactional
    public void eliminar(Long id) {
        repositorio.delete(buscar(id));
        hechas.deleteByIdTarea(id);
        empleados.olvidarTarea(id);
    }

    /** Guarda quién hizo qué ese día; reemplaza lo que hubiera de esa fecha. */
    @Transactional
    public void guardarHechas(LocalDate fecha, List<TareaHechaDto> lista) {
        if (fecha == null) throw new ValidacionException("Falta la fecha.");
        hechas.deleteByFecha(fecha);
        for (TareaHechaDto t : lista == null ? List.<TareaHechaDto>of() : lista) {
            for (Long empleado : t.empleadoIds() == null ? List.<Long>of() : t.empleadoIds()) {
                hechas.save(new TareaHecha(fecha, t.tareaId(), empleado));
            }
        }
    }

    private record Unidad(EmpleadoDto lider, List<EmpleadoDto> miembros) {
        int tamano() {
            return miembros.size();
        }
    }

    @Transactional(readOnly = true)
    public List<TareaAsignadaDto> repartir(PedidoTareasDto pedido) {
        if (pedido.fecha() == null) throw new ValidacionException("Falta la fecha.");
        List<PresenteTareaDto> presentes = pedido.presentes() == null ? List.of() : pedido.presentes();
        Map<Long, EmpleadoDto> porId = empleados.buscar(presentes.stream().map(PresenteTareaDto::empleadoId).toList())
                .stream().collect(Collectors.toMap(EmpleadoDto::id, Function.identity()));

        // Cada uno es una unidad; el que está en entrenamiento se suma a la de su acompañante.
        Map<Long, Unidad> unidades = new LinkedHashMap<>();
        for (PresenteTareaDto p : presentes) {
            EmpleadoDto e = porId.get(p.empleadoId());
            if (e != null && !e.enEntrenamiento()) unidades.put(e.id(), new Unidad(e, new ArrayList<>(List.of(e))));
        }
        for (PresenteTareaDto p : presentes) {
            EmpleadoDto e = porId.get(p.empleadoId());
            if (e == null || !e.enEntrenamiento()) continue;
            Unidad del = p.acompananteId() == null ? null : unidades.get(p.acompananteId());
            if (del != null) del.miembros().add(e);
            else unidades.put(e.id(), new Unidad(e, new ArrayList<>(List.of(e))));
        }

        Historial historial = historial(pedido.fecha());
        Map<Long, Integer> cuantos = new HashMap<>();
        CantidadesPesadasDto tramos = cantidades();
        repositorio.findAll().forEach(t -> cuantos.put(t.getId(), cantidad(t.getGrupo(), presentes.size(), tramos)));
        List<Tarea> tareas = repositorio.findAll().stream()
                .sorted(Comparator.comparing(TareaService::momento).thenComparingInt(TareaService::prioridad)
                        .thenComparing(Tarea::getNombre, String.CASE_INSENSITIVE_ORDER)).toList();
        // Las atadas a un puesto (Cajero, Baños) las hace el que esté ahí; no entran en el reparto, y ese no recibe otra
        // tarea de ese momento salvo que sobren.
        Map<String, List<Long>> alAbrir = porPuesto(pedido.alAbrir());
        Map<String, List<Long>> alCerrar = porPuesto(pedido.alCerrar());
        Map<Long, Unidad> unidadDe = new HashMap<>();
        unidades.values().forEach(u -> u.miembros().forEach(e -> unidadDe.put(e.id(), u)));
        Map<Long, TareaAsignadaDto> resultado = new HashMap<>();
        Map<MomentoTarea, Set<Unidad>> usadasPor = new HashMap<>();
        // Cuántas tareas tiene ya cada uno en ese momento: si sobran tareas, se reparten parejo.
        Map<MomentoTarea, Map<Unidad, Integer>> cargaPor = new HashMap<>();
        // La zona de su puesto (Cajero: Entrada): si además hace sectores, mejor que sean de ahí.
        Map<MomentoTarea, Map<Unidad, Set<String>>> zonaFijaPor = new HashMap<>();
        for (Tarea t : tareas) {
            if (t.getPuesto() == null) continue;
            MomentoTarea momento = momento(t);
            String cuando = momento == MomentoTarea.CIERRE ? "al cerrar" : "al abrir";
            List<Long> ids = (momento == MomentoTarea.CIERRE ? alCerrar : alAbrir).getOrDefault(Nombres.clave(t.getPuesto()), List.of())
                    .stream().filter(unidadDe::containsKey).toList();
            for (Long id : ids) {
                Unidad u = unidadDe.get(id);
                usadasPor.computeIfAbsent(momento, m -> new HashSet<>()).add(u);
                cargaPor.computeIfAbsent(momento, m -> new HashMap<>()).merge(u, 1, Integer::sum);
                if (t.getGrupo() != null) {
                    zonaFijaPor.computeIfAbsent(momento, m -> new HashMap<>()).computeIfAbsent(u, x -> new HashSet<>()).add(t.getGrupo());
                }
            }
            String aviso = ids.isEmpty() ? "Nadie en " + t.getPuesto() + " " + cuando + "." : null;
            resultado.put(t.getId(), new TareaAsignadaDto(t.getId(), t.getNombre(), ids.size(), ids, aviso, momento, t.getGrupo(),
                    prioridad(t), List.copyOf(t.getSubtareas()), t.getPuesto()));
        }
        // Las pesadas las hacen los que están en Comodín apenas abre.
        Set<Long> comodines = new HashSet<>(pedido.comodinIds() == null ? List.of() : pedido.comodinIds());
        Map<Long, List<Unidad>> elegidasPor = new HashMap<>();
        Map<Long, String> avisos = new HashMap<>();
        // Primero las más importantes; entre ellas, las que piden saber y tienen menos gente que pueda; después las más
        // grandes. Así, si no alcanza la gente, quedan sin hacer las de menos prioridad.
        List<Tarea> orden = tareas.stream()
                .filter(t -> t.getPuesto() == null)
                .sorted(Comparator.comparingInt(TareaService::prioridad)
                        .thenComparing((Tarea t) -> !t.isRequiereSaber())
                        .thenComparingLong(t -> unidades.values().stream().filter(u -> puede(u, t)).count())
                        .thenComparing(Comparator.comparingInt((Tarea t) -> cuantos.get(t.getId())).reversed()))
                .toList();

        for (Tarea t : orden) {
            MomentoTarea momento = momento(t);
            Set<Unidad> usadas = usadasPor.computeIfAbsent(momento, m -> new HashSet<>());
            Map<Unidad, Integer> carga = cargaPor.computeIfAbsent(momento, m -> new HashMap<>());
            java.util.function.Predicate<Unidad> disponible = u -> momento != MomentoTarea.PESADA || comodines.contains(u.lider().id());
            // La Plancha (antes de abrir), mejor a los que no van a Comodín: así nadie hace Plancha y Sopladora.
            boolean evitarComodines = momento != MomentoTarea.PESADA && t.getGrupo() != null && PESADAS.contains(t.getGrupo());
            // La Sopladora, al que hace más que no la hace (el mismo orden con que el generador eligió a los de Comodín).
            Map<Long, Integer> turnoSopladora = "Sopladora".equals(t.getGrupo())
                    ? sopladora(pedido.fecha(), presentes.stream().map(PresenteTareaDto::empleadoId).toList()).costo() : Map.of();
            List<Unidad> elegidas = new ArrayList<>();
            int cantidad = cuantos.get(t.getId());
            int faltan = cantidad;
            // Primero los que no tienen tarea; si no alcanza, alguien hace dos (menos en las de prioridad 3, que se hacen
            // sólo si sobra gente, y en la Sopladora: con dos máquinas, no la hace uno dos veces).
            boolean sinRepetir = prioridad(t) >= 3 || momento == MomentoTarea.PESADA;
            for (boolean repetir : sinRepetir ? new boolean[]{false} : new boolean[]{false, true}) {
                while (faltan > 0) {
                    int resto = faltan;
                    Unidad mejor = unidades.values().stream()
                            .filter(u -> disponible.test(u) && puede(u, t) && !elegidas.contains(u) && (repetir || !usadas.contains(u)))
                            .min(Comparator.comparing((Unidad u) -> u.tamano() > resto)
                                    .thenComparing(u -> evitarComodines && comodines.contains(u.lider().id()))
                                    .thenComparingInt(u -> turnoSopladora.getOrDefault(u.lider().id(), 0))
                                    .thenComparingInt(u -> carga.getOrDefault(u, 0))
                                    .thenComparingInt(u -> historial.costo(u, t.getId()))
                                    .thenComparing(u -> u.lider().nombre(), String.CASE_INSENSITIVE_ORDER))
                            .orElse(null);
                    if (mejor == null) break;
                    elegidas.add(mejor);
                    usadas.add(mejor);
                    carga.merge(mejor, 1, Integer::sum);
                    faltan -= mejor.tamano();
                }
            }
            String aviso = null;
            if (cantidad == 0) {
                // Con poca gente (Plancha con 6 o menos) ese día no se hace.
            } else if (elegidas.isEmpty() && momento == MomentoTarea.PESADA && unidades.values().stream().noneMatch(disponible)) {
                aviso = "Nadie queda en Comodín al abrir.";
            } else if (elegidas.isEmpty() && t.isRequiereSaber()) aviso = "Nadie de los que vinieron sabe hacerla.";
            else if (faltan > 0 && momento == MomentoTarea.PESADA) {
                aviso = (faltan == 1 ? "Falta 1 persona" : "Faltan " + faltan + " personas") + " en Comodín al abrir.";
            } else if (faltan > 0) aviso = faltan == 1 ? "Falta 1 persona." : "Faltan " + faltan + " personas.";
            elegidasPor.put(t.getId(), elegidas);
            avisos.put(t.getId(), aviso);
        }
        // El que hace dos o más sectores, que sean de la misma zona (no Entrada y Tobogán, en las dos puntas).
        for (MomentoTarea m : List.of(MomentoTarea.APERTURA, MomentoTarea.CIERRE)) {
            juntarPorZona(orden.stream().filter(t -> momento(t) == m).toList(), elegidasPor, zonaFijaPor.getOrDefault(m, Map.of()));
        }
        for (Tarea t : orden) {
            List<Long> ids = elegidasPor.get(t.getId()).stream().flatMap(u -> u.miembros().stream()).map(EmpleadoDto::id).toList();
            resultado.put(t.getId(), new TareaAsignadaDto(t.getId(), t.getNombre(), cuantos.get(t.getId()), ids, avisos.get(t.getId()),
                    momento(t), t.getGrupo(), prioridad(t), List.copyOf(t.getSubtareas()), null));
        }
        return tareas.stream().map(t -> resultado.get(t.getId())).toList();
    }

    /** Quiénes están en cada puesto, por la clave del puesto: "Cajero 1" y "Cajero 2" cuentan como Cajero. */
    private static Map<String, List<Long>> porPuesto(Map<String, List<Long>> filas) {
        Map<String, List<Long>> r = new HashMap<>();
        if (filas == null) return r;
        filas.forEach((fila, ids) -> {
            if (ids == null) return;
            String clave = Nombres.clave(fila).replaceAll("\\s*\\d+$", "");
            List<Long> lista = r.computeIfAbsent(clave, k -> new ArrayList<>());
            ids.stream().filter(id -> id != null && !lista.contains(id)).forEach(lista::add);
        });
        return r;
    }

    /**
     * Cambia de a pares tareas de un solo encargado entre dos personas (que puedan hacer la del otro y sean del mismo
     * tamaño) mientras eso baje cuántas zonas distintas le tocan a cada uno. Nadie gana ni pierde tareas.
     */
    private static void juntarPorZona(List<Tarea> tareas, Map<Long, List<Unidad>> elegidasPor, Map<Unidad, Set<String>> fijas) {
        List<Tarea> deZona = tareas.stream()
                .filter(t -> t.getGrupo() != null && !PESADAS.contains(t.getGrupo()) && elegidasPor.get(t.getId()).size() == 1)
                .toList();
        boolean mejoro = true;
        for (int vuelta = 0; mejoro && vuelta < 50; vuelta++) {
            mejoro = false;
            for (int i = 0; i < deZona.size(); i++) {
                for (int j = i + 1; j < deZona.size(); j++) {
                    Tarea a = deZona.get(i), b = deZona.get(j);
                    Unidad ua = elegidasPor.get(a.getId()).get(0), ub = elegidasPor.get(b.getId()).get(0);
                    if (ua == ub || a.getGrupo().equals(b.getGrupo()) || ua.tamano() != ub.tamano()) continue;
                    if (!puede(ub, a) || !puede(ua, b)) continue;
                    int antes = zonas(ua, deZona, elegidasPor, fijas) + zonas(ub, deZona, elegidasPor, fijas);
                    elegidasPor.put(a.getId(), List.of(ub));
                    elegidasPor.put(b.getId(), List.of(ua));
                    if (zonas(ua, deZona, elegidasPor, fijas) + zonas(ub, deZona, elegidasPor, fijas) < antes) {
                        mejoro = true;
                    } else {
                        elegidasPor.put(a.getId(), List.of(ua));
                        elegidasPor.put(b.getId(), List.of(ub));
                    }
                }
            }
        }
    }

    private static int zonas(Unidad u, List<Tarea> tareas, Map<Long, List<Unidad>> elegidasPor, Map<Unidad, Set<String>> fijas) {
        Set<String> z = new HashSet<>(fijas.getOrDefault(u, Set.of()));
        tareas.stream().filter(t -> elegidasPor.get(t.getId()).contains(u)).forEach(t -> z.add(t.getGrupo()));
        return z.size();
    }

    private static MomentoTarea momento(Tarea t) {
        if (t.getGrupo() != null && MOMENTO_FIJO.containsKey(t.getGrupo())) return MOMENTO_FIJO.get(t.getGrupo());
        return t.getMomento() == null ? MomentoTarea.APERTURA : t.getMomento();
    }

    private static int prioridad(Tarea t) {
        return t.getPrioridad() == null ? 2 : t.getPrioridad();
    }

    /** Lo que hizo ese empleado en los últimos días, de lo más nuevo a lo más viejo. */
    @Transactional(readOnly = true)
    public List<TareaHistorialDto> historial(Long empleadoId, int dias) {
        Map<Long, String> nombres = new HashMap<>();
        repositorio.findAll().forEach(t -> nombres.put(t.getId(), t.getNombre()));
        return hechas.findByIdEmpleadoAndFechaAfterOrderByFechaDesc(empleadoId, LocalDate.now().minusDays(Math.max(1, dias)))
                .stream().map(h -> new TareaHistorialDto(h.getFecha(), h.getIdTarea(), nombres.get(h.getIdTarea()))).toList();
    }

    private static boolean puede(Unidad u, Tarea t) {
        return !t.isRequiereSaber() || u.lider().tareas().contains(t.getId());
    }

    /** Cuántos días se mira para que la Sopladora rote: es una sola tarea y la hacen pocos, así que más que las otras. */
    static final int DIAS_SOPLADORA = 30;

    /** Quiénes hacen la Sopladora hoy y quién debería: cuántos van y, por persona, qué tanto la hizo hace poco. */
    public record Sopladora(int cuantos, Map<Long, Integer> costo) {
    }

    /**
     * Para que el generador ponga en Comodín al abrir a los que les toca la Sopladora (y no siempre al mismo, el de la
     * Tirolesa). costo: menos es mejor; cuenta cuántas veces la hizo en los últimos DIAS_SOPLADORA días y, entre los
     * que la hicieron igual, cuán reciente. Los que están aprendiendo no la hacen solos: no entran.
     */
    @Transactional(readOnly = true)
    public Sopladora sopladora(LocalDate fecha, List<Long> ids) {
        Set<Long> deSopladora = repositorio.findAll().stream().filter(t -> "Sopladora".equals(t.getGrupo())).map(Tarea::getId)
                .collect(Collectors.toSet());
        if (deSopladora.isEmpty() || ids.isEmpty()) return new Sopladora(0, Map.of());
        Map<Long, Integer> veces = new HashMap<>();
        Map<Long, LocalDate> ultima = new HashMap<>();
        for (TareaHecha h : hechas.findByFechaBetween(fecha.minusDays(DIAS_SOPLADORA), fecha.minusDays(1))) {
            if (!deSopladora.contains(h.getIdTarea())) continue;
            veces.merge(h.getIdEmpleado(), 1, Integer::sum);
            ultima.merge(h.getIdEmpleado(), h.getFecha(), (a, b) -> a.isAfter(b) ? a : b);
        }
        Map<Long, Integer> costo = new HashMap<>();
        for (EmpleadoDto e : empleados.buscar(ids)) {
            if (e.enEntrenamiento()) continue;
            LocalDate u = ultima.get(e.id());
            int reciente = u == null ? 0 : (int) Math.max(0, DIAS_SOPLADORA + 1 - ChronoUnit.DAYS.between(u, fecha));
            costo.put(e.id(), veces.getOrDefault(e.id(), 0) * 100 + reciente);
        }
        return new Sopladora(cantidad("Sopladora", ids.size(), cantidades()), costo);
    }

    /** Lo hecho en los últimos días, para no repetir y repartir parejo. */
    private record Historial(LocalDate hoy, Map<Long, Map<Long, LocalDate>> ultimaVez, Map<Long, Long> cuantas) {

        int costo(Unidad u, Long tarea) {
            int c = 0;
            for (EmpleadoDto e : u.miembros()) {
                LocalDate ultima = ultimaVez.getOrDefault(e.id(), Map.of()).get(tarea);
                if (ultima != null) {
                    long dias = ChronoUnit.DAYS.between(ultima, hoy);
                    c += (int) (POR_REPETIR * (DIAS_DE_MEMORIA + 1 - dias) / DIAS_DE_MEMORIA);
                }
                c += (int) (cuantas.getOrDefault(e.id(), 0L) * POR_TAREA_RECIENTE);
            }
            return c;
        }
    }

    private Historial historial(LocalDate fecha) {
        Map<Long, Map<Long, LocalDate>> ultimaVez = new HashMap<>();
        Map<Long, Long> cuantas = new HashMap<>();
        for (TareaHecha h : hechas.findByFechaBetween(fecha.minusDays(DIAS_DE_MEMORIA), fecha.minusDays(1))) {
            ultimaVez.computeIfAbsent(h.getIdEmpleado(), k -> new HashMap<>())
                    .merge(h.getIdTarea(), h.getFecha(), (a, b) -> a.isAfter(b) ? a : b);
            cuantas.merge(h.getIdEmpleado(), 1L, Long::sum);
        }
        return new Historial(fecha, ultimaVez, cuantas);
    }

    private Tarea buscar(Long id) {
        return repositorio.findById(id).orElseThrow(() -> new NoEncontradoException("Esa tarea no existe."));
    }

    private static TareaDto aDto(Tarea t) {
        return new TareaDto(t.getId(), t.getNombre(), t.getCantidad(), t.isRequiereSaber(), momento(t), t.getGrupo(), prioridad(t),
                List.copyOf(t.getSubtareas()), t.getPuesto());
    }

    private void aplicar(Tarea t, TareaDto dto) {
        String nombre = dto.nombre() == null ? "" : dto.nombre().trim();
        if (nombre.isEmpty()) throw new ValidacionException("Falta el nombre.");
        if (nombre.length() > 60) throw new ValidacionException("El nombre es muy largo.");
        boolean repetida = repositorio.findAll().stream()
                .anyMatch(o -> !o.getId().equals(t.getId()) && Nombres.clave(o.getNombre()).equals(Nombres.clave(nombre)));
        if (repetida) throw new ValidacionException("Ya hay una tarea " + nombre + ".");
        int prioridad = dto.prioridad() == null ? 2 : dto.prioridad();
        if (prioridad < 1 || prioridad > 3) throw new ValidacionException("La prioridad tiene que ser de 1 a 3.");
        String grupo = dto.grupo() == null || dto.grupo().isBlank() ? null : CATEGORIAS.stream()
                .filter(c -> c.equalsIgnoreCase(dto.grupo().trim())).findFirst()
                .orElseThrow(() -> new ValidacionException("La categoría tiene que ser Entrada, Medio, Fondo, Sopladora o Plancha."));
        t.setNombre(nombre);
        // La cantidad ya no se elige: se calcula al repartir (ver cantidad()).
        t.setCantidad(1);
        // Por defecto pide saber: sólo si dice que no, la hace cualquiera.
        t.setRequiereSaber(!Boolean.FALSE.equals(dto.requiereSaber()));
        t.setMomento(grupo != null && MOMENTO_FIJO.containsKey(grupo) ? MOMENTO_FIJO.get(grupo)
                : dto.momento() == null ? MomentoTarea.APERTURA : dto.momento());
        t.setGrupo(grupo);
        t.setPrioridad(prioridad);
        List<String> subtareas = (dto.subtareas() == null ? List.<String>of() : dto.subtareas()).stream()
                .filter(s -> s != null && !s.isBlank()).map(s -> s.trim().replaceAll("\\s+", " ")).toList();
        if (subtareas.size() > 30) throw new ValidacionException("Son muchas subtareas (hasta 30).");
        if (subtareas.stream().anyMatch(s -> s.length() > 400)) throw new ValidacionException("Una subtarea es muy larga.");
        String puesto = null;
        if (dto.puesto() != null && !dto.puesto().isBlank()) {
            puesto = puestos.findByClave(Nombres.clave(dto.puesto())).map(p -> p.getNombre())
                    .orElseThrow(() -> new ValidacionException("No hay un puesto " + dto.puesto().trim() + "."));
            if (grupo == null || PESADAS.contains(grupo)) {
                throw new ValidacionException("Una tarea de un puesto va en una zona: Entrada, Medio o Fondo.");
            }
        }
        t.setPuesto(puesto);
        t.getSubtareas().clear();
        t.getSubtareas().addAll(subtareas);
    }
}
