package org.example.laserranitarotaciones.controller;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.example.laserranitarotaciones.model.dto.AlmuerzoDto;
import org.example.laserranitarotaciones.service.AlmuerzoService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/almuerzo")
@RequiredArgsConstructor
public class AlmuerzoController {

    private final AlmuerzoService almuerzo;

    @Operation(summary = "El almuerzo de siempre: si abre la cantina y qué puestos no almuerzan en qué horario")
    @GetMapping
    public AlmuerzoDto leer() {
        return almuerzo.leer();
    }

    @Operation(summary = "Guarda el almuerzo de siempre")
    @PutMapping
    public AlmuerzoDto guardar(@RequestBody AlmuerzoDto dto) {
        return almuerzo.guardar(dto);
    }
}
