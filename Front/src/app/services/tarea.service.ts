import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { CantidadesPesadas, Tarea, TareaAsignada, TareaHistorial } from '../models/tarea';

@Injectable({ providedIn: 'root' })
export class TareaService {
  private http = inject(HttpClient);
  private url = `${environment.apiBase}/tareas`;

  listar(): Observable<Tarea[]> {
    return this.http.get<Tarea[]>(this.url);
  }

  guardar(t: Tarea): Observable<Tarea> {
    return t.id == null ? this.http.post<Tarea>(this.url, t) : this.http.put<Tarea>(`${this.url}/${t.id}`, t);
  }

  /** Cuántos hacen la Sopladora y la Plancha según cuántos vinieron. */
  cantidades(): Observable<CantidadesPesadas> {
    return this.http.get<CantidadesPesadas>(`${this.url}/cantidades`);
  }

  guardarCantidades(c: Partial<CantidadesPesadas>): Observable<CantidadesPesadas> {
    return this.http.put<CantidadesPesadas>(`${this.url}/cantidades`, c);
  }

  eliminar(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`);
  }

  /** fecha: yyyy-MM-dd local. comodinIds: los que están en Comodín apenas abre (hacen las pesadas). */
  repartir(
    fecha: string,
    presentes: { empleadoId: number; acompananteId: number | null }[],
    comodinIds: number[] = [],
    alAbrir: Record<string, number[]> = {},
    alCerrar: Record<string, number[]> = {},
  ): Observable<TareaAsignada[]> {
    return this.http.post<TareaAsignada[]>(`${this.url}/repartir`, { fecha, presentes, comodinIds, alAbrir, alCerrar });
  }

  /** Lo que hizo esa persona en los últimos días (de lo más nuevo a lo más viejo). */
  historial(empleadoId: number, dias = 60): Observable<TareaHistorial[]> {
    return this.http.get<TareaHistorial[]>(`${this.url}/historial/${empleadoId}`, { params: { dias } });
  }

  guardarHechas(fecha: string, hechas: { tareaId: number; empleadoIds: number[] }[]): Observable<void> {
    return this.http.put<void>(`${this.url}/hechas/${fecha}`, hechas);
  }
}
