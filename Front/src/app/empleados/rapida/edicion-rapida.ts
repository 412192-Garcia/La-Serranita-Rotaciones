import { Component, computed, HostListener, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LucideArrowLeft, LucideCheck, LucideLoaderCircle, LucideSave, LucideStar, LucideUndo } from '@lucide/angular';
import { catchError, forkJoin, map, of } from 'rxjs';
import { Empleado, clavePuesto } from '../../models/empleado';
import { GrupoPuestos } from '../../models/grupo';
import { Tarea, ordenCategoria, textoCategoria } from '../../models/tarea';
import { CronogramaService, mensajeDeError } from '../../services/cronograma.service';
import { EmpleadoService } from '../../services/empleado.service';
import { GrupoService } from '../../services/grupo.service';
import { TareaService } from '../../services/tarea.service';
import { ConfirmacionService } from '../../shared/confirmacion/confirmacion.service';
import { ToastService } from '../../shared/toast/toast.service';

type Pestana = 'tareas' | 'puestos' | 'principales';

/** Una columna de la tabla: una tarea, un grupo o un puesto. bloque: el encabezado de arriba (categoría o "Grupos"). */
interface Columna {
  clave: string;
  texto: string;
  bloque: string;
  /** Para el color del bloque (cat-entrada, cat-sopladora…). */
  clase: string;
}

/** Cómo está una casilla: tildada, y si se puede tocar (un puesto que sabe por su grupo no se destilda acá). */
interface Casilla {
  si: boolean;
  puede: boolean;
  nota?: string;
}

/**
 * Edición rápida: todos los empleados en una tabla, con una casilla por tarea, puesto o estrella. Los cambios se
 * guardan todos juntos con Guardar (o se descartan). Lo demás (nombre, entrenamiento, roles) sigue en la ficha.
 */
@Component({
  selector: 'app-edicion-rapida',
  imports: [RouterLink, LucideArrowLeft, LucideCheck, LucideLoaderCircle, LucideSave, LucideStar, LucideUndo],
  templateUrl: './edicion-rapida.html',
  styleUrl: './edicion-rapida.css',
})
export class EdicionRapida implements OnInit {
  private api = inject(EmpleadoService);
  private tareasApi = inject(TareaService);
  private gruposApi = inject(GrupoService);
  private cronogramas = inject(CronogramaService);
  private toast = inject(ToastService);
  private confirmacion = inject(ConfirmacionService);

  cargando = signal(true);
  /** Lo que se está editando. */
  empleados = signal<Empleado[]>([]);
  /** Cómo está guardado cada uno (por id): para ver qué cambió y para descartar. */
  private guardados = signal<Map<number, Empleado>>(new Map());
  enviando = signal(false);
  private tareas = signal<Tarea[]>([]);
  private grupos = signal<GrupoPuestos[]>([]);
  private puestos = signal<string[]>([]);

  pestana = signal<Pestana>('tareas');
  readonly pestanas: { valor: Pestana; texto: string; ayuda: string }[] = [
    { valor: 'tareas', texto: 'Tareas', ayuda: 'Las tareas que sabe hacer cada uno. Las que piden saber sólo se las dan a los que las tienen tildadas.' },
    { valor: 'puestos', texto: 'Puestos', ayuda: 'Los puestos que sabe. Un grupo (Parque) incluye todos sus puestos.' },
    { valor: 'principales', texto: 'Estrellas', ayuda: 'En qué puestos tiene prioridad. Sólo en los que sabe.' },
  ];
  ayuda = computed(() => this.pestanas.find((p) => p.valor === this.pestana())!.ayuda);

  columnas = computed<Columna[]>(() => {
    if (this.pestana() === 'tareas') {
      // Primero Sopladora y Plancha (las que más se tildan a mano), después las zonas; en cada una, abrir y cerrar.
      const orden = (g: string | null) => (g === 'Sopladora' ? -2 : g === 'Plancha' ? -1 : ordenCategoria(g));
      return this.tareas()
        .filter((t) => t.requiereSaber)
        .sort((a, b) => orden(a.grupo) - orden(b.grupo) || a.nombre.localeCompare(b.nombre))
        .map((t) => ({
          clave: String(t.id),
          texto: t.nombre,
          bloque: textoCategoria(t.grupo),
          clase: 'cat-' + (t.grupo ?? 'ninguna').toLowerCase(),
        }));
    }
    const sueltos = this.puestos().map((p) => ({ clave: p, texto: p, bloque: 'Puestos', clase: 'cat-puestos' }));
    if (this.pestana() === 'principales') return sueltos;
    return [...this.grupos().map((g) => ({ clave: g.nombre, texto: g.nombre, bloque: 'Grupos', clase: 'cat-grupos' })), ...sueltos];
  });

  /** Los bloques de arriba (categorías), con cuántas columnas ocupa cada uno. */
  bloques = computed(() => {
    const r: { texto: string; clase: string; ancho: number }[] = [];
    for (const c of this.columnas()) {
      const ultimo = r[r.length - 1];
      if (ultimo && ultimo.texto === c.bloque) ultimo.ancho++;
      else r.push({ texto: c.bloque, clase: c.clase, ancho: 1 });
    }
    return r;
  });

  ngOnInit(): void {
    forkJoin({
      empleados: this.api.listar(),
      tareas: this.tareasApi.listar(),
      grupos: this.gruposApi.listar(),
      puestos: this.cronogramas.puestos(),
    }).subscribe({
      next: ({ empleados, tareas, grupos, puestos }) => {
        const esGrupo = (p: string) => grupos.some((g) => clavePuesto(g.nombre) === clavePuesto(p));
        const todos = [...puestos];
        for (const p of [...empleados.flatMap((e) => [...e.puestos, ...e.principales]), ...grupos.flatMap((g) => g.puestos)]) {
          if (!esGrupo(p) && !todos.some((t) => clavePuesto(t) === clavePuesto(p))) todos.push(p);
        }
        this.puestos.set(todos.sort((a, b) => a.localeCompare(b)));
        this.grupos.set(grupos);
        this.tareas.set(tareas);
        this.empleados.set(empleados);
        this.guardados.set(new Map(empleados.map((e) => [e.id!, e])));
        this.cargando.set(false);
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.cargando.set(false);
      },
    });
  }

  elegir(p: Pestana): void {
    this.pestana.set(p);
  }

  private grupoQueLoTiene(e: Empleado, puesto: string): GrupoPuestos | undefined {
    return this.grupos().find(
      (g) => this.tiene(e.puestos, g.nombre) && g.puestos.some((x) => clavePuesto(x) === clavePuesto(puesto)),
    );
  }

  private tiene(lista: string[], nombre: string): boolean {
    return lista.some((x) => clavePuesto(x) === clavePuesto(nombre));
  }

  private loSabe(e: Empleado, puesto: string): boolean {
    return this.tiene(e.puestos, puesto) || !!this.grupoQueLoTiene(e, puesto);
  }

  casilla(e: Empleado, c: Columna): Casilla {
    switch (this.pestana()) {
      case 'tareas':
        return { si: (e.tareas ?? []).includes(Number(c.clave)), puede: true };
      case 'puestos': {
        if (this.tiene(e.puestos, c.clave)) return { si: true, puede: true };
        const g = this.grupoQueLoTiene(e, c.clave);
        return g ? { si: true, puede: false, nota: 'Lo sabe por el grupo ' + g.nombre } : { si: false, puede: true };
      }
      case 'principales': {
        const si = this.tiene(e.principales, c.clave);
        return this.loSabe(e, c.clave) ? { si, puede: true } : { si: false, puede: false, nota: 'No sabe ' + c.texto };
      }
    }
  }

  alternar(e: Empleado, c: Columna): void {
    const actual = this.casilla(e, c);
    if (!actual.puede) return;
    this.poner(e, c, !actual.si);
  }

  /** Tocar el encabezado: si todos (los que se pueden) la tienen, se la saca a todos; si no, se la pone a todos. */
  alternarColumna(c: Columna): void {
    const tocables = this.empleados().filter((e) => this.casilla(e, c).puede);
    if (!tocables.length) return;
    const poner = tocables.some((e) => !this.casilla(e, c).si);
    tocables.forEach((e) => this.casilla(e, c).si !== poner && this.poner(e, c, poner));
  }

  cuantos(c: Columna): number {
    return this.empleados().filter((e) => this.casilla(e, c).si).length;
  }

  private poner(e: Empleado, c: Columna, si: boolean): void {
    let nuevo: Empleado;
    if (this.pestana() === 'tareas') {
      const id = Number(c.clave);
      const tareas = (e.tareas ?? []).filter((x) => x !== id);
      nuevo = { ...e, tareas: si ? [...tareas, id] : tareas };
    } else if (this.pestana() === 'principales') {
      const sin = e.principales.filter((p) => clavePuesto(p) !== clavePuesto(c.clave));
      nuevo = { ...e, principales: si ? [...sin, c.clave] : sin };
    } else {
      const sin = e.puestos.filter((p) => clavePuesto(p) !== clavePuesto(c.clave));
      let puestos = si ? [...sin, c.clave] : sin;
      const grupo = this.grupos().find((g) => g.nombre === c.clave);
      // Al poner un grupo, sus puestos sueltos sobran (como en la ficha).
      if (si && grupo) puestos = puestos.filter((p) => p === grupo.nombre || !grupo.puestos.some((x) => clavePuesto(x) === clavePuesto(p)));
      nuevo = { ...e, puestos };
      // Lo que deja de saber deja de ser estrella, y pierde los roles de ese puesto.
      nuevo = {
        ...nuevo,
        principales: nuevo.principales.filter((p) => this.loSabe(nuevo, p)),
        roles: (nuevo.roles ?? []).filter((r) => this.loSabe(nuevo, r.puesto) || !this.tiene(this.puestos(), r.puesto)),
      };
    }
    this.empleados.update((l) => l.map((x) => (x.id === e.id ? nuevo : x)));
  }

  /** Lo que se compara para saber si cambió (en cualquier orden). */
  private static firma(e: Empleado): string {
    const orden = (l: (string | number)[]) => [...l].map(String).sort().join('|');
    return [
      orden(e.puestos),
      orden(e.principales),
      orden(e.tareas ?? []),
      orden((e.roles ?? []).map((r) => r.puesto + ':' + r.rol)),
    ].join('#');
  }

  /** Los que tienen cambios sin guardar. */
  cambiados = computed(() =>
    this.empleados().filter((e) => {
      const antes = this.guardados().get(e.id!);
      return !antes || EdicionRapida.firma(antes) !== EdicionRapida.firma(e);
    }),
  );

  hayCambios(): boolean {
    return this.cambiados().length > 0;
  }

  descartar(): void {
    this.empleados.set(this.empleados().map((e) => this.guardados().get(e.id!) ?? e));
  }

  guardar(): void {
    const lista = this.cambiados();
    if (!lista.length || this.enviando()) return;
    this.enviando.set(true);
    forkJoin(
      lista.map((e) =>
        this.api.guardar(e).pipe(
          map((guardado) => ({ e, guardado, error: null as string | null })),
          catchError((err) => of({ e, guardado: null as Empleado | null, error: mensajeDeError(err, 'no se pudo guardar.') })),
        ),
      ),
    ).subscribe((resultados) => {
      const guardados = new Map(this.guardados());
      for (const r of resultados) {
        if (!r.guardado) continue;
        guardados.set(r.guardado.id!, r.guardado);
        this.empleados.update((l) => l.map((x) => (x.id === r.guardado!.id ? r.guardado! : x)));
      }
      this.guardados.set(guardados);
      this.enviando.set(false);
      const fallaron = resultados.filter((r) => r.error);
      if (fallaron.length) fallaron.forEach((r) => this.toast.error(`${r.e.nombre}: ${r.error}`));
      else this.toast.exito(lista.length === 1 ? 'Empleado guardado.' : `${lista.length} empleados guardados.`);
    });
  }

  /** Para el guard de la ruta: si hay cambios sin guardar, se pregunta antes de salir. */
  async puedeSalir(): Promise<boolean> {
    if (!this.hayCambios()) return true;
    return this.confirmacion.pedir({
      titulo: 'Cambios sin guardar',
      mensaje: `Hay cambios en ${this.cambiados().length === 1 ? '1 empleado' : this.cambiados().length + ' empleados'} sin guardar. ¿Salir igual?`,
      aceptar: 'Salir sin guardar',
      peligro: true,
    });
  }

  @HostListener('window:beforeunload', ['$event'])
  avisarAlCerrar(evento: BeforeUnloadEvent): void {
    if (this.hayCambios()) evento.preventDefault();
  }
}
