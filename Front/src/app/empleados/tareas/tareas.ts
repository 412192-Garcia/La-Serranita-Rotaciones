import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { LucideChevronDown, LucideChevronUp, LucideLoaderCircle, LucidePlus, LucideTrash, LucideX } from '@lucide/angular';
import {
  CantidadesPesadas,
  CATEGORIAS,
  esPesada,
  momentoDeCategoria,
  MomentoTarea,
  MOMENTOS,
  ordenCategoria,
  Tarea,
  textoCategoria,
  textoTramos,
  TramoPesada,
} from '../../models/tarea';
import { mensajeDeError } from '../../services/cronograma.service';
import { PuestoService } from '../../services/puesto.service';
import { TareaService } from '../../services/tarea.service';
import { ConfirmacionService } from '../../shared/confirmacion/confirmacion.service';
import { ToastService } from '../../shared/toast/toast.service';

/**
 * Tareas del día: una pestaña por momento (apertura, pesadas, cierre) y, dentro, un bloque por categoría. Cada tarea se
 * abre para editarla: nombre, subtareas (los pasos, que se reparten si la hacen dos o más), prioridad y categoría.
 */
@Component({
  selector: 'app-tareas',
  imports: [LucideChevronDown, LucideChevronUp, LucideLoaderCircle, LucidePlus, LucideTrash, LucideX],
  templateUrl: './tareas.html',
  styleUrl: './tareas.css',
})
export class Tareas implements OnInit {
  private api = inject(TareaService);
  private puestosApi = inject(PuestoService);
  private toast = inject(ToastService);
  private confirmacion = inject(ConfirmacionService);

  cargando = signal(true);
  tareas = signal<Tarea[]>([]);
  /** Los puestos del parque, para atar una tarea a uno. */
  puestos = signal<string[]>([]);

  readonly momentos = MOMENTOS;
  readonly prioridades = [
    { valor: 1, texto: 'Alta' },
    { valor: 2, texto: 'Media' },
    { valor: 3, texto: 'Baja' },
  ];
  readonly categorias = CATEGORIAS;
  readonly esPesada = esPesada;

  /** Una pestaña por cuándo se hacen. */
  pestana = signal<MomentoTarea>('APERTURA');

  private static readonly PESTANAS: Record<MomentoTarea, { titulo: string; ayuda: string }> = {
    APERTURA: {
      titulo: 'Apertura',
      ayuda: 'Antes de abrir. Se reparten entre todos, una persona por tarea; la Plancha va según cuántos vinieron.',
    },
    PESADA: {
      titulo: 'Comodín',
      ayuda: 'Apenas abre, las hacen los que quedan en Comodín. La Sopladora va según cuántos vinieron.',
    },
    CIERRE: { titulo: 'Cierre', ayuda: 'Al cerrar. Se reparten entre todos, una persona por tarea.' },
  };

  /** Cuántos hacen la Sopladora y la Plancha según cuántos vinieron. */
  cantidades = signal<CantidadesPesadas | null>(null);
  readonly textoTramos = textoTramos;

  pestanas = computed(() =>
    MOMENTOS.map((m) => ({
      valor: m.valor,
      titulo: Tareas.PESTANAS[m.valor].titulo,
      cuantas: this.tareas().filter((t) => (t.momento ?? 'APERTURA') === m.valor).length,
    })),
  );

  ayudaActual = computed(() => Tareas.PESTANAS[this.pestana()].ayuda);

  /**
   * Las tareas de la pestaña, por categoría y de más a menos prioridad. Las categorías propias de la pestaña (las zonas,
   * o Sopladora y Plancha en Pesadas) se muestran aunque no tengan tareas; las sin categoría, al final.
   */
  bloques = computed(() => {
    const deAca = this.tareas().filter((t) => (t.momento ?? 'APERTURA') === this.pestana());
    // Las que se reparten primero; las atadas a un puesto (las hace el que esté ahí), al final de su zona.
    const orden = (a: Tarea, b: Tarea) =>
      Number(!!a.puesto) - Number(!!b.puesto) || (a.prioridad ?? 2) - (b.prioridad ?? 2) || a.nombre.localeCompare(b.nombre);
    // Las zonas, en Apertura y Cierre; Plancha y Sopladora, sólo en su momento.
    const propias = CATEGORIAS.filter((c) => (c.momento ? c.momento === this.pestana() : this.pestana() !== 'PESADA'));
    const nombres = [...new Set([...propias.map((c) => c.valor), ...deAca.map((t) => t.grupo ?? '')])].sort(
      (a, b) => ordenCategoria(a) - ordenCategoria(b),
    );
    return nombres.map((g) => ({
      nombre: g,
      clase: 'cat-' + (g || 'ninguna').toLowerCase(),
      texto: textoCategoria(g),
      tareas: deAca.filter((t) => (t.grupo ?? '') === g).sort(orden),
    }));
  });

  /** La tarea abierta para editar (una sola a la vez). */
  abierta = signal<number | null>(null);
  /** En qué bloque se está agregando una tarea (la categoría; '' sin categoría); null: en ninguno. */
  agregandoEn = signal<string | null>(null);
  nombreNueva = signal('');
  errorNueva = signal('');
  guardandoNueva = signal(false);

  ngOnInit(): void {
    this.api.cantidades().subscribe({ next: (c) => this.cantidades.set(c), error: (e) => this.toast.error(mensajeDeError(e)) });
    this.puestosApi.listar().subscribe({ next: (l) => this.puestos.set(l.map((p) => p.nombre).sort((a, b) => a.localeCompare(b))) });
    this.api.listar().subscribe({
      next: (l) => {
        this.tareas.set(l.map((t) => ({ ...t, subtareas: t.subtareas ?? [], puesto: t.puesto ?? null })));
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

  elegirPestana(m: MomentoTarea): void {
    this.pestana.set(m);
    this.abierta.set(null);
    this.cancelarNueva();
  }

  abrir(t: Tarea): void {
    this.abierta.update((id) => (id === t.id ? null : t.id));
  }

  // --- Agregar

  empezarNueva(grupo: string): void {
    this.agregandoEn.set(grupo);
    this.nombreNueva.set('');
    this.errorNueva.set('');
    this.abierta.set(null);
  }

  /** Los tramos de Sopladora o Plancha. */
  tramosDe(categoria: string): TramoPesada[] {
    const c = this.cantidades();
    if (!c) return [];
    return categoria === 'Sopladora' ? c.sopladora : categoria === 'Plancha' ? c.plancha : [];
  }

  /** Cambia un número de una fila (desde o personas) y guarda. */
  cambiarTramo(categoria: string, i: number, campo: keyof TramoPesada, evento: Event): void {
    const n = Number((evento.target as HTMLInputElement).value);
    if (!Number.isInteger(n)) return;
    this.guardarTramos(categoria, this.tramosDe(categoria).map((t, k) => (k === i ? { ...t, [campo]: n } : t)));
  }

  /** Suma una fila: desde uno más que la última, con una persona más. */
  sumarTramo(categoria: string): void {
    const tramos = this.tramosDe(categoria);
    const ultimo = tramos[tramos.length - 1];
    this.guardarTramos(categoria, [...tramos, { desde: (ultimo?.desde ?? 0) + 5, personas: Math.min(10, (ultimo?.personas ?? 0) + 1) }]);
  }

  quitarTramo(categoria: string, i: number): void {
    const tramos = this.tramosDe(categoria);
    if (tramos.length <= 1) return;
    this.guardarTramos(categoria, tramos.filter((_, k) => k !== i));
  }

  private guardarTramos(categoria: string, tramos: TramoPesada[]): void {
    const cambio = categoria === 'Sopladora' ? { sopladora: tramos } : { plancha: tramos };
    this.api.guardarCantidades(cambio).subscribe({
      next: (c) => {
        this.cantidades.set(c);
        this.toast.exito('Guardado.');
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e, 'No se pudo guardar.'));
        // Vuelve a lo guardado (los campos muestran lo de antes).
        const antes = this.cantidades();
        this.cantidades.set(null);
        setTimeout(() => this.cantidades.set(antes));
      },
    });
  }

  cancelarNueva(): void {
    this.agregandoEn.set(null);
    this.errorNueva.set('');
  }

  agregar(): void {
    const nombre = this.nombreNueva().trim();
    if (!nombre) {
      this.errorNueva.set('Poné un nombre.');
      return;
    }
    const grupo = this.agregandoEn() || null;
    const nueva: Tarea = {
      id: null,
      nombre,
      cantidad: 1,
      // Por defecto pide saber: la hacen los que la tienen en su ficha, salvo que se marque que la hace cualquiera.
      requiereSaber: true,
      momento: momentoDeCategoria(grupo) ?? this.pestana(),
      grupo,
      prioridad: 2,
      subtareas: [],
      puesto: null,
    };
    this.guardandoNueva.set(true);
    this.api.guardar(nueva).subscribe({
      next: (creada) => {
        this.tareas.update((l) => [...l, { ...creada, subtareas: creada.subtareas ?? [], puesto: creada.puesto ?? null }]);
        this.guardandoNueva.set(false);
        this.agregandoEn.set(null);
        // Queda abierta para cargarle las subtareas.
        this.abierta.set(creada.id);
      },
      error: (e) => {
        this.errorNueva.set(mensajeDeError(e, 'No se pudo guardar.'));
        this.guardandoNueva.set(false);
      },
    });
  }

  // --- Editar

  /** Se guarda apenas se cambia; si el servidor no lo acepta, vuelve a como estaba. */
  cambiar(t: Tarea, cambios: Partial<Tarea>): void {
    const nueva = Tareas.conPesada({ ...t, ...cambios });
    if (!nueva.nombre.trim()) return;
    this.reemplazar(nueva);
    // Si pasó a otra pestaña, se va con ella.
    if (nueva.momento !== this.pestana()) this.pestana.set(nueva.momento);
    this.api.guardar(nueva).subscribe({
      error: (e) => {
        this.reemplazar(t);
        this.toast.error(mensajeDeError(e, 'No se pudo guardar.'));
      },
    });
  }

  cambiarSubtarea(t: Tarea, i: number, texto: string): void {
    const lista = [...t.subtareas];
    if (texto.trim()) lista[i] = texto.trim();
    else lista.splice(i, 1);
    this.cambiar(t, { subtareas: lista });
  }

  moverSubtarea(t: Tarea, i: number, paso: -1 | 1): void {
    const j = i + paso;
    if (j < 0 || j >= t.subtareas.length) return;
    const lista = [...t.subtareas];
    [lista[i], lista[j]] = [lista[j], lista[i]];
    this.cambiar(t, { subtareas: lista });
  }

  quitarSubtarea(t: Tarea, i: number): void {
    this.cambiar(t, { subtareas: t.subtareas.filter((_, k) => k !== i) });
  }

  agregarSubtarea(t: Tarea, campo: HTMLInputElement): void {
    const texto = campo.value.trim();
    if (!texto) return;
    this.cambiar(t, { subtareas: [...t.subtareas, texto] });
    campo.value = '';
    campo.focus();
  }

  async eliminar(t: Tarea): Promise<void> {
    const ok = await this.confirmacion.pedir({
      titulo: 'Borrar tarea',
      mensaje: `¿Borrar "${t.nombre}" y sus subtareas?`,
      aceptar: 'Borrar',
      peligro: true,
    });
    if (!ok) return;
    this.api.eliminar(t.id!).subscribe({
      next: () => this.tareas.update((l) => l.filter((x) => x.id !== t.id)),
      error: (e) => this.toast.error(mensajeDeError(e)),
    });
  }

  /** Las de Sopladora y Plancha van siempre en su momento (Comodín al abrir; antes de abrir). */
  private static conPesada(t: Tarea): Tarea {
    const m = momentoDeCategoria(t.grupo);
    return m ? { ...t, momento: m } : t;
  }

  private reemplazar(t: Tarea): void {
    this.tareas.update((l) => l.map((x) => (x.id === t.id ? t : x)));
  }
}
