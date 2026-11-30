package org.example.laserranitarotaciones.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.laserranitarotaciones.model.entity.ReglaApertura;
import org.example.laserranitarotaciones.repository.ReglaAperturaRepository;
import org.example.laserranitarotaciones.service.Nombres;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Cuántos van a la Tirolesa ya no es parte de las reglas: se dice cada día en Armar el día. Las reglas que la
 * tenían como fijo ("Tirolesa|3|13:00") la pierden y cuentan sólo la gente del parque (19 con 3 en la Tirolesa pasa
 * a ser la regla de 16). Se hace una vez: después no queda ninguna con Tirolesa. Si ya hay una regla para esa
 * cantidad y afluencia, esa se deja como está y no se toca la vieja (se avisa en el log).
 */
@Slf4j
@Component
@Order(10)
@RequiredArgsConstructor
public class TirolesaFueraDeLasReglas implements ApplicationRunner {

    static final String TIROLESA = "tirolesa";

    private final ReglaAperturaRepository reglas;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int cambiadas = 0;
        // De menor a mayor: cuando 19 pasa a 16, la vieja de 16 ya pasó a 13.
        List<ReglaApertura> todas = reglas.findAll().stream()
                .sorted(java.util.Comparator.comparingInt(ReglaApertura::getEmpleados)).toList();
        for (ReglaApertura r : todas) {
            List<String> deTirolesa = r.getFijos().stream()
                    .filter(f -> Nombres.clave(f.split("\\|")[0]).equals(TIROLESA)).toList();
            if (deTirolesa.isEmpty()) continue;
            int personas = deTirolesa.stream().mapToInt(TirolesaFueraDeLasReglas::personas).sum();
            int quedan = r.getEmpleados() - personas;
            if (quedan < 1) continue;
            var otra = reglas.findByEmpleadosAndAfluencia(quedan, r.getAfluencia());
            if (otra.isPresent() && !otra.get().getId().equals(r.getId())) {
                log.warn("La regla de {} ({}) tiene Tirolesa, pero ya hay una de {}: se deja como está.", r.getEmpleados(), r.getAfluencia(), quedan);
                continue;
            }
            r.getFijos().removeAll(deTirolesa);
            r.setEmpleados(quedan);
            reglas.save(r);
            cambiadas++;
        }
        if (cambiadas > 0) log.info("Tirolesa fuera de {} reglas: ahora se dice cada día cuántos van.", cambiadas);
    }

    private static int personas(String fijo) {
        String[] partes = fijo.split("\\|");
        try {
            return partes.length > 1 ? Integer.parseInt(partes[1].trim()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
