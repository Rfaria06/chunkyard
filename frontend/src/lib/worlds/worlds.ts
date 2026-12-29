import type { Server } from '#lib/api/client.ts';
import { t } from '#lib/i18n/index.ts';
import crystal from './crystal.svg';
import desert from './desert.svg';
import meadow from './meadow.svg';
import snow from './snow.svg';

type Look = {
	picture: string;
	/** Width divided by height. */
	ratio: number;
	/** The glow behind the picture. */
	glow: string;
	/** Stands for the server where there is no room for the picture. */
	dot: string;
};

/** Nobody has to name the world a server starts with. */
export const nameOf = (name: string | undefined) => name ?? t.worlds.first;

export const worlds: Record<Server['picture'], Look> = {
	MEADOW: { picture: meadow, ratio: 254 / 302, glow: '#27441c', dot: '#8fd14f' },
	SNOW: { picture: snow, ratio: 254 / 317, glow: '#1c3a4e', dot: '#62b5ff' },
	DESERT: { picture: desert, ratio: 254 / 273, glow: '#4c2b18', dot: '#f0914a' },
	CRYSTAL: { picture: crystal, ratio: 254 / 302, glow: '#35265a', dot: '#a78bfa' }
};
