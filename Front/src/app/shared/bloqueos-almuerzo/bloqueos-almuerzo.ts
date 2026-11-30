import { Component, computed, input, output } from '@angular/core';
import { LucidePlus, LucideX } from '@lucide/angular';
import { BloqueoAlmuerzo } from '../../models/almuerzo';
import { clavePuesto } from '../../models/empleado';

/**
 * Los horarios en que ciertos puestos no almuerzan (Baños y Cajero de 12 a 13): se eligen los puestos y el horario.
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
  cambio = output<BloqueoAlmuerzo[]>();

  readonly ordenados = computed(() => [...this.puestos()].sort((a, b) => a.localeCompare(b)));

  /** Los puestos que todavía no están en ese horario. */
  paraAgregar(b: BloqueoAlmuerzo): string[] {
    return this.ordenados().filter((p) => !b.puestos.some((x) => clavePuesto(x) === clavePuesto(p)));
  }

  agregar(): void {
    this.cambio.emit([...this.bloqueos(), { puestos: [], desde: '12:00', hasta: '13:00' }]);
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
