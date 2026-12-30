import type { Setting } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';

type Words = { name: string; text: string; words: string; choices?: Record<string, string> };

export const all: Record<Setting['name'], Words> = t.serverSettings.all;

/** How people say a value, inside of a sentence. */
export function say(name: Setting['name'], value: string) {
	if (value === 'true') return t.serverSettings.on;
	if (value === 'false') return t.serverSettings.off;
	if (name === 'MEMORY') return t.server.gigabytes(Number(value));
	if (name === 'IDLE_KICK') return t.serverSettings.minutes(value);
	return all[name].choices?.[value] ?? (value || t.serverSettings.nothingWritten);
}
