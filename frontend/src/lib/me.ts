import { page } from '$app/state';

/** Whether whoever looks at the page may change everything. Helpers see the same pages without what only admins can do. */
export const isAdmin = () => page.data.me?.admin === true;
