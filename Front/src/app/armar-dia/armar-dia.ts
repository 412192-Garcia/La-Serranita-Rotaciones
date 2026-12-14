import { Component, computed, effect, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import {
  LucideBan,
  LucideCheck,
  LucideChevronDown,
  LucideCircleCheck,
  LucideLoaderCircle,
  LucideMinus,
  LucidePlus,
  LucideSearch,
  LucideStar,
  LucideTriangleExclamationPoint,
  LucideUtensils,
  LucideWandSparkles,
  LucideX,
} from '@lucide/angular';
import { AFLUENCIAS, Afluencia, Cronograma, Renglon, Sugerencia, puestosPorNumero, textoAfluencia } from '../models/cronograma';
import { Empleado, clavePuesto, nombreCorto, puedeHacer } from '../models/empleado';
import { CronogramaService, mensajeDeError } from '../services/cronograma.service';
import { EmpleadoService } from '../services/empleado.service';
import { TareaService } from '../services/tarea.service';
import { AjustesService } from '../services/ajustes.service';
import { GrupoService } from '../services/grupo.service';
import { DiaService } from '../services/dia.service';
import { PuestoService } from '../services/puesto.service';
import { GrupoPuestos } from '../models/grupo';
import { forkJoin } from 'rxjs';
import { LineaTarea, MOMENTOS, TareaAsignada, avisoDeTarea, comodinesAlAbrir, resumenTareas, lineasDeTareas, ordenCategoria, partesDeSubtareas, quienesEnPuestos, textoCategoria } from '../models/tarea';
import { hoyLocal as fechaDeHoy } from '../shared/fecha';
import { ToastService } from '../shared/toast/toast.service';
import { TarjetaAcompanante, VistaCronograma } from '../shared/vista-cronograma/vista-cronograma';

/** Lo que se marcó hoy: queda guardado en este dispositivo hasta mañana. */
interface DiaGuardado {
  ausentes: number[];
  /** Por empleado, las claves de los puestos que hoy no puede hacer. */
  noHoy: Record<number, string[]>;
  afluencia: Afluencia;
  /** Por empleado en entrenamiento, con quién va en cada tramo del día. */
  acompanan?: Record<number, Tramo[]>;
  /** Cuántos van hoy a la Tirolesa y desde qué hora (null: al terminar el almuerzo). */
  tiroleses?: number;
  abreTirolesa?: string | null;
  /** Puestos que hoy no abren. */
  cerrados?: string[];
  /** Los que no trajeron comida: comen en la cantina. */
  cantina?: number[];
}

/** Cuántos tiroleses se usaron la última vez: el día siguiente arranca con eso. */
const CLAVE_TIROLESES = 'rotaciones.tiroleses';

function ultimosTiroleses(): number {
  const n = Number(localStorage.getItem(CLAVE_TIROLESES));
  return Number.isFinite(n) && n >= 0 && localStorage.getItem(CLAVE_TIROLESES) !== null ? n : 3;
}

/** Desde qué hora (null = desde el principio) acompaña a quién. */
interface Tramo {
  desde: string | null;
  acompananteId: number | null;
}

function hoyLocal(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const CLAVE_DIA = `rotaciones.dia.${hoyLocal()}`;

function leerDia(): DiaGuardado | null {
  try {
    const texto = localStorage.getItem(CLAVE_DIA);
    return texto ? (JSON.parse(texto) as DiaGuardado) : null;
  } catch {
    return null;
  }
}

@Component({
  selector: 'app-armar-dia',
  imports: [
    RouterLink,
    VistaCronograma,
    LucideBan,
    LucideCheck,
    LucideChevronDown,
    LucideCircleCheck,
    LucideLoaderCircle,
    LucideMinus,
    LucidePlus,
    LucideSearch,
    LucideStar,
    LucideTriangleExclamationPoint,
    LucideUtensils,
    LucideWandSparkles,
    LucideX,
  ],
  templateUrl: './armar-dia.html',
  styleUrl: './armar-dia.css',
})
export class ArmarDia implements OnInit {
  private api = inject(CronogramaService);
  private empleadosApi = inject(EmpleadoService);
  private tareasApi = inject(TareaService);
  private ajustes = inject(AjustesService);
  private gruposApi = inject(GrupoService);
  private dias = inject(DiaService);
  private puestosApi = inject(PuestoService);
  private router = inject(Router);
  private toast = inject(ToastService);

  readonly afluencias = AFLUENCIAS;
  readonly textoAfluencia = textoAfluencia;
  readonly clavePuesto = clavePuesto;
  readonly puedeHacer = puedeHacer;

  cargando = signal(true);
  empleados = signal<Empleado[]>([]);
  grupos = signal<GrupoPuestos[]>([]);
  /** Grupos desplegados para tocar sus puestos de a uno: "idEmpleado|grupo". */
  abiertos = signal<Set<string>>(new Set());

  private guardado = leerDia();
  ausentes = signal<number[]>(this.guardado?.ausentes ?? []);
  noHoy = signal<Record<number, string[]>>(this.guardado?.noHoy ?? {});
  afluencia = signal<Afluencia>(this.guardado?.afluencia ?? 'MEDIA');
  acompanan = signal<Record<number, Tramo[]>>(this.guardado?.acompanan ?? {});
  /** Cuántos van hoy a la Tirolesa (fijos: no rotan). Las reglas cuentan sólo a los del parque. */
  tiroleses = signal<number>(this.guardado?.tiroleses ?? ultimosTiroleses());
  /** Desde qué hora abre la Tirolesa; null: cuando termina el almuerzo. */
  abreTirolesa = signal<string | null>(this.guardado?.abreTirolesa ?? null);
  /** Puestos que hoy no abren (nombres como en Puestos). */
  cerrados = signal<string[]>(this.guardado?.cerrados ?? []);
  /** Los que no trajeron comida (comen en la cantina; si está cerrada, al final). */
  cantina = signal<number[]>(this.guardado?.cantina ?? []);
  /** Los puestos que se pueden cerrar hoy (todos menos la Tirolesa, que se maneja aparte). */
  puestosParaCerrar = signal<string[]>([]);

  regulares = computed(() => this.empleados().filter((e) => !e.enEntrenamiento));
  enEntrenamiento = computed(() => this.empleados().filter((e) => e.enEntrenamiento));
  /** Los que vinieron y ocupan un número (sin los que están en entrenamiento). */
  presentes = computed(() => this.regulares().filter((e) => !this.ausentes().includes(e.id!)));
  aprendicesPresentes = computed(() => this.enEntrenamiento().filter((e) => !this.ausentes().includes(e.id!)));

  /** Las tareas de antes de abrir, ya repartidas (se pueden cambiar a mano). */
  tareasDelDia = signal<TareaAsignada[]>([]);

  buscando = signal(false);
  sugerencias = signal<Sugerencia[] | null>(null);

  elegidaId = signal<number | null>(null);
  cronograma = signal<Cronograma | null>(null);
  /** Número del cronograma → id del empleado que lo hace. */
  asignacion = signal<Map<number, number | null>>(new Map());

  numeros = computed(() => [...this.asignacion().keys()].sort((a, b) => a - b));
  private puestosDeNumero = computed(() => {
    const c = this.cronograma();
    return c ? puestosPorNumero(c) : new Map<number, string[]>();
  });
  nombres = computed(() => {
    const porId = new Map(this.empleados().map((e) => [e.id!, nombreCorto(e)]));
    const mapa = new Map<number, string>();
    this.asignacion().forEach((id, numero) => {
      const nombre = id == null ? undefined : porId.get(id);
      if (nombre) mapa.set(numero, nombre);
    });
    return mapa;
  });

  constructor() {
    effect(() => {
      const dia: DiaGuardado = {
        ausentes: this.ausentes(),
        noHoy: this.noHoy(),
        afluencia: this.afluencia(),
        acompanan: this.acompanan(),
        tiroleses: this.tiroleses(),
        abreTirolesa: this.abreTirolesa(),
        cerrados: this.cerrados(),
        cantina: this.cantina(),
      };
      try {
        localStorage.setItem(CLAVE_DIA, JSON.stringify(dia));
        localStorage.setItem(CLAVE_TIROLESES, String(this.tiroleses()));
      } catch {
        // Sin almacenamiento sólo se pierde lo marcado al recargar.
      }
    });
  }

  ngOnInit(): void {
    this.ajustes.cargar();
    forkJoin({ empleados: this.empleadosApi.listar(), grupos: this.gruposApi.listar(), puestos: this.puestosApi.listar() }).subscribe({
      next: ({ empleados: l, grupos, puestos }) => {
        this.grupos.set(grupos);
        const nombres = puestos.map((p) => p.nombre).filter((n) => clavePuesto(n) !== 'tirolesa');
        this.puestosParaCerrar.set(nombres.sort((a, b) => a.localeCompare(b)));
        // Un puesto que ya no existe no queda marcado como cerrado.
        this.cerrados.update((l) => l.filter((c) => nombres.some((n) => clavePuesto(n) === clavePuesto(c))));
        this.empleados.set(l);
        this.descartarMarcasViejas(l);
        this.cargando.set(false);
        // Vuelve del generador con un cronograma para hoy: se usa como si se hubiera elegido.
        const generado = this.dias.tomarGenerado();
        if (generado) {
          this.elegidaId.set(null);
          this.asignacion.set(generado.asignacion);
          this.cronograma.set(generado.cronograma);
          this.repartirTareas();
          setTimeout(() => document.getElementById('cronograma-elegido')?.scrollIntoView({ behavior: 'smooth' }));
        }
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.cargando.set(false);
      },
    });
  }

  /** Lo marcado de empleados que ya no están, o de puestos que ya no sabe, no se arrastra. */
  private descartarMarcasViejas(empleados: Empleado[]): void {
    const porId = new Map(empleados.map((e) => [e.id!, puedeHacer(e).map(clavePuesto)]));
    this.ausentes.update((l) => l.filter((id) => porId.has(id)));
    const regulares = new Set(empleados.filter((e) => !e.enEntrenamiento).map((e) => e.id!));
    const aprendices = new Set(empleados.filter((e) => e.enEntrenamiento).map((e) => e.id!));
    this.acompanan.update((m) => {
      const limpio: Record<number, Tramo[]> = {};
      for (const [id, tramos] of Object.entries(m)) {
        if (!aprendices.has(Number(id))) continue;
        limpio[Number(id)] = tramos.map((t) => ({
          ...t,
          acompananteId: t.acompananteId != null && regulares.has(t.acompananteId) ? t.acompananteId : null,
        }));
      }
      return limpio;
    });
    this.noHoy.update((m) => {
      const limpio: Record<number, string[]> = {};
      for (const [id, claves] of Object.entries(m)) {
        const sabe = porId.get(Number(id));
        const vigentes = sabe ? claves.filter((c) => sabe.includes(c)) : [];
        if (vigentes.length) limpio[Number(id)] = vigentes;
      }
      return limpio;
    });
  }

  // --- En entrenamiento

  tramos(e: Empleado): Tramo[] {
    return this.acompanan()[e.id!] ?? [{ desde: null, acompananteId: e.acompananteHabitualId }];
  }

  private cambiarTramos(e: Empleado, cambio: (t: Tramo[]) => Tramo[]): void {
    const nuevos = cambio(this.tramos(e).map((t) => ({ ...t })));
    this.acompanan.update((m) => ({ ...m, [e.id!]: nuevos }));
  }

  cambiarAcompanante(e: Empleado, i: number, evento: Event): void {
    const valor = (evento.target as HTMLSelectElement).value;
    this.cambiarTramos(e, (t) => {
      t[i].acompananteId = valor === '' ? null : Number(valor);
      return t;
    });
  }

  cambiarDesde(e: Empleado, i: number, evento: Event): void {
    const valor = (evento.target as HTMLInputElement).value;
    this.cambiarTramos(e, (t) => {
      t[i].desde = valor || null;
      return t;
    });
  }

  agregarTramo(e: Empleado): void {
    this.cambiarTramos(e, (t) => [...t, { desde: '14:00', acompananteId: null }]);
  }

  quitarTramo(e: Empleado, i: number): void {
    this.cambiarTramos(e, (t) => t.filter((_, j) => j !== i));
  }

  nombreDe(id: number | null): string {
    const e = this.empleados().find((x) => x.id === id);
    return e ? nombreCorto(e) : '';
  }

  /** Qué falta para armar su tarjeta (con quién va, o si esa persona no vino). */
  avisoAprendiz(e: Empleado): string | null {
    for (const t of this.tramos(e)) {
      if (t.acompananteId == null) return 'Elegí con quién va.';
      if (!this.presentes().some((p) => p.id === t.acompananteId)) return `${this.nombreDe(t.acompananteId)} no vino hoy.`;
    }
    return null;
  }

  /** La tarjeta de cada uno en entrenamiento: la de su acompañante en cada tramo. */
  tarjetasAcompanantes = computed<TarjetaAcompanante[]>(() => {
    const c = this.cronograma();
    if (!c) return [];
    const numeroDe = new Map<number, number>();
    this.asignacion().forEach((id, numero) => {
      if (id != null) numeroDe.set(id, numero);
    });
    const tarjetaDe = new Map((c.tarjetas ?? []).map((t) => [t.empleado, t]));
    const resultado: TarjetaAcompanante[] = [];
    for (const e of this.aprendicesPresentes()) {
      const tramos = [...this.tramos(e)].sort((a, b) => (a.desde ?? '').localeCompare(b.desde ?? ''));
      if (tramos.some((t) => t.acompananteId == null || !numeroDe.has(t.acompananteId))) continue;
      const renglones: Renglon[] = [];
      let descanso: string | null = null;
      tramos.forEach((t, i) => {
        const desde = t.desde ?? '';
        const hasta = tramos[i + 1]?.desde ?? '99:99';
        const base = tarjetaDe.get(numeroDe.get(t.acompananteId!)!);
        if (!base) return;
        const delTramo = base.renglones.filter((r) => r.hora >= desde && r.hora < hasta);
        // Al cambiar de acompañante, el primer renglón es el cambio (lo de "cubierto por" es del otro).
        if (i > 0 && delTramo.length) {
          const destino = delTramo[0].texto.match(/rote a (.+)$/i)?.[1] ?? delTramo[0].texto;
          delTramo[0] = { hora: delTramo[0].hora, texto: `Pase a acompañar a ${this.nombreDe(t.acompananteId)} en ${destino}` };
        }
        renglones.push(...delTramo);
        const inicioDescanso = base.descanso?.slice(0, 5);
        if (!descanso && inicioDescanso && inicioDescanso >= desde && inicioDescanso < hasta) descanso = base.descanso;
      });
      const nombres = [...new Set(tramos.map((t) => this.nombreDe(t.acompananteId)))];
      resultado.push({
        nombre: nombreCorto(e),
        detalle: `acompaña a ${nombres.join(' y a ')}`,
        tarjeta: { empleado: 0, descanso, renglones },
        tareas: lineasDeTareas(this.tareasDelDia(), e.id!, (id) => this.nombreDe(id), this.companeroDe(), this.ajustes.subtareasSiempre()),
      });
    }
    return resultado;
  });

  // --- Tareas de antes de abrir

  /** Los que vinieron, para repartir las tareas (los que están en entrenamiento, con su acompañante). */
  private presentesParaTareas(): { empleadoId: number; acompananteId: number | null }[] {
    return [
      ...this.presentes().map((e) => ({ empleadoId: e.id!, acompananteId: null })),
      ...this.aprendicesPresentes().map((e) => {
        const primero = [...this.tramos(e)].sort((a, b) => (a.desde ?? '').localeCompare(b.desde ?? ''))[0];
        return { empleadoId: e.id!, acompananteId: primero?.acompananteId ?? null };
      }),
    ];
  }

  /** El que está en entrenamiento → su acompañante: hacen la misma parte de una tarea. */
  companeroDe = computed(() => {
    const mapa = new Map(this.presentesParaTareas().filter((p) => p.acompananteId != null).map((p) => [p.empleadoId, p.acompananteId!]));
    return (id: number) => mapa.get(id) ?? null;
  });

  /** La parte de cada uno de una tarea compartida (vacío si la hace uno solo). */
  partes(t: TareaAsignada): { nombre: string; subtareas: string[] }[] {
    const p = partesDeSubtareas(t, this.companeroDe());
    return t.empleadoIds.filter((id) => p.has(id)).map((id) => ({ nombre: this.nombreDe(id), subtareas: p.get(id)! }));
  }

  repartirTareas(): void {
    // Las pesadas las hacen los que quedan en Comodín apenas abre.
    const c = this.cronograma();
    const comodines = c ? comodinesAlAbrir(c, (n) => this.asignacion().get(n)) : [];
    const idDe = (n: number) => this.asignacion().get(n);
    const alAbrir = c ? quienesEnPuestos(c, idDe, 'abrir') : {};
    const alCerrar = c ? quienesEnPuestos(c, idDe, 'cerrar') : {};
    this.tareasApi.repartir(fechaDeHoy(), this.presentesParaTareas(), comodines, alAbrir, alCerrar).subscribe({
      next: (t) => this.tareasDelDia.set(t),
      error: (e) => this.toast.error(mensajeDeError(e, 'No se pudieron repartir las tareas.')),
    });
  }

  /** Todos los que vinieron, también los que están en entrenamiento. */
  todosLosPresentes = computed(() => [...this.presentes(), ...this.aprendicesPresentes()]);

  quitarDeTarea(tareaId: number, empleadoId: number): void {
    this.tareasDelDia.update((l) =>
      l.map((t) => (t.tareaId === tareaId ? { ...t, empleadoIds: t.empleadoIds.filter((id) => id !== empleadoId) } : t)),
    );
  }

  sumarATarea(tareaId: number, evento: Event): void {
    const select = evento.target as HTMLSelectElement;
    const id = Number(select.value);
    select.value = '';
    if (!id) return;
    this.tareasDelDia.update((l) =>
      l.map((t) => (t.tareaId === tareaId && !t.empleadoIds.includes(id) ? { ...t, empleadoIds: [...t.empleadoIds, id] } : t)),
    );
  }

  /** Lo que se ve debajo de cada tarea: si faltan personas. */
  avisoTarea(t: TareaAsignada): string | null {
    return avisoDeTarea(t);
  }

  /** Para la pestaña Tareas de la vista del cronograma. */
  resumen = computed(() => resumenTareas(this.tareasDelDia(), (id) => this.nombreDe(id), this.companeroDe()));

  tareasPorNumero = computed(() => {
    const mapa = new Map<number, LineaTarea[]>();
    this.asignacion().forEach((id, numero) => {
      const lineas =
        id == null ? [] : lineasDeTareas(this.tareasDelDia(), id, (x) => this.nombreDe(x), this.companeroDe(), this.ajustes.subtareasSiempre());
      if (lineas.length) mapa.set(numero, lineas);
    });
    return mapa;
  });

  /** Las tareas del día por momento (antes de abrir, pesadas, al cierre), para mostrarlas agrupadas. */
  tareasPorMomento = computed(() =>
    MOMENTOS.map((m) => ({
      ...m,
      tareas: this.tareasDelDia()
        // Las que ese día no se hacen (Plancha con poca gente) no se muestran.
        .filter((t) => (t.momento ?? 'APERTURA') === m.valor && t.cantidad > 0)
        .sort((a, b) => ordenCategoria(a.grupo) - ordenCategoria(b.grupo)),
    })).filter((m) => m.tareas.length),
  );
  readonly textoCategoria = textoCategoria;

  /** Al imprimir queda guardado quién hizo cada tarea, para no repetirla los próximos días. */
  guardarTareasHechas(): void {
    const hechas = this.tareasDelDia().map((t) => ({ tareaId: t.tareaId, empleadoIds: t.empleadoIds }));
    if (!hechas.length) return;
    this.tareasApi.guardarHechas(fechaDeHoy(), hechas).subscribe({
      error: (e) => this.toast.error(mensajeDeError(e, 'No se pudo guardar quién hizo cada tarea.')),
    });
  }

  /** Número → nombres de los que lo acompañan en algún momento. */
  acompanantesDe(numero: number): string {
    const id = this.asignacion().get(numero);
    if (id == null) return '';
    return this.aprendicesPresentes()
      .filter((e) => this.tramos(e).some((t) => t.acompananteId === id))
      .map((e) => e.nombre)
      .join(', ');
  }

  vino(e: Empleado): boolean {
    return !this.ausentes().includes(e.id!);
  }

  alternarAsistencia(e: Empleado): void {
    this.ausentes.update((l) => (l.includes(e.id!) ? l.filter((id) => id !== e.id) : [...l, e.id!]));
  }

  todosVinieron(): void {
    this.ausentes.set([]);
  }

  /** Lo que sabe como se cargó: los grupos enteros (con sus puestos) y los puestos sueltos. */
  sabeEnPartes(e: Empleado): { grupo: GrupoPuestos | null; nombre: string }[] {
    return e.puestos.map((p) => ({ grupo: this.grupos().find((g) => clavePuesto(g.nombre) === clavePuesto(p)) ?? null, nombre: p }));
  }

  /** Cuántos puestos del grupo puede hacer hoy. */
  puedeDelGrupo(e: Empleado, g: GrupoPuestos): number {
    return g.puestos.filter((p) => this.puedeHoy(e, p)).length;
  }

  principalEnGrupo(e: Empleado, g: GrupoPuestos): string[] {
    return g.puestos.filter((p) => e.principales.some((x) => clavePuesto(x) === clavePuesto(p)));
  }

  /** Si hoy puede algo del grupo, lo apaga entero; si no, lo prende entero. */
  alternarGrupoHoy(e: Empleado, g: GrupoPuestos): void {
    const apagar = this.puedeDelGrupo(e, g) > 0;
    const claves = g.puestos.map(clavePuesto);
    this.noHoy.update((m) => {
      const resto = (m[e.id!] ?? []).filter((c) => !claves.includes(c));
      return { ...m, [e.id!]: apagar ? [...resto, ...claves] : resto };
    });
  }

  abierto(e: Empleado, g: GrupoPuestos): boolean {
    return this.abiertos().has(`${e.id}|${g.nombre}`);
  }

  alternarAbierto(e: Empleado, g: GrupoPuestos): void {
    const clave = `${e.id}|${g.nombre}`;
    this.abiertos.update((s) => {
      const n = new Set(s);
      if (n.has(clave)) n.delete(clave);
      else n.add(clave);
      return n;
    });
  }

  /** En el celular, de quién se ven los puestos (en la compu se ven siempre). */
  verPuestos = signal<number | null>(null);

  /** Cuántos de los puestos que sabe no hace hoy. */
  menosHoy(e: Empleado): number {
    return (this.noHoy()[e.id!] ?? []).length;
  }

  puedeHoy(e: Empleado, puesto: string): boolean {
    return !(this.noHoy()[e.id!] ?? []).includes(clavePuesto(puesto));
  }

  alternarPuestoHoy(e: Empleado, puesto: string): void {
    const clave = clavePuesto(puesto);
    this.noHoy.update((m) => {
      const actual = m[e.id!] ?? [];
      const nuevo = actual.includes(clave) ? actual.filter((c) => c !== clave) : [...actual, clave];
      return { ...m, [e.id!]: nuevo };
    });
  }

  /** Los que vinieron, con lo que pueden hacer hoy (null = todo lo que saben). */
  private presentesDeHoy() {
    return this.presentes().map((e) => {
      const no = this.noHoy()[e.id!] ?? [];
      return {
        empleadoId: e.id!,
        puestosHoy: no.length ? puedeHacer(e).filter((p) => !no.includes(clavePuesto(p))) : null,
        trajoComida: this.trajoComida(e),
      };
    });
  }

  /** Va al generador con los que vinieron: pregunta fijos, rueda y lo que abre tarde, y reparte los números. */
  generar(): void {
    if (this.presentes().length === 0) {
      this.toast.error('Marcá quién vino hoy.');
      return;
    }
    this.dias.paraGenerar.set({
      afluencia: this.afluencia(),
      presentes: this.presentesDeHoy(),
      empleados: this.empleados(),
      paraTareas: this.presentesParaTareas(),
      tiroleses: Math.min(this.tiroleses(), this.presentes().length),
      abreTirolesa: this.abreTirolesa(),
      cerrados: this.cerrados(),
    });
    this.router.navigate(['/cronogramas/generar'], { queryParams: { dia: 1 } });
  }

  trajoComida(e: Empleado): boolean {
    return !this.cantina().includes(e.id!);
  }

  alternarComida(e: Empleado): void {
    this.cantina.update((l) => (l.includes(e.id!) ? l.filter((id) => id !== e.id) : [...l, e.id!]));
  }

  estaCerrado(puesto: string): boolean {
    return this.cerrados().some((c) => clavePuesto(c) === clavePuesto(puesto));
  }

  alternarCerrado(puesto: string): void {
    this.cerrados.update((l) => (this.estaCerrado(puesto) ? l.filter((c) => clavePuesto(c) !== clavePuesto(puesto)) : [...l, puesto]));
  }

  cambiarTiroleses(cuanto: number): void {
    this.tiroleses.update((n) => Math.max(0, Math.min(10, n + cuanto)));
  }

  cambiarAbreTirolesa(evento: Event): void {
    this.abreTirolesa.set((evento.target as HTMLInputElement).value || null);
  }

  buscar(): void {
    const presentes = this.presentes();
    if (presentes.length === 0) {
      this.toast.error('Marcá quién vino hoy.');
      return;
    }
    this.buscando.set(true);
    this.cronograma.set(null);
    this.elegidaId.set(null);
    const pedido = { afluencia: this.afluencia(), presentes: this.presentesDeHoy() };
    this.api.sugerir(pedido).subscribe({
      next: (s) => {
        this.sugerencias.set(s);
        this.buscando.set(false);
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.buscando.set(false);
      },
    });
  }

  usar(s: Sugerencia): void {
    const id = s.cronograma.id;
    this.elegidaId.set(id);
    this.api.obtener(id).subscribe({
      next: (c) => {
        this.asignacion.set(new Map(s.asignacion.map((a) => [a.numero, a.empleadoId])));
        this.cronograma.set(c);
        this.repartirTareas();
        setTimeout(() => document.getElementById('cronograma-elegido')?.scrollIntoView({ behavior: 'smooth' }));
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.elegidaId.set(null);
      },
    });
  }

  /** Cambia quién hace un número; si esa persona tenía otro, se intercambian. */
  reasignar(numero: number, evento: Event): void {
    const valor = (evento.target as HTMLSelectElement).value;
    const nuevo = valor === '' ? null : Number(valor);
    this.asignacion.update((actual) => {
      const mapa = new Map(actual);
      const anterior = mapa.get(numero) ?? null;
      if (nuevo != null) {
        for (const [n, id] of mapa) {
          if (id === nuevo && n !== numero) mapa.set(n, anterior);
        }
      }
      mapa.set(numero, nuevo);
      return mapa;
    });
  }

  avisos(numero: number): string[] {
    const id = this.asignacion().get(numero);
    if (id == null) return ['Nadie hace este número.'];
    const e = this.empleados().find((x) => x.id === id);
    if (!e) return [];
    const sabe = puedeHacer(e).map(clavePuesto);
    return (this.puestosDeNumero().get(numero) ?? []).flatMap((p) => {
      if (!sabe.includes(clavePuesto(p))) return [`No sabe ${p}.`];
      if (!this.puedeHoy(e, p)) return [`Hoy no puede ${p}.`];
      return [];
    });
  }

  sinPuesto = computed(() => {
    const asignados = new Set(this.asignacion().values());
    return this.presentes().filter((e) => !asignados.has(e.id!));
  });

  /** Los que ya hacen un número, ordenados por número. */
  conNumero = computed(() => {
    const porId = new Map(this.presentes().map((e) => [e.id!, e]));
    const lista: { numero: number; empleado: Empleado }[] = [];
    this.asignacion().forEach((id, numero) => {
      const empleado = id == null ? undefined : porId.get(id);
      if (empleado) lista.push({ numero, empleado });
    });
    return lista.sort((a, b) => a.numero - b.numero);
  });
}
