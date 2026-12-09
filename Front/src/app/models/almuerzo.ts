/** De desde a hasta ("12:00" a "13:00", hasta no incluido) esos puestos no almuerzan: comen más tarde. */
export interface BloqueoAlmuerzo {
  puestos: string[];
  desde: string;
  hasta: string;
  /** true: almuerzan sólo en esos turnos (más tarde, para cubrir mientras tanto); si no, no almuerzan en esos. */
  soloAlmuerzan?: boolean;
  /** Las medias horas ("12:00", "12:30"). Las de antes vienen con desde y hasta. */
  turnos?: string[];
}

/** Los turnos de un horario sin almuerzo: los elegidos o, en los de antes, de desde a hasta (hasta no incluido). */
export function turnosDe(b: BloqueoAlmuerzo): string[] {
  if (b.turnos?.length) return b.turnos;
  return b.desde && b.hasta ? mediasHoras(b.desde, b.hasta).slice(0, -1) : [];
}

/**
 * Cómo es el almuerzo: en qué turnos está cerrada la cantina (los que no trajeron comida almuerzan cuando abre; si
 * está cerrada en todos, en el último turno) y qué puestos no almuerzan en qué horario. Lo de siempre se guarda en
 * Configuración; al generar el día se puede cambiar.
 */
export interface Almuerzo {
  /** Los de antes: false, cerrada en todos los turnos. Con cantinaCerrada, manda esa lista. */
  cantinaAbierta: boolean;
  /** Los turnos con la cantina cerrada ("12:00"). */
  cantinaCerrada?: string[];
  bloqueos: BloqueoAlmuerzo[];
  /** En qué medias horas se almuerza ("12:00", "13:30"), aunque no sean seguidas. Vacío: de 12 a 13:30. */
  turnos?: string[];
}

/** Si a esa hora ("12:30") la cantina está cerrada. */
export function cantinaCerradaEn(a: Almuerzo, hora: string): boolean {
  return a.cantinaCerrada?.length ? a.cantinaCerrada.includes(hora) : !a.cantinaAbierta;
}

/** Los turnos de siempre cuando no se eligieron. */
export const TURNOS_DE_SIEMPRE = ['12:00', '12:30', '13:00', '13:30'];

/** Las medias horas entre desde y hasta (incluidas): para elegir los turnos. */
export function mediasHoras(desde: string, hasta: string): string[] {
  const minutos = (h: string) => +h.slice(0, 2) * 60 + +h.slice(3, 5);
  const horas: string[] = [];
  for (let m = minutos(desde); m <= minutos(hasta); m += 30) {
    horas.push(`${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`);
  }
  return horas;
}

/** "12:00 a 12:30 y 13:30 a 14:00": cada turno con su media hora. */
export function textoTurnos(turnos: string[]): string {
  const fin = (h: string) => mediasHoras(h, '23:30')[1] ?? h;
  // Los seguidos van juntos: 13:30 y 14:00 son "13:30 a 14:30".
  const tramos: [string, string][] = [];
  for (const t of [...turnos].sort()) {
    const ultimo = tramos.at(-1);
    if (ultimo && ultimo[1] === t) ultimo[1] = fin(t);
    else tramos.push([t, fin(t)]);
  }
  const partes = tramos.map(([d, h]) => `${d} a ${h}`);
  return partes.length > 1 ? `${partes.slice(0, -1).join(', ')} y ${partes.at(-1)}` : (partes[0] ?? '');
}

/** "Baños y Cajero, de 12:00 a 13:00". */
export function textoBloqueo(b: BloqueoAlmuerzo): string {
  const puestos = b.puestos.length > 1 ? `${b.puestos.slice(0, -1).join(', ')} y ${b.puestos[b.puestos.length - 1]}` : b.puestos[0] ?? '';
  return `${puestos}, de ${textoTurnos(turnosDe(b))}`;
}
