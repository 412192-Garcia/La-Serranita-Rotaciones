import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { forkJoin } from 'rxjs';
import { LucideLoaderCircle, LucideSave, LucideUtensils } from '@lucide/angular';
import { Almuerzo, BloqueoAlmuerzo, turnosDe } from '../../models/almuerzo';
import { AlmuerzoService } from '../../services/almuerzo.service';
import { PuestoService } from '../../services/puesto.service';
import { mensajeDeError } from '../../services/cronograma.service';
import { ToastService } from '../../shared/toast/toast.service';
import { TurnosAlmuerzo } from '../../shared/turnos-almuerzo/turnos-almuerzo';
import { BloqueosAlmuerzo } from '../../shared/bloqueos-almuerzo/bloqueos-almuerzo';
import { CantinaTurnos } from '../../shared/cantina-turnos/cantina-turnos';

/** El almuerzo de siempre: en qué turnos abre la cantina y qué puestos no almuerzan en qué horario. Al generar se puede cambiar. */
@Component({
  selector: 'app-almuerzo',
  imports: [BloqueosAlmuerzo, CantinaTurnos, TurnosAlmuerzo, LucideLoaderCircle, LucideSave, LucideUtensils],
  templateUrl: './almuerzo.html',
  styleUrl: './almuerzo.css',
})
export class AlmuerzoConfig implements OnInit {
  private api = inject(AlmuerzoService);
  private puestosApi = inject(PuestoService);
  private toast = inject(ToastService);

  cargando = signal(true);
  guardando = signal(false);
  cantina = signal<Pick<Almuerzo, 'cantinaAbierta' | 'cantinaCerrada'>>({ cantinaAbierta: true, cantinaCerrada: [] });
  bloqueos = signal<BloqueoAlmuerzo[]>([]);
  turnos = signal<string[]>([]);
  puestos = signal<string[]>([]);
  almuerzo = computed<Almuerzo>(() => ({ ...this.cantina(), bloqueos: this.bloqueos(), turnos: this.turnos() }));

  ngOnInit(): void {
    forkJoin({ almuerzo: this.api.leer(), puestos: this.puestosApi.listar() }).subscribe({
      next: ({ almuerzo, puestos }) => {
        this.cantina.set({ cantinaAbierta: almuerzo.cantinaAbierta, cantinaCerrada: almuerzo.cantinaCerrada ?? [] });
        this.bloqueos.set(almuerzo.bloqueos);
        this.turnos.set(almuerzo.turnos ?? []);
        this.puestos.set(puestos.map((p) => p.nombre));
        this.cargando.set(false);
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.cargando.set(false);
      },
    });
  }

  guardar(): void {
    if (this.bloqueos().some((b) => !b.puestos.length)) {
      this.toast.error('Elegí al menos un puesto en cada horario de almuerzo de un puesto.');
      return;
    }
    if (this.bloqueos().some((b) => !turnosDe(b).length)) {
      this.toast.error('Elegí al menos un turno en cada horario de almuerzo de un puesto.');
      return;
    }
    this.guardando.set(true);
    this.api.guardar(this.almuerzo()).subscribe({
      next: (a) => {
        this.cantina.set({ cantinaAbierta: a.cantinaAbierta, cantinaCerrada: a.cantinaCerrada ?? [] });
        this.bloqueos.set(a.bloqueos);
        this.turnos.set(a.turnos ?? []);
        this.guardando.set(false);
        this.toast.exito('Almuerzo guardado.');
      },
      error: (e) => {
        this.guardando.set(false);
        this.toast.error(mensajeDeError(e, 'No se pudo guardar.'));
      },
    });
  }
}
