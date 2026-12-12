import { Role } from './auth';

/** Where a notification takes the reader, by resource type and the role they are acting as. Null when there is nothing to open. */
export function noticeLink(type: string, resourceType: string | null | undefined, resourceId: string | null | undefined, role: Role | null): string[] | null {
  if (!role) return null;
  const base = { EMPLOYEE: '/employee', MANAGER: '/manager', TRAINING: '/training', FINANCE: '/finance' }[role];
  switch (resourceType) {
    case 'training_request':
      return resourceId ? [role === 'EMPLOYEE' ? `${base}/requests` : `${base}/approvals`, resourceId] : null;
    case 'assignment':
      return type === 'RECOMMENDATION' ? [`${base}/recommendations`] : [`${base}/training`];
    case 'obligation':
      return role === 'EMPLOYEE' ? [`${base}/dashboard`] : role === 'MANAGER' || role === 'TRAINING' ? [`${base}/compliance`] : null;
    case 'certification': return role === 'EMPLOYEE' ? [`${base}/certifications`] : null;
    case 'plan': return role === 'EMPLOYEE' ? [`${base}/plan`] : null;
    case 'delegation': return role === 'MANAGER' ? [`${base}/delegations`] : null;
    default: return null;
  }
}
