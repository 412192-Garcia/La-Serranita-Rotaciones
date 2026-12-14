import { Cronograma, noEsPuesto } from './cronograma';

/** Cuándo se hace: antes de abrir (entre todos), apenas abre (los de Comodín: la Sopladora) o al cerrar. */
export type MomentoTarea = 'APERTURA' | 'PESADA' | 'CIERRE';

export const MOMENTOS: { valor: MomentoTarea; texto: string; enTarjeta: string; ayuda: string }[] = [
  { valor: 'APERTURA', texto: 'Antes de abrir', enTarjeta: 'Antes de abrir', ayuda: 'Se reparten entre todos.' },
  { valor: 'PESADA', texto: 'Al abrir, en Comodín', enTarjeta: 'Al abrir (tarea pesada)', ayuda: 'Las hacen los que quedan en Comodín apenas abre.' },
  { valor: 'CIERRE', texto: 'Al cierre', enTarjeta: 'Al cierre', ayuda: 'Se reparten entre todos al cerrar.' },
];

/**
 * Las categorías: tres zonas del parque y dos tareas pesadas. momento: cuándo se hacen siempre (la Sopladora, los de
 * Comodín apenas abre; la Plancha, entre todos antes de abrir); las zonas, cuando diga la tarea.
 */
export const CATEGORIAS: { valor: string; texto: string; pesada: boolean; momento?: MomentoTarea }[] = [
  { valor: 'Entrada', texto: 'Zona de la entrada', pesada: false },
  { valor: 'Medio', texto: 'Zona del medio', pesada: false },
  { valor: 'Fondo', texto: 'Zona del fondo', pesada: false },
  { valor: 'Plancha', texto: 'Plancha', pesada: true, momento: 'APERTURA' },
  { valor: 'Sopladora', texto: 'Sopladora', pesada: true, momento: 'PESADA' },
];

/** Si la categoría tiene un momento fijo (Sopladora, Plancha), cuál; si no, null. */
export function momentoDeCategoria(valor: string | null | undefined): MomentoTarea | null {
  return CATEGORIAS.find((c) => c.valor === valor)?.momento ?? null;
}

export function textoCategoria(valor: string | null | undefined): string {
  return CATEGORIAS.find((c) => c.valor === valor)?.texto ?? 'Sin categoría';
}

/** Sopladora y Plancha son pesadas: la cantidad sale de cuántos vinieron y no van atadas a un puesto. */
export function esPesada(valor: string | null | undefined): boolean {
  return !!CATEGORIAS.find((c) => c.valor === valor)?.pesada;
}

/** Para ordenar por categoría (las sin categoría al final). */
export function ordenCategoria(valor: string | null | undefined): number {
  const i = CATEGORIAS.findIndex((c) => c.valor === valor);
  return i < 0 ? CATEGORIAS.length : i;
}

export interface Tarea {
  id: number | null;
  nombre: string;
  /** Ya no se elige (siempre 1): cuántos la hacen se calcula al repartir. */
  cantidad: number;
  /** Sólo la hacen los que la tienen marcada en su ficha. */
  requiereSaber: boolean;
  momento: MomentoTarea;
  /** La categoría (ver CATEGORIAS); null: sin categoría. */
  grupo: string | null;
  /** 1 a 3: 1 la más importante. Las de 3 sólo se hacen si sobra gente. */
  prioridad: number;
  /** Los pasos, en orden. Si la hacen dos o más, se los reparten. */
  subtareas: string[];
  /** Atada a un puesto (Cajero, Baños): la hace el que esté ahí al abrir o al cerrar. null: se reparte. */
  puesto: string | null;
}

export interface TareaAsignada {
  tareaId: number;
  nombre: string;
  cantidad: number;
  empleadoIds: number[];
  aviso: string | null;
  momento: MomentoTarea;
  grupo: string | null;
  prioridad: number;
  subtareas: string[];
  puesto: string | null;
}

/**
 * Una tarea en la tarjeta: "Antes de abrir: Abrir Tobogán (con Beto)". subtareas: la parte de esa persona si la tarea
 * es compartida; si la hace sola, todas sólo con el ajuste "Subtareas siempre" (si no, sólo el nombre de la tarea).
 */
export interface LineaTarea {
  cuando: string;
  texto: string;
  subtareas?: string[];
}

/** Una tarea del día para la pestaña Tareas: quiénes la hacen y, si son varios, la parte de cada uno. */
export interface TareaResumida {
  id: number;
  nombre: string;
  /** El puesto (Cajero) o la categoría (Zona de la entrada). */
  donde: string;
  /** Para el color: cat-entrada, cat-sopladora… */
  clase: string;
  quienes: string[];
  aviso: string | null;
  subtareas: string[];
  partes: { nombre: string; subtareas: string[] }[];
}

/** Lo que se ve debajo de una tarea repartida: el aviso del reparto o si faltan personas. */
export function avisoDeTarea(t: TareaAsignada): string | null {
  const faltan = t.cantidad - t.empleadoIds.length;
  if (t.empleadoIds.length === 0 && t.aviso) return t.aviso;
  // El del reparto dice más ("Falta 1 persona en Comodín al abrir."), si sigue faltando la misma cantidad.
  const general = faltan === 1 ? 'Falta 1 persona' : `Faltan ${faltan} personas`;
  if (faltan > 0) return t.aviso?.startsWith(general) ? t.aviso : general + '.';
  return null;
}

/** Las tareas del día agrupadas por momento y ordenadas por zona, para verlas todas juntas. */
export function resumenTareas(
  lista: TareaAsignada[],
  nombreDe: (empleadoId: number) => string,
  companeroDe?: CompaneroDe,
): { valor: MomentoTarea; texto: string; tareas: TareaResumida[] }[] {
  return MOMENTOS.map((m) => ({
    valor: m.valor,
    texto: m.texto,
    tareas: lista
      // Las que ese día no se hacen (Plancha con poca gente) no se muestran.
      .filter((t) => (t.momento ?? 'APERTURA') === m.valor && t.cantidad > 0)
      .sort((a, b) => ordenCategoria(a.grupo) - ordenCategoria(b.grupo) || a.nombre.localeCompare(b.nombre))
      .map((t) => {
        const partes = partesDeSubtareas(t, companeroDe);
        return {
          id: t.tareaId,
          nombre: t.nombre,
          donde: t.puesto ?? textoCategoria(t.grupo),
          clase: 'cat-' + (t.grupo ?? 'ninguna').toLowerCase(),
          quienes: t.empleadoIds.map(nombreDe),
          aviso: avisoDeTarea(t),
          subtareas: t.subtareas ?? [],
          partes: t.empleadoIds.filter((id) => partes.has(id)).map((id) => ({ nombre: nombreDe(id), subtareas: partes.get(id)! })),
        };
      }),
  })).filter((m) => m.tareas.length);
}

/** Quién va con quién: el que está en entrenamiento → su acompañante (comparten la parte). */
export type CompaneroDe = (empleadoId: number) => number | null | undefined;

/**
 * Cuando una tarea la hacen dos o más, las subtareas se reparten en orden y parejo: el primero las primeras, etc. El que
 * está en entrenamiento hace la misma parte que su acompañante. Si la hace uno solo, todas con siempre; si no (o no
 * tiene subtareas), vacío.
 */
export function partesDeSubtareas(
  t: { empleadoIds: number[]; subtareas?: string[] },
  companeroDe?: CompaneroDe,
  siempre = false,
): Map<number, string[]> {
  const partes = new Map<number, string[]>();
  const subtareas = t.subtareas ?? [];
  // Los que reparten: todos menos el que va con su acompañante (si el acompañante también está).
  const reparten = t.empleadoIds.filter((id) => {
    const c = companeroDe?.(id);
    return c == null || !t.empleadoIds.includes(c);
  });
  if (!subtareas.length || reparten.length === 0 || (reparten.length === 1 && !siempre)) return partes;
  reparten.forEach((id, i) => {
    const desde = Math.floor((i * subtareas.length) / reparten.length);
    const hasta = Math.floor(((i + 1) * subtareas.length) / reparten.length);
    partes.set(id, subtareas.slice(desde, hasta));
  });
  for (const id of t.empleadoIds) {
    const c = companeroDe?.(id);
    if (!partes.has(id) && c != null && partes.has(c)) partes.set(id, partes.get(c)!);
  }
  return partes;
}

/** Una tarea que hizo alguien un día. */
export interface TareaHistorial {
  fecha: string;
  tareaId: number;
  nombre: string | null;
}

/** Las tareas de esa persona para su tarjeta, en el orden del día. */
export function lineasDeTareas(
  lista: TareaAsignada[],
  empleadoId: number,
  nombreDe: (id: number) => string,
  companeroDe?: CompaneroDe,
  /** Con true, el que hace una tarea solo también ve sus subtareas en la tarjeta. */
  subtareasSiempre = false,
): LineaTarea[] {
  const lineas: LineaTarea[] = [];
  for (const m of MOMENTOS) {
    const suyas = lista.filter((t) => (t.momento ?? 'APERTURA') === m.valor && t.empleadoIds.includes(empleadoId));
    if (!suyas.length) continue;
    const texto = suyas
      .map((t) => {
        const otros = t.empleadoIds.filter((id) => id !== empleadoId).map(nombreDe);
        return otros.length ? `${t.nombre} (con ${otros.join(', ')})` : t.nombre;
      })
      .join(' y ');
    const subtareas = suyas.flatMap((t) => partesDeSubtareas(t, companeroDe, subtareasSiempre).get(empleadoId) ?? []);
    lineas.push({ cuando: m.enTarjeta, texto, ...(subtareas.length ? { subtareas } : {}) });
  }
  return lineas;
}

/**
 * Quiénes están en cada puesto (por el nombre de la fila) en el primer horario o en el último en que el puesto tiene
 * gente: para las tareas atadas a un puesto.
 */
export function quienesEnPuestos(
  c: Cronograma,
  idDe: (numero: number) => number | null | undefined,
  cuando: 'abrir' | 'cerrar',
): Record<string, number[]> {
  const r: Record<string, number[]> = {};
  for (const p of c.puestos) {
    if (noEsPuesto(p.nombre)) continue;
    const llenas = p.celdas.filter((x) => /\d/.test(x ?? ''));
    const celda = (cuando === 'abrir' ? p.celdas[0] : llenas[llenas.length - 1]) ?? '';
    const ids = celda
      .split('-')
      .map((n) => n.trim())
      .filter((n) => /^\d+$/.test(n))
      .map((n) => idDe(Number(n)))
      .filter((id): id is number => id != null);
    if (ids.length) r[p.nombre] = ids;
  }
  return r;
}

/** Los que están en Comodín apenas abre (el primer horario): hacen las tareas pesadas. idDe: número → id del empleado. */
export function comodinesAlAbrir(c: Cronograma, idDe: (numero: number) => number | null | undefined): number[] {
  const fila = c.puestos.find((p) => noEsPuesto(p.nombre) && !/descanso/i.test(p.nombre));
  const celda = fila?.celdas[0] ?? '';
  return celda
    .split('-')
    .map((n) => n.trim())
    .filter((n) => /^\d+$/.test(n))
    .map((n) => idDe(Number(n)))
    .filter((id): id is number => id != null);
}

/** Desde esa cantidad de gente que vino, la tarea la hacen esas personas (0: ese día no se hace). */
export interface TramoPesada {
  desde: number;
  personas: number;
}

/** Cuántos hacen la Sopladora y la Plancha según cuántos vinieron (Configuración → Tareas). */
export interface CantidadesPesadas {
  sopladora: TramoPesada[];
  plancha: TramoPesada[];
}

/** "1 hasta 7, 2 de 8 a 20 y 3 desde 21" (0: "ninguno"). */
export function textoTramos(tramos: TramoPesada[]): string {
  const orden = [...tramos].sort((a, b) => a.desde - b.desde);
  const partes = orden.map((t, i) => {
    const p = t.personas === 0 ? 'ninguno' : String(t.personas);
    const siguiente = orden[i + 1];
    if (!siguiente) return i === 0 && t.desde <= 1 ? `${p} siempre` : `${p} desde ${t.desde}`;
    const hasta = siguiente.desde - 1;
    if (hasta === t.desde) return `${p} con ${t.desde}`;
    return i === 0 && t.desde <= 1 ? `${p} hasta ${hasta}` : `${p} de ${t.desde} a ${hasta}`;
  });
  const antes = orden.length && orden[0].desde > 1 ? [`ninguno hasta ${orden[0].desde - 1}`] : [];
  const todo = [...antes, ...partes];
  return todo.length > 1 ? `${todo.slice(0, -1).join(', ')} y ${todo[todo.length - 1]}` : (todo[0] ?? '');
}
