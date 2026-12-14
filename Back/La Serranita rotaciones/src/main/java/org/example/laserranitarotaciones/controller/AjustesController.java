package org.example.laserranitarotaciones.controller;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.example.laserranitarotaciones.model.dto.AjustesDto;
import org.example.laserranitarotaciones.service.AjustesService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ajustes")
@RequiredArgsConstructor
public class AjustesController {

    private final AjustesService ajustes;

    @Operation(summary = "Los ajustes generales: si se piden refuerzos y si se muestran siempre las subtareas")
    @GetMapping
    public AjustesDto leer() {
        return ajustes.leer();
    }

    @Operation(summary = "Guarda los ajustes generales")
    @PutMapping
    public AjustesDto guardar(@RequestBody AjustesDto dto) {
        return ajustes.guardar(dto);
    }
}
