import { Component, inject, OnInit, signal } from '@angular/core';
import { forkJoin } from 'rxjs';
import { LucideLoaderCircle, LucideSave, LucideUtensils } from '@lucide/angular';
import { BloqueoAlmuerzo } from '../../models/almuerzo';
import { AlmuerzoService } from '../../services/almuerzo.service';
import { PuestoService } from '../../services/puesto.service';
import { mensajeDeError } from '../../services/cronograma.service';
import { ToastService } from '../../shared/toast/toast.service';
import { BloqueosAlmuerzo } from '../../shared/bloqueos-almuerzo/bloqueos-almuerzo';

/** El almuerzo de siempre: si abre la cantina y qué puestos no almuerzan en qué horario. Al generar se puede cambiar. */
@Component({
  selector: 'app-almuerzo',
  imports: [BloqueosAlmuerzo, LucideLoaderCircle, LucideSave, LucideUtensils],
  templateUrl: './almuerzo.html',
  styleUrl: './almuerzo.css',
})
export class AlmuerzoConfig implements OnInit {
  private api = inject(AlmuerzoService);
  private puestosApi = inject(PuestoService);
  private toast = inject(ToastService);

  cargando = signal(true);
  guardando = signal(false);
  cantinaAbierta = signal(true);
  bloqueos = signal<BloqueoAlmuerzo[]>([]);
  puestos = signal<string[]>([]);

  ngOnInit(): void {
    forkJoin({ almuerzo: this.api.leer(), puestos: this.puestosApi.listar() }).subscribe({
      next: ({ almuerzo, puestos }) => {
        this.cantinaAbierta.set(almuerzo.cantinaAbierta);
        this.bloqueos.set(almuerzo.bloqueos);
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
      this.toast.error('Elegí al menos un puesto en cada horario sin almuerzo.');
      return;
    }
    this.guardando.set(true);
    this.api.guardar({ cantinaAbierta: this.cantinaAbierta(), bloqueos: this.bloqueos() }).subscribe({
      next: (a) => {
        this.cantinaAbierta.set(a.cantinaAbierta);
        this.bloqueos.set(a.bloqueos);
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
