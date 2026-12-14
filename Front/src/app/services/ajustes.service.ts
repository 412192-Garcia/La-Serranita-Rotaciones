import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { environment } from '../../environments/environment';

export interface Ajustes {
  /** Si se piden refuerzos para lo que nadie puede cubrir. */
  permitirRefuerzos: boolean;
  /** Si las tarjetas muestran las subtareas aunque la tarea la haga uno solo. */
  subtareasSiempre?: boolean;
}

/** Los ajustes generales (Configuración → General). */
@Injectable({ providedIn: 'root' })
export class AjustesService {
  private http = inject(HttpClient);
  private url = `${environment.apiBase}/ajustes`;

  /** Lo último leído o guardado: si las tarjetas muestran siempre las subtareas. */
  readonly subtareasSiempre = signal(false);

  leer(): Observable<Ajustes> {
    return this.http.get<Ajustes>(this.url).pipe(tap((a) => this.subtareasSiempre.set(!!a.subtareasSiempre)));
  }

  /** Lee los ajustes para tenerlos a mano (si falla, quedan como estaban). */
  cargar(): void {
    this.leer().subscribe({ error: () => undefined });
  }

  guardar(ajustes: Ajustes): Observable<Ajustes> {
    return this.http.put<Ajustes>(this.url, ajustes).pipe(tap((a) => this.subtareasSiempre.set(!!a.subtareasSiempre)));
  }
}
