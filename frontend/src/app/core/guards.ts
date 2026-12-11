import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Auth, ROLE_HOME, Role } from './auth';

export const loggedIn: CanActivateFn = () => {
  const auth = inject(Auth);
  return auth.loggedIn() ? true : inject(Router).parseUrl('/login');
};

export const roleGuard = (role: Role): CanActivateFn => () => {
  const auth = inject(Auth);
  const router = inject(Router);
  if (!auth.loggedIn()) return router.parseUrl('/login');
  return auth.role() === role ? true : router.parseUrl(ROLE_HOME[auth.role()!]);
};

/** "/" for a signed-in user lands on their role home; anyone else goes to /login. */
export const rootGuard: CanActivateFn = () => {
  const auth = inject(Auth);
  const router = inject(Router);
  return router.parseUrl(auth.loggedIn() && auth.role() ? ROLE_HOME[auth.role()!] : '/login');
};
