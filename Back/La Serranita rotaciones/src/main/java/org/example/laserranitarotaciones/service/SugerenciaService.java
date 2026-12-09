package org.example.laserranitarotaciones.service;

import lombok.RequiredArgsConstructor;
import org.example.laserranitarotaciones.model.PlanRotacion;
import org.example.laserranitarotaciones.model.dto.BorradorDto;
import org.example.laserranitarotaciones.model.dto.CronogramaDto;
import org.example.laserranitarotaciones.model.dto.PedidoGeneradorDiaDto;
import org.example.laserranitarotaciones.model.dto.PedidoGeneradorDto;
import org.example.laserranitarotaciones.model.dto.EmpleadoDto;
import org.example.laserranitarotaciones.model.dto.AlmuerzoDto;
import org.example.laserranitarotaciones.model.dto.AsignacionDto;
import org.example.laserranitarotaciones.model.dto.FaltanteRolDto;
import org.example.laserranitarotaciones.model.dto.PedidoCubrirRolDto;
import org.example.laserranitarotaciones.model.dto.RefuerzoDto;
import org.example.laserranitarotaciones.model.dto.PedidoSugerenciaDto;
import org.example.laserranitarotaciones.model.dto.PresenteDto;
import org.example.laserranitarotaciones.model.dto.PuestoDto;
import org.example.laserranitarotaciones.model.dto.SugerenciaDto;
import org.example.laserranitarotaciones.model.entity.Afluencia;
import org.example.laserranitarotaciones.model.entity.Prioridad;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Ordena los cronogramas según quién vino y cuánta gente se espera, y para cada uno decide quién
 * hace cada número. Cada diferencia suma puntos de castigo; gana el que menos tiene.
 */
@Service
@RequiredArgsConstructor
public class SugerenciaService {

    static final int MAXIMO = 5;
    // En la misma escala que los pesos de prioridad (Media = 100). Alguien sin puesto pesa un poco menos
    // que un puesto Media mal cubierto. El que falta ya lo castiga el reparto (sus puestos quedan sin nadie).
    private static final int POR_EMPLEADO_FALTANTE = Prioridad.MEDIA.peso() / 10;
    private static final int POR_EMPLEADO_SOBRANTE = Prioridad.MEDIA.peso() * 4 / 5;
    private static final int POR_NIVEL_AFLUENCIA = Prioridad.BAJA.peso();

    private final CronogramaService cronogramas;
    private final EmpleadoService empleados;
    private final AsignadorService asignador;
    private final PuestoParqueService puestos;
    private final GeneradorService generador;
    private final RotacionService rotacion;
    private final AjustesService ajustes;
    private final TareaService tareas;

    public List<SugerenciaDto> sugerir(PedidoSugerenciaDto pedido) {
        List<AsignadorService.Presente> presentes = presentes(pedido.presentes());
        Map<String, Integer> pesos = puestos.pesos();

        record Evaluado(CronogramaDto cronograma, int puntos, List<String> diferencias, AsignadorService.Resultado reparto) {
        }
        List<Evaluado> evaluados = new ArrayList<>();
        for (CronogramaDto c : cronogramas.todos()) {
            List<String> diferencias = new ArrayList<>();
            int puntos = 0;

            int hay = presentes.size();
            if (c.empleados() != hay) {
                int dif = c.empleados() - hay;
                // El que hoy no puede hacer nada no suma como sobrante: igual no trabajaría.
                int sobran = Math.max(0, (int) presentes.stream().filter(p -> !p.hoy().isEmpty()).count() - c.empleados());
                puntos += dif > 0 ? dif * POR_EMPLEADO_FALTANTE : sobran * POR_EMPLEADO_SOBRANTE;
                diferencias.add("Es para " + c.empleados() + " empleados y vinieron " + hay + ".");
            }

            Afluencia afluencia = pedido.afluencia();
            if (afluencia != null && c.afluencia() != afluencia) {
                puntos += Math.abs(c.afluencia().ordinal() - afluencia.ordinal()) * POR_NIVEL_AFLUENCIA;
                diferencias.add("Es para afluencia " + c.afluencia().name().toLowerCase(Locale.ROOT) + ".");
            }

            AsignadorService.Resultado reparto = asignador.asignar(PlanRotacion.de(c.horarios(), c.puestos()), presentes, pesos);
            puntos += reparto.costo();
            diferencias.addAll(reparto.avisos());
            evaluados.add(new Evaluado(c, puntos, diferencias, reparto));
        }

        return evaluados.stream()
                .sorted(Comparator.comparingInt(Evaluado::puntos)
                        .thenComparing(e -> e.cronograma().nombre(), String.CASE_INSENSITIVE_ORDER))
                .limit(MAXIMO)
                .map(e -> new SugerenciaDto(cronogramas.resumen(e.cronograma()), e.diferencias(), e.reparto().asignacion()))
                .toList();
    }

    /**
     * Arma un borrador para los que vinieron (la cantidad de empleados es la de ellos) y reparte los
     * números: cada uno cae donde sabe y puede hoy, y en su principal si se puede.
     */
    public BorradorDto generarConPresentes(PedidoGeneradorDiaDto pedido) {
        if (pedido.pedido() == null) throw new ValidacionException("Faltan los datos del cronograma.");
        PedidoGeneradorDto p = pedido.pedido();
        List<AsignadorService.Presente> presentes = presentes(pedido.presentes());
        BorradorDto borrador = generador.generar(new PedidoGeneradorDto(p.nombre(), p.afluencia(), presentes.size(), p.desde(),
                p.hasta(), p.cada(), p.descansoDesde(), p.descansoHasta(), p.fijos(), p.rueda(), p.coberturas(), p.abrenTarde(),
                p.almuerzo()));
        CronogramaDto c = borrador.cronograma();
        presentes = conCantina(presentes, pedido.presentes(), p.almuerzo(), c.horarios());
        List<PuestoDto> segunRegla = c.puestos();
        Map<String, Integer> pesos = puestos.pesos();
        // Los puestos con un horario sin almuerzo: su gente no se cambia de número (si no, el almuerzo se corre).
        Set<String> bloqueados = (p.almuerzo() == null ? List.<AlmuerzoDto.Bloqueo>of() : p.almuerzo().bloqueosOVacio()).stream()
                .flatMap(b -> b.puestos() == null ? java.util.stream.Stream.<String>empty() : b.puestos().stream())
                .map(Nombres::clave).collect(Collectors.toSet());
        AsignadorService.Resultado reparto = asignador.asignar(PlanRotacion.de(c.horarios(), c.puestos()), presentes, pesos);
        // Con la gente ya puesta: si dos quedan mejor cambiándose de lugar en algún horario, se cambian.
        Map<Long, AsignadorService.Presente> porId = presentes.stream()
                .collect(Collectors.toMap(AsignadorService.Presente::id, Function.identity()));
        for (int vuelta = 0; vuelta < 3; vuelta++) {
            Map<Integer, AsignadorService.Presente> porNumero = new HashMap<>();
            reparto.asignacion().forEach(a -> {
                if (a.empleadoId() != null) porNumero.put(a.numero(), porId.get(a.empleadoId()));
            });
            List<PuestoDto> mejor = MejoraReparto.mejorar(c.puestos(), porNumero, pesos, bloqueados);
            if (mejor.equals(c.puestos())) break;
            PlanRotacion plan = PlanRotacion.de(c.horarios(), mejor);
            c = new CronogramaDto(null, c.nombre(), c.afluencia(), c.horarios(), mejor,
                    rotacion.cantidadEmpleados(plan), rotacion.fijos(plan), rotacion.armarTarjetas(plan));
            // Cada uno sigue con su número: los cambios se hicieron pensando en esa gente (si se repartiera de nuevo,
            // la cajera podría terminar con el número que almuerza a las 12, o Nancy con el de la cajera).
            reparto = asignador.conAsignacion(plan, presentes, reparto.asignacion());
        }
        // Un puesto de prioridad baja no se le da a quien no lo sabe: queda cerrado ese rato y la persona, libre.
        // Quién hace cada número no cambia: sólo se tocan celdas y se vuelven a sacar los avisos.
        Map<Integer, AsignadorService.Presente> porNumero = new HashMap<>();
        reparto.asignacion().forEach(a -> {
            if (a.empleadoId() != null) porNumero.put(a.numero(), porId.get(a.empleadoId()));
        });
        // Nunca va otro a un puesto que podría hacer alguien con estrella en él.
        List<PuestoDto> conEstrellas = MejoraReparto.respetarEstrellas(c.puestos(), porNumero, pesos);
        // Si en el almuerzo alguien que no sabe cubre un puesto mientras come el que sí, el que sabe come más tarde
        // (dentro de los descansos) y lo cubre otro que lo sepa y esté libre.
        conEstrellas = MejoraReparto.correrAlmuerzos(conEstrellas, porNumero, horariosDeAlmuerzo(c.horarios(), p));
        // Lo que quedó sin nadie lo cubre alguien que sobra (la segunda cajera a la Casa del zorrito, y así); los
        // de Libre también abren lo cerrado que saben. Nunca un puesto que todavía no abrió (Tirolesa, Fotos).
        Set<String> noAbrir = (p.abrenTarde() == null ? List.<PedidoGeneradorDto.AbreTarde>of() : p.abrenTarde()).stream()
                .filter(t -> t.tipo() == null || t.tipo() == org.example.laserranitarotaciones.model.entity.TipoHorario.ABRE_TARDE)
                .map(t -> Nombres.clave(t.puesto())).collect(Collectors.toSet());
        // De la Tirolesa o el Show (puestos con roles) no se saca a nadie para cubrir otra cosa.
        Map<String, RolesPuesto.Config> configs = puestos.roles();
        conEstrellas = MejoraReparto.cubrirHuecos(conEstrellas, porNumero, pesos, noAbrir, configs.keySet());
        MejoraReparto.Cierre cierre = MejoraReparto.cerrarBajos(conEstrellas, porNumero, pesos);
        // El Cajero (y lo que tiene que estar siempre) nunca lo hace alguien que no sabe: antes, refuerzo. Tampoco
        // un puesto con roles (el Show del zorrito): no se improvisa.
        List<PuestoDto> antesDeSaber = MejoraReparto.cubrirHuecos(cierre.puestos(), porNumero, pesos, noAbrir, configs.keySet());
        // Cuántos tenía que haber en esos puestos: si al sacar al que no sabe quedan menos, se pide un refuerzo
        // aunque quede alguien (el Show con dos de los tres).
        Map<String, List<Integer>> esperados = cuantos(antesDeSaber, pesos, configs.keySet());
        List<PuestoDto> finales = cerrarVaciosBajos(MejoraReparto.siempreConQuienSabe(
                antesDeSaber, porNumero, pesos, configs.keySet()), pesos);
        // La regla manda: lo que esos pasos dejaron sin cubrir y alguien puede hacer, se cubre. La Tirolesa no se mueve.
        List<List<String>> lugares = (p.rueda() == null ? List.<PedidoGeneradorDto.Lugar>of() : p.rueda()).stream()
                .map(l -> l.puestos() == null ? List.<String>of() : l.puestos()).toList();
        Map<String, List<Integer>> topes = topes(p, c.horarios());
        // Con uno menos desde las 16 (Cajero), no falta nadie.
        esperados.replaceAll((puesto, van) -> {
            List<Integer> tope = topes.get(Nombres.clave(puesto));
            return tope == null ? van : java.util.stream.IntStream.range(0, van.size()).mapToObj(k -> Math.min(van.get(k), tope.get(k))).toList();
        });
        Map<String, Integer> cuantosFijos = new HashMap<>();
        for (PedidoGeneradorDto.Fijo f : p.fijos() == null ? List.<PedidoGeneradorDto.Fijo>of() : p.fijos()) {
            cuantosFijos.merge(Nombres.clave(f.puesto()), Math.max(1, f.personas()), Integer::sum);
        }
        Map<Long, Set<String>> sabenRoles = configs.isEmpty() ? Map.of() : sabeRoles(pedido.presentes());
        List<RespetoReglas.Equipo> equipos = new ArrayList<>();
        Set<String> sinMover = new HashSet<>();
        for (PedidoGeneradorDto.AbreTarde t : p.abrenTarde() == null ? List.<PedidoGeneradorDto.AbreTarde>of() : p.abrenTarde()) {
            boolean abre = t.tipo() == null || t.tipo() == org.example.laserranitarotaciones.model.entity.TipoHorario.ABRE_TARDE;
            if (!abre || t.hasta() != null || !configs.containsKey(Nombres.clave(t.puesto()))) continue;
            String clave = Nombres.clave(t.puesto());
            Set<Integer> conRol = new HashSet<>();
            porNumero.forEach((n, q) -> {
                if (sabenRoles.getOrDefault(q.id(), Set.of()).stream().anyMatch(x -> x.startsWith(clave))) conRol.add(n);
            });
            sinMover.add(clave);
            equipos.add(new RespetoReglas.Equipo(clave, t.personas(), conRol));
        }
        for (RespetoReglas.Equipo e : equipos) finales = RespetoReglas.equipoFijo(finales, segunRegla, e, porNumero, pesos);
        RespetoReglas.Regla regla = new RespetoReglas.Regla(segunRegla, lugares, cuantosFijos, topes, maximos(p, lugares, cuantosFijos),
                generador.puestosJuntos(), sinMover);
        finales = RespetoReglas.aplicar(finales, regla, porNumero, pesos);
        if (!finales.equals(c.puestos())) {
            PlanRotacion plan = PlanRotacion.de(c.horarios(), finales);
            c = new CronogramaDto(null, c.nombre(), c.afluencia(), c.horarios(), finales,
                    rotacion.cantidadEmpleados(plan), rotacion.fijos(plan), rotacion.armarTarjetas(plan));
            reparto = asignador.conAsignacion(plan, presentes, reparto.asignacion());
        }
        // Los roles (Zorrito, Presentador): con la gente ya puesta, quién hace cada uno. Puede traer a alguien de
        // Libre o cambiarlo por otro; lo que nadie puede hacer queda para elegir a mano.
        List<FaltanteRolDto> faltantes = List.of();
        if (!configs.isEmpty()) {
            Map<Integer, AsignadorService.Presente> conNumero = porNumero(reparto.asignacion(), porId);
            List<PuestoDto> conRoles = RolesPuesto.asignar(c.puestos(), conNumero, configs, sabeRoles(pedido.presentes()), pesos);
            boolean movio = !celdas(conRoles).equals(celdas(c.puestos()));
            PlanRotacion plan = PlanRotacion.de(c.horarios(), conRoles);
            c = new CronogramaDto(null, c.nombre(), c.afluencia(), c.horarios(), conRoles, rotacion.cantidadEmpleados(plan),
                    rotacion.fijos(plan), RolesPuesto.conRoles(rotacion.armarTarjetas(plan), conRoles, c.horarios(), configs));
            if (movio) reparto = asignador.conAsignacion(plan, presentes, reparto.asignacion());
            faltantes = RolesPuesto.faltantes(conRoles, configs, c.horarios());
        }
        // Los que sobran quedan en Comodín, a disposición del encargado: no se los fuerza a un puesto.
        Map<Integer, AsignadorService.Presente> quienEs = porNumero(reparto.asignacion(), porId);
        Set<String> deLaRueda = (p.rueda() == null ? List.<PedidoGeneradorDto.Lugar>of() : p.rueda()).stream()
                .flatMap(l -> l.puestos().stream()).map(Nombres::clave).collect(Collectors.toSet());
        // Y en la rueda nadie repite el mismo puesto dos medias horas seguidas (los cambios de arriba lo pueden dejar).
        // Un puesto que abre tarde con una persona hasta el cierre (Fotos) lo hace la misma todo ese rato.
        List<PuestoDto> armado = c.puestos();
        Set<String> hastaElCierre = new HashSet<>();
        for (PedidoGeneradorDto.AbreTarde t : p.abrenTarde() == null ? List.<PedidoGeneradorDto.AbreTarde>of() : p.abrenTarde()) {
            boolean abre = t.tipo() == null || t.tipo() == org.example.laserranitarotaciones.model.entity.TipoHorario.ABRE_TARDE;
            if (!abre || t.hasta() != null || t.personas() != 1 || configs.containsKey(Nombres.clave(t.puesto()))) continue;
            armado = MejoraReparto.unoHastaElCierre(armado, quienEs, pesos, t.puesto(), configs.keySet());
            hastaElCierre.add(Nombres.clave(t.puesto()));
        }
        // Lo que tiene que estar completo (Tirolesa, Cajero) y quedó con menos: cierra uno de prioridad baja y ese completa.
        Set<String> intocables = new HashSet<>(configs.keySet());
        intocables.addAll(hastaElCierre);
        // Y nadie hace un puesto de prioridad baja con su estrella abierta (la cajera vuelve al Cajero, Pecera cierra).
        // Los que no trajeron comida almuerzan con la cantina abierta (si cierra en todos, al final), si a esa hora
        // pueden dejar su lugar.
        Map<Integer, AsignadorService.Presente> sinComida = new HashMap<>();
        for (AsignacionDto a : reparto.asignacion()) {
            AsignadorService.Presente q = a.empleadoId() == null ? null : porId.get(a.empleadoId());
            if (q != null && !q.sinCantina().isEmpty()) sinComida.put(a.numero(), q);
        }
        armado = MejoraReparto.comerConCantina(armado, c.horarios(), sinComida);
        List<PuestoDto> conAyuda = MejoraReparto.sinRepetir(MejoraReparto.completarConBajos(
                MejoraReparto.estrellaAntesQueBajo(armado, quienEs, pesos, intocables), quienEs, pesos, esperados, intocables),
                quienEs, deLaRueda);
        // Y al final otra vez, con los roles y Fotos ya puestos: nada de lo de arriba puede dejar sin cumplir la regla.
        for (RespetoReglas.Equipo e : equipos) conAyuda = RespetoReglas.equipoFijo(conAyuda, segunRegla, e, quienEs, pesos);
        conAyuda = RespetoReglas.conAlmuerzos(conAyuda, regla.conQuietos(intocables), quienEs, pesos, almuerzo(p, c.horarios(), quienEs, conAyuda, intocables));
        // Fotos no se queda con la única cajera si el Cajero está sin nadie.
        Set<String> quedanQuietos = new HashSet<>(intocables);
        for (String x : hastaElCierre) if (RespetoReglas.faltaLoDeSiempre(conAyuda, regla, x, quienEs, pesos)) quedanQuietos.remove(x);
        if (quedanQuietos.size() < intocables.size()) conAyuda = RespetoReglas.aplicar(conAyuda, regla.conQuietos(quedanQuietos), quienEs, pesos);
        conAyuda = RespetoReglas.mitades(MejoraReparto.sinRepetir(conAyuda, quienEs, deLaRueda), regla, quienEs);
        // Un fijo de una persona (Baños) es siempre la misma.
        conAyuda = RespetoReglas.fijosEstables(conAyuda, regla.conQuietos(intocables), quienEs);
        // Con la cobertura resuelta, se ordena quién hace cada lugar: al siguiente del recorrido y sin repetir.
        conAyuda = OrdenRotacion.aplicar(conAyuda, lugares, quienEs, intocables);
        // La Sopladora rota: el que le toca queda en Comodín apenas abre (no siempre el de la Tirolesa).
        TareaService.Sopladora sopladora = tareas.sopladora(java.time.LocalDate.now(),
                pedido.presentes().stream().map(x -> x.empleadoId()).filter(java.util.Objects::nonNull).toList());
        conAyuda = RespetoReglas.sopladoraEnComodin(conAyuda, sopladora.cuantos(), sopladora.costo(), regla.conQuietos(intocables), quienEs);
        if (!conAyuda.equals(c.puestos())) {
            PlanRotacion plan = PlanRotacion.de(c.horarios(), conAyuda);
            c = new CronogramaDto(null, c.nombre(), c.afluencia(), c.horarios(), conAyuda, rotacion.cantidadEmpleados(plan),
                    rotacion.fijos(plan), RolesPuesto.conRoles(rotacion.armarTarjetas(plan), conAyuda, c.horarios(), configs));
            reparto = asignador.conAsignacion(plan, presentes, reparto.asignacion());
        }
        // Los avisos del generador son de cómo está cargado (reglas, horarios): van aparte de los del día.
        List<String> avisos = new ArrayList<>();
        faltantes.forEach(f -> avisos.add(RolesPuesto.aviso(f)));
        // Lo que quedó sin nadie (o con menos gente de la que va) después de probar todo: se pide un refuerzo.
        List<RefuerzoDto> refuerzos = refuerzos(c.puestos(), c.horarios(), esperados);
        if (ajustes.leer().permitirRefuerzos()) {
            refuerzos.forEach(r -> avisos.add(aviso(r)));
        } else {
            refuerzos.forEach(r -> avisos.add(avisoSinRefuerzo(r)));
            c = cerrarVacios(c, configs);
            refuerzos = List.of();
        }
        avisos.addAll(reparto.avisos());
        avisos.addAll(sinComida(c, reparto.asignacion(), presentes));
        return new BorradorDto(c, avisos, reparto.asignacion(), faltantes, refuerzos, borrador.avisos());
    }

    /**
     * Un rol que nadie podía hacer lo cubre el empleado elegido (cualquiera de los que tienen número). Si estaba
     * en otro puesto, se cambia con uno del puesto sin rol. Se vuelven a sacar los avisos del reparto y de roles.
     */
    public BorradorDto cubrirRol(PedidoCubrirRolDto pedido) {
        CronogramaDto viejo = pedido.cronograma();
        if (viejo == null || viejo.puestos() == null || viejo.horarios() == null) throw new ValidacionException("Falta el cronograma.");
        if (pedido.empleadoId() == null) throw new ValidacionException("Elegí quién lo cubre.");
        List<AsignadorService.Presente> presentes = presentes(pedido.presentes());
        Map<Long, AsignadorService.Presente> porId = presentes.stream()
                .collect(Collectors.toMap(AsignadorService.Presente::id, Function.identity()));
        List<AsignacionDto> asignacion = pedido.asignacion() == null ? List.of() : pedido.asignacion();
        AsignacionDto elegido = asignacion.stream().filter(a -> pedido.empleadoId().equals(a.empleadoId())).findFirst()
                .orElseThrow(() -> new ValidacionException("Ese empleado no tiene número en este cronograma."));
        Map<String, RolesPuesto.Config> configs = puestos.roles();
        RolesPuesto.Config config = configs.get(Nombres.clave(pedido.puesto() == null ? "" : pedido.puesto()));
        if (config == null) throw new ValidacionException((pedido.puesto() == null ? "Ese puesto" : pedido.puesto()) + " no tiene roles.");
        String rol = pedido.rol() == null ? "" : pedido.rol();

        Map<Integer, AsignadorService.Presente> conNumero = porNumero(asignacion, porId);
        List<PuestoDto> nuevos = cerrarVaciosBajos(RolesPuesto.cubrir(viejo.puestos(), config, rol, pedido.celdas(),
                elegido.numero(), elegido.nombre(), conNumero, viejo.horarios()), puestos.pesos());

        PlanRotacion planViejo = PlanRotacion.de(viejo.horarios(), viejo.puestos());
        List<String> avisos = new ArrayList<>(pedido.avisos() == null ? List.of() : pedido.avisos());
        asignador.conAsignacion(planViejo, presentes, asignacion).avisos().forEach(avisos::remove);
        RolesPuesto.faltantes(viejo.puestos(), configs, viejo.horarios()).forEach(f -> avisos.remove(RolesPuesto.aviso(f)));
        List<RefuerzoDto> viejos = pedido.refuerzos() == null ? refuerzos(viejo.puestos(), viejo.horarios()) : pedido.refuerzos();
        viejos.forEach(r -> avisos.remove(aviso(r)));

        PlanRotacion plan = PlanRotacion.de(viejo.horarios(), nuevos);
        List<FaltanteRolDto> faltantes = RolesPuesto.faltantes(nuevos, configs, viejo.horarios());
        faltantes.forEach(f -> avisos.add(RolesPuesto.aviso(f)));
        List<RefuerzoDto> refuerzos = refuerzos(nuevos, viejo.horarios(), esperadosDe(viejos, viejo.puestos()));
        boolean permitir = ajustes.leer().permitirRefuerzos();
        refuerzos.forEach(r -> avisos.add(permitir ? aviso(r) : avisoSinRefuerzo(r)));
        avisos.addAll(asignador.conAsignacion(plan, presentes, asignacion).avisos());
        CronogramaDto c = new CronogramaDto(viejo.id(), viejo.nombre(), viejo.afluencia(), viejo.horarios(), nuevos,
                rotacion.cantidadEmpleados(plan), rotacion.fijos(plan),
                RolesPuesto.conRoles(rotacion.armarTarjetas(plan), nuevos, viejo.horarios(), configs));
        return permitir ? new BorradorDto(c, avisos, asignacion, faltantes, refuerzos)
                : new BorradorDto(cerrarVacios(c, configs), avisos, asignacion, faltantes, List.of());
    }

    private static Map<Integer, AsignadorService.Presente> porNumero(List<AsignacionDto> asignacion,
                                                                     Map<Long, AsignadorService.Presente> porId) {
        Map<Integer, AsignadorService.Presente> porNumero = new HashMap<>();
        asignacion.forEach(a -> {
            if (a.empleadoId() != null && porId.containsKey(a.empleadoId())) porNumero.put(a.numero(), porId.get(a.empleadoId()));
        });
        return porNumero;
    }

    /**
     * Un puesto de prioridad baja (Baños) que quedó sin nadie en un horario queda Cerrado ese rato: no se pide
     * refuerzo para él. Los refuerzos son para los puestos importantes.
     */
    static List<PuestoDto> cerrarVaciosBajos(List<PuestoDto> puestos, Map<String, Integer> pesos) {
        List<PuestoDto> resultado = new ArrayList<>();
        for (PuestoDto p : puestos) {
            boolean bajo = !Nombres.noEsPuesto(p.nombre())
                    && pesos.getOrDefault(Nombres.clave(p.nombre()), Prioridad.MEDIA.peso()) < Prioridad.MEDIA.peso();
            if (!bajo || p.celdas().stream().noneMatch(c -> !PlanRotacion.esCerrado(c) && PlanRotacion.empleados(c).isEmpty())) {
                resultado.add(p);
                continue;
            }
            List<String> celdas = p.celdas().stream()
                    .map(c -> !PlanRotacion.esCerrado(c) && PlanRotacion.empleados(c).isEmpty() ? PlanRotacion.CERRADO : c).toList();
            resultado.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(), celdas, p.roles()));
        }
        return resultado;
    }

    /** Los puestos con algún horario sin nadie (ni Cerrado): ahí hace falta un refuerzo. */
    static List<RefuerzoDto> refuerzos(List<PuestoDto> puestos, List<String> horarios) {
        return refuerzos(puestos, horarios, Map.of());
    }

    /**
     * Los puestos con algún horario sin nadie (ni Cerrado), o con menos gente de la esperada (esperados: puesto →
     * cuántos por horario): ahí hace falta un refuerzo.
     */
    static List<RefuerzoDto> refuerzos(List<PuestoDto> puestos, List<String> horarios, Map<String, List<Integer>> esperados) {
        List<RefuerzoDto> refuerzos = new ArrayList<>();
        for (PuestoDto p : puestos) {
            if (Nombres.noEsPuesto(p.nombre())) continue;
            List<Integer> esperado = esperados.getOrDefault(p.nombre(), List.of());
            List<Integer> ks = new ArrayList<>();
            for (int k = 0; k < p.celdas().size() && k < horarios.size(); k++) {
                String celda = p.celdas().get(k);
                if (PlanRotacion.esCerrado(celda)) continue;
                int hay = PlanRotacion.empleados(celda).size();
                if (hay == 0 || (k < esperado.size() && hay < esperado.get(k))) ks.add(k);
            }
            if (!ks.isEmpty()) refuerzos.add(new RefuerzoDto(p.nombre(), ks, ks.stream().map(horarios::get).toList()));
        }
        return refuerzos;
    }

    /**
     * Los turnos del almuerzo y quién puede en cuál: no el que hace (o tiene de estrella) un puesto con ese horario
     * sin almuerzo, ni el que no trajo comida en un turno con la cantina cerrada (si cierra en todos, come al final y
     * no se mueve).
     */
    private static RespetoReglas.Almuerzo almuerzo(PedidoGeneradorDto p, List<String> horarios,
                                                   Map<Integer, AsignadorService.Presente> gente, List<PuestoDto> puestos,
                                                   Set<String> quietos) {
        List<Integer> ks = horariosDeAlmuerzo(horarios, p);
        List<AlmuerzoDto.Bloqueo> bloqueos = AlmuerzoService.validar(p.almuerzo() == null ? null : p.almuerzo().bloqueos());
        List<String> turnos = ks.stream().map(horarios::get).toList();
        return new RespetoReglas.Almuerzo(ks, (n, k) -> {
            AsignadorService.Presente q = gente.get(n);
            if (q == null) return false;
            if (!q.sinCantina().isEmpty()) {
                Set<String> puede = q.puedeComerEn(turnos);
                // Cerrada en todos: come al final y ahí se queda.
                if (puede.size() == 1 && turnos.stream().allMatch(q.sinCantina()::contains)) return false;
                if (!puede.contains(horarios.get(k))) return false;
            }
            // El de la Tirolesa no come con la Tirolesa abierta.
            if (puestos.stream().anyMatch(x -> quietos.contains(Nombres.clave(x.nombre()))
                    && !PlanRotacion.esCerrado(x.celdas().get(k)) && PlanRotacion.empleados(x.celdas().get(k)).contains(n))) return false;
            java.time.LocalTime h = java.time.LocalTime.parse(horarios.get(k));
            Set<String> bloqueados = bloqueos.stream()
                    .filter(b -> b.bloquea(horarios.get(k)))
                    .flatMap(b -> b.puestos().stream()).map(Nombres::clave).collect(Collectors.toSet());
            return gente.get(n).principales().stream().noneMatch(bloqueados::contains) && puestos.stream().noneMatch(x ->
                    bloqueados.contains(Nombres.clave(x.nombre())) && PlanRotacion.empleados(x.celdas().get(k)).contains(n));
        });
    }

    /** Cuántos van como mucho en cada puesto de la regla (los que además tienen un refuerzo, sin tope). */
    private static Map<String, Integer> maximos(PedidoGeneradorDto p, List<List<String>> lugares, Map<String, Integer> fijos) {
        Map<String, Integer> maximos = new HashMap<>(fijos);
        lugares.forEach(l -> l.forEach(x -> maximos.merge(Nombres.clave(x), 1, Integer::sum)));
        for (PedidoGeneradorDto.AbreTarde t : p.abrenTarde() == null ? List.<PedidoGeneradorDto.AbreTarde>of() : p.abrenTarde()) {
            if (t.refuerzo()) maximos.remove(Nombres.clave(t.puesto()));
        }
        return maximos;
    }

    /** Los fijos que en algún horario tienen menos gente (Cajero con uno menos desde las 16): cuántos como mucho. */
    private static Map<String, List<Integer>> topes(PedidoGeneradorDto p, List<String> horarios) {
        Map<String, List<Integer>> topes = new HashMap<>();
        for (PedidoGeneradorDto.AbreTarde t : p.abrenTarde() == null ? List.<PedidoGeneradorDto.AbreTarde>of() : p.abrenTarde()) {
            if (!t.menos() || p.fijos() == null) continue;
            String clave = Nombres.clave(t.puesto());
            int fijos = p.fijos().stream().filter(f -> Nombres.clave(f.puesto()).equals(clave)).mapToInt(PedidoGeneradorDto.Fijo::personas).sum();
            if (fijos <= t.personas()) continue;
            java.time.LocalTime abre = hora(t.abre()), hasta = hora(t.hasta());
            topes.put(clave, horarios.stream().map(java.time.LocalTime::parse)
                    .map(h -> abre != null && !h.isBefore(abre) && (hasta == null || h.isBefore(hasta)) ? fijos - t.personas() : fijos).toList());
        }
        return topes;
    }

    /** Por cada puesto que tiene que estar siempre o tiene roles: cuántos hay en cada horario. */
    private static Map<String, List<Integer>> cuantos(List<PuestoDto> puestos, Map<String, Integer> pesos, Set<String> conRoles) {
        Map<String, List<Integer>> m = new HashMap<>();
        for (PuestoDto p : puestos) {
            String clave = Nombres.clave(p.nombre());
            if (Nombres.noEsPuesto(p.nombre())) continue;
            if (pesos.getOrDefault(clave, Prioridad.MEDIA.peso()) < Prioridad.SIEMPRE.peso() && !conRoles.contains(clave)) continue;
            m.put(p.nombre(), p.celdas().stream().map(c -> PlanRotacion.esCerrado(c) ? 0 : PlanRotacion.empleados(c).size()).toList());
        }
        return m;
    }

    /** Al cubrir un rol a mano: lo que se esperaba donde ya se pedía refuerzo (uno más de los que había). */
    private static Map<String, List<Integer>> esperadosDe(List<RefuerzoDto> refuerzos, List<PuestoDto> puestos) {
        Map<String, List<Integer>> m = new HashMap<>();
        for (RefuerzoDto r : refuerzos) {
            puestos.stream().filter(p -> p.nombre().equals(r.puesto())).findFirst().ifPresent(p -> {
                List<Integer> e = new ArrayList<>();
                for (int k = 0; k < p.celdas().size(); k++) {
                    e.add(r.celdas().contains(k) ? PlanRotacion.empleados(p.celdas().get(k)).size() + 1 : 0);
                }
                m.put(p.nombre(), e);
            });
        }
        return m;
    }

    /** Sin refuerzos: lo que nadie puede cubrir queda cerrado ese rato. */
    private CronogramaDto cerrarVacios(CronogramaDto c, Map<String, RolesPuesto.Config> configs) {
        List<PuestoDto> puestos = c.puestos().stream().map(x -> Nombres.noEsPuesto(x.nombre()) ? x
                : new PuestoDto(x.nombre(), x.nota(), x.iniciaRotacion(), x.celdas().stream()
                        .map(z -> !PlanRotacion.esCerrado(z) && PlanRotacion.empleados(z).isEmpty() ? PlanRotacion.CERRADO : z).toList(), x.roles())).toList();
        PlanRotacion plan = PlanRotacion.de(c.horarios(), puestos);
        return new CronogramaDto(c.id(), c.nombre(), c.afluencia(), c.horarios(), puestos, rotacion.cantidadEmpleados(plan),
                rotacion.fijos(plan), RolesPuesto.conRoles(rotacion.armarTarjetas(plan), puestos, c.horarios(), configs));
    }

    private static String avisoSinRefuerzo(RefuerzoDto r) {
        return "Falta gente en " + r.puesto() + " a las " + RotacionService.enumerar(r.horas()) + ".";
    }

    static String aviso(RefuerzoDto r) {
        return "Falta gente en " + r.puesto() + " a las " + RotacionService.enumerar(r.horas()) + ": pedí un refuerzo.";
    }

    /**
     * Los que no trajeron comida: con la cantina cerrada en todos los turnos, se avisa a qué hora come cada uno (y si
     * no se pudo dejarlo para el último). Si abre en algún turno y no se lo pudo pasar ahí, también se avisa.
     */
    private static List<String> sinComida(CronogramaDto c, List<AsignacionDto> asignacion, List<AsignadorService.Presente> presentes) {
        List<AsignadorService.Presente> sin = presentes.stream().filter(q -> !q.sinCantina().isEmpty()).toList();
        if (sin.isEmpty()) return List.of();
        PuestoDto descanso = c.puestos().stream().filter(x -> Nombres.esDescanso(x.nombre())).findFirst().orElse(null);
        if (descanso == null) return List.of();
        Map<Integer, Integer> cuando = new HashMap<>();
        List<String> turnos = new ArrayList<>();
        for (int k = 0; k < descanso.celdas().size(); k++) {
            for (int n : PlanRotacion.empleados(descanso.celdas().get(k))) cuando.putIfAbsent(n, k);
            if (!PlanRotacion.empleados(descanso.celdas().get(k)).isEmpty()) turnos.add(c.horarios().get(k));
        }
        List<String> avisos = new ArrayList<>();
        for (AsignadorService.Presente q : sin) {
            Integer numero = asignacion.stream().filter(a -> q.id().equals(a.empleadoId())).map(AsignacionDto::numero).findFirst().orElse(null);
            Integer k = numero == null ? null : cuando.get(numero);
            if (k == null) continue;
            String hora = c.horarios().get(k);
            boolean cerradaSiempre = turnos.stream().allMatch(q.sinCantina()::contains);
            if (cerradaSiempre) {
                avisos.add(q.nombre() + " no trajo comida y la cantina está cerrada: almuerza a las " + hora
                        + (hora.equals(turnos.get(turnos.size() - 1)) ? " (al final)." : ", no se pudo dejarlo para el final."));
            } else if (q.sinCantina().contains(hora)) {
                avisos.add(q.nombre() + " no trajo comida y almuerza a las " + hora
                        + ", con la cantina cerrada: no se pudo pasarlo a un turno con la cantina abierta.");
            }
        }
        return avisos;
    }

    /** Las posiciones de los turnos de almuerzo: los elegidos o, si no hay, la franja (desde y hasta incluidos). */
    private static List<Integer> horariosDeAlmuerzo(List<String> horarios, PedidoGeneradorDto p) {
        List<String> turnos = AlmuerzoService.validarTurnos(p.almuerzo() == null ? null : p.almuerzo().turnos());
        java.time.LocalTime desde = hora(p.descansoDesde()), hasta = hora(p.descansoHasta());
        List<Integer> ks = new ArrayList<>();
        for (int k = 0; k < horarios.size(); k++) {
            java.time.LocalTime h = java.time.LocalTime.parse(horarios.get(k));
            if (!turnos.isEmpty() ? turnos.contains(horarios.get(k))
                    : desde != null && hasta != null && !h.isBefore(desde) && !h.isAfter(hasta)) ks.add(k);
        }
        return ks;
    }

    private static java.time.LocalTime hora(String texto) {
        return texto == null || texto.isBlank() ? null : ImportadorExcelService.parsearHora(texto);
    }

    private static List<List<String>> celdas(List<PuestoDto> puestos) {
        return puestos.stream().map(PuestoDto::celdas).toList();
    }

    /** id del empleado → los roles que sabe (RolesPuesto.clave). */
    private Map<Long, Set<String>> sabeRoles(List<PresenteDto> pedidos) {
        Map<Long, Set<String>> roles = new HashMap<>();
        empleados.buscar(pedidos.stream().map(PresenteDto::empleadoId).toList()).forEach(e -> roles.put(e.id(),
                (e.roles() == null ? List.<org.example.laserranitarotaciones.model.dto.RolSabidoDto>of() : e.roles()).stream()
                        .map(r -> RolesPuesto.clave(r.puesto(), r.rol())).collect(Collectors.toSet())));
        return roles;
    }

    /**
     * Los que no trajeron comida, con las horas del día en que la cantina está cerrada: almuerzan en otro turno (si
     * cierra en todos, en el último).
     */
    private static List<AsignadorService.Presente> conCantina(List<AsignadorService.Presente> presentes, List<PresenteDto> pedidos,
                                                              AlmuerzoDto almuerzo, List<String> horarios) {
        if (almuerzo == null) return presentes;
        Set<String> cerrada = horarios.stream().filter(almuerzo::cerradaEn).collect(Collectors.toSet());
        if (cerrada.isEmpty()) return presentes;
        Set<Long> sinComida = pedidos.stream().filter(p -> !p.trajo()).map(PresenteDto::empleadoId).collect(Collectors.toSet());
        return presentes.stream().map(q -> sinComida.contains(q.id()) ? q.conCantinaCerrada(cerrada) : q).toList();
    }

    private List<AsignadorService.Presente> presentes(List<PresenteDto> pedidos) {
        if (pedidos == null || pedidos.isEmpty()) throw new ValidacionException("Marcá quién vino hoy.");
        Map<Long, EmpleadoDto> porId = empleados.buscar(pedidos.stream().map(PresenteDto::empleadoId).toList())
                .stream().collect(Collectors.toMap(EmpleadoDto::id, Function.identity()));

        List<AsignadorService.Presente> presentes = new ArrayList<>();
        for (PresenteDto p : pedidos) {
            EmpleadoDto e = porId.get(p.empleadoId());
            if (e == null) throw new NoEncontradoException("Uno de los empleados ya no existe. Recargá la página.");
            if (e.enEntrenamiento()) continue; // acompaña a otro: no ocupa un número
            Set<String> sabe = claves(e.puedeHacer()); // con los grupos ya cambiados por sus puestos
            Set<String> hoy = p.puestosHoy() == null ? new HashSet<>(sabe) : claves(p.puestosHoy());
            hoy.retainAll(sabe);
            presentes.add(new AsignadorService.Presente(e.id(), e.nombreCorto(), sabe, hoy, claves(e.principales())));
        }
        if (presentes.isEmpty()) throw new ValidacionException("Vinieron sólo empleados en entrenamiento.");
        return presentes;
    }

    private static Set<String> claves(List<String> nombres) {
        return nombres.stream().map(Nombres::clave).collect(Collectors.toCollection(HashSet::new));
    }
}
