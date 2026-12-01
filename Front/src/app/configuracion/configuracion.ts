import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { LucideListChecks, LucideMapPin, LucideSettings, LucideTable, LucideUsers, LucideUtensils } from '@lucide/angular';

/** Lo que se carga una vez y se usa todos los días: empleados, puestos, reglas, almuerzo y tareas de apertura. */
@Component({
  selector: 'app-configuracion',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, LucideListChecks, LucideMapPin, LucideSettings, LucideTable, LucideUsers, LucideUtensils],
  templateUrl: './configuracion.html',
  styleUrl: './configuracion.css',
})
export class Configuracion {}
