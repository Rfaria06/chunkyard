import type { FileEntry } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';

export const nameOf = (path: string) => path.slice(path.lastIndexOf('/') + 1);

export const folderOf = (path: string) => path.slice(0, Math.max(0, path.lastIndexOf('/')));

/** What most people look for, in the order they see it. Everything else is one click further. */
const known = Object.keys(t.files.about);

export const isKnown = ({ path }: FileEntry) => known.includes(path);

/** Known ones first, then folders, and all of them by name. */
export const sort = (entries: FileEntry[]) =>
	[...entries].sort(
		(one, other) => rank(one) - rank(other) || Number(isFolder(other)) - Number(isFolder(one))
	);

const isFolder = ({ kind }: FileEntry) => kind === 'FOLDER';

function rank({ path }: FileEntry) {
	const place = known.indexOf(path);
	return place < 0 ? known.length : place;
}
