import type { Server } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';

/** What keeps a server from a new version. If no mod does, it is the software that loads them. */
export const waitsFor = (kind: Server['kind'], missing: number) =>
	missing ? t.mods.count(missing, t.mods.words[kind]) : t.mods.software[kind];
