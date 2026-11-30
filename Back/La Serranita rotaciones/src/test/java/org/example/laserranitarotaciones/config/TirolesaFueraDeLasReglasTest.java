package org.example.laserranitarotaciones.config;

import org.example.laserranitarotaciones.model.entity.Afluencia;
import org.example.laserranitarotaciones.model.entity.ReglaApertura;
import org.example.laserranitarotaciones.repository.ReglaAperturaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class TirolesaFueraDeLasReglasTest {

    @Autowired
    private ReglaAperturaRepository repositorio;
    @Autowired
    private TirolesaFueraDeLasReglas migracion;

    @BeforeEach
    void limpiar() {
        repositorio.deleteAll();
    }

    private void regla(int empleados, String... fijos) {
        ReglaApertura r = new ReglaApertura();
        r.setEmpleados(empleados);
        r.setAfluencia(Afluencia.MEDIA);
        r.getFijos().addAll(List.of(fijos));
        r.getLugares().add("Entrada");
        repositorio.save(r);
    }

    @Test
    void laTirolesaSaleDeLasReglasYSeRestaSuGente() {
        // 16 y 19 con 3 en la Tirolesa: pasan a 13 y 16, sin chocar (la vieja de 16 ya pasó a 13).
        regla(16, "Cajero|2", "Tirolesa|3|13:00");
        regla(19, "Cajero|2", "Tirolesa|3|13:00");

        migracion.run(null);
        migracion.run(null); // otra vez no cambia nada

        assertThat(repositorio.findAll()).extracting(ReglaApertura::getEmpleados).containsExactlyInAnyOrder(13, 16);
        assertThat(repositorio.findAll()).allSatisfy(r -> assertThat(r.getFijos()).containsExactly("Cajero|2"));
    }
}
