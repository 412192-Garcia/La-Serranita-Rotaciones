package org.example.laserranitarotaciones.service;

import org.example.laserranitarotaciones.model.dto.AjustesDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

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
}
