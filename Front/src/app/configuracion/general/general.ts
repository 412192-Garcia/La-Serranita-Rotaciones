import { Component, inject, OnInit, signal } from '@angular/core';
import { LucideListChecks, LucideLoaderCircle, LucideUserPlus } from '@lucide/angular';
import { AjustesService } from '../../services/ajustes.service';
import { mensajeDeError } from '../../services/cronograma.service';
import { ToastService } from '../../shared/toast/toast.service';

/** Los ajustes generales: si se piden refuerzos y si las tarjetas muestran siempre las subtareas. */
@Component({
  selector: 'app-general',
  imports: [LucideListChecks, LucideLoaderCircle, LucideUserPlus],
  templateUrl: './general.html',
  styleUrl: '../almuerzo/almuerzo.css',
})
export class GeneralConfig implements OnInit {
  private api = inject(AjustesService);
  private toast = inject(ToastService);

  cargando = signal(true);
  guardando = signal(false);
  refuerzos = signal<boolean | null>(null);
  subtareas = signal(false);

  ngOnInit(): void {
    this.api.leer().subscribe({
      next: (a) => {
        this.refuerzos.set(a.permitirRefuerzos);
        this.subtareas.set(!!a.subtareasSiempre);
        this.cargando.set(false);
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.cargando.set(false);
      },
    });
  }

  cambiar(permitirRefuerzos: boolean): void {
    this.guardar({ permitirRefuerzos, subtareasSiempre: this.subtareas() });
  }

  cambiarSubtareas(subtareasSiempre: boolean): void {
    this.guardar({ permitirRefuerzos: !!this.refuerzos(), subtareasSiempre });
  }

  private guardar(ajustes: { permitirRefuerzos: boolean; subtareasSiempre: boolean }): void {
    this.guardando.set(true);
    this.api.guardar(ajustes).subscribe({
      next: (a) => {
        this.refuerzos.set(a.permitirRefuerzos);
        this.subtareas.set(!!a.subtareasSiempre);
        this.guardando.set(false);
        this.toast.exito('Guardado.');
      },
      error: (e) => {
        this.guardando.set(false);
        this.toast.error(mensajeDeError(e, 'No se pudo guardar.'));
      },
    });
  }
}
