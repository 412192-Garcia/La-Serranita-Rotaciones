import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { LucideLoaderCircle, LucidePlus, LucideTrash } from '@lucide/angular';
import { MOMENTOS, Tarea } from '../../models/tarea';
import { mensajeDeError } from '../../services/cronograma.service';
import { TareaService } from '../../services/tarea.service';
import { ConfirmacionService } from '../../shared/confirmacion/confirmacion.service';
import { ToastService } from '../../shared/toast/toast.service';

/** Tareas del día (antes de abrir, pesadas al abrir, al cierre): se reparten todas, todos los días. */
@Component({
  selector: 'app-tareas',
  imports: [LucideLoaderCircle, LucidePlus, LucideTrash],
  templateUrl: './tareas.html',
  styleUrl: './tareas.css',
})
export class Tareas implements OnInit {
  private api = inject(TareaService);
  private toast = inject(ToastService);
  private confirmacion = inject(ConfirmacionService);

  cargando = signal(true);
  tareas = signal<Tarea[]>([]);

  readonly momentos = MOMENTOS;
  readonly prioridades = [
    { valor: 1, texto: 'Alta' },
    { valor: 2, texto: 'Media' },
    { valor: 3, texto: 'Baja' },
  ];

  nueva = signal<Tarea>(Tareas.vacia());

  /** Los grupos ya usados (para elegir sin escribir de nuevo). */
  grupos = computed(() => [...new Set(this.tareas().map((t) => t.grupo).filter((g): g is string => !!g))].sort((a, b) => a.localeCompare(b)));

  /** Por cuándo se hacen y, dentro, por grupo (los sin grupo al final), de más a menos prioridad. */
  secciones = computed(() =>
    MOMENTOS.map((m) => {
      const delMomento = this.tareas().filter((t) => (t.momento ?? 'APERTURA') === m.valor);
      const nombres = [...new Set(delMomento.map((t) => t.grupo ?? ''))].sort((a, b) => (!a ? 1 : !b ? -1 : a.localeCompare(b)));
      return {
        ...m,
        grupos: nombres.map((g) => ({
          nombre: g,
          tareas: delMomento
            .filter((t) => (t.grupo ?? '') === g)
            .sort((a, b) => (a.prioridad ?? 2) - (b.prioridad ?? 2) || a.nombre.localeCompare(b.nombre)),
        })),
      };
    }).filter((s) => s.grupos.length),
  );

  private static vacia(): Tarea {
    return { id: null, nombre: '', cantidad: 1, requiereSaber: false, momento: 'APERTURA', grupo: null, prioridad: 2 };
  }
  errorNueva = signal('');
  agregando = signal(false);

  ngOnInit(): void {
    this.api.listar().subscribe({
      next: (l) => {
        this.tareas.set(l);
        this.cargando.set(false);
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.cargando.set(false);
      },
    });
  }

  valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  cambiarNueva(cambios: Partial<Tarea>): void {
    this.nueva.update((t) => ({ ...t, ...cambios }));
    this.errorNueva.set('');
  }

  agregar(): void {
    const t = this.nueva();
    if (!t.nombre.trim()) {
      this.errorNueva.set('Poné un nombre.');
      return;
    }
    this.agregando.set(true);
    this.api.guardar(t).subscribe({
      next: (creada) => {
        this.tareas.update((l) => [...l, creada].sort((a, b) => a.nombre.localeCompare(b.nombre)));
        // Se queda con el cuándo y el grupo, para cargar varias seguidas.
        this.nueva.set({ ...Tareas.vacia(), momento: t.momento, grupo: t.grupo });
        this.agregando.set(false);
      },
      error: (e) => {
        this.errorNueva.set(mensajeDeError(e, 'No se pudo guardar.'));
        this.agregando.set(false);
      },
    });
  }

  /** Se guarda apenas se cambia; si el servidor no lo acepta, vuelve a como estaba. */
  cambiar(t: Tarea, cambios: Partial<Tarea>): void {
    const nueva = { ...t, ...cambios };
    if (!nueva.nombre.trim() || nueva.cantidad < 1) return;
    this.reemplazar(nueva);
    this.api.guardar(nueva).subscribe({
      error: (e) => {
        this.reemplazar(t);
        this.toast.error(mensajeDeError(e, 'No se pudo guardar.'));
      },
    });
  }

  async eliminar(t: Tarea): Promise<void> {
    const ok = await this.confirmacion.pedir({
      titulo: 'Borrar tarea',
      mensaje: `¿Borrar "${t.nombre}"?`,
      aceptar: 'Borrar',
      peligro: true,
    });
    if (!ok) return;
    this.api.eliminar(t.id!).subscribe({
      next: () => this.tareas.update((l) => l.filter((x) => x.id !== t.id)),
      error: (e) => this.toast.error(mensajeDeError(e)),
    });
  }

  private reemplazar(t: Tarea): void {
    this.tareas.update((l) => l.map((x) => (x.id === t.id ? t : x)));
  }
}
