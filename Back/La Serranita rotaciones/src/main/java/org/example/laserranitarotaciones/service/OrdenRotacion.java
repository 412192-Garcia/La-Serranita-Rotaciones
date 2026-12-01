package org.example.laserranitarotaciones.service;

import org.example.laserranitarotaciones.model.PlanRotacion;
import org.example.laserranitarotaciones.model.dto.PuestoDto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Ordena las rotaciones con la cobertura ya resuelta: en cada horario los lugares ocupados quedan igual y sólo se
 * cambia quién hace cada uno. Cada persona pasa al siguiente puesto abierto del recorrido, sin repetir ni ir y volver,
 * siempre que lo sepa y hoy pueda. Los fijos, las estrellas, los quietos (Tirolesa, Show, Fotos) y los que almuerzan no
 * se tocan.
 */
final class OrdenRotacion {

    private static final int NO_PUEDE = 10_000_000;
    private static final int REPITE = 20_000;
    private static final int REPITE_TRAS_ALMORZAR = 3_000;
    private static final int IDA_Y_VUELTA = 400;
    /** Lo que cuesta como mucho un salto: menos que una ida y vuelta. */
    private static final int SALTO = 300;
    private static final int PASADAS = 30;

    private final int total;
    private final int[] posicion;
    private final int largo;
    private final Map<Integer, AsignadorService.Presente> gente;
    private final List<String> claves;
    private final List<Integer> personas;
    /** Por horario, qué filas hace cada uno (vacío si no está en ninguna). */
    private final List<Map<Integer, Set<Integer>>> hace = new ArrayList<>();
    private final List<Set<Integer>> almuerzan = new ArrayList<>();
    /** Por horario, los que pueden cambiar de lugar entre ellos. */
    private final List<List<Integer>> mueven = new ArrayList<>();
    /** pasos[k][desde][hasta]: cuántos puestos abiertos hay que avanzar en el recorrido. */
    private final int[][][] pasos;

    private OrdenRotacion(List<PuestoDto> puestos, List<List<String>> lugares, Map<Integer, AsignadorService.Presente> gente,
                          Set<String> quietos) {
        this.gente = gente;
        this.personas = new ArrayList<>(new TreeSet<>(gente.keySet()));
        this.total = puestos.isEmpty() ? 0 : puestos.get(0).celdas().size();
        this.claves = puestos.stream().map(p -> Nombres.clave(p.nombre())).toList();
        Set<String> recorrido = new LinkedHashSet<>();
        lugares.forEach(l -> l.forEach(x -> {
            if (claves.contains(Nombres.clave(x))) recorrido.add(Nombres.clave(x));
        }));
        List<String> orden = new ArrayList<>(recorrido);
        this.largo = orden.size();
        this.posicion = claves.stream().mapToInt(orden::indexOf).toArray();
        this.pasos = new int[total][largo][largo];
        for (int k = 0; k < total; k++) {
            Map<Integer, Set<Integer>> aca = new TreeMap<>();
            personas.forEach(n -> aca.put(n, new TreeSet<>()));
            Set<Integer> comen = new TreeSet<>();
            boolean[] abierto = new boolean[largo];
            for (int f = 0; f < puestos.size(); f++) {
                String celda = puestos.get(f).celdas().get(k);
                if (PlanRotacion.esCerrado(celda)) continue;
                for (int n : PlanRotacion.empleados(celda)) {
                    if (Nombres.esDescanso(puestos.get(f).nombre())) comen.add(n);
                    if (Nombres.noEsPuesto(puestos.get(f).nombre()) || !aca.containsKey(n)) continue;
                    aca.get(n).add(f);
                    if (posicion[f] >= 0) abierto[posicion[f]] = true;
                }
            }
            hace.add(aca);
            almuerzan.add(comen);
            List<Integer> libres = new ArrayList<>();
            aca.forEach((n, filas) -> {
                if (filas.isEmpty() || filas.stream().anyMatch(f -> posicion[f] < 0 || quietos.contains(claves.get(f))
                        || gente.get(n).principales().contains(claves.get(f)))) return;
                libres.add(n);
            });
            mueven.add(libres);
            for (int a = 0; a < largo; a++) {
                int p = 0;
                for (int d = 1; d < largo; d++) {
                    int b = (a + d) % largo;
                    if (abierto[b]) p++;
                    pasos[k][a][b] = Math.max(1, p);
                }
            }
        }
    }

    static List<PuestoDto> aplicar(List<PuestoDto> puestos, List<List<String>> lugares,
                                   Map<Integer, AsignadorService.Presente> gente, Set<String> quietos) {
        OrdenRotacion como = new OrdenRotacion(puestos, lugares, gente, quietos);
        if (como.largo < 2) return puestos;
        long antes = como.costoTotal();
        // Dos puntos de partida: lo que hay, y todos avanzando al siguiente desde el primer horario.
        como.mejorar();
        OrdenRotacion otro = new OrdenRotacion(puestos, lugares, gente, quietos);
        for (int k = 0; k < otro.total; k++) otro.acomodar(k, false);
        otro.mejorar();
        OrdenRotacion mejor = otro.costoTotal() < como.costoTotal() ? otro : como;
        return mejor.costoTotal() < antes ? mejor.escribir(puestos) : puestos;
    }

    private void mejorar() {
        long actual = costoTotal();
        for (int vuelta = 0; vuelta < PASADAS; vuelta++) {
            for (int k = 0; k < total; k++) acomodar(k, true);
            for (int k = total - 1; k >= 0; k--) acomodar(k, true);
            long nuevo = costoTotal();
            if (nuevo >= actual) {
                // Trabado: se prueba cambiando a dos personas entre sí desde un horario en adelante.
                if (!cambiarTramos()) return;
                nuevo = costoTotal();
            }
            actual = nuevo;
        }
    }

    /** El mejor reparto de los lugares de ese horario, mirando de dónde viene cada uno y (si mirarDespues) a dónde va. */
    private void acomodar(int k, boolean mirarDespues) {
        List<Integer> quienes = mueven.get(k);
        int n = quienes.size();
        if (n < 2) return;
        List<Set<Integer>> asientos = quienes.stream().map(x -> hace.get(k).get(x)).toList();
        int[][] costo = new int[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) costo[i][j] = local(quienes.get(i), k, asientos.get(j), mirarDespues);
        }
        int[] r = Hungaro.resolver(costo);
        long antes = 0, despues = 0;
        for (int i = 0; i < n; i++) {
            antes += costo[i][i];
            despues += costo[i][r[i]];
        }
        if (despues >= antes) return;
        for (int i = 0; i < n; i++) hace.get(k).put(quienes.get(i), asientos.get(r[i]));
    }

    /** Dos personas se cambian todo lo que les queda de rotación desde un horario, si así mejora. */
    private boolean cambiarTramos() {
        boolean mejoro = false;
        for (int x = 0; x < personas.size(); x++) {
            for (int y = x + 1; y < personas.size(); y++) {
                int a = personas.get(x), b = personas.get(y);
                for (int k = 1; k < total; k++) {
                    long antes = costoDe(a) + costoDe(b);
                    List<Integer> tocados = cambiarDesde(a, b, k);
                    if (tocados.isEmpty()) continue;
                    if (costoDe(a) + costoDe(b) < antes) mejoro = true;
                    else tocados.forEach(t -> cambiar(a, b, t));
                }
            }
        }
        return mejoro;
    }

    private List<Integer> cambiarDesde(int a, int b, int desde) {
        List<Integer> tocados = new ArrayList<>();
        for (int k = desde; k < total; k++) {
            if (!mueven.get(k).contains(a) || !mueven.get(k).contains(b)) continue;
            if (!puede(a, hace.get(k).get(b)) || !puede(b, hace.get(k).get(a))) continue;
            cambiar(a, b, k);
            tocados.add(k);
        }
        return tocados;
    }

    private void cambiar(int a, int b, int k) {
        Set<Integer> suyo = hace.get(k).get(a);
        hace.get(k).put(a, hace.get(k).get(b));
        hace.get(k).put(b, suyo);
    }

    private boolean puede(int n, Set<Integer> filas) {
        return filas.stream().allMatch(f -> gente.get(n).hoy().contains(claves.get(f)));
    }

    /** Lo que cuesta que esté ahí en ese horario: el paso que llega, el que sale y las idas y vueltas que lo tocan. */
    private int local(int n, int k, Set<Integer> filas, boolean mirarDespues) {
        if (!puede(n, filas)) return NO_PUEDE;
        int antes = previo(n, k), costo = 0;
        if (antes >= 0) {
            costo += paso(hace.get(antes).get(n), filas, antes, k);
            int dos = previo(n, antes);
            if (dos >= 0) costo += idaYVuelta(hace.get(dos).get(n), filas);
        }
        if (!mirarDespues) return costo;
        int luego = siguiente(n, k);
        if (luego >= 0) {
            costo += paso(filas, hace.get(luego).get(n), k, luego);
            if (antes >= 0) costo += idaYVuelta(hace.get(antes).get(n), hace.get(luego).get(n));
            int dos = siguiente(n, luego);
            if (dos >= 0) costo += idaYVuelta(filas, hace.get(dos).get(n));
        }
        return costo;
    }

    private long costoTotal() {
        return personas.stream().mapToLong(this::costoDe).sum();
    }

    private long costoDe(int n) {
        long costo = 0;
        for (int k = 0; k < total; k++) if (enRueda(n, k)) costo += local(n, k, hace.get(k).get(n), false);
        return costo;
    }

    /** El horario anterior en que estuvo en la rueda, salteando sólo el almuerzo; -1 si venía de otra cosa. */
    private int previo(int n, int k) {
        int j = k - 1;
        while (j >= 0 && almuerzan.get(j).contains(n)) j--;
        return j >= 0 && enRueda(n, j) ? j : -1;
    }

    private int siguiente(int n, int k) {
        int j = k + 1;
        while (j < total && almuerzan.get(j).contains(n)) j++;
        return j < total && enRueda(n, j) ? j : -1;
    }

    private boolean enRueda(int n, int k) {
        Set<Integer> filas = hace.get(k).get(n);
        return !filas.isEmpty() && filas.stream().allMatch(f -> posicion[f] >= 0
                && !gente.get(n).principales().contains(claves.get(f)));
    }

    private int paso(Set<Integer> desde, Set<Integer> hasta, int antes, int k) {
        if (comparten(desde, hasta)) return k == antes + 1 ? REPITE : REPITE_TRAS_ALMORZAR;
        // De los que van juntos se sale por el último y se entra por el primero.
        int p = largo;
        for (int b : hasta) {
            int masCorto = largo;
            for (int a : desde) masCorto = Math.min(masCorto, pasos[k][posicion[a]][posicion[b]]);
            p = Math.min(p, masCorto);
        }
        return Math.min(SALTO, (p - 1) * (p - 1) * 10);
    }

    private static int idaYVuelta(Set<Integer> primero, Set<Integer> tercero) {
        return comparten(primero, tercero) ? IDA_Y_VUELTA : 0;
    }

    private static boolean comparten(Set<Integer> a, Set<Integer> b) {
        return a.stream().anyMatch(b::contains);
    }

    private List<PuestoDto> escribir(List<PuestoDto> puestos) {
        List<List<String>> celdas = new ArrayList<>();
        puestos.forEach(p -> celdas.add(new ArrayList<>(p.celdas())));
        for (int k = 0; k < total; k++) {
            Map<Integer, Set<Integer>> porFila = new HashMap<>();
            for (int n : mueven.get(k)) for (int f : hace.get(k).get(n)) porFila.computeIfAbsent(f, x -> new TreeSet<>()).add(n);
            for (Map.Entry<Integer, Set<Integer>> e : porFila.entrySet()) {
                // Los que no se mueven (estrella) siguen en su celda.
                Set<Integer> aca = new TreeSet<>(PlanRotacion.empleados(celdas.get(e.getKey()).get(k)));
                aca.removeAll(mueven.get(k));
                aca.addAll(e.getValue());
                celdas.get(e.getKey()).set(k, aca.stream().map(String::valueOf).collect(Collectors.joining("-")));
            }
        }
        List<PuestoDto> nuevos = new ArrayList<>();
        for (int f = 0; f < puestos.size(); f++) {
            PuestoDto p = puestos.get(f);
            nuevos.add(new PuestoDto(p.nombre(), p.nota(), p.iniciaRotacion(), celdas.get(f), p.roles()));
        }
        return nuevos;
    }
}
