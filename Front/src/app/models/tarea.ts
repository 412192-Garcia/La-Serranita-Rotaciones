import { Cronograma, noEsPuesto } from './cronograma';

/** Cuándo se hace: antes de abrir (entre todos), apenas abre si es pesada (los de Comodín) o al cerrar. */
export type MomentoTarea = 'APERTURA' | 'PESADA' | 'CIERRE';

export const MOMENTOS: { valor: MomentoTarea; texto: string; enTarjeta: string; ayuda: string }[] = [
  { valor: 'APERTURA', texto: 'Antes de abrir', enTarjeta: 'Antes de abrir', ayuda: 'Se reparten entre todos.' },
  { valor: 'PESADA', texto: 'Pesadas, al abrir', enTarjeta: 'Al abrir (tarea pesada)', ayuda: 'Las hacen los que quedan en Comodín apenas abre.' },
  { valor: 'CIERRE', texto: 'Al cierre', enTarjeta: 'Al cierre', ayuda: 'Se reparten entre todos al cerrar.' },
];

export interface Tarea {
  id: number | null;
  nombre: string;
  /** Cuántas personas hacen falta. */
  cantidad: number;
  /** Sólo la hacen los que la tienen marcada en su ficha. */
  requiereSaber: boolean;
  momento: MomentoTarea;
  /** Para agruparlas (Limpieza, Chequeo). */
  grupo: string | null;
  /** 1 a 3: 1 la más importante. Las de 3 sólo se hacen si sobra gente. */
  prioridad: number;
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
}

/** Una tarea en la tarjeta: "Antes de abrir: Pasar la sopladora (con Beto)". */
export interface LineaTarea {
  cuando: string;
  texto: string;
}

/** Una tarea que hizo alguien un día. */
export interface TareaHistorial {
  fecha: string;
  tareaId: number;
  nombre: string | null;
}

/** Las tareas de esa persona para su tarjeta, en el orden del día. */
export function lineasDeTareas(lista: TareaAsignada[], empleadoId: number, nombreDe: (id: number) => string): LineaTarea[] {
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
    lineas.push({ cuando: m.enTarjeta, texto });
  }
  return lineas;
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
