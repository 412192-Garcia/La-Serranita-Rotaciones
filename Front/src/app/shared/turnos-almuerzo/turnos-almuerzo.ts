import { Component, computed, input, output } from '@angular/core';
import { TURNOS_DE_SIEMPRE, mediasHoras, textoTurnos } from '../../models/almuerzo';

/** Las medias horas del almuerzo, que se prenden y apagan de a una (12:00 y 13:30, aunque no sean seguidas). */
@Component({
  selector: 'app-turnos-almuerzo',
  templateUrl: './turnos-almuerzo.html',
  styleUrl: './turnos-almuerzo.css',
})
export class TurnosAlmuerzo {
  /** Los elegidos; vacío: los de siempre. */
  turnos = input<string[]>([]);
  desde = input('11:00');
  hasta = input('17:30');
  cambio = output<string[]>();

  horas = computed(() => mediasHoras(this.desde(), this.hasta()));
  elegidos = computed(() => (this.turnos().length ? this.turnos() : TURNOS_DE_SIEMPRE));
  texto = computed(() => textoTurnos(this.elegidos()));

  alternar(h: string): void {
    const actual = this.elegidos();
    const nuevos = actual.includes(h) ? actual.filter((x) => x !== h) : [...actual, h].sort();
    // Al menos uno: sin turnos nadie almuerza.
    if (nuevos.length) this.cambio.emit(nuevos);
  }
}
