import { Component, computed, input, output } from '@angular/core';
import { Almuerzo, TURNOS_DE_SIEMPRE, cantinaCerradaEn, textoTurnos } from '../../models/almuerzo';

/**
 * En qué turnos de almuerzo abre la cantina: cada uno se prende (abierta) o se apaga (cerrada). Los que no trajeron
 * comida almuerzan en un turno con la cantina abierta; si está cerrada en todos, en el último.
 */
@Component({
  selector: 'app-cantina-turnos',
  templateUrl: './cantina-turnos.html',
  styleUrl: './cantina-turnos.css',
})
export class CantinaTurnos {
  almuerzo = input.required<Almuerzo>();
  cambio = output<Pick<Almuerzo, 'cantinaAbierta' | 'cantinaCerrada'>>();

  turnos = computed(() => (this.almuerzo().turnos?.length ? this.almuerzo().turnos! : TURNOS_DE_SIEMPRE));
  cerradas = computed(() => this.turnos().filter((h) => cantinaCerradaEn(this.almuerzo(), h)));
  texto = computed(() => {
    const cerradas = this.cerradas();
    if (!cerradas.length) return 'Abierta en todos los turnos.';
    if (cerradas.length === this.turnos().length) return 'Cerrada en todos: los que no trajeron comida almuerzan en el último turno.';
    return `Cerrada de ${textoTurnos(cerradas)}: los que no trajeron comida almuerzan cuando abre.`;
  });

  alternar(h: string): void {
    const actual = this.cerradas();
    const cerradas = actual.includes(h) ? actual.filter((x) => x !== h) : [...actual, h].sort();
    this.cambio.emit({ cantinaAbierta: true, cantinaCerrada: cerradas });
  }
}
