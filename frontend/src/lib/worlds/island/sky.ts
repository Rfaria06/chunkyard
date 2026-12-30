import type { Boxes } from './batch.ts';
import type { Landscape } from './landscape.ts';
import { blend, chance, clamp, colorOf, mix, smooth, times, type Triple } from './numbers.ts';
import { view } from './renderer.ts';

/** A day and a night take as long as in Minecraft, in seconds. The sun is up for a bit more than half of it. */
const day = 1200;
const sunshine = 0.6;

/** Where the sun is now, for every island the same: 0 is sunrise, 0.25 noon, 0.5 sunset and 0.75 midnight. */
export function hourNow() {
	const share = ((Date.now() / 1000) % day) / day;
	return share < sunshine
		? (share / sunshine) * 0.5
		: 0.5 + ((share - sunshine) / (1 - sunshine)) * 0.5;
}

/** How high the sun is, from -1 to 1. */
const heightAt = (hour: number) => Math.sin(hour * Math.PI * 2);

/** How dark it is, from 0 to 1. */
export const nightAt = (hour: number) => 1 - smooth(-0.05, 0.3, heightAt(hour));

const noon: Triple = [1, 0.95, 0.84];
const dusk: Triple = [1.25, 0.62, 0.3];
const moonlight: Triple = [0.2, 0.27, 0.5];
const redMoonlight: Triple = [0.95, 0.2, 0.14];

/** What the sun or the moon does to the blocks. In a storm, there is less of the sun, and the moon is red. */
export function lightAt(hour: number, storm: number) {
	const height = heightAt(hour);
	const above = Math.abs(height);
	// It comes up on the left, goes down on the right, and always shines a bit on the sides that can be seen.
	const side = -Math.cos(hour * Math.PI * 2) * Math.sign(height || 1) * Math.SQRT1_2;
	const way: Triple = [side + above * 0.3 + 0.22, -side + above * 0.42 + 0.3, above * 0.95 + 0.1];
	const sunlight =
		height >= 0
			? times(
					blend(dusk, noon, smooth(0.05, 0.6, height)),
					smooth(0, 0.22, height) * 0.78 * (1 - storm * 0.75)
				)
			: times(blend(moonlight, redMoonlight, storm), smooth(0, 0.25, -height) * 0.95);
	const night = blend([0.17, 0.2, 0.34], [0.3, 0.11, 0.12], storm);
	const bright = blend([0.52, 0.42, 0.46], [0.5, 0.54, 0.6], smooth(0.1, 0.5, height));
	return {
		sun: times(way, 1 / Math.hypot(...way)),
		sunlight,
		skylight: blend(night, times(bright, 1 - storm * 0.12), smooth(-0.12, 0.35, height))
	};
}

/** The glow behind an island: its own by day, and more of the sky's the later it gets. */
export function glowAt(hour: number, own: Triple, storm: number) {
	const height = heightAt(hour);
	const night = blend(colorOf('#18203f'), colorOf('#40161a'), storm);
	const light = blend(own, colorOf('#2a2f3b'), storm * 0.8);
	const edge = 1 - Math.abs(clamp(height * 2.6, -1, 1));
	const sky = blend(blend(night, own, 0.25), light, smooth(-0.12, 0.35, height));
	return blend(sky, colorOf('#6e371d'), clamp(edge * 1.5) * 0.7 * (1 - storm * 0.6));
}

/** Puts the sun, the moon and the stars behind the island. */
export function hangSky(
	boxes: Boxes,
	{ middle }: Landscape,
	hour: number,
	storm: number,
	time: number,
	lift: number
) {
	/** `across` and `down` are where it is in the picture, and `far` is how far behind the island. */
	const hang = (across: number, down: number, far: number, size: number, color: Triple) => {
		const sum = (down + 72 - far * 15) / 23;
		const difference = across / 14;
		const at: Triple = [(sum + difference) / 2, (sum - difference) / 2, -far - sum - lift];
		boxes.cube(at, size, color, 1);
	};
	const height = heightAt(hour);
	const stars = 1 - smooth(-0.12, 0.2, height);
	for (let star = 0; star < 34; star++) {
		const twinkle = 0.6 + 0.4 * Math.sin(time * 1.5 + star * 2);
		const across = (chance(star, 1) - 0.5) * view.width * 0.94;
		const down = middle + (chance(star, 2) * 0.86 - 0.48) * view.height;
		const size = stars * (0.13 * twinkle + 0.05 * chance(star, 3));
		hang(across, down, 40, size, [0.86, 0.9, 1]);
	}
	const turn = hour * Math.PI * 2;
	const across = -Math.cos(turn) * 126;
	const down = Math.sin(turn) * 164;
	const sun = 2.1 * smooth(-0.2, 0, height) * (1 - storm);
	hang(
		across,
		middle + 14 - down,
		30,
		sun,
		blend([1, 0.5, 0.22], [1, 0.88, 0.45], smooth(0, 0.5, height))
	);
	const moon = smooth(-0.05, 0.2, -height);
	const size = mix(1.7, 2.3, storm);
	hang(
		-across,
		middle + 14 + down,
		30,
		moon * size,
		blend([0.86, 0.9, 0.98], [0.92, 0.22, 0.17], storm)
	);
	hang(
		-across - 5,
		middle + 5 + down,
		27,
		moon * 0.42,
		blend([0.7, 0.75, 0.86], [0.7, 0.12, 0.1], storm)
	);
}
