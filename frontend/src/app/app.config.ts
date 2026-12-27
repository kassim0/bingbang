import {ApplicationConfig} from '@angular/core';
import {provideRouter} from '@angular/router';
import {provideClientHydration} from '@angular/platform-browser';
import {provideAnimationsAsync} from '@angular/platform-browser/animations/async';
import {provideHttpClient} from '@angular/common/http';
import {routes} from './app.routes';

export const appConfig: ApplicationConfig = {
  providers: [
    provideRouter(routes),
    provideClientHydration(),
    // SEC-06 : plus d'intercepteur. Le navigateur joint tout seul le cookie du token aux requêtes /api.
    // provideHttpClient active aussi la protection XSRF d'Angular : il recopie le cookie XSRF-TOKEN
    // dans l'en-tête X-XSRF-TOKEN de chaque POST/PUT/DELETE (mêmes noms que Spring, rien à configurer).
    provideHttpClient(),
    provideAnimationsAsync(),
  ]
};
