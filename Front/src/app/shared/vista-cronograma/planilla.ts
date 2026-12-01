import { Cronograma, noEsPuesto, Puesto } from '../../models/cronograma';
import { esCerrado } from '../colores';

/**
 * Una fila de la planilla. Un puesto sin roles que casi siempre tiene a dos (Cajero) va en dos filas, Cajero 1 y
 * Cajero 2, cada persona siempre en la misma: parte 1..partes. celdas: lo de esa fila en cada horario.
 */
export interface Fila {
  puesto: Puesto;
  parte: number;
  partes: number;
  celdas: string[];
}

export type Zona = 'fijos' | 'tarde' | 'rotacion' | 'aparte';

const NOMBRE_ZONA: Record<Zona, string> = {
  fijos: 'Fijos',
  tarde: 'Abren más tarde',
  rotacion: 'Rotación',
  aparte: 'Comodín y descanso',
};

/**
 * Un recuadro. linea y alto van en medias filas (para partir un puesto compartido en dos); col y ancho, en horarios.
 * numero: de quién es (null si son varios o es un refuerzo).
 */
export interface Bloque {
  clave: string;
  linea: number;
  alto: number;
  col: number;
  ancho: number;
  numero: number | null;
  numeros: number[];
  textos: string[];
  falta: boolean;
  titulo: string;
}

export interface FilaDibujada extends Fila {
  linea: number;
  /** Los horarios en que está cerrado. */
  cerrados: number[];
}

export interface ZonaDibujada {
  zona: Zona;
  nombre: string;
  linea: number;
  filas: FilaDibujada[];
}

export interface Planilla {
  zonas: ZonaDibujada[];
  bloques: Bloque[];
  hayInicio: boolean;
}

/** El recorrido de una persona: qué hace en cada tramo del día. */
export interface Recorrido {
  numero: number;
  nombre: string;
  tramos: { col: number; ancho: number; texto: string; aparte: boolean; titulo: string }[];
}

export interface OpcionesPlanilla {
  quien: (numero: number) => string;
  conRoles: (puesto: string) => boolean;
  /** Cada uno con su rol en esa celda; vacío si no tiene roles. */
  roles: (p: Puesto, k: number) => { rol: string; numero: number }[];
  falta: (puesto: string, k: number) => boolean;
}

/** Desde cuántos horarios con dos o más un puesto se parte en filas (así un rato del almuerzo no lo parte). */
const HORARIOS_PARA_PARTIR = 3;
/** Desde cuántas personas distintas en el día un puesto se toma como de la rueda. */
const PERSONAS_PARA_ROTAR = 4;

export function numerosDe(celda: string): number[] {
  if (esCerrado(celda)) return [];
  return celda
    .split('-')
    .map((n) => n.trim())
    .filter((n) => /^\d+$/.test(n))
    .map(Number);
}

/**
 * Los puestos compartidos: los cuidan dos y cada uno hace además otro puesto (Travesía + Búsqueda y Búsqueda +
 * Laberinto). Nombre → con qué puestos.
 */
function compartidos(c: Cronograma): Map<string, string[]> {
  const puestos = c.puestos.filter((p) => !noEsPuesto(p.nombre));
  const mapa = new Map<string, string[]>();
  for (const p of puestos) {
    let conVarios = 0;
    let conOtro = 0;
    const otros = new Set<string>();
    p.celdas.forEach((celda, k) => {
      const nums = numerosDe(celda);
      if (nums.length < 2) return;
      conVarios++;
      const con = nums.map((n) => puestos.filter((q) => q !== p && numerosDe(q.celdas[k] ?? '').includes(n)).map((q) => q.nombre));
      if (con.some((x) => !x.length)) return;
      conOtro++;
      con.flat().forEach((x) => otros.add(x));
    });
    // Un cruce suelto en el almuerzo no lo hace compartido.
    if (conOtro && conOtro * 2 > conVarios) mapa.set(p.nombre, [...otros]);
  }
  return mapa;
}

/** Las filas en su orden, con los puestos de un compartido pegados a él: Travesía, Búsqueda, Laberinto. */
function ordenados(c: Cronograma, comp: Map<string, string[]>): Puesto[] {
  const puestos = [...c.puestos];
  for (const [nombre, otros] of comp) {
    if (otros.length !== 2) continue;
    const centro = puestos.find((p) => p.nombre === nombre)!;
    const suyos = otros.map((o) => puestos.find((p) => p.nombre === o)!).sort((a, b) => puestos.indexOf(a) - puestos.indexOf(b));
    const primero = Math.min(...[centro, ...suyos].map((p) => puestos.indexOf(p)));
    const resto = puestos.filter((p) => p !== centro && !suyos.includes(p));
    puestos.splice(0, puestos.length, ...resto.slice(0, primero), suyos[0], centro, suyos[1], ...resto.slice(primero));
  }
  return puestos;
}

function zonas(puestos: Puesto[]): Map<Puesto, Zona> {
  const mapa = new Map<Puesto, Zona>();
  const distintos = (p: Puesto) => new Set(p.celdas.flatMap(numerosDe)).size;
  const tarde = (p: Puesto) => esCerrado(p.celdas[0] ?? '') && p.celdas.slice(0, 4).every((c) => !numerosDe(c).length);
  // Desde el primero que rota, los demás son de la rueda (Minigolf, aunque lo haga siempre su estrella).
  const primero = puestos.findIndex((p) => !noEsPuesto(p.nombre) && !tarde(p) && distintos(p) >= PERSONAS_PARA_ROTAR);
  puestos.forEach((p, i) => {
    if (noEsPuesto(p.nombre)) mapa.set(p, 'aparte');
    else if (tarde(p) && (primero < 0 || i < primero || distintos(p) > 0)) mapa.set(p, 'tarde');
    else mapa.set(p, primero >= 0 && i >= primero ? 'rotacion' : 'fijos');
  });
  return mapa;
}

/** Un puesto que casi siempre tiene a dos o más, partido en filas: cada uno en la fila donde estuvo antes. */
function partir(p: Puesto, partes: number): Fila[] {
  const filaDe = new Map<number, number>();
  const celdas: string[][] = Array.from({ length: partes }, () => []);
  for (const c of p.celdas) {
    if (esCerrado(c)) {
      celdas.forEach((fila) => fila.push(c));
      continue;
    }
    const ocupadas: (number | null)[] = Array(partes).fill(null);
    const nums = numerosDe(c);
    for (const n of nums) {
      const antes = filaDe.get(n);
      if (antes != null && ocupadas[antes] == null) ocupadas[antes] = n;
    }
    for (const n of nums) if (!ocupadas.includes(n)) ocupadas[ocupadas.indexOf(null)] = n;
    ocupadas.forEach((n, i) => {
      if (n != null) filaDe.set(n, i);
      celdas[i].push(n == null ? '' : String(n));
    });
  }
  return celdas.map((x, i) => ({ puesto: p, parte: i + 1, partes, celdas: x }));
}

/** Las filas por zona y los recuadros: los de una misma persona, unidos hacia abajo y hacia el costado. */
export function armarPlanilla(c: Cronograma, o: OpcionesPlanilla): Planilla {
  const comp = compartidos(c);
  const puestos = ordenados(c, comp);
  const zonaDe = zonas(puestos);
  const dibujadas: ZonaDibujada[] = [];
  // La línea 1 es la de los horarios.
  let linea = 2;
  for (const zona of ['fijos', 'tarde', 'rotacion', 'aparte'] as Zona[]) {
    const suyos = puestos.filter((p) => zonaDe.get(p) === zona);
    if (!suyos.length) continue;
    const z: ZonaDibujada = { zona, nombre: NOMBRE_ZONA[zona], linea: linea++, filas: [] };
    for (const p of suyos) {
      const numeros = p.celdas.map(numerosDe);
      const partes = Math.max(1, ...numeros.map((n) => n.length));
      const conVarios = numeros.filter((n) => n.length > 1).length;
      // Comodín y Descanso no se parten. Un puesto compartido (Búsqueda) es uno solo, aunque lo cuiden dos.
      const entera = comp.has(p.nombre) || o.conRoles(p.nombre) || zona === 'aparte' || partes < 2 || conVarios < HORARIOS_PARA_PARTIR;
      for (const f of entera ? [{ puesto: p, parte: 1, partes: 1, celdas: p.celdas }] : partir(p, partes)) {
        z.filas.push({ ...f, linea, cerrados: f.celdas.map((x, k) => (esCerrado(x) ? k : -1)).filter((k) => k >= 0) });
        linea += 2;
      }
    }
    dibujadas.push(z);
  }
  const bloques = dibujadas.flatMap((z) => bloquesDe(z, c, o));
  return { zonas: dibujadas, bloques, hayInicio: puestos.some((p) => p.iniciaRotacion) };
}

function bloquesDe(z: ZonaDibujada, c: Cronograma, o: OpcionesPlanilla): Bloque[] {
  const bloques: Bloque[] = [];
  const total = c.horarios.length;
  let anteriores: Bloque[] = [];
  for (let k = 0; k < total; k++) {
    const aca: Bloque[] = [];
    // De quién es cada media fila; null si la ocupa otra cosa o está vacía.
    const medias: (number | null)[] = Array(z.filas.length * 2).fill(null);
    z.filas.forEach((f, i) => {
      const nums = numerosDe(f.celdas[k] ?? '');
      const falta = f.parte === 1 && o.falta(f.puesto.nombre, k);
      const base = { linea: f.linea, alto: 2, col: k, ancho: 1, falta };
      if (!nums.length) {
        if (falta) aca.push({ ...base, clave: '', numero: null, numeros: [], textos: ['Refuerzo'], titulo: 'Quedó sin nadie: pedí un refuerzo' });
        return;
      }
      const roles = f.partes === 1 ? o.roles(f.puesto, k) : [];
      if (roles.length || falta || z.zona === 'aparte') {
        const textos = roles.length ? roles.map((r) => `${o.quien(r.numero)} ${r.rol}`.trim()) : nums.map(o.quien);
        aca.push({ ...base, clave: '', numero: nums.length === 1 && z.zona !== 'aparte' ? nums[0] : null, numeros: nums, textos, titulo: '' });
        return;
      }
      if (nums.length === 1) {
        medias[i * 2] = medias[i * 2 + 1] = nums[0];
        return;
      }
      const en = (j: number) => numerosDe(z.filas[j]?.celdas[k] ?? '');
      const arriba = nums.filter((n) => en(i - 1).includes(n));
      const abajo = nums.filter((n) => en(i + 1).includes(n));
      if (nums.length === 2 && arriba.length === 1 && abajo.length === 1 && arriba[0] !== abajo[0]) {
        medias[i * 2] = arriba[0];
        medias[i * 2 + 1] = abajo[0];
        return;
      }
      aca.push({ ...base, clave: '', numero: null, numeros: nums, textos: nums.map(o.quien), titulo: '' });
    });
    for (let i = 0; i < medias.length; i++) {
      const n = medias[i];
      if (n == null) continue;
      let fin = i;
      while (medias[fin + 1] === n) fin++;
      const nombres = new Set<string>();
      for (let j = i; j <= fin; j++) nombres.add(z.filas[j >> 1].puesto.nombre);
      // Lo que hace además en una fila que no está pegada, se aclara.
      const otros = c.puestos
        .filter((p) => !noEsPuesto(p.nombre) && !nombres.has(p.nombre) && numerosDe(p.celdas[k] ?? '').includes(n))
        .map((p) => p.nombre);
      aca.push({
        clave: '',
        linea: z.filas[i >> 1].linea + (i % 2),
        alto: fin - i + 1,
        col: k,
        ancho: 1,
        numero: n,
        numeros: [n],
        textos: otros.length ? [o.quien(n), `+ ${otros.join(' y ')}`] : [o.quien(n)],
        falta: false,
        titulo: [...nombres, ...otros].join(' + '),
      });
      i = fin;
    }
    // Igual que en el horario de antes: se alarga ese recuadro.
    anteriores = aca.map((b) => {
      const igual = anteriores.find(
        (a) => a.linea === b.linea && a.alto === b.alto && a.numero === b.numero && a.falta === b.falta && a.titulo === b.titulo
          && a.textos.join('|') === b.textos.join('|'),
      );
      if (igual) {
        igual.ancho++;
        return igual;
      }
      bloques.push(b);
      return b;
    });
  }
  for (const b of bloques) {
    b.clave = `${b.linea}-${b.col}`;
    const horas = b.ancho > 1 ? `${c.horarios[b.col]} a ${c.horarios[b.col + b.ancho - 1]}` : c.horarios[b.col];
    if (b.numeros.length) b.titulo = `${b.numeros.map(o.quien).join(', ')}${b.titulo ? ': ' + b.titulo : ''} (${horas})`;
  }
  return bloques;
}

/** El día de cada persona: un tramo por puesto, unidos si sigue en el mismo. */
export function armarRecorridos(c: Cronograma, quien: (numero: number) => string): Recorrido[] {
  const numeros = [...new Set(c.puestos.flatMap((p) => p.celdas.flatMap(numerosDe)))].sort((a, b) => a - b);
  return numeros
    .map((numero) => {
      const tramos: Recorrido['tramos'] = [];
      c.horarios.forEach((h, k) => {
        const donde = c.puestos.filter((p) => numerosDe(p.celdas[k] ?? '').includes(numero));
        if (!donde.length) return;
        const texto = donde.map((p) => p.nombre).join(' + ');
        const ultimo = tramos.at(-1);
        if (ultimo && ultimo.texto === texto && ultimo.col + ultimo.ancho === k) {
          ultimo.ancho++;
          ultimo.titulo = `${texto} (${c.horarios[ultimo.col]} a ${h})`;
        } else {
          tramos.push({ col: k, ancho: 1, texto, aparte: donde.every((p) => noEsPuesto(p.nombre)), titulo: `${texto} (${h})` });
        }
      });
      return { numero, nombre: quien(numero), tramos };
    })
    .sort((a, b) => a.nombre.localeCompare(b.nombre, 'es', { numeric: true }));
}
