import type { Boxes } from './batch.ts';
import { topAt, type Landscape } from './landscape.ts';
import { blend, chance, clamp, mix, smooth, times, type Triple } from './numbers.ts';
import { size } from './plans.ts';

/** What changes with how the server is doing. All of it goes from 0 to 1. */
export type Weather = {
	/** How much water there is. */
	water: number;
	/** Whether somebody is at home: smoke, lights and animals. */
	life: number;
	storm: number;
};

const white: Triple = [1, 1, 1];
const middle = size / 2;

/** Everything around the blocks. It only depends on the time, so when that stops, all of it hangs in the air. */
export function decorate(boxes: Boxes, land: Landscape, time: number, weather: Weather) {
	pourWater(boxes, land, time, weather.water);
	hangRocks(boxes, land, time);
	if (land.chimney) smoke(boxes, land.chimney, time, weather.life);
	const calm = weather.life * (1 - weather.storm);
	if (land.picture === 'MEADOW') {
		fireflies(boxes, land, time, calm);
		birds(boxes, time, 3, [0.93, 0.94, 0.96], calm);
		clouds(boxes, time, calm);
	} else if (land.picture === 'SNOW') {
		snow(boxes, land, time, weather.life);
		clouds(boxes, time, calm);
	} else if (land.picture === 'DESERT') {
		torches(boxes, land, weather.life);
		dust(boxes, land, time, weather.life);
		birds(boxes, time, 2, [0.8, 0.62, 0.46], calm);
	} else {
		sparks(boxes, land, time, weather.life);
	}
}

/** The pool reaches the edge, and there it runs over. */
function pourWater(boxes: Boxes, { water }: Landscape, time: number, amount: number) {
	for (const { x, y, z, color } of water) {
		if (x < size - 1) continue;
		const foam = blend(color, white, 0.45);
		for (let strand = 0; strand < 4; strand++) {
			const run = time * (7.5 + chance(y, strand) * 1.5);
			const length = 17 + chance(y, strand, 2) * 9;
			for (let drop = 0; drop < length; drop++) {
				const fallen = drop + (run % 1);
				const share = fallen / length;
				const kind = chance(strand + y * 4, drop - Math.floor(run), 1);
				// Further down, more and more drops are missing.
				if (kind < share * 1.25 - 0.5 || share > amount * 1.05) continue;
				boxes.put(
					[size + 0.06 + share * share * 0.5, y + 0.125 + strand * 0.25, z + 0.84 - fallen * 0.36],
					[0.14 - share * 0.07, 0.25 - share * 0.17, 0.37 - share * 0.2],
					kind > 0.72 ? foam : kind > 0.3 ? color : times(color, 0.86)
				);
			}
		}
	}
}

function hangRocks(boxes: Boxes, { stone, bottom }: Landscape, time: number) {
	for (let rock = 0; rock < 5; rock++) {
		const angle = rock * 1.35 + 1.1;
		const away = 3.6 + chance(rock, 2);
		const height = bottom - 3.4 - chance(rock, 3) * 2 + Math.sin(time * 0.8 + rock * 2) * 0.25;
		boxes.cube(
			[middle + Math.cos(angle) * away, middle + Math.sin(angle) * away, height],
			0.35 + chance(rock, 1) * 0.45,
			times(stone, 0.8),
			0,
			time * 0.15 + rock
		);
	}
}

function smoke(boxes: Boxes, [x, y, z]: Triple, time: number, life: number) {
	boxes.put([x, y, z + 1.2], [0.42, 0.42, 0.9], [0.36, 0.35, 0.37]);
	for (let puff = 0; puff < 7; puff++) {
		const age = (time * 0.2 + puff / 7) % 1;
		boxes.cube(
			[x + age * 1.3 + Math.sin(age * 5 + puff) * 0.15, y - age * 1.1, z + 1.8 + age * 3],
			(0.2 + age * 0.5) * Math.min(1, (1 - age) * 3) * life,
			blend([0.62, 0.62, 0.64], [0.3, 0.3, 0.32], age),
			0.25,
			puff
		);
	}
}

function snow(boxes: Boxes, land: Landscape, time: number, life: number) {
	for (let flake = 0; flake < 60; flake++) {
		const fallen = (time * (1.1 + chance(flake, 9) * 0.6) + chance(flake, 3) * 15) % 15;
		const x = chance(flake, 1) * 12 - 1.5 + Math.sin(time * 0.7 + flake) * 0.4;
		const y = chance(flake, 2) * 12 - 1.5;
		const z = 11.5 - fallen;
		const isBeside = Math.min(x, y) < 0 || Math.max(x, y) > size;
		if (!isBeside && z < topAt(land, x, y)) continue;
		const grown = Math.min(1, fallen * 2, (15 - fallen) * 1.5);
		boxes.cube([x, y, z], 0.15 * grown * life, white, 0.5);
	}
}

function clouds(boxes: Boxes, time: number, amount: number) {
	for (const cloud of [0, 1]) {
		const angle = time * 0.1 + cloud * 2.9 + 0.6;
		const x = middle + Math.cos(angle) * 6.3;
		const y = middle + Math.sin(angle) * 6.3;
		// The lower one stays below the people.
		const z = cloud ? 1.8 : 7.6;
		const puff = (at: Triple, extent: Triple) =>
			boxes.put(at, times(extent, amount), [0.9, 0.93, 0.97], 0.15);
		puff([x, y, z], [2.1, 1.1, 0.5]);
		puff([x + 0.3, y - 0.1, z + 0.4 * amount], [1.1, 0.8, 0.5]);
		puff([x - 0.8, y + 0.4, z - 0.05], [1, 0.9, 0.36]);
	}
}

function fireflies(boxes: Boxes, land: Landscape, time: number, amount: number) {
	for (let fly = 0; fly < 12; fly++) {
		const x = middle + Math.sin(time * 0.31 + fly * 2.1) * 4.4;
		const y = middle + Math.cos(time * 0.27 + fly * 1.7) * 4.4;
		const z = topAt(land, x, y) + 0.9 + Math.sin(time * 0.8 + fly) * 0.5;
		const shine = smooth(0.1, 0.8, Math.sin(time * 1.7 + fly * 1.9));
		boxes.cube([x, y, z], 0.14 * shine * amount, [1, 0.93, 0.5], 1);
	}
}

function birds(boxes: Boxes, time: number, count: number, color: Triple, amount: number) {
	for (let bird = 0; bird < count; bird++) {
		const angle = -time * 0.42 - bird * 0.34;
		const away = 5.6 + bird * 0.5;
		const x = middle + Math.cos(angle) * away;
		const y = middle + Math.sin(angle) * away;
		const z = 8.4 + Math.sin(time * 0.5 + bird) * 0.4;
		const turn = angle - Math.PI / 2;
		const flap = Math.sin(time * 9 + bird * 2) * 0.13;
		boxes.put([x, y, z], times([0.55, 0.17, 0.15], amount), color, 0.2, turn);
		for (const side of [-0.3, 0.3]) {
			boxes.put(
				[x - Math.sin(turn) * side, y + Math.cos(turn) * side, z + 0.06 + flap],
				times([0.26, 0.46, 0.07], amount),
				color,
				0.2,
				turn
			);
		}
	}
}

function torches(boxes: Boxes, { lamps }: Landscape, life: number) {
	for (const [x, y, z] of lamps) {
		boxes.put([x, y, z - 0.45], [0.14, 0.14, 0.8], [0.42, 0.3, 0.18]);
		const flame = blend([0.3, 0.25, 0.2], [1, 0.72, 0.3], life);
		boxes.put([x, y, z + 0.05], [0.24, 0.24, 0.28], flame, life);
	}
}

/** Sand in the wind, and now and then a tumbleweed. */
function dust(boxes: Boxes, land: Landscape, time: number, life: number) {
	for (let grain = 0; grain < 26; grain++) {
		const way = (time * 0.16 * (1 + chance(grain, 1)) + chance(grain, 2)) % 1;
		const z = 3.2 + chance(grain, 4) * 4 - way * 2 + Math.sin(time + grain) * 0.2;
		const thick = 0.13 * Math.sin(way * Math.PI) * life;
		const at: Triple = [way * 13 - 2, chance(grain, 3) * 11 - 1, z];
		boxes.put(at, [thick * 2.4, thick, thick], [0.96, 0.74, 0.5], 0.3);
	}
	const way = (time * 0.11) % 1;
	const x = way * 10 - 0.5;
	const y = 7.4 - way * 2.2;
	const falling = Math.max(0, way - 0.95) * 40;
	const z = topAt(land, x, y) + 0.35 + Math.abs(Math.sin(time * 3.4)) * 0.6 - falling;
	const grown = clamp(Math.min(way, 1 - way) * 12) * life;
	boxes.cube([x, y, z], 0.62 * grown, [0.62, 0.42, 0.22], 0, time * 4);
	boxes.put([x, y, z], times([0.45, 0.7, 0.72], grown), [0.74, 0.53, 0.3], 0, time * 4 + 0.6);
}

function sparks(boxes: Boxes, { crystals }: Landscape, time: number, life: number) {
	crystals.forEach(({ x, y, z }, crystal) => {
		for (let spark = 0; spark < 6; spark++) {
			const age = (time * 0.28 + spark / 6 + crystal * 0.13) % 1;
			boxes.cube(
				[
					x + 0.5 + Math.sin(age * 6 + spark * 2) * 0.5,
					y + 0.5 + Math.cos(age * 5 + spark) * 0.5,
					z + 1.1 + age * 3.2
				],
				0.16 * (1 - age) * life,
				spark % 2 ? [0.93, 0.75, 1] : [0.6, 0.93, 0.86],
				1
			);
		}
	});
	for (let shard = 0; shard < 4; shard++) {
		const angle = time * 0.32 + (shard * Math.PI) / 2;
		const z = 2.4 + Math.sin(time * 0.9 + shard * 1.3) * 0.8;
		boxes.put(
			[middle + Math.cos(angle) * 6.5, middle + Math.sin(angle) * 6.5, z],
			[0.36, 0.36, 1],
			[0.78, 0.61, 0.95],
			0.55 * life,
			angle * 2
		);
	}
}

const thunderEvery = 3.8;

/** How bright the lightning is at the moment. */
export const flashAt = (time: number, storm: number) =>
	storm * Math.max(0, 1 - (time % thunderEvery) / 0.35) * 0.45;

/** A cloud above the island, with rain and lightning. */
export function thunder(boxes: Boxes, land: Landscape, time: number, storm: number) {
	if (storm < 0.02) return;
	const z = 11.6 + (1 - storm) * 2;
	const drift = Math.sin(time * 0.4) * 0.3;
	for (const [x, y, up, wide, deep, high, shade] of [
		[4.4, 4.4, 0, 4.6, 3.4, 0.9, 1],
		[2.8, 5.4, 0.1, 2.6, 2.4, 0.8, 0.88],
		[6.2, 3.4, 0.05, 2.6, 2.6, 0.8, 0.92],
		[4.2, 4, 0.8, 2.6, 2.2, 0.9, 1.16],
		[5.6, 5.2, 0.5, 1.8, 1.8, 0.8, 1.05]
	] as const) {
		const color = times([0.27, 0.29, 0.34], shade);
		boxes.put([x + drift, y, z + up], times([wide, deep, high], storm), color, 0.6);
	}
	for (let drop = 0; drop < 70; drop++) {
		const x = 2 + chance(drop, 1) * 5.4;
		const y = 2.4 + chance(drop, 2) * 4.6;
		const at = z - 0.6 - ((time * 13 + chance(drop, 3) * 12) % 12);
		if (at > topAt(land, x, y))
			boxes.put([x, y, at], [0.05, 0.05, 0.55 * storm], [0.55, 0.68, 0.84], 0.5);
	}
	if (time % thunderEvery > 0.2 || storm < 0.7) return;
	const strike = Math.floor(time / thunderEvery);
	const x = 3 + chance(strike, 1) * 3.4;
	const y = 3.4 + chance(strike, 2) * 3;
	const ground = topAt(land, x, y);
	for (let up = 0; ground + up < z - 0.3; up += 0.6) {
		const aside = (chance(strike, up) - 0.5) * 1.1 * clamp(mix(0, 0.5, up));
		boxes.put([x + aside, y, ground + up + 0.3], [0.17, 0.17, 0.72], [1, 0.97, 0.78], 1);
	}
}
