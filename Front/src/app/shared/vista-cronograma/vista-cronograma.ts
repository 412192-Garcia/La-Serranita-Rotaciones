import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { clavePuesto } from '../../models/empleado';
import { PuestoService } from '../../services/puesto.service';
import { LucideIdCard, LucidePrinter, LucideRoute, LucideTable } from '@lucide/angular';
import { Cronograma, rolesDeCelda, Tarjeta } from '../../models/cronograma';
import { TarjetaEmpleado } from '../tarjeta/tarjeta';
import { LineaTarea } from '../../models/tarea';
import { estiloSuave } from '../colores';
import { armarPlanilla, armarRecorridos } from './planilla';

type Vista = 'tarjetas' | 'planilla' | 'recorridos';

/** La tarjeta de alguien en entrenamiento: se arma con la de quien acompaña. */
export interface TarjetaAcompanante {
  nombre: string;
  /** "acompaña a Ana", "acompaña a Ana y a Beto". */
  detalle: string;
  tarjeta: Tarjeta;
  tareas?: LineaTarea[];
}

/** Una tarjeta para mostrar o imprimir. etiqueta reemplaza al número (acompañantes). */
interface Item {
  clave: string;
  numero: number | null;
  etiqueta: string | null;
  nombre: string | null;
  tareas: LineaTarea[];
  tarjeta: Tarjeta;
}

/** Tarjetas de los empleados y planilla de un cronograma, con impresión. */
@Component({
  selector: 'app-vista-cronograma',
  imports: [TarjetaEmpleado, LucideIdCard, LucidePrinter, LucideRoute, LucideTable],
  templateUrl: './vista-cronograma.html',
  styleUrl: './vista-cronograma.css',
})
export class VistaCronograma {
  cronograma = input.required<Cronograma>();
  /** Número del cronograma → nombre de quién lo hace hoy. */
  nombres = input<Map<number, string>>(new Map());
  /** Los que están en entrenamiento hoy, con su tarjeta ya armada. */
  acompanantes = input<TarjetaAcompanante[]>([]);
  /** Número → sus tareas del día (antes de abrir, pesadas, al cierre). */
  tareas = input<Map<number, LineaTarea[]>>(new Map());
  /** Puesto → horarios (posiciones) en que quedó sin nadie y hay que pedir un refuerzo. */
  refuerzos = input<Map<string, Set<number>>>(new Map());
  /** Se abrió la impresión (para guardar lo que se hizo hoy). */
  imprimio = output<void>();

  readonly estiloSuave = estiloSuave;
  /** Clave del puesto → sus roles (Zorrito, Presentador) y cómo se llama el resto (Ayudante). */
  private conRoles = signal<Map<string, { roles: string[]; resto: string | null }>>(new Map());

  /** Cada uno de la celda con su rol (vacío si el puesto no tiene roles ahí). */
  rolesDeCelda(p: Cronograma['puestos'][number], i: number): { rol: string; numero: number }[] {
    const c = this.conRoles().get(clavePuesto(p.nombre));
    return rolesDeCelda(p, i, c?.resto ?? null, c?.roles ?? []);
  }

  /** Número a seguir en la planilla (su recorrido queda resaltado). */
  seguido = signal<number | null>(null);
  /** A quiénes se puede seguir: cada número, con su nombre si se sabe. */
  seguibles = computed(() =>
    (this.cronograma().tarjetas ?? []).map((t) => ({
      numero: t.empleado,
      texto: this.nombres().get(t.empleado) ? `${this.nombres().get(t.empleado)} (${t.empleado})` : `Número ${t.empleado}`,
    })),
  );

  /** El nombre (o apodo) de ese número, o el número si no se sabe. */
  quien(numero: number): string {
    return this.nombres().get(numero) ?? String(numero);
  }

  /** Las filas por zona y los recuadros de la planilla. */
  planilla = computed(() =>
    armarPlanilla(this.cronograma(), {
      quien: (n) => this.quien(n),
      conRoles: (p) => this.conRoles().has(clavePuesto(p)),
      roles: (p, k) => this.rolesDeCelda(p, k),
      falta: (p, k) => !!this.refuerzos().get(p)?.has(k),
    }),
  );
  recorridos = computed(() => armarRecorridos(this.cronograma(), (n) => this.quien(n)));
  columnas = computed(() => `var(--ancho-puesto) repeat(${this.cronograma().horarios.length}, minmax(0, 1fr))`);
  /** Sobre quién está el mouse: se marcan sus recuadros. */
  sobre = signal<number | null>(null);

  seguir(evento: Event): void {
    const v = (evento.target as HTMLSelectElement).value;
    this.seguido.set(v ? Number(v) : null);
  }

  vista = signal<Vista>('tarjetas');
  seleccionada = signal(0);
  aImprimir = signal<Item[]>([]);

  items = computed<Item[]>(() => {
    const nombres = this.nombres();
    const numerados = (this.cronograma().tarjetas ?? []).map((t) => ({
      clave: `n${t.empleado}`,
      numero: t.empleado,
      etiqueta: null,
      nombre: nombres.get(t.empleado) ?? null,
      tareas: this.tareas().get(t.empleado) ?? [],
      tarjeta: this.conNombres(t),
    }));
    const acompanantes = this.acompanantes().map((a) => ({
      clave: `a${a.nombre}`,
      numero: null,
      etiqueta: a.nombre,
      nombre: a.detalle,
      tareas: a.tareas ?? [],
      tarjeta: this.conNombres(a.tarjeta),
    }));
    return [...numerados, ...acompanantes];
  });
  item = computed(() => this.items()[this.seleccionada()] ?? null);
  hayInicio = computed(() => this.cronograma().puestos.some((p) => p.iniciaRotacion));

  constructor() {
    inject(PuestoService)
      .listar()
      .subscribe({
        next: (l) =>
          this.conRoles.set(
            new Map(
              l.filter((p) => p.roles?.length).map((p) => [clavePuesto(p.nombre), { roles: p.roles ?? [], resto: p.rolResto ?? null }]),
            ),
          ),
        error: () => {},
      });
    effect(() => {
      this.cronograma();
      this.seleccionada.set(0);
      this.seguido.set(null);
    });
  }

  imprimir(items: Item[]): void {
    this.aImprimir.set(items);
    this.imprimio.emit();
    // Se espera a que se dibujen las tarjetas antes de abrir la impresión.
    setTimeout(() => window.print());
  }

  /** Con nombres, "cubierto por 2 y 5" pasa a "cubierto por Ana y Beto". */
  private conNombres(t: Tarjeta): Tarjeta {
    const nombres = this.nombres();
    return {
      ...t,
      renglones: t.renglones.map((r) => ({
        ...r,
        texto: r.texto.replace(/(cubierto por|te cubre) ([\d ,y]+?)( rote|\))/, (_, antes: string, numeros: string, despues: string) => {
          const nombresDe = numeros.split(/, | y /).map((n) => nombres.get(Number(n)) ?? n);
          const lista = nombresDe.length > 1 ? `${nombresDe.slice(0, -1).join(', ')} y ${nombresDe.at(-1)}` : nombresDe[0];
          return `${antes} ${lista}${despues}`;
        }),
      })),
    };
  }
}
