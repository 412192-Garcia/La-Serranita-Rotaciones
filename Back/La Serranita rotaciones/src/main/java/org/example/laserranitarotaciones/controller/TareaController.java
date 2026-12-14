package org.example.laserranitarotaciones.controller;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.example.laserranitarotaciones.model.dto.CantidadesPesadasDto;
import org.example.laserranitarotaciones.model.dto.PedidoTareasDto;
import org.example.laserranitarotaciones.model.dto.TareaAsignadaDto;
import org.example.laserranitarotaciones.model.dto.TareaDto;
import org.example.laserranitarotaciones.model.dto.TareaHechaDto;
import org.example.laserranitarotaciones.model.dto.TareaHistorialDto;
import org.example.laserranitarotaciones.service.TareaService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/tareas")
@RequiredArgsConstructor
public class TareaController {

    private final TareaService tareas;

    @GetMapping
    public List<TareaDto> listar() {
        return tareas.listar();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TareaDto crear(@RequestBody TareaDto dto) {
        return tareas.crear(dto);
    }

    @Operation(summary = "Cuántos hacen la Sopladora y la Plancha según cuántos vinieron")
    @GetMapping("/cantidades")
    public CantidadesPesadasDto cantidades() {
        return tareas.cantidades();
    }

    @Operation(summary = "Guarda cuántos hacen la Sopladora y la Plancha según cuántos vinieron")
    @PutMapping("/cantidades")
    public CantidadesPesadasDto guardarCantidades(@RequestBody CantidadesPesadasDto dto) {
        return tareas.guardarCantidades(dto);
    }

    @PutMapping("/{id}")
    public TareaDto actualizar(@PathVariable Long id, @RequestBody TareaDto dto) {
        return tareas.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminar(@PathVariable Long id) {
        tareas.eliminar(id);
    }

    @Operation(summary = "Las tareas que hizo un empleado en los últimos días (60 por defecto), de lo más nuevo a lo más viejo")
    @GetMapping("/historial/{empleadoId}")
    public List<TareaHistorialDto> historial(@PathVariable Long empleadoId, @RequestParam(defaultValue = "60") int dias) {
        return tareas.historial(empleadoId, dias);
    }

    @Operation(summary = "Reparte las tareas (de apertura, pesadas y de cierre) entre los que vinieron, evitando repetir con los días anteriores")
    @PostMapping("/repartir")
    public List<TareaAsignadaDto> repartir(@RequestBody PedidoTareasDto pedido) {
        return tareas.repartir(pedido);
    }

    @Operation(summary = "Guarda quién hizo cada tarea ese día (reemplaza lo de esa fecha)")
    @PutMapping("/hechas/{fecha}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void guardarHechas(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                              @RequestBody List<TareaHechaDto> hechas) {
        tareas.guardarHechas(fecha, hechas);
    }
}
