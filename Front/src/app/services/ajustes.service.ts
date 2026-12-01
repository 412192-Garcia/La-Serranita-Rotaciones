import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export interface Ajustes {
  /** Si se piden refuerzos para lo que nadie puede cubrir. */
  permitirRefuerzos: boolean;
}

/** Los ajustes generales (Configuración → General). */
@Injectable({ providedIn: 'root' })
export class AjustesService {
  private http = inject(HttpClient);
  private url = `${environment.apiBase}/ajustes`;

  leer(): Observable<Ajustes> {
    return this.http.get<Ajustes>(this.url);
  }

  guardar(ajustes: Ajustes): Observable<Ajustes> {
    return this.http.put<Ajustes>(this.url, ajustes);
  }
}
