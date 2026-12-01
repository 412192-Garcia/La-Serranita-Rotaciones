import { Component, inject, OnInit, signal } from '@angular/core';
import { LucideLoaderCircle, LucideUserPlus } from '@lucide/angular';
import { AjustesService } from '../../services/ajustes.service';
import { mensajeDeError } from '../../services/cronograma.service';
import { ToastService } from '../../shared/toast/toast.service';

/** Los ajustes generales: si se piden refuerzos. */
@Component({
  selector: 'app-general',
  imports: [LucideLoaderCircle, LucideUserPlus],
  templateUrl: './general.html',
  styleUrl: '../almuerzo/almuerzo.css',
})
export class GeneralConfig implements OnInit {
  private api = inject(AjustesService);
  private toast = inject(ToastService);

  cargando = signal(true);
  guardando = signal(false);
  refuerzos = signal<boolean | null>(null);

  ngOnInit(): void {
    this.api.leer().subscribe({
      next: (a) => {
        this.refuerzos.set(a.permitirRefuerzos);
        this.cargando.set(false);
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.cargando.set(false);
      },
    });
  }

  cambiar(permitirRefuerzos: boolean): void {
    this.guardando.set(true);
    this.api.guardar({ permitirRefuerzos }).subscribe({
      next: (a) => {
        this.refuerzos.set(a.permitirRefuerzos);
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
