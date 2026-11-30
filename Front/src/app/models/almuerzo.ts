/** De desde a hasta ("12:00" a "13:00", hasta no incluido) esos puestos no almuerzan: comen más tarde. */
export interface BloqueoAlmuerzo {
  puestos: string[];
  desde: string;
  hasta: string;
}

/**
 * Cómo es el almuerzo: si abre la cantina (si no, los que no trajeron comida comen en el último turno) y qué puestos
 * no almuerzan en qué horario. Lo de siempre se guarda en Configuración; al generar el día se puede cambiar.
 */
export interface Almuerzo {
  cantinaAbierta: boolean;
  bloqueos: BloqueoAlmuerzo[];
}

/** "Baños y Cajero, de 12:00 a 13:00". */
export function textoBloqueo(b: BloqueoAlmuerzo): string {
  const puestos = b.puestos.length > 1 ? `${b.puestos.slice(0, -1).join(', ')} y ${b.puestos[b.puestos.length - 1]}` : b.puestos[0] ?? '';
  return `${puestos}, de ${b.desde} a ${b.hasta}`;
}
