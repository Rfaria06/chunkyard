export type Triple = [number, number, number];

export const clamp = (value: number, least = 0, most = 1) => Math.min(most, Math.max(least, value));

export const mix = (from: number, to: number, share: number) => from + (to - from) * share;

export const blend = (from: Triple, to: Triple, share: number): Triple => [
	mix(from[0], to[0], share),
	mix(from[1], to[1], share),
	mix(from[2], to[2], share)
];

export const times = (color: Triple, by: number): Triple => [
	color[0] * by,
	color[1] * by,
	color[2] * by
];

/** Goes from 0 to 1 between the two edges, and slows down at both. */
export const smooth = (from: number, to: number, value: number) => {
	const share = clamp((value - from) / (to - from));
	return share * share * (3 - 2 * share);
};

/** Looks random, but is always the same for the same numbers. From 0 to 1. */
export const chance = (a: number, b = 0, c = 0) => {
	const wild = Math.sin(a * 127.1 + b * 311.7 + c * 74.7) * 43758.5453;
	return wild - Math.floor(wild);
};

export const colorOf = (hex: string): Triple => [
	parseInt(hex.slice(1, 3), 16) / 255,
	parseInt(hex.slice(3, 5), 16) / 255,
	parseInt(hex.slice(5, 7), 16) / 255
];

export const cssOf = (color: Triple) =>
	`rgb(${color.map((part) => Math.round(clamp(part) * 255)).join(' ')})`;
