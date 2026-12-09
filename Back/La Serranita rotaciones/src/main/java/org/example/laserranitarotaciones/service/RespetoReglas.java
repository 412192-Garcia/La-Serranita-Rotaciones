package org.example.laserranitarotaciones.service;

import org.example.laserranitarotaciones.model.PlanRotacion;
import org.example.laserranitarotaciones.model.dto.PuestoDto;
import org.example.laserranitarotaciones.model.entity.Prioridad;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * La regla manda: los pasos que acomodan a la gente (estrellas, lo que sabe cada uno, roles) no pueden dejar cerrado
 * algo que la regla abre mientras haya cómo cubrirlo. Cada horario se compara con lo que pide la regla y, si no se
 * cumple, se reparte de nuevo la gente de ese horario: lo más importante primero, sólo con quien lo sabe y hoy puede,
 * moviendo a los menos posibles. Antes, los almuerzos se acomodan para que no quede un hueco a las 12 con gente libre a las 13.
 */
final class RespetoReglas {

    private static final int FALTA = 10_000;
    private static final int NO_PUEDE = 100_000_000;

    /**
     * pedido: lo que armó el generador con la regla (cuántos van en cada celda y qué puestos hace una misma persona).
     * lugares: los de la regla, para abrir los que se cerraron por falta de gente si al final sobra alguien.
     * fijos: clave del puesto → cuántos van, para completarlos también con los que sobran (en el almuerzo).
     * topes: clave del puesto → cuántos como mucho en cada horario (el Cajero con uno menos desde las 16).
     * maximos: clave del puesto → cuántos como mucho todo el día (los de la rueda y los fijos, sin los refuerzos).
     * juntos: los puestos que en alguna regla hace una misma persona (Travesía, Búsqueda y Laberinto), en claves: si
     * uno queda sin nadie, lo suma el que está en los otros.
     * quietos: de esos puestos no se mueve a nadie (Tirolesa, Show, Fotos hasta el cierre).
     */
    record Regla(List<PuestoDto> pedido, List<List<String>> lugares, Map<String, Integer> fijos, Map<String, List<Integer>> topes,
                 Map<String, Integer> maximos, List<Set<String>> juntos, Set<String> quietos) {

        Regla conQuietos(Set<String> otros) {
            return new Regla(pedido, lugares, fijos, topes, maximos, juntos, otros);
        }
    }

    /** Una persona que hace esas filas a la vez; si es extra, sólo se usa con los que sobran. */
    private record Asiento(Set<Integer> filas, boolean extra) {
    }

    private RespetoReglas() {
    }

    static List<PuestoDto> aplicar(List<PuestoDto> puestos, Regla regla, Map<Integer, AsignadorService.Presente> gente,
                                   Map<String, Integer> pesos) {
        return aplicar(puestos, regla, gente, pesos, Set.of());
    }

    /** rehacer: los horarios que se reparten de nuevo sí o sí (les cambió quién almuerza). */
    private static List<PuestoDto> aplicar(List<PuestoDto> puestos, Regla regla, Map<Integer, AsignadorService.Presente> gente,
                                           Map<String, Integer> pesos, Set<Integer> rehacer) {
        int total = puestos.isEmpty() ? 0 : puestos.get(0).celdas().size();
        Map<String, Integer> fila = new HashMap<>();
        for (int f = 0; f < puestos.size(); f++) fila.put(Nombres.clave(puestos.get(f).nombre()), f);
        Set<String> rueda = regla.lugares().stream().flatMap(List::stream).map(Nombres::clave).collect(Collectors.toSet());
        List<List<String>> celdas = new ArrayList<>();
        puestos.forEach(p -> celdas.add(new ArrayList<>(p.celdas())));
        List<Set<Integer>> comodin = new ArrayList<>();
        boolean cambio = false;
        Map<Integer, Set<Integer>> anterior = new HashMap<>();
        for (int k = 0; k < total; k++) {
            Map<Integer, Set<Integer>> donde = new LinkedHashMap<>();
            Set<Integer> almuerzan = new TreeSet<>();
            for (int f = 0; f < puestos.size(); f++) {
                for (int n : numeros(celdas.get(f).get(k))) {
                    if (Nombres.esDescanso(puestos.get(f).nombre())) almuerzan.add(n);
                    Set<Integer> suyas = donde.computeIfAbsent(n, x -> new TreeSet<>());
                    if (!Nombres.noEsPuesto(puestos.get(f).nombre())) suyas.add(f);
                }
            }
            donde.keySet().removeAll(almuerzan);
            donde.keySet().removeIf(n -> !gente.containsKey(n));
            // El que se quedó sin celda (se cerró lo suyo y no había fila de Comodín) también está disponible.
            for (int n : new TreeSet<>(gente.keySet())) {
                if (almuerzan.contains(n) || donde.containsKey(n)) continue;
                donde.put(n, new TreeSet<>());
                cambio = true;
            }
            int[] pide = new int[puestos.size()];
            List<Asiento> asientos = asientos(regla, fila, k, pide, pesos);
            Map<Integer, Set<Integer>> nuevo = repartir(puestos, regla, donde, asientos, pide, gente, pesos, rueda, anterior);
            if (rehacer.contains(k) || puntos(nuevo, puestos, pide, gente, pesos) > puntos(donde, puestos, pide, gente, pesos)) {
                cambio = true;
                for (int f = 0; f < puestos.size(); f++) {
                    if (Nombres.noEsPuesto(puestos.get(f).nombre())) continue;
                    Set<Integer> aca = new TreeSet<>();
                    for (Map.Entry<Integer, Set<Integer>> e : nuevo.entrySet()) if (e.getValue().contains(f)) aca.add(e.getKey());
                    boolean cerrado = PlanRotacion.esCerrado(celdas.get(f).get(k)) || pide[f] == 0
                            || peso(pesos, puestos.get(f)) < Prioridad.MEDIA.peso();
                    celdas.get(f).set(k, !aca.isEmpty() ? texto(aca) : cerrado ? PlanRotacion.CERRADO : "");
                }
                donde = nuevo;
            }
            Set<Integer> sobran = new TreeSet<>();
            donde.forEach((n, filas) -> {
                if (filas.isEmpty()) sobran.add(n);
            });
            comodin.add(sobran);
            anterior = donde;
        }
        if (!cambio) return puestos;
        List<String> textoComodin = comodin.stream().map(RespetoReglas::texto).toList();
        boolean falta = puestos.stream().noneMatch(p -> Nombres.esLibre(p.nombre())) && textoComodin.stream().anyMatch(t -> !t.isEmpty());
        List<PuestoDto> nuevos = new ArrayList<>();
        for (int f = 0; f < puestos.size(); f++) {
            PuestoDto p = puestos.get(f);
            if (falta && Nombres.esDescanso(p.nombre())) {
                nuevos.add(new PuestoDto(Nombres.LIBRE, null, false, textoComodin));
                falta = false;
            }
            nuevos.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(),
                    Nombres.esLibre(p.nombre()) ? textoComodin : celdas.get(f), p.roles()));
        }
        if (falta) nuevos.add(new PuestoDto(Nombres.LIBRE, null, false, textoComodin));
        return nuevos;
    }

    /**
     * Si el que quedó quieto en un puesto (Fotos) sabe algo que tiene que estar siempre y en algún horario está sin
     * cubrir (es la única cajera): ahí no puede quedarse quieto.
     */
    static boolean faltaLoDeSiempre(List<PuestoDto> puestos, Regla regla, String quieto, Map<Integer, AsignadorService.Presente> gente,
                                    Map<String, Integer> pesos) {
        PuestoDto suyo = puestos.stream().filter(p -> Nombres.clave(p.nombre()).equals(quieto)).findFirst().orElse(null);
        if (suyo == null) return false;
        for (PuestoDto p : puestos) {
            String clave = Nombres.clave(p.nombre());
            Integer van = regla.fijos().get(clave);
            if (van == null || peso(pesos, p) < Prioridad.SIEMPRE.peso()) continue;
            for (int k = 0; k < p.celdas().size(); k++) {
                List<Integer> tope = regla.topes().get(clave);
                if (numeros(p.celdas().get(k)).size() >= (tope == null ? van : tope.get(k))) continue;
                for (int n : numeros(suyo.celdas().get(k))) if (gente.containsKey(n) && gente.get(n).hoy().contains(clave)) return true;
            }
        }
        return false;
    }

    /** El equipo de un puesto que abre tarde y sigue hasta el cierre (Tirolesa): cuántos van y quién tiene un rol ahí. */
    record Equipo(String clave, int personas, Set<Integer> conRol) {
    }

    /**
     * La Tirolesa no rota: desde que abre hasta el cierre están siempre los mismos, tantos como se pidieron. Se eligen
     * los que más están ahí, con su estrella o su rol; los demás pasan a Comodín (y de ahí a lo que falte).
     */
    static List<PuestoDto> equipoFijo(List<PuestoDto> puestos, List<PuestoDto> pedido, Equipo equipo,
                                      Map<Integer, AsignadorService.Presente> gente, Map<String, Integer> pesos) {
        PuestoDto suyo = puestos.stream().filter(p -> Nombres.clave(p.nombre()).equals(equipo.clave())).findFirst().orElse(null);
        PuestoDto segun = pedido.stream().filter(p -> Nombres.clave(p.nombre()).equals(equipo.clave())).findFirst().orElse(null);
        PuestoDto descanso = puestos.stream().filter(p -> Nombres.esDescanso(p.nombre())).findFirst().orElse(null);
        if (suyo == null || segun == null) return puestos;
        List<Integer> abierto = new ArrayList<>();
        for (int k = 0; k < segun.celdas().size(); k++) if (!numeros(segun.celdas().get(k)).isEmpty()) abierto.add(k);
        Map<Integer, Integer> valor = new HashMap<>();
        gente.forEach((n, q) -> {
            if (!q.hoy().contains(equipo.clave())) return;
            int v = q.principales().contains(equipo.clave()) ? 300 : 0;
            if (equipo.conRol().contains(n)) v += 40;
            // Se deja para otra cosa al que sabe algo que pocos saben y tiene que estar siempre (Cajero), o tiene otra estrella.
            for (String otra : q.hoy()) {
                if (!otra.equals(equipo.clave()) && pesos.getOrDefault(otra, Prioridad.MEDIA.peso()) >= Prioridad.SIEMPRE.peso()) v -= 100;
            }
            for (String otra : q.principales()) if (!otra.equals(equipo.clave())) v -= 100;
            for (int k : abierto) {
                if (numeros(suyo.celdas().get(k)).contains(n)) v += 10;
                if (descanso != null && numeros(descanso.celdas().get(k)).contains(n)) v -= 60;
            }
            valor.put(n, v);
        });
        Set<Integer> elegidos = valor.keySet().stream()
                .sorted(java.util.Comparator.comparingInt((Integer n) -> -valor.get(n)).thenComparingInt(n -> n))
                .limit(equipo.personas()).collect(Collectors.toCollection(TreeSet::new));
        List<PuestoDto> nuevos = new ArrayList<>();
        for (PuestoDto p : puestos) {
            List<String> celdas = new ArrayList<>(p.celdas());
            for (int k : abierto) {
                if (Nombres.esDescanso(p.nombre())) break;
                Set<Integer> aca = new TreeSet<>(numeros(celdas.get(k)));
                if (p == suyo) {
                    aca = new TreeSet<>(elegidos);
                    if (descanso != null) aca.removeAll(numeros(descanso.celdas().get(k)));
                    celdas.set(k, texto(aca));
                } else if (aca.removeAll(elegidos)) {
                    celdas.set(k, texto(aca));
                }
            }
            nuevos.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(), celdas, p.roles()));
        }
        return nuevos;
    }

    /** En qué horarios se puede almorzar y quién no puede en cuál (los de un puesto con horario sin almuerzo). */
    record Almuerzo(List<Integer> horarios, java.util.function.BiPredicate<Integer, Integer> puede) {
    }

    /**
     * Acomoda los almuerzos y después aplica la regla: mientras pasar a alguien a otro turno (o cambiarlo con otro)
     * cubra más de lo que pide la regla, se lo pasa. Así no falta gente a las 12 con otros libres a las 13.
     */
    static List<PuestoDto> conAlmuerzos(List<PuestoDto> puestos, Regla regla, Map<Integer, AsignadorService.Presente> gente,
                                        Map<String, Integer> pesos, Almuerzo almuerzo) {
        int descanso = -1;
        Map<String, Integer> fila = new HashMap<>();
        for (int f = 0; f < puestos.size(); f++) {
            fila.put(Nombres.clave(puestos.get(f).nombre()), f);
            if (Nombres.esDescanso(puestos.get(f).nombre())) descanso = f;
        }
        if (descanso < 0 || almuerzo.horarios().size() < 2) return aplicar(puestos, regla, gente, pesos);
        Set<String> rueda = regla.lugares().stream().flatMap(List::stream).map(Nombres::clave).collect(Collectors.toSet());
        Map<Integer, Set<Integer>> comen = new LinkedHashMap<>();
        Map<Integer, Map<String, Long>> yaVisto = new HashMap<>();
        for (int k : almuerzo.horarios()) {
            comen.put(k, new TreeSet<>(numeros(puestos.get(descanso).celdas().get(k))));
            yaVisto.put(k, new HashMap<>());
        }
        java.util.function.BiFunction<Integer, Set<Integer>, Long> valor = (k, almuerzan) ->
                yaVisto.get(k).computeIfAbsent(texto(almuerzan), x -> {
                    Map<Integer, Set<Integer>> donde = new LinkedHashMap<>();
                    for (int n : new TreeSet<>(gente.keySet())) if (!almuerzan.contains(n)) donde.put(n, new TreeSet<>());
                    for (int f = 0; f < puestos.size(); f++) {
                        if (Nombres.noEsPuesto(puestos.get(f).nombre())) continue;
                        for (int n : numeros(puestos.get(f).celdas().get(k))) if (donde.containsKey(n)) donde.get(n).add(f);
                    }
                    int[] pide = new int[puestos.size()];
                    List<Asiento> asientos = asientos(regla, fila, k, pide, pesos);
                    return puntos(repartir(puestos, regla, donde, asientos, pide, gente, pesos, rueda, Map.of()), puestos, pide, gente, pesos);
                });
        Set<Integer> tocados = new TreeSet<>();
        // Primero, el que almuerza en un horario que no puede (Baños de 12 a 13) pasa al mejor que sí puede.
        for (int k : almuerzo.horarios()) {
            for (int n : List.copyOf(comen.get(k))) {
                if (almuerzo.puede().test(n, k)) continue;
                Integer mejor = null;
                long mejorValor = Long.MIN_VALUE;
                for (int b : almuerzo.horarios()) {
                    if (b == k || !almuerzo.puede().test(n, b)) continue;
                    long v = valor.apply(k, sin(comen.get(k), n)) + valor.apply(b, con(comen.get(b), n));
                    if (v > mejorValor) {
                        mejorValor = v;
                        mejor = b;
                    }
                }
                if (mejor != null) pasar(comen, tocados, k, sin(comen.get(k), n), mejor, con(comen.get(mejor), n));
            }
        }
        for (int vuelta = 0; vuelta < gente.size() * 2; vuelta++) {
            long mejor = 0;
            Runnable cambio = null;
            for (int a : almuerzo.horarios()) {
                for (int b : almuerzo.horarios()) {
                    if (a == b) continue;
                    long ahora = valor.apply(a, comen.get(a)) + valor.apply(b, comen.get(b));
                    for (int n : comen.get(a)) {
                        if (!almuerzo.puede().test(n, b)) continue;
                        Set<Integer> sinN = sin(comen.get(a), n), conN = con(comen.get(b), n);
                        long gana = valor.apply(a, sinN) + valor.apply(b, conN) - ahora;
                        if (gana > mejor) {
                            mejor = gana;
                            cambio = () -> pasar(comen, tocados, a, sinN, b, conN);
                        }
                        for (int m : comen.get(b)) {
                            if (a > b || !almuerzo.puede().test(m, a)) continue;
                            Set<Integer> enA = con(sinN, m), enB = sin(conN, m);
                            long ganaCambio = valor.apply(a, enA) + valor.apply(b, enB) - ahora;
                            if (ganaCambio > mejor) {
                                mejor = ganaCambio;
                                cambio = () -> pasar(comen, tocados, a, enA, b, enB);
                            }
                        }
                    }
                }
            }
            if (cambio == null) break;
            cambio.run();
        }
        if (tocados.isEmpty()) return aplicar(puestos, regla, gente, pesos);
        List<PuestoDto> nuevos = new ArrayList<>();
        for (int f = 0; f < puestos.size(); f++) {
            PuestoDto p = puestos.get(f);
            List<String> celdas = new ArrayList<>(p.celdas());
            for (int k : tocados) {
                Set<Integer> aca = new TreeSet<>(numeros(celdas.get(k)));
                if (f == descanso) celdas.set(k, texto(comen.get(k)));
                else if (aca.removeAll(comen.get(k))) celdas.set(k, texto(aca));
            }
            nuevos.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(), celdas, p.roles()));
        }
        return aplicar(nuevos, regla, gente, pesos, tocados);
    }

    private static void pasar(Map<Integer, Set<Integer>> comen, Set<Integer> tocados, int a, Set<Integer> enA, int b, Set<Integer> enB) {
        comen.put(a, enA);
        comen.put(b, enB);
        tocados.add(a);
        tocados.add(b);
    }

    private static Set<Integer> sin(Set<Integer> s, int n) {
        Set<Integer> otro = new TreeSet<>(s);
        otro.remove(n);
        return otro;
    }

    private static Set<Integer> con(Set<Integer> s, int n) {
        Set<Integer> otro = new TreeSet<>(s);
        otro.add(n);
        return otro;
    }

    /**
     * Un fijo de una persona (Baños) lo hace siempre la misma: la que más está ahí. Si en un horario lo hace otro y ella
     * está libre (en Comodín), se cambian. Si ella está en otro puesto que el otro sabe, también.
     */
    static List<PuestoDto> fijosEstables(List<PuestoDto> puestos, Regla regla, Map<Integer, AsignadorService.Presente> gente) {
        List<List<String>> celdas = new ArrayList<>();
        puestos.forEach(p -> celdas.add(new ArrayList<>(p.celdas())));
        int total = puestos.isEmpty() ? 0 : puestos.get(0).celdas().size();
        int comodin = -1;
        for (int f = 0; f < puestos.size(); f++) if (Nombres.esLibre(puestos.get(f).nombre())) comodin = f;
        boolean cambio = false;
        for (int f = 0; f < puestos.size(); f++) {
            String clave = Nombres.clave(puestos.get(f).nombre());
            if (regla.fijos().getOrDefault(clave, 0) != 1 || regla.quietos().contains(clave)) continue;
            Map<Integer, Integer> veces = new HashMap<>();
            for (int k = 0; k < total; k++) for (int n : numeros(celdas.get(f).get(k))) veces.merge(n, 1, Integer::sum);
            Integer dueno = veces.entrySet().stream().max(Map.Entry.<Integer, Integer>comparingByValue().thenComparing(Map.Entry::getKey, java.util.Comparator.reverseOrder()))
                    .map(Map.Entry::getKey).orElse(null);
            if (dueno == null || !gente.containsKey(dueno) || !gente.get(dueno).hoy().contains(clave)) continue;
            for (int k = 0; k < total; k++) {
                List<Integer> aca = numeros(celdas.get(f).get(k));
                if (aca.size() != 1 || aca.get(0).equals(dueno)) continue;
                int otro = aca.get(0);
                int kk = k;
                List<Integer> deEl = new ArrayList<>();
                for (int g = 0; g < puestos.size(); g++) if (numeros(celdas.get(g).get(kk)).contains(dueno)) deEl.add(g);
                // Libre (Comodín o sin celda), o en un solo puesto que el otro sabe; nunca mientras almuerza.
                boolean libre = deEl.isEmpty() || (deEl.size() == 1 && deEl.get(0) == comodin);
                boolean cambiable = deEl.size() == 1 && !Nombres.noEsPuesto(puestos.get(deEl.get(0)).nombre())
                        && !regla.quietos().contains(Nombres.clave(puestos.get(deEl.get(0)).nombre()))
                        && gente.containsKey(otro) && gente.get(otro).hoy().contains(Nombres.clave(puestos.get(deEl.get(0)).nombre()));
                if (!libre && !cambiable) continue;
                celdas.get(f).set(k, String.valueOf(dueno));
                if (!deEl.isEmpty()) {
                    int g = deEl.get(0);
                    Set<Integer> alla = new TreeSet<>(numeros(celdas.get(g).get(k)));
                    alla.remove(dueno);
                    alla.add(otro);
                    celdas.get(g).set(k, texto(alla));
                } else if (comodin >= 0) {
                    celdas.get(comodin).set(k, texto(con(new TreeSet<>(numeros(celdas.get(comodin).get(k))), otro)));
                }
                cambio = true;
            }
        }
        if (!cambio) return puestos;
        List<PuestoDto> nuevos = new ArrayList<>();
        for (int f = 0; f < puestos.size(); f++) {
            PuestoDto p = puestos.get(f);
            nuevos.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(), celdas.get(f), p.roles()));
        }
        return nuevos;
    }

    /**
     * La Sopladora la hacen los que están en Comodín apenas abre. Para que no sea siempre el mismo (el de la Tirolesa,
     * que está libre hasta que abre), primero se elige a quién le toca (costo: el que hace más que no la hace, menos) y,
     * si no está en Comodín, se cambia con uno de los de Comodín mientras ese esté libre desde que abre: el elegido pasa
     * a Comodín y el otro hace su puesto (si lo sabe). No se toca un fijo (Cajero, Baños) ni lo que no se mueve.
     * cuantos: cuántos van a la Sopladora; costo: por id de empleado (los que no están no la hacen).
     */
    static List<PuestoDto> sopladoraEnComodin(List<PuestoDto> puestos, int cuantos, Map<Long, Integer> costo, Regla regla,
                                              Map<Integer, AsignadorService.Presente> gente) {
        int comodin = -1;
        for (int f = 0; f < puestos.size(); f++) if (Nombres.esLibre(puestos.get(f).nombre())) comodin = f;
        if (comodin < 0 || cuantos <= 0 || puestos.get(comodin).celdas().isEmpty()) return puestos;
        List<List<String>> celdas = new ArrayList<>();
        puestos.forEach(p -> celdas.add(new ArrayList<>(p.celdas())));
        Set<Integer> alAbrir = new TreeSet<>(numeros(celdas.get(comodin).get(0)));
        int van = Math.min(cuantos, alAbrir.size());
        java.util.function.ToIntFunction<Integer> costoDe = n -> gente.get(n) == null ? Integer.MAX_VALUE
                : costo.getOrDefault(gente.get(n).id(), Integer.MAX_VALUE);
        List<Integer> candidatos = gente.keySet().stream().filter(n -> costo.containsKey(gente.get(n).id()))
                .sorted(java.util.Comparator.comparingInt(costoDe).thenComparing(n -> !alAbrir.contains(n)).thenComparing(n -> n))
                .toList();
        // Los de Comodín que pueden dejar el lugar: primero los que la hicieron hace menos.
        List<Integer> cambiables = new ArrayList<>(alAbrir);
        cambiables.sort(java.util.Comparator.comparingInt(costoDe).reversed().thenComparing(n -> n));
        int final_comodin = comodin;
        int elegidos = 0;
        boolean cambio = false;
        for (int n : candidatos) {
            if (elegidos >= van) break;
            if (alAbrir.contains(n)) {
                if (cambiables.remove((Integer) n)) elegidos++;
                continue;
            }
            for (int c : new ArrayList<>(cambiables)) {
                if (!cambiar(celdas, puestos, final_comodin, n, c, regla, gente)) continue;
                cambiables.remove((Integer) c);
                elegidos++;
                cambio = true;
                break;
            }
        }
        if (!cambio) return puestos;
        List<PuestoDto> nuevos = new ArrayList<>();
        for (int f = 0; f < puestos.size(); f++) {
            PuestoDto p = puestos.get(f);
            nuevos.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(), celdas.get(f), p.roles()));
        }
        return nuevos;
    }

    /** n pasa a Comodín y c a lo de n, desde que abre mientras c siga en Comodín y sepa lo de n. Si no se puede al abrir, nada. */
    private static boolean cambiar(List<List<String>> celdas, List<PuestoDto> puestos, int comodin, int n, int c, Regla regla,
                                   Map<Integer, AsignadorService.Presente> gente) {
        int total = celdas.get(comodin).size();
        int k = 0;
        for (; k < total; k++) {
            if (!numeros(celdas.get(comodin).get(k)).contains(c)) break;
            List<Integer> deN = new ArrayList<>();
            for (int g = 0; g < celdas.size(); g++) if (numeros(celdas.get(g).get(k)).contains(n)) deN.add(g);
            if (deN.size() != 1) break;
            int g = deN.get(0);
            String clave = Nombres.clave(puestos.get(g).nombre());
            if (g == comodin || Nombres.noEsPuesto(puestos.get(g).nombre()) || regla.quietos().contains(clave)
                    || regla.fijos().containsKey(clave) || gente.get(c) == null || !gente.get(c).hoy().contains(clave)) break;
            Set<Integer> alla = new TreeSet<>(numeros(celdas.get(g).get(k)));
            alla.remove(n);
            alla.add(c);
            celdas.get(g).set(k, texto(alla));
            Set<Integer> aca = new TreeSet<>(numeros(celdas.get(comodin).get(k)));
            aca.remove(c);
            aca.add(n);
            celdas.get(comodin).set(k, texto(aca));
        }
        return k > 0;
    }

    /**
     * Dos personas para tres puestos: el del medio va mitad y mitad. Si uno hace Búsqueda y Laberinto y otro sólo
     * Travesía, y en alguna regla va Travesía con Búsqueda, los dos cuidan Búsqueda. No si la regla de hoy ya dice que
     * los dos puestos son de uno y el tercero del otro.
     */
    static List<PuestoDto> mitades(List<PuestoDto> puestos, Regla regla, Map<Integer, AsignadorService.Presente> gente) {
        Set<Set<String>> deHoy = regla.lugares().stream()
                .map(l -> l.stream().map(Nombres::clave).collect(Collectors.toSet())).collect(Collectors.toSet());
        List<List<String>> celdas = new ArrayList<>();
        puestos.forEach(p -> celdas.add(new ArrayList<>(p.celdas())));
        boolean cambio = false;
        int total = puestos.isEmpty() ? 0 : puestos.get(0).celdas().size();
        for (int k = 0; k < total; k++) {
            Map<Integer, Set<Integer>> donde = new LinkedHashMap<>();
            for (int f = 0; f < puestos.size(); f++) {
                if (Nombres.noEsPuesto(puestos.get(f).nombre())) continue;
                for (int n : numeros(celdas.get(f).get(k))) donde.computeIfAbsent(n, x -> new TreeSet<>()).add(f);
            }
            for (Set<Integer> unidas : List.copyOf(donde.values())) {
                Set<String> claves = claves(unidas, puestos);
                if (unidas.size() != 2 || !regla.juntos().contains(claves) || deHoy.contains(claves)) continue;
                for (int medio : unidas) {
                    String clave = Nombres.clave(puestos.get(medio).nombre());
                    if (numeros(celdas.get(medio).get(k)).size() != 1) continue;
                    for (Map.Entry<Integer, Set<Integer>> e : donde.entrySet()) {
                        AsignadorService.Presente q = gente.get(e.getKey());
                        if (e.getValue().size() != 1 || q == null || !q.hoy().contains(clave)) continue;
                        Set<String> con = claves(e.getValue(), puestos);
                        con.add(clave);
                        if (con.size() != 2 || !regla.juntos().contains(con)) continue;
                        celdas.get(medio).set(k, texto(con(new TreeSet<>(numeros(celdas.get(medio).get(k))), e.getKey())));
                        cambio = true;
                        break;
                    }
                }
            }
        }
        if (!cambio) return puestos;
        List<PuestoDto> nuevos = new ArrayList<>();
        for (int f = 0; f < puestos.size(); f++) {
            PuestoDto p = puestos.get(f);
            nuevos.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(), celdas.get(f), p.roles()));
        }
        return nuevos;
    }

    private static Set<String> claves(Set<Integer> filas, List<PuestoDto> puestos) {
        return filas.stream().map(f -> Nombres.clave(puestos.get(f).nombre())).collect(Collectors.toCollection(java.util.HashSet::new));
    }

    /** Los asientos que pide la regla en ese horario; en pide queda cuántos van en cada fila. */
    private static List<Asiento> asientos(Regla regla, Map<String, Integer> fila, int k, int[] pide,
                                          Map<String, Integer> pesos) {
        Map<Integer, Set<Integer>> porNumero = new LinkedHashMap<>();
        for (PuestoDto p : regla.pedido()) {
            Integer f = fila.get(Nombres.clave(p.nombre()));
            if (f == null || Nombres.noEsPuesto(p.nombre())) continue;
            String clave = Nombres.clave(p.nombre());
            List<Integer> tope = regla.topes().get(clave);
            // Con más gente que la regla, el generador pone de a dos en la rueda: los de más van a Comodín.
            int maximo = tope != null ? tope.get(k) : regla.maximos().getOrDefault(clave, Integer.MAX_VALUE);
            for (int n : numeros(p.celdas().get(k))) {
                if (pide[f] >= maximo) break;
                pide[f]++;
                porNumero.computeIfAbsent(n, x -> new TreeSet<>()).add(f);
            }
        }
        List<Asiento> asientos = new ArrayList<>();
        porNumero.values().forEach(s -> asientos.add(new Asiento(s, false)));
        regla.fijos().forEach((clave, personas) -> {
            Integer f = fila.get(clave);
            List<Integer> tope = regla.topes().get(clave);
            int van = tope == null ? personas : tope.get(k);
            // Lo que tiene que estar siempre no queda sin nadie ni en el almuerzo: ese no es "si sobra alguien".
            boolean siempre = pesos.getOrDefault(clave, Prioridad.MEDIA.peso()) >= Prioridad.SIEMPRE.peso();
            for (; f != null && pide[f] < van; pide[f]++) asientos.add(new Asiento(Set.of(f), !siempre || pide[f] > 0));
        });
        for (List<String> l : regla.lugares()) {
            Set<Integer> vacias = new TreeSet<>();
            for (String x : l) {
                Integer f = fila.get(Nombres.clave(x));
                if (f != null && pide[f] == 0) vacias.add(f);
            }
            vacias.forEach(f -> pide[f] = 1);
            if (!vacias.isEmpty()) asientos.add(new Asiento(vacias, true));
        }
        return asientos;
    }

    /**
     * El mejor reparto del horario: como lo pide la regla o, si así queda algo sin cubrir, uniendo en una persona los
     * puestos que en alguna regla van juntos (Travesía, Búsqueda y Laberinto) para que la otra cubra lo que falta.
     */
    private static Map<Integer, Set<Integer>> repartir(List<PuestoDto> puestos, Regla regla, Map<Integer, Set<Integer>> donde,
                                                       List<Asiento> asientos, int[] pide, Map<Integer, AsignadorService.Presente> gente,
                                                       Map<String, Integer> pesos, Set<String> rueda, Map<Integer, Set<Integer>> anterior) {
        Map<Integer, Set<Integer>> mejor = repartirCon(puestos, regla, donde, asientos, pide, gente, pesos, rueda, anterior);
        long puntos = puntos(mejor, puestos, pide, gente, pesos);
        for (Set<String> juntos : regla.juntos()) {
            boolean falta = false;
            for (int f = 0; f < pide.length; f++) {
                int esta = f;
                falta |= pide[f] > 0 && mejor.values().stream().noneMatch(x -> x.contains(esta));
            }
            if (!falta) break;
            Set<Integer> unidas = new TreeSet<>();
            List<Asiento> otros = new ArrayList<>();
            boolean extra = true;
            for (Asiento a : asientos) {
                if (a.filas().stream().allMatch(f -> juntos.contains(Nombres.clave(puestos.get(f).nombre())))) {
                    unidas.addAll(a.filas());
                    extra &= a.extra();
                } else {
                    otros.add(a);
                }
            }
            if (asientos.size() - otros.size() < 2) continue;
            otros.add(new Asiento(unidas, extra));
            Map<Integer, Set<Integer>> variante = repartirCon(puestos, regla, donde, otros, pide, gente, pesos, rueda, anterior);
            long suyos = puntos(variante, puestos, pide, gente, pesos);
            if (suyos > puntos) {
                mejor = variante;
                puntos = suyos;
            }
        }
        return mejor;
    }

    private static Map<Integer, Set<Integer>> repartirCon(List<PuestoDto> puestos, Regla regla, Map<Integer, Set<Integer>> donde,
                                                       List<Asiento> asientos, int[] pide, Map<Integer, AsignadorService.Presente> gente,
                                                       Map<String, Integer> pesos, Set<String> rueda, Map<Integer, Set<Integer>> anterior) {
        Map<Integer, Set<Integer>> nuevo = new LinkedHashMap<>();
        int[] quedan = pide.clone();
        List<Integer> libres = new ArrayList<>();
        donde.forEach((n, filas) -> {
            boolean quieto = filas.stream().anyMatch(f -> regla.quietos().contains(Nombres.clave(puestos.get(f).nombre())));
            nuevo.put(n, quieto ? filas : new TreeSet<>());
            if (!quieto) libres.add(n);
            else filas.forEach(f -> quedan[f]--);
        });
        List<Asiento> faltan = new ArrayList<>();
        for (Asiento a : asientos) {
            Set<Integer> filas = new TreeSet<>();
            for (int f : a.filas()) {
                if (regla.quietos().contains(Nombres.clave(puestos.get(f).nombre())) || quedan[f] <= 0) continue;
                quedan[f]--;
                filas.add(f);
            }
            if (!filas.isEmpty()) faltan.add(new Asiento(filas, a.extra()));
        }
        ubicar(puestos, faltan, libres, donde, nuevo, gente, pesos, rueda, anterior);
        // Los que van juntos y nadie puede hacer juntos: por separado, con los que sobran.
        List<Asiento> sueltos = new ArrayList<>();
        for (Asiento a : faltan) if (a.filas().size() > 1) a.filas().forEach(f -> sueltos.add(new Asiento(Set.of(f), a.extra())));
        ubicar(puestos, sueltos, libres, donde, nuevo, gente, pesos, rueda, anterior);
        // Y el que quedó en uno de los que van juntos hace también los otros que sabe.
        for (Asiento s : new ArrayList<>(sueltos)) {
            for (Asiento a : faltan) {
                if (!a.filas().containsAll(s.filas())) continue;
                int f = s.filas().iterator().next();
                for (Map.Entry<Integer, Set<Integer>> e : nuevo.entrySet()) {
                    if (e.getValue().isEmpty() || e.getValue().contains(f) || !a.filas().containsAll(e.getValue())
                            || !gente.get(e.getKey()).hoy().contains(Nombres.clave(puestos.get(f).nombre()))) continue;
                    e.getValue().add(f);
                    break;
                }
                break;
            }
        }
        // Lo que sigue sin nadie y en alguna regla va junto con lo de otro: lo suma ese (Travesía y Búsqueda, y Laberinto).
        for (int f = 0; f < puestos.size(); f++) {
            int esta = f;
            String clave = Nombres.clave(puestos.get(f).nombre());
            if (pide[f] == 0 || nuevo.values().stream().anyMatch(x -> x.contains(esta))) continue;
            for (Set<String> juntos : regla.juntos()) {
                if (!juntos.contains(clave)) continue;
                Map.Entry<Integer, Set<Integer>> quien = nuevo.entrySet().stream()
                        .filter(e -> !e.getValue().isEmpty() && gente.get(e.getKey()).hoy().contains(clave)
                                && e.getValue().stream().allMatch(x -> juntos.contains(Nombres.clave(puestos.get(x).nombre()))))
                        .min(java.util.Comparator.comparingInt(e -> e.getValue().size())).orElse(null);
                if (quien == null) continue;
                Set<Integer> suyas = new TreeSet<>(quien.getValue());
                suyas.add(f);
                nuevo.put(quien.getKey(), suyas);
                break;
            }
        }
        return nuevo;
    }

    /** Reparto óptimo de esos asientos entre los libres; lo que se ocupa sale de las dos listas. */
    private static void ubicar(List<PuestoDto> puestos, List<Asiento> asientos, List<Integer> libres, Map<Integer, Set<Integer>> donde,
                               Map<Integer, Set<Integer>> nuevo, Map<Integer, AsignadorService.Presente> gente,
                               Map<String, Integer> pesos, Set<String> rueda, Map<Integer, Set<Integer>> anterior) {
        if (asientos.isEmpty() || libres.isEmpty()) return;
        int n = asientos.size() + libres.size();
        int[][] costo = new int[n][n];
        Set<Set<Integer>> vistos = new java.util.HashSet<>();
        for (int i = 0; i < asientos.size(); i++) {
            // El segundo de un puesto vale un poco menos: antes que dos en el Cajero, uno en la Casa del zorrito.
            int falta = falta(asientos.get(i), puestos, pesos);
            Arrays.fill(costo[i], vistos.add(asientos.get(i).filas()) || asientos.get(i).extra() ? falta : falta / 10 * 9);
            for (int j = 0; j < libres.size(); j++) {
                costo[i][j] = costo(asientos.get(i), libres.get(j), puestos, donde, gente, rueda, anterior);
            }
        }
        int[] reparto = Hungaro.resolver(costo);
        List<Asiento> listos = new ArrayList<>();
        List<Integer> usados = new ArrayList<>();
        for (int i = 0; i < asientos.size(); i++) {
            int j = reparto[i];
            if (j >= libres.size() || costo[i][j] >= NO_PUEDE) continue;
            nuevo.put(libres.get(j), new TreeSet<>(asientos.get(i).filas()));
            listos.add(asientos.get(i));
            usados.add(libres.get(j));
        }
        // De a uno: puede haber dos asientos iguales (Cajero x2) y sólo uno ocupado.
        listos.forEach(asientos::remove);
        libres.removeAll(usados);
    }

    private static int falta(Asiento a, List<PuestoDto> puestos, Map<String, Integer> pesos) {
        int peso = a.filas().stream().mapToInt(f -> peso(pesos, puestos.get(f))).sum();
        return a.extra() ? 1_000 + peso : Math.min(peso, 5_000) * FALTA;
    }

    /** Los que menos se mueven; cada uno en su estrella y en la rueda sin repetir. Siempre menos que una falta. */
    private static int costo(Asiento a, int n, List<PuestoDto> puestos, Map<Integer, Set<Integer>> donde,
                             Map<Integer, AsignadorService.Presente> gente, Set<String> rueda, Map<Integer, Set<Integer>> anterior) {
        AsignadorService.Presente q = gente.get(n);
        int c = 200;
        for (int f : a.filas()) {
            String clave = Nombres.clave(puestos.get(f).nombre());
            if (!q.hoy().contains(clave)) return NO_PUEDE;
            boolean antes = anterior.getOrDefault(n, Set.of()).contains(f);
            if (q.principales().contains(clave)) c -= 80;
            else if (antes && rueda.contains(clave)) c += 45;
            if (antes && !rueda.contains(clave)) c -= 30;
        }
        if (!a.filas().equals(donde.get(n))) c += 40;
        return Math.max(0, c);
    }

    /** Cuánto se cumple la regla: suma lo cubierto por quien puede. Nadie en lo que no puede. */
    private static long puntos(Map<Integer, Set<Integer>> donde, List<PuestoDto> puestos, int[] pide,
                               Map<Integer, AsignadorService.Presente> gente, Map<String, Integer> pesos) {
        long puntos = 0;
        int[] hay = new int[puestos.size()];
        for (Map.Entry<Integer, Set<Integer>> e : donde.entrySet()) {
            for (int f : e.getValue()) {
                boolean puede = gente.get(e.getKey()).hoy().contains(Nombres.clave(puestos.get(f).nombre()));
                if (puede && ++hay[f] <= pide[f]) puntos += peso(pesos, puestos.get(f)) * (hay[f] == 1 ? 10L : 9L);
                else puntos -= puede ? 1 : 1_000_000;
            }
        }
        return puntos;
    }

    private static List<Integer> numeros(String celda) {
        return PlanRotacion.esCerrado(celda) ? List.of() : PlanRotacion.empleados(celda);
    }

    private static String texto(Set<Integer> numeros) {
        return numeros.stream().map(String::valueOf).collect(Collectors.joining("-"));
    }

    private static int peso(Map<String, Integer> pesos, PuestoDto p) {
        return pesos.getOrDefault(Nombres.clave(p.nombre()), Prioridad.MEDIA.peso());
    }
}
