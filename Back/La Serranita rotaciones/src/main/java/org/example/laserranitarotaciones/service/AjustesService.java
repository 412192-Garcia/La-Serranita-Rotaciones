package org.example.laserranitarotaciones.service;

import lombok.RequiredArgsConstructor;
import org.example.laserranitarotaciones.model.dto.AjustesDto;
import org.example.laserranitarotaciones.model.entity.Ajustes;
import org.example.laserranitarotaciones.repository.AjustesRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los ajustes generales (Configuración → General). */
@Service
@RequiredArgsConstructor
public class AjustesService {

    private final AjustesRepository repositorio;

    @Transactional(readOnly = true)
    public AjustesDto leer() {
        return new AjustesDto(repositorio.findById(Ajustes.ID).map(Ajustes::isPermitirRefuerzos).orElse(false));
    }

    @Transactional
    public AjustesDto guardar(AjustesDto dto) {
        Ajustes a = repositorio.findById(Ajustes.ID).orElseGet(Ajustes::new);
        a.setPermitirRefuerzos(dto != null && dto.permitirRefuerzos());
        repositorio.save(a);
        return leer();
    }
}
