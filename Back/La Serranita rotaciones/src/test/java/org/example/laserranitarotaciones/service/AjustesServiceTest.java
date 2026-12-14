package org.example.laserranitarotaciones.service;

import org.example.laserranitarotaciones.model.dto.AjustesDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AjustesServiceTest {

    @Autowired
    private AjustesService ajustes;

    @Test
    void losRefuerzosVienenApagadosYSePuedenPrender() {
        assertThat(ajustes.leer().permitirRefuerzos()).isFalse();
        assertThat(ajustes.guardar(new AjustesDto(true)).permitirRefuerzos()).isTrue();
        assertThat(ajustes.leer().permitirRefuerzos()).isTrue();
    }

    @Test
    void lasSubtareasSiempreSeGuardanYNoSeBorranAlGuardarSoloLosRefuerzos() {
        boolean refuerzos = ajustes.leer().permitirRefuerzos();
        try {
            assertThat(ajustes.guardar(new AjustesDto(refuerzos, true)).subtareasSiempre()).isTrue();
            // Lo de antes (sólo refuerzos) no lo apaga.
            assertThat(ajustes.guardar(new AjustesDto(refuerzos)).subtareasSiempre()).isTrue();
            assertThat(ajustes.guardar(new AjustesDto(refuerzos, false)).subtareasSiempre()).isFalse();
        } finally {
            ajustes.guardar(new AjustesDto(refuerzos, false));
        }
    }

    @Autowired
    private AlmuerzoService almuerzo;

    @Test
    void losTurnosDeAlmuerzoSeGuardanEnOrdenYSinRepetir() {
        var guardado = almuerzo.guardar(new org.example.laserranitarotaciones.model.dto.AlmuerzoDto(true, List.of(), List.of("13:30", "12:00", "12:00")));
        assertThat(guardado.turnos()).containsExactly("12:00", "13:30");
        assertThat(almuerzo.leer().turnos()).containsExactly("12:00", "13:30");
    }

    @Test
    void losHorariosSinAlmuerzoSeGuardanConTurnosYModo() {
        var solo = new org.example.laserranitarotaciones.model.dto.AlmuerzoDto.Bloqueo(List.of("Baños"), null, null, true, List.of("14:00", "13:30"));
        var viejo = new org.example.laserranitarotaciones.model.dto.AlmuerzoDto.Bloqueo(List.of("Cajero"), "12:00", "13:00");
        var g = almuerzo.guardar(new org.example.laserranitarotaciones.model.dto.AlmuerzoDto(true, List.of(solo, viejo), List.of()));
        assertThat(g.bloqueos().get(0).solo()).isTrue();
        assertThat(g.bloqueos().get(0).turnos()).containsExactly("13:30", "14:00");
        assertThat(g.bloqueos().get(0).bloquea("12:00")).isTrue();
        assertThat(g.bloqueos().get(0).bloquea("13:30")).isFalse();
        assertThat(g.bloqueos().get(1).solo()).isFalse();
        assertThat(g.bloqueos().get(1).bloquea("12:30")).isTrue();
        assertThat(g.bloqueos().get(1).bloquea("13:00")).isFalse();
        assertThat(almuerzo.leer().bloqueos()).isEqualTo(g.bloqueos());
    }
}
