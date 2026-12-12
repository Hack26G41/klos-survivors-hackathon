import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { PageTitle } from './core/page-title';
import { routes } from './app.routes';
import { authInterceptor } from './core/api';
import { Auth } from './core/auth';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    { provide: TitleStrategy, useExisting: PageTitle },
    provideHttpClient(withInterceptors([authInterceptor])),
    // Restore the session from the HttpOnly refresh cookie before the first route renders.
    provideAppInitializer(() => inject(Auth).restore()),
  ],
};
