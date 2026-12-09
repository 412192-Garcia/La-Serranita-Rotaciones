import { Component, computed, input, output } from '@angular/core';
import { LucidePlus, LucideX } from '@lucide/angular';
import { BloqueoAlmuerzo, TURNOS_DE_SIEMPRE, mediasHoras, turnosDe } from '../../models/almuerzo';
import { clavePuesto } from '../../models/empleado';

/**
 * Los turnos en que ciertos puestos no almuerzan (Baños y Cajero de 12 a 13) o en los que sólo almuerzan (más tarde,
 * para cubrir mientras tanto): se eligen los puestos, el modo y los turnos.
 * Se usa en Configuración → Almuerzo y, para un solo día, en el generador.
 */
@Component({
  selector: 'app-bloqueos-almuerzo',
  imports: [LucidePlus, LucideX],
  templateUrl: './bloqueos-almuerzo.html',
  styleUrl: './bloqueos-almuerzo.css',
})
export class BloqueosAlmuerzo {
  bloqueos = input.required<BloqueoAlmuerzo[]>();
  /** Los puestos que se pueden elegir. */
  puestos = input.required<string[]>();
  /** Los turnos de almuerzo (vacío: los de siempre). Se elige entre ellos. */
  turnos = input<string[]>([]);

  readonly turnosDe = turnosDe;
  /** Los turnos para elegir: los del almuerzo y, si alguno viejo quedó afuera, también ese. */
  opciones(b: BloqueoAlmuerzo): string[] {
    const base = this.turnos().length ? this.turnos() : TURNOS_DE_SIEMPRE;
    return [...new Set([...base, ...turnosDe(b)])].sort();
  }

  alternarTurno(i: number, h: string): void {
    const b = this.bloqueos()[i];
    const actual = turnosDe(b);
    const turnos = actual.includes(h) ? actual.filter((x) => x !== h) : [...actual, h].sort();
    const fin = turnos.length ? mediasHoras(turnos[turnos.length - 1], '23:30')[1] : '';
    this.cambiar(i, { turnos, desde: turnos[0] ?? '', hasta: fin ?? '' });
  }
  cambio = output<BloqueoAlmuerzo[]>();

  readonly ordenados = computed(() => [...this.puestos()].sort((a, b) => a.localeCompare(b)));

  /** Los puestos que todavía no están en ese horario. */
  paraAgregar(b: BloqueoAlmuerzo): string[] {
    return this.ordenados().filter((p) => !b.puestos.some((x) => clavePuesto(x) === clavePuesto(p)));
  }

  agregar(): void {
    const primero = (this.turnos().length ? this.turnos() : TURNOS_DE_SIEMPRE)[0];
    this.cambio.emit([...this.bloqueos(), { puestos: [], desde: primero, hasta: '', soloAlmuerzan: false, turnos: [primero] }]);
  }

  quitar(i: number): void {
    this.cambio.emit(this.bloqueos().filter((_, j) => j !== i));
  }

  cambiar(i: number, parte: Partial<BloqueoAlmuerzo>): void {
    this.cambio.emit(this.bloqueos().map((b, j) => (j === i ? { ...b, ...parte } : b)));
  }

  agregarPuesto(i: number, evento: Event): void {
    const select = evento.target as HTMLSelectElement;
    const puesto = select.value;
    select.value = '';
    if (!puesto) return;
    this.cambiar(i, { puestos: [...this.bloqueos()[i].puestos, puesto] });
  }

  quitarPuesto(i: number, puesto: string): void {
    this.cambiar(i, { puestos: this.bloqueos()[i].puestos.filter((p) => p !== puesto) });
  }

  valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }
}
