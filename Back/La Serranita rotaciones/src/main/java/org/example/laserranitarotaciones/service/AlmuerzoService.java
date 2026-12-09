package org.example.laserranitarotaciones.service;

import lombok.RequiredArgsConstructor;
import org.example.laserranitarotaciones.model.dto.AlmuerzoDto;
import org.example.laserranitarotaciones.model.entity.AjustesAlmuerzo;
import org.example.laserranitarotaciones.repository.AjustesAlmuerzoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** El almuerzo de siempre (Configuración): en qué turnos abre la cantina y qué puestos no almuerzan en qué horario. */
@Service
@RequiredArgsConstructor
public class AlmuerzoService {

    private final AjustesAlmuerzoRepository repositorio;

    @Transactional(readOnly = true)
    public AlmuerzoDto leer() {
        return repositorio.findById(AjustesAlmuerzo.ID).map(AlmuerzoService::aDto).orElse(new AlmuerzoDto(true, List.of()));
    }

    @Transactional
    public AlmuerzoDto guardar(AlmuerzoDto dto) {
        List<AlmuerzoDto.Bloqueo> bloqueos = validar(dto == null ? null : dto.bloqueos());
        AjustesAlmuerzo a = repositorio.findById(AjustesAlmuerzo.ID).orElseGet(AjustesAlmuerzo::new);
        a.setCantinaAbierta(dto == null || dto.cantina());
        a.getCantinaCerrada().clear();
        a.getCantinaCerrada().addAll(validarTurnos(dto == null ? null : dto.cantinaCerrada()));
        // Cerrada en algún turno: lo que manda es la lista (cantinaAbierta queda para los de antes).
        if (!a.getCantinaCerrada().isEmpty()) a.setCantinaAbierta(true);
        a.getBloqueos().clear();
        bloqueos.forEach(b -> a.getBloqueos().add(String.join("+", b.puestos()) + "|" + (b.solo() ? "SOLO" : "NO") + "|"
                + String.join(",", b.turnos())));
        a.getTurnos().clear();
        a.getTurnos().addAll(validarTurnos(dto == null ? null : dto.turnos()));
        return aDto(repositorio.save(a));
    }

    /**
     * Cada bloqueo con al menos un puesto (sin repetir) y un horario que tiene sentido ("12:00" a "13:00"). También
     * lo usa el generador para lo que llega al generar el día.
     */
    static List<AlmuerzoDto.Bloqueo> validar(List<AlmuerzoDto.Bloqueo> bloqueos) {
        List<AlmuerzoDto.Bloqueo> limpios = new ArrayList<>();
        for (AlmuerzoDto.Bloqueo b : bloqueos == null ? List.<AlmuerzoDto.Bloqueo>of() : bloqueos) {
            if (b == null) continue;
            Map<String, String> puestos = new LinkedHashMap<>();
            for (String p : b.puestos() == null ? List.<String>of() : b.puestos()) {
                if (p != null && !p.isBlank()) puestos.putIfAbsent(Nombres.clave(p), p.trim());
            }
            if (puestos.isEmpty()) throw new ValidacionException("Elegí al menos un puesto para cada horario sin almuerzo.");
            List<String> turnos;
            if (b.turnos() != null && !b.turnos().isEmpty()) {
                turnos = validarTurnos(b.turnos());
            } else {
                // Los de antes: de desde a hasta (hasta no incluido), de a media hora (si cae en un cuarto, lo cuenta).
                LocalTime desde = ImportadorExcelService.parsearHora(b.desde());
                LocalTime hasta = ImportadorExcelService.parsearHora(b.hasta());
                if (desde == null || hasta == null) throw new ValidacionException("Elegí en qué turnos.");
                if (!hasta.isAfter(desde)) throw new ValidacionException("El horario sin almuerzo tiene que terminar después de empezar.");
                turnos = new ArrayList<>();
                for (LocalTime h = desde; h.isBefore(hasta); h = h.plusMinutes(30)) turnos.add(RotacionService.formatear(h));
            }
            if (turnos.isEmpty()) throw new ValidacionException("Elegí en qué turnos.");
            LocalTime primero = LocalTime.parse(turnos.get(0)), ultimo = LocalTime.parse(turnos.get(turnos.size() - 1));
            limpios.add(new AlmuerzoDto.Bloqueo(List.copyOf(puestos.values()), RotacionService.formatear(primero),
                    RotacionService.formatear(ultimo.plusMinutes(30)), b.solo(), turnos));
        }
        return limpios;
    }

    /** Las horas de los turnos, sin repetir y en orden ("12:00", "13:30"). */
    static List<String> validarTurnos(List<String> turnos) {
        java.util.TreeSet<LocalTime> horas = new java.util.TreeSet<>();
        for (String t : turnos == null ? List.<String>of() : turnos) {
            LocalTime h = ImportadorExcelService.parsearHora(t);
            if (h == null) throw new ValidacionException("\"" + t + "\" no es un horario de almuerzo.");
            horas.add(h);
        }
        return horas.stream().map(RotacionService::formatear).toList();
    }

    private static AlmuerzoDto aDto(AjustesAlmuerzo a) {
        List<AlmuerzoDto.Bloqueo> bloqueos = new ArrayList<>();
        for (String guardado : a.getBloqueos()) {
            String[] partes = guardado.split("\\|", -1);
            if (partes.length < 3) continue;
            List<String> puestos = Arrays.stream(partes[0].split("\\+")).filter(s -> !s.isBlank()).toList();
            boolean nuevo = partes[1].equals("SOLO") || partes[1].equals("NO");
            AlmuerzoDto.Bloqueo b = nuevo
                    ? new AlmuerzoDto.Bloqueo(puestos, null, null, partes[1].equals("SOLO"), Arrays.stream(partes[2].split(",")).filter(s -> !s.isBlank()).toList())
                    : new AlmuerzoDto.Bloqueo(puestos, partes[1], partes[2]);
            try {
                bloqueos.addAll(validar(List.of(b)));
            } catch (ValidacionException e) {
                // Uno guardado roto no impide leer los demás.
            }
        }
        return new AlmuerzoDto(a.isCantinaAbierta(), bloqueos, List.copyOf(a.getTurnos()), List.copyOf(a.getCantinaCerrada()));
    }
}
