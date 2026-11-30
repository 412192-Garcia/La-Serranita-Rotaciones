import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { Almuerzo } from '../models/almuerzo';

/** El almuerzo de siempre (Configuración → Almuerzo). */
@Injectable({ providedIn: 'root' })
export class AlmuerzoService {
  private http = inject(HttpClient);
  private url = `${environment.apiBase}/almuerzo`;

  leer(): Observable<Almuerzo> {
    return this.http.get<Almuerzo>(this.url);
  }

  guardar(almuerzo: Almuerzo): Observable<Almuerzo> {
    return this.http.put<Almuerzo>(this.url, almuerzo);
  }
}
