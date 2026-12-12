import { Route, Routes, UrlMatchResult, UrlSegment } from '@angular/router';
import { loggedIn, rootGuard, roleGuard } from './core/guards';

const section = (role: 'EMPLOYEE' | 'MANAGER' | 'TRAINING' | 'FINANCE', path: string, home: string, children: Routes): Routes[number] => ({
  path, canActivate: [roleGuard(role)], loadComponent: () => import('./layout/shell').then((m) => m.Shell),
  children: [{ path: '', pathMatch: 'full', redirectTo: home }, ...children],
});
const page = <T>(path: string, load: () => Promise<T>, title?: string) => ({ path, title: title ?? PAGE_TITLES[path.split('/')[0]], loadComponent: () => load() as never });
const PAGE_TITLES: Record<string, string> = {'plan': 'My plan', 'calendar': 'Calendar', 'heatmap': 'Team heatmap', 'delegations': 'Delegate approvals', 'trends': 'Compliance trend', 'budget': 'Budget', 'dashboard': 'Dashboard', 'training': 'My training', 'recommendations': 'Recommendations', 'catalogue': 'Catalogue', 'requests': 'Requests', 'certifications': 'Certifications', 'paths': 'Learning paths', 'access': 'Platform access', 'assistant': 'Assistant', 'reports': 'Reports', 'assignments': 'Assignments', 'approvals': 'Approvals', 'compliance': 'Compliance', 'analytics': 'Analytics', 'executive': 'Executive view', 'employees': 'Employees', 'imports': 'Imports', 'ifcam': 'IFCAM sync', 'configuration': 'Configuration', 'audit': 'Audit', 'history': 'History', 'career': 'Career path', 'skills': 'Skills and workforce', 'onboarding': 'Onboarding'};

/** One route for /assistant and /assistant/:id so switching conversation keeps the page (and a running answer) alive. */
const assistantRoute: Route = {
  matcher: (segs: UrlSegment[]): UrlMatchResult | null => (segs.length >= 1 && segs.length <= 2 && segs[0].path === 'assistant' ? { consumed: segs, posParams: segs[1] ? { id: segs[1] } : {} } : null),
  title: 'Assistant', loadComponent: () => import('./pages/assistant').then((m) => m.Assistant),
};

export const routes: Routes = [
  { path: 'login', title: 'Sign in', loadComponent: () => import('./pages/login').then((m) => m.Login) },
  // Signed-in "/" goes to the role home; signed-out goes to /login.
  { path: '', pathMatch: 'full', canActivate: [rootGuard], children: [] },
  section('EMPLOYEE', 'employee', 'dashboard', [
    page('dashboard', () => import('./pages/employee').then((m) => m.EmployeeDashboard)),
    page('training', () => import('./pages/employee').then((m) => m.MyTraining)),
    page('recommendations', () => import('./pages/employee').then((m) => m.Recommendations)),
    page('catalogue', () => import('./pages/catalogue').then((m) => m.Catalogue)),
    page('requests', () => import('./pages/employee').then((m) => m.Requests), 'My requests'),
    page('requests/:id', () => import('./pages/approvals').then((m) => m.RequestDetail), 'Request'),
    page('plan', () => import('./pages/plan').then((m) => m.MyPlan)),
    page('calendar', () => import('./pages/plan').then((m) => m.CalendarPage)),
    page('certifications', () => import('./pages/employee').then((m) => m.Certifications)),
    page('paths', () => import('./pages/employee').then((m) => m.Paths)),
    page('career', () => import('./pages/career').then((m) => m.CareerPath)),
    page('access', () => import('./pages/employee').then((m) => m.Access)),
    assistantRoute,
  ]),
  section('MANAGER', 'manager', 'dashboard', [
    page('dashboard', () => import('./pages/manager').then((m) => m.ManagerDashboard)),
    page('reports', () => import('./pages/people').then((m) => m.Employees), 'My team'),
    page('reports/:id', () => import('./pages/people').then((m) => m.EmployeeDetail), 'Employee'),
    page('assignments', () => import('./pages/people').then((m) => m.Assignments)),
    page('recommendations', () => import('./pages/manager').then((m) => m.Recommend)),
    page('approvals', () => import('./pages/approvals').then((m) => m.Approvals)),
    page('approvals/:id', () => import('./pages/approvals').then((m) => m.RequestDetail), 'Request'),
    page('heatmap', () => import('./pages/team').then((m) => m.Heatmap)),
    page('delegations', () => import('./pages/team').then((m) => m.Delegations)),
    page('trends', () => import('./pages/insights').then((m) => m.Trends)),
    page('compliance', () => import('./pages/lists').then((m) => m.Compliance)),
    page('analytics', () => import('./pages/lists').then((m) => m.Analytics)),
    page('skills', () => import('./pages/career').then((m) => m.SkillsWorkforce), 'Team skills'),
    page('onboarding', () => import('./pages/career').then((m) => m.Onboarding)),
    assistantRoute,
  ]),
  section('TRAINING', 'training', 'executive', [
    page('executive', () => import('./pages/lists').then((m) => m.Analytics)),
    page('skills', () => import('./pages/career').then((m) => m.SkillsWorkforce)),
    page('onboarding', () => import('./pages/career').then((m) => m.Onboarding)),
    page('employees', () => import('./pages/people').then((m) => m.Employees)),
    page('employees/:id', () => import('./pages/people').then((m) => m.EmployeeDetail), 'Employee'),
    page('imports', () => import('./pages/training').then((m) => m.Imports)),
    page('ifcam', () => import('./pages/training').then((m) => m.Ifcam)),
    page('ifcam/:id/changes', () => import('./pages/training').then((m) => m.IfcamChanges)),
    page('catalogue', () => import('./pages/catalogue').then((m) => m.Catalogue)),
    page('assignments', () => import('./pages/people').then((m) => m.Assignments)),
    page('compliance', () => import('./pages/lists').then((m) => m.Compliance)),
    page('certifications', () => import('./pages/employee').then((m) => m.Certifications)),
    page('paths', () => import('./pages/employee').then((m) => m.Paths)),
    page('approvals', () => import('./pages/approvals').then((m) => m.Approvals)),
    page('approvals/:id', () => import('./pages/approvals').then((m) => m.RequestDetail), 'Request'),
    page('heatmap', () => import('./pages/team').then((m) => m.Heatmap)),
    page('trends', () => import('./pages/insights').then((m) => m.Trends)),
    page('budget', () => import('./pages/insights').then((m) => m.Budget)),
    page('reports', () => import('./pages/training').then((m) => m.Reports)),
    page('configuration', () => import('./pages/training').then((m) => m.Configuration)),
    page('audit', () => import('./pages/training').then((m) => m.Audit)),
    assistantRoute,
  ]),
  section('FINANCE', 'finance', 'approvals', [
    page('approvals', () => import('./pages/approvals').then((m) => m.Approvals)),
    page('approvals/:id', () => import('./pages/approvals').then((m) => m.RequestDetail), 'Request'),
    page('budget', () => import('./pages/insights').then((m) => m.Budget)),
    page('history', () => import('./pages/finance').then((m) => m.FinanceHistory)),
    assistantRoute,
  ]),
  // Signed-out users are sent to /login; signed-in users see a real 404 page.
  { path: '**', title: 'Page not found', canActivate: [loggedIn], loadComponent: () => import('./pages/not-found').then((m) => m.NotFound) },
];
