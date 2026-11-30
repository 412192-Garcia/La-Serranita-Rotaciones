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

/** El almuerzo de siempre (Configuración): si abre la cantina y qué puestos no almuerzan en qué horario. */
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
        a.getBloqueos().clear();
        bloqueos.forEach(b -> a.getBloqueos().add(String.join("+", b.puestos()) + "|" + b.desde() + "|" + b.hasta()));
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
            LocalTime desde = ImportadorExcelService.parsearHora(b.desde());
            LocalTime hasta = ImportadorExcelService.parsearHora(b.hasta());
            if (desde == null || hasta == null) throw new ValidacionException("Falta desde qué hora o hasta qué hora no almuerzan.");
            if (!hasta.isAfter(desde)) throw new ValidacionException("El horario sin almuerzo tiene que terminar después de empezar.");
            limpios.add(new AlmuerzoDto.Bloqueo(List.copyOf(puestos.values()), RotacionService.formatear(desde), RotacionService.formatear(hasta)));
        }
        return limpios;
    }

    private static AlmuerzoDto aDto(AjustesAlmuerzo a) {
        List<AlmuerzoDto.Bloqueo> bloqueos = new ArrayList<>();
        for (String guardado : a.getBloqueos()) {
            String[] partes = guardado.split("\\|", -1);
            if (partes.length < 3) continue;
            bloqueos.add(new AlmuerzoDto.Bloqueo(Arrays.stream(partes[0].split("\\+")).filter(s -> !s.isBlank()).toList(), partes[1], partes[2]));
        }
        return new AlmuerzoDto(a.isCantinaAbierta(), bloqueos);
    }
}
