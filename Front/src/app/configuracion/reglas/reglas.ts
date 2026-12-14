import { Component, computed, HostListener, inject, OnInit, signal } from '@angular/core';
import { catchError, forkJoin, map, of } from 'rxjs';
import {
  LucideCopy,
  LucideFileUp,
  LucideGripVertical,
  LucideLoaderCircle,
  LucideMinus,
  LucidePencil,
  LucidePlus,
  LucideTable,
  LucideTrash,
  LucideTriangleExclamationPoint,
  LucideX,
} from '@lucide/angular';
import { AFLUENCIAS, Afluencia, textoAfluencia } from '../../models/cronograma';
import { ReglaApertura, personasDe, textoHorario } from '../../models/regla';
import { clavePuesto } from '../../models/empleado';
import { PuestoParque } from '../../models/puesto';
import { mensajeDeError } from '../../services/cronograma.service';
import { ReglaService } from '../../services/regla.service';
import { PuestoService } from '../../services/puesto.service';
import { ConfirmacionService } from '../../shared/confirmacion/confirmacion.service';
import { ToastService } from '../../shared/toast/toast.service';
import { EditorRegla } from './editor-regla';

/** Una celda de la tabla de reglas: qué es ese puesto con esa cantidad de gente. */
interface Celda {
  texto: string;
  clase: 'fijo' | 'tarde' | 'rota' | 'junto' | 'cerrado';
  inicia: boolean;
  /** Para leerlo al pasar el mouse. */
  detalle: string;
}

interface FilaRegla {
  regla: ReglaApertura;
  /**
   * Lo de cada columna. Los puestos que hace una misma persona van en una celda ancha (span) con una barra "Rota"
   * por persona, que abarca sus puestos (desde/hasta: columnas dentro de la celda, desde 1).
   */
  segmentos: { span: number; celda: Celda; puestos: string; columnas: string[]; barras?: { desde: number; hasta: number; inicia: boolean; detalle: string }[] }[];
  mal: boolean;
  /** Lo que cambia en el día, por hora: "16:00" "Cajero −1". */
  horarios: { hora: string; texto: string; tipo: string; detalle: string }[];
}


/** Qué puestos se abren según cuántos empleados hay y la afluencia. El generador arma la rueda con esto. */
@Component({
  selector: 'app-reglas',
  imports: [
    EditorRegla,
    LucideCopy,
    LucideFileUp,
    LucideGripVertical,
    LucideLoaderCircle,
    LucideMinus,
    LucidePencil,
    LucidePlus,
    LucideTable,
    LucideTrash,
    LucideTriangleExclamationPoint,
    LucideX,
  ],
  templateUrl: './reglas.html',
  styleUrl: './reglas.css',
})
export class Reglas implements OnInit {
  private api = inject(ReglaService);
  private toast = inject(ToastService);
  private confirmacion = inject(ConfirmacionService);
  private puestosApi = inject(PuestoService);

  readonly afluencias = AFLUENCIAS;
  readonly textoAfluencia = textoAfluencia;
  readonly personasDe = personasDe;

  cargando = signal(true);
  importando = signal(false);
  reglas = signal<ReglaApertura[]>([]);
  /** La regla que se está creando o cambiando (en el editor). */
  editando = signal<ReglaApertura | null>(null);

  /** Las cantidades de empleados que tienen alguna regla, de menor a mayor. */
  cantidades = computed(() => [...new Set(this.reglas().map((r) => r.empleados))].sort((a, b) => a - b));

  ngOnInit(): void {
    this.cargar();
    this.api.ordenRotacion().subscribe({ next: (o) => this.orden.set(o), error: () => this.orden.set([]) });
    this.puestosApi.listar().subscribe({
      next: (l) => {
        this.puestosParque.set(l);
        this.catalogo.set(l.map((p) => p.nombre));
      },
      error: () => {},
    });
  }

  /** "3 fijos, 9 rotan" (lo de la regla en una línea, para el celular). */
  resumenRegla(r: ReglaApertura): string {
    const fijos = r.fijos.reduce((s, f) => s + f.personas, 0);
    const rotan = r.lugares.length;
    return `${fijos} ${fijos === 1 ? 'fijo' : 'fijos'}, ${rotan} ${rotan === 1 ? 'rota' : 'rotan'}`;
  }

  // --- Orden de rotación (se arrastra)

  /** El orden de rotación predeterminado, como se está editando. */
  orden = signal<string[]>([]);
  catalogo = signal<string[]>([]);
  ordenCambiado = signal(false);
  guardandoOrden = signal(false);
  /** El que se está arrastrando (su posición en la lista). */
  arrastrando = signal<number | null>(null);

  /** "Entrada → Canilla → Minigolf…", para verlo con el orden plegado. */
  resumenOrden = computed(() => this.orden().join(' → '));

  /** Los puestos que todavía no están en el orden, para agregarlos. */
  fueraDelOrden = computed(() => this.catalogo().filter((p) => !this.orden().includes(p)));

  tomar(evento: PointerEvent, i: number): void {
    evento.preventDefault();
    (evento.currentTarget as HTMLElement).setPointerCapture(evento.pointerId);
    this.arrastrando.set(i);
  }

  /** Mientras se arrastra: el que se lleva pasa al lugar del que tiene debajo. */
  mover(evento: PointerEvent): void {
    const desde = this.arrastrando();
    if (desde === null) return;
    const debajo = document.elementFromPoint(evento.clientX, evento.clientY)?.closest('[data-orden]') as HTMLElement | null;
    if (!debajo) return;
    const hasta = Number(debajo.dataset['orden']);
    if (Number.isNaN(hasta) || hasta === desde) return;
    this.orden.update((l) => {
      const copia = [...l];
      const [x] = copia.splice(desde, 1);
      copia.splice(hasta, 0, x);
      return copia;
    });
    this.arrastrando.set(hasta);
    this.ordenCambiado.set(true);
  }

  soltar(): void {
    this.arrastrando.set(null);
  }

  agregarAlOrden(evento: Event): void {
    const select = evento.target as HTMLSelectElement;
    const puesto = select.value;
    select.value = '';
    if (!puesto) return;
    this.orden.update((l) => [...l, puesto]);
    this.ordenCambiado.set(true);
  }

  quitarDelOrden(i: number): void {
    this.orden.update((l) => l.filter((_, j) => j !== i));
    this.ordenCambiado.set(true);
  }

  guardarOrden(): void {
    this.guardandoOrden.set(true);
    this.api.guardarOrdenRotacion(this.orden()).subscribe({
      next: (o) => {
        this.orden.set(o);
        this.ordenCambiado.set(false);
        this.guardandoOrden.set(false);
        this.toast.exito('Orden guardado: la rueda de todas las reglas sigue este orden.');
        this.cargar();
      },
      error: (e) => {
        this.guardandoOrden.set(false);
        this.toast.error(mensajeDeError(e, 'No se pudo guardar el orden.'));
      },
    });
  }

  // --- Tabla: una afluencia a la vez, una fila por cantidad de empleados y una columna por puesto.

  vista = signal<Afluencia>('MEDIA');
  private puestosParque = signal<PuestoParque[]>([]);
  /** Los puestos con su horario, para el editor. */
  catalogoCompleto = computed(() => this.puestosParque());

  /** Si el puesto abre tarde (Tirolesa): en la regla va con su gente. */
  private esDeTarde(puesto: string): boolean {
    return this.puestosParque().some((p) => clavePuesto(p.nombre) === clavePuesto(puesto) && p.abreTarde?.tipo === 'ABRE_TARDE');
  }

  /**
   * Las columnas. En la edición rápida salen de lo guardado, así no se corren al tocar (un puesto que pasa a fijo
   * queda donde estaba); lo nuevo va al final.
   */
  columnas = computed(() => {
    if (!this.rapida()) return this.columnasDe(this.reglas());
    const base = this.columnasDe([...this.guardadas().values()]);
    const claves = new Set(base.map(clavePuesto));
    return [...base, ...this.columnasDe(this.reglas()).filter((c) => !claves.has(clavePuesto(c)))];
  });

  /** Primero los fijos, después la Tirolesa, después la rueda en el orden de rotación. */
  private columnasDe(todas: ReglaApertura[]): string[] {
    const reglas = todas.filter((r) => r.afluencia === this.vista());
    const fijos: string[] = [];
    const tarde: string[] = [];
    const rueda: string[] = [];
    const vistos = new Set<string>();
    const sumar = (lista: string[], p: string) => {
      if (vistos.has(clavePuesto(p))) return;
      vistos.add(clavePuesto(p));
      lista.push(p);
    };
    for (const r of reglas) for (const f of r.fijos) sumar(f.abre || this.esDeTarde(f.puesto) ? tarde : fijos, f.puesto);
    for (const r of reglas) for (const l of r.lugares) for (const p of l) sumar(rueda, p);
    const orden = this.orden().map(clavePuesto);
    const lugar = (p: string) => {
      const i = orden.indexOf(clavePuesto(p));
      return i < 0 ? orden.length : i;
    };
    rueda.sort((a, b) => lugar(a) - lugar(b) || a.localeCompare(b));
    return [...fijos, ...tarde, ...rueda];
  }

  /** El nombre con cortes por sílaba (guion invisible) en las palabras largas: "Bús-queda", no "Búsqued-a". */
  readonly partible = partible;

  /** Si dos filas (por posición) tienen lo mismo en el día: para no repetirlo en cada una. */
  mismoDiaQue(i: number, j: number): boolean {
    const filas = this.filas();
    if (j < 0 || j >= filas.length) return false;
    const texto = (f: FilaRegla) => f.horarios.map((h) => h.hora + h.texto).join('|');
    return texto(filas[i]) === texto(filas[j]);
  }

  filas = computed<FilaRegla[]>(() =>
    this.reglas()
      .filter((r) => r.afluencia === this.vista())
      .sort((a, b) => a.empleados - b.empleados)
      .map((r) => {
        const celdas = new Map<string, Celda>();
        for (const f of r.fijos) {
          const tarde = !!f.abre || this.esDeTarde(f.puesto);
          celdas.set(clavePuesto(f.puesto), {
            texto: tarde ? `×${f.personas}${f.abre ? ' · ' + f.abre : ''}` : f.personas > 1 ? `Fijo ×${f.personas}` : 'Fijo',
            clase: tarde ? 'tarde' : 'fijo',
            inicia: false,
            detalle: tarde
              ? `${f.personas} en ${f.puesto}${f.abre ? ' desde las ' + f.abre : ' cuando abre'}; antes cubren el parque`
              : `${f.personas === 1 ? 'Una persona' : f.personas + ' personas'} todo el día`,
          });
        }
        // Los lugares de un solo puesto: "Rota".
        r.lugares.forEach((l, i) => {
          if (l.length !== 1 || celdas.has(clavePuesto(l[0]))) return;
          celdas.set(clavePuesto(l[0]), { texto: 'Rota', clase: 'rota', inicia: i === 0, detalle: 'Entra en la rueda' });
        });
        // Los que hace una misma persona se juntan en bloques; si dos lugares comparten un puesto (Búsqueda, mitad
        // con Travesía y mitad con Laberinto), van en el mismo bloque: "2 personas" para los tres.
        const bloques: { puestos: Set<string>; nombres: string[]; lugares: string[][]; inicia: boolean; arrancan: boolean[] }[] = [];
        r.lugares.forEach((l, i) => {
          if (l.length < 2) return;
          const claves = l.map(clavePuesto);
          const tocan = bloques.filter((b) => claves.some((c) => b.puestos.has(c)));
          const b = { puestos: new Set(claves), nombres: [...l], lugares: [l], inicia: i === 0, arrancan: [i === 0] };
          for (const t of tocan) {
            t.puestos.forEach((c) => b.puestos.add(c));
            t.nombres.forEach((n) => b.nombres.includes(n) || b.nombres.push(n));
            b.lugares.push(...t.lugares);
            b.arrancan.push(...t.arrancan);
            b.inicia ||= t.inicia;
            bloques.splice(bloques.indexOf(t), 1);
          }
          bloques.push(b);
        });
        const columnas = this.columnas();
        const enColumnas = columnas.map(clavePuesto);
        const segmentos: FilaRegla['segmentos'] = [];
        for (let i = 0; i < columnas.length; i++) {
          const clave = enColumnas[i];
          const b = bloques.find((x) => x.puestos.has(clave));
          if (b) {
            // Las columnas del bloque tienen que estar seguidas para ir en una sola celda.
            const span = b.puestos.size;
            const seguidas = enColumnas.slice(i, i + span).every((c) => b.puestos.has(c));
            const personas = b.lugares.length;
            const detalle =
              personas === 1
                ? `Una persona hace ${unir(b.nombres)}`
                : `${personas} personas: ` + b.lugares.map((l) => unir(l)).join('; ');
            if (seguidas) {
              // Una barra por persona, sobre las columnas de sus puestos (en orden de columnas).
              const delBloque = enColumnas.slice(i, i + span);
              const barras = b.lugares
                .map((l, j) => {
                  const pos = l.map((p) => delBloque.indexOf(clavePuesto(p)) + 1).filter((x) => x > 0);
                  return { desde: Math.min(...pos), hasta: Math.max(...pos), inicia: b.arrancan[j], detalle: `Una persona hace ${unir(l)}` };
                })
                .sort((x, y) => x.desde - y.desde || x.hasta - y.hasta);
              segmentos.push({ span, celda: { texto: 'Rota', clase: 'junto', inicia: b.inicia, detalle }, puestos: unir(b.nombres), columnas: columnas.slice(i, i + span), barras });
              i += span - 1;
              continue;
            }
            const otros = b.nombres.filter((n) => clavePuesto(n) !== clave);
            segmentos.push({ span: 1, celda: { texto: `Rota con ${otros.join(', ')}`, clase: 'rota', inicia: b.inicia, detalle }, puestos: columnas[i], columnas: [columnas[i]] });
            continue;
          }
          segmentos.push({ span: 1, celda: celdas.get(clave) ?? this.cerrado, puestos: columnas[i], columnas: [columnas[i]] });
        }
        const horarios = [...(r.horarios ?? [])]
          .sort((a, b) => a.desde.localeCompare(b.desde))
          .map((h) => ({
            hora: h.hasta ? `${h.desde}–${h.hasta}` : h.desde,
            texto: `${h.puesto} ${h.tipo === 'MENOS' ? '−' + h.personas : h.tipo === 'REFUERZO' ? '+' + h.personas : '· ' + h.personas}`,
            tipo: h.tipo.toLowerCase(),
            detalle: textoHorario(h),
          }));
        return { regla: r, segmentos, mal: personasDe(r) !== r.empleados, horarios };
      }),
  );

  readonly cerrado: Celda = { texto: '—', clase: 'cerrado', inicia: false, detalle: 'Cerrado' };

  regla(empleados: number, afluencia: Afluencia): ReglaApertura | undefined {
    return this.reglas().find((r) => r.empleados === empleados && r.afluencia === afluencia);
  }

  textoFijos(r: ReglaApertura): string {
    return r.fijos.map((f) => (f.personas > 1 ? `${f.puesto} x${f.personas}` : f.puesto)).join(', ');
  }

  valor(evento: Event): string {
    return (evento.target as HTMLInputElement).value;
  }

  importar(evento: Event): void {
    const input = evento.target as HTMLInputElement;
    const archivo = input.files?.[0];
    input.value = '';
    if (!archivo) return;
    this.importando.set(true);
    this.api.importar(archivo).subscribe({
      next: (r) => {
        this.importando.set(false);
        this.toast.exito(`Se cargaron ${r.reglas} reglas.`);
        r.avisos.forEach((a) => this.toast.error(a));
        this.cargar();
      },
      error: (e) => {
        this.importando.set(false);
        this.toast.error(mensajeDeError(e, 'No se pudo importar el archivo.'));
      },
    });
  }

  async confirmarImportar(selector: HTMLInputElement): Promise<void> {
    if (this.reglas().length) {
      const ok = await this.confirmacion.pedir({
        titulo: 'Importar reglas',
        mensaje: 'Las reglas del Excel reemplazan a todas las que hay ahora.',
        aceptar: 'Elegir archivo',
      });
      if (!ok) return;
    }
    selector.click();
  }

  /**
   * Abre el editor. Una regla que no existe arranca como copia de la más parecida (la misma afluencia y la
   * cantidad más cercana), así sólo se cambia lo que haga falta.
   */
  empezar(empleados: number, afluencia: Afluencia): void {
    const r = this.regla(empleados, afluencia);
    if (r) {
      this.editando.set(structuredClone(r));
      return;
    }
    const parecida = this.reglas()
      .filter((x) => x.afluencia === afluencia)
      .sort((x, y) => Math.abs(x.empleados - empleados) - Math.abs(y.empleados - empleados))[0];
    this.editando.set({
      id: null,
      empleados,
      afluencia,
      fijos: parecida ? parecida.fijos.map((f) => ({ ...f })) : [{ puesto: 'Cajero', personas: 1 }],
      lugares: parecida ? parecida.lugares.map((l) => [...l]) : [],
    });
  }

  nueva(): void {
    const max = this.filas().at(-1)?.regla.empleados ?? this.cantidades().at(-1) ?? 4;
    this.empezar(max + 1, this.vista());
  }

  guardando = signal(false);

  guardar(r: ReglaApertura): void {
    this.guardando.set(true);
    this.api.guardar(r).subscribe({
      next: () => {
        this.guardando.set(false);
        this.editando.set(null);
        this.vista.set(r.afluencia);
        this.toast.exito('Regla guardada.');
        this.cargar();
      },
      error: (err) => {
        this.guardando.set(false);
        this.toast.error(mensajeDeError(err, 'No se pudo guardar.'));
      },
    });
  }

  async borrar(r: ReglaApertura): Promise<void> {
    const ok = await this.confirmacion.pedir({
      titulo: 'Borrar regla',
      mensaje: `¿Borrar la regla de ${r.empleados} empleados con afluencia ${textoAfluencia(r.afluencia).toLowerCase()}?`,
      aceptar: 'Borrar',
      peligro: true,
    });
    if (!ok) return;
    this.api.eliminar(r.id!).subscribe({
      next: () => {
        this.editando.set(null);
        this.cargar();
      },
      error: (err) => this.toast.error(mensajeDeError(err, 'No se pudo borrar.')),
    });
  }

  // --- Edición rápida: se toca la tabla y se guarda todo junto con Guardar.

  rapida = signal(false);
  /** Cambiar: cerrado → Rota → Fijo. Unir: dos que rotan quedan para una persona. Inicio: dónde arranca la rueda. */
  modo = signal<'cambiar' | 'unir' | 'inicio'>('cambiar');
  readonly modos = [
    { valor: 'cambiar' as const, texto: 'Cambiar', ayuda: 'Tocá una celda: cerrado → Rota → Fijo → cerrado.' },
    { valor: 'unir' as const, texto: 'Unir', ayuda: 'Tocá dos que roten en la misma fila: los hace una persona. Tocá una unida para separarla.' },
    { valor: 'inicio' as const, texto: 'Inicio', ayuda: 'Tocá una que rote: ahí arranca la rueda (*).' },
  ];
  ayudaModo = computed(() => this.modos.find((m) => m.valor === this.modo())!.ayuda);
  /** En Unir: la primera celda tocada. */
  elegida = signal<{ id: number | null; puesto: string } | null>(null);
  /** Cómo está guardada cada regla (por id): para ver qué cambió y para descartar. */
  private guardadas = signal<Map<number, ReglaApertura>>(new Map());
  enviando = signal(false);

  private firma(r: ReglaApertura): string {
    return JSON.stringify([r.fijos, r.lugares]);
  }

  cambiadas = computed(() =>
    this.reglas().filter((r) => {
      const g = r.id != null ? this.guardadas().get(r.id) : undefined;
      return !!g && this.firma(g) !== this.firma(r);
    }),
  );
  hayCambios = computed(() => this.cambiadas().length > 0);

  esCambiada(r: ReglaApertura): boolean {
    return this.cambiadas().includes(r);
  }

  esElegida(r: ReglaApertura, puesto: string): boolean {
    const e = this.elegida();
    return !!e && e.id === r.id && clavePuesto(e.puesto) === clavePuesto(puesto);
  }

  async alternarRapida(): Promise<void> {
    if (!this.rapida()) {
      this.editando.set(null);
      this.modo.set('cambiar');
      this.rapida.set(true);
      return;
    }
    if (!(await this.puedeSalir())) return;
    this.descartar();
    this.rapida.set(false);
  }

  elegirModo(m: 'cambiar' | 'unir' | 'inicio'): void {
    this.modo.set(m);
    this.elegida.set(null);
  }

  /** Cambia una copia de la regla y la pone en la lista (la tabla se rearma sola). */
  private cambiar(r: ReglaApertura, f: (c: ReglaApertura) => void): void {
    const c = structuredClone(r);
    f(c);
    this.reglas.update((l) => l.map((x) => (x === r ? c : x)));
  }

  /** Los lugares de la rueda donde está ese puesto (posición en la regla). */
  private lugaresDe(r: ReglaApertura, puesto: string): number[] {
    const k = clavePuesto(puesto);
    return r.lugares.map((l, i) => (l.some((p) => clavePuesto(p) === k) ? i : -1)).filter((i) => i >= 0);
  }

  /** Se tocó una celda (o un bloque de puestos de una misma persona) en la edición rápida. */
  tocar(r: ReglaApertura, columnas: string[]): void {
    if (!this.rapida()) return;
    const lugares = [...new Set(columnas.flatMap((p) => this.lugaresDe(r, p)))];
    if (lugares.length > 1) {
      this.toast.error('Esta la hacen dos personas a medias: se cambia con el lápiz.');
      return;
    }
    const i = lugares[0] ?? -1;
    const lugar = i >= 0 ? r.lugares[i] : null;
    const puesto = columnas[0];
    const modo = this.modo();

    if (modo === 'cambiar') {
      if (lugar && lugar.length > 1) {
        this.toast.error('Para cambiarla, primero separala con Unir.');
        return;
      }
      const k = clavePuesto(puesto);
      const fijo = r.fijos.findIndex((f) => clavePuesto(f.puesto) === k);
      this.cambiar(r, (c) => {
        if (fijo >= 0) c.fijos.splice(fijo, 1);
        else if (lugar) {
          c.lugares.splice(i, 1);
          c.fijos.push({ puesto, personas: 1 });
        } else c.lugares.push([puesto]);
      });
      return;
    }

    if (!lugar) {
      this.toast.error(modo === 'unir' ? 'En Unir se tocan puestos que roten.' : 'Tocá uno que rote.');
      return;
    }

    if (modo === 'inicio') {
      if (i > 0)
        this.cambiar(r, (c) => {
          const [l] = c.lugares.splice(i, 1);
          c.lugares.unshift(l);
        });
      return;
    }

    // Unir: uno unido se separa; dos sueltos se juntan.
    if (lugar.length > 1) {
      this.elegida.set(null);
      this.cambiar(r, (c) => c.lugares.splice(i, 1, ...lugar.map((p) => [p])));
      return;
    }
    const e = this.elegida();
    if (!e || e.id !== r.id) {
      this.elegida.set({ id: r.id, puesto });
      return;
    }
    if (clavePuesto(e.puesto) === clavePuesto(puesto)) {
      this.elegida.set(null);
      return;
    }
    const j = this.lugaresDe(r, e.puesto)[0];
    this.elegida.set(null);
    if (j === undefined) return;
    const orden = this.columnas().map(clavePuesto);
    const junto = [...r.lugares[j], ...lugar].sort((a, b) => orden.indexOf(clavePuesto(a)) - orden.indexOf(clavePuesto(b)));
    this.cambiar(r, (c) => {
      const [primero, segundo] = [Math.min(i, j), Math.max(i, j)];
      c.lugares.splice(segundo, 1);
      c.lugares.splice(primero, 1, junto);
    });
  }

  /** Un fijo con una persona más o menos (de 1 a 5). */
  personas(r: ReglaApertura, puesto: string, cuanto: number, evento: Event): void {
    evento.stopPropagation();
    const k = clavePuesto(puesto);
    const f = r.fijos.find((x) => clavePuesto(x.puesto) === k);
    if (!f) return;
    const n = Math.min(5, Math.max(1, f.personas + cuanto));
    if (n === f.personas) return;
    this.cambiar(r, (c) => (c.fijos.find((x) => clavePuesto(x.puesto) === k)!.personas = n));
  }

  personasFijo(r: ReglaApertura, puesto: string): number {
    const k = clavePuesto(puesto);
    return r.fijos.find((x) => clavePuesto(x.puesto) === k)?.personas ?? 0;
  }

  /** La regla toma los fijos y la rueda de la fila de arriba, para retocarla. */
  copiarDeArriba(i: number): void {
    const filas = this.filas();
    const arriba = filas[i - 1]?.regla;
    if (!arriba) return;
    this.elegida.set(null);
    this.cambiar(filas[i].regla, (c) => {
      c.fijos = structuredClone(arriba.fijos);
      c.lugares = structuredClone(arriba.lugares);
    });
  }

  descartar(): void {
    this.elegida.set(null);
    this.reglas.set(this.reglas().map((r) => (r.id != null && this.guardadas().get(r.id) ? structuredClone(this.guardadas().get(r.id)!) : r)));
  }

  guardarRapida(): void {
    const lista = this.cambiadas();
    if (!lista.length) return;
    this.enviando.set(true);
    forkJoin(
      lista.map((r) =>
        this.api.guardar(r).pipe(
          map((guardada) => ({ r, guardada, error: null as string | null })),
          catchError((err) => of({ r, guardada: null as ReglaApertura | null, error: mensajeDeError(err, 'no se pudo guardar.') })),
        ),
      ),
    ).subscribe((resultados) => {
      this.enviando.set(false);
      const guardadas = new Map(this.guardadas());
      const nuevas = new Map<ReglaApertura, ReglaApertura>();
      for (const x of resultados) {
        if (x.guardada?.id != null) {
          guardadas.set(x.guardada.id, structuredClone(x.guardada));
          nuevas.set(x.r, x.guardada);
        } else this.toast.error(`La de ${x.r.empleados}: ${x.error}`);
      }
      this.guardadas.set(guardadas);
      this.reglas.update((l) => l.map((r) => nuevas.get(r) ?? r));
      const bien = nuevas.size;
      if (bien) this.toast.exito(bien === 1 ? 'Regla guardada.' : `${bien} reglas guardadas.`);
    });
  }

  async puedeSalir(): Promise<boolean> {
    if (!this.hayCambios()) return true;
    const n = this.cambiadas().length;
    return this.confirmacion.pedir({
      titulo: 'Cambios sin guardar',
      mensaje: `Hay cambios en ${n === 1 ? '1 regla' : n + ' reglas'} sin guardar. ¿Salir igual?`,
      aceptar: 'Salir sin guardar',
      peligro: true,
    });
  }

  @HostListener('window:beforeunload', ['$event'])
  avisarAlCerrar(evento: BeforeUnloadEvent): void {
    if (this.hayCambios()) evento.preventDefault();
  }

  private cargar(): void {
    this.api.listar().subscribe({
      next: (l) => {
        this.guardadas.set(new Map(l.filter((r) => r.id != null).map((r) => [r.id!, structuredClone(r)])));
        this.reglas.set(l);
        this.cargando.set(false);
      },
      error: (e) => {
        this.toast.error(mensajeDeError(e));
        this.cargando.set(false);
      },
    });
  }
}

/** "A", "A y B", "A, B y C". */
function unir(partes: string[]): string {
  return partes.length <= 1 ? partes.join('') : `${partes.slice(0, -1).join(', ')} y ${partes[partes.length - 1]}`;
}

/**
 * Pone guiones invisibles (­) entre sílabas de las palabras largas, para que el nombre de un puesto en una columna
 * angosta se corte bien ("Labe-rinto"). Regla simple del castellano: vocal-consonante-vocal corta antes de la
 * consonante; dos consonantes entre vocales, entre ellas (salvo ch, ll, rr y las que terminan en l o r: bl, tr…).
 */
export function partible(texto: string): string {
  const vocal = (c: string) => /[aeiouáéíóúü]/i.test(c);
  return texto
    .split(' ')
    .map((p) => {
      if (p.length < 7) return p;
      let r = '';
      for (let i = 0; i < p.length; i++) {
        const corte =
          i >= 2 &&
          i <= p.length - 2 &&
          ((vocal(p[i - 1]) && !vocal(p[i]) && vocal(p[i + 1])) ||
            (vocal(p[i - 2]) &&
              !vocal(p[i - 1]) &&
              !vocal(p[i]) &&
              vocal(p[i + 1] ?? '') &&
              !['ch', 'll', 'rr', 'qu'].includes((p[i - 1] + p[i]).toLowerCase()) &&
              !(/[lr]/i.test(p[i]) && /[bcdfgkpt]/i.test(p[i - 1]))));
        // Grupos que no se separan: con "qu", "ch", "ll" y "rr" se corta antes del grupo.
        const antesDeGrupo =
          i >= 1 && i <= p.length - 3 && vocal(p[i - 1]) && ['ch', 'll', 'rr', 'qu'].includes((p[i] + p[i + 1]).toLowerCase()) && vocal(p[i + 2]);
        if ((corte || antesDeGrupo) && i >= 2 && p.length - i >= 2) r += '­';
        r += p[i];
      }
      return r;
    })
    .join(' ');
}
