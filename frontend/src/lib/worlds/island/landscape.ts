import { chance, colorOf, times, type Triple } from './numbers.ts';
import { plans, size, type Kind, type Picture } from './plans.ts';

export type Block = { x: number; y: number; z: number; color: Triple; kind: Kind };

/** Everything about an island that never changes. */
export type Landscape = {
	picture: Picture;
	/** Where the ground ends and the loose rocks begin. */
	bottom: number;
	/** What the island stands on. */
	stone: Triple;
	water: Block[];
	/** The highest block of each of the 81 columns. */
	tops: Block[];
	/** The columns somebody can walk on. */
	paths: number[];
	/** Where light comes from in the dark. */
	lamps: Triple[];
	/** The upper ends of crystals. */
	crystals: Block[];
	/** Where the chimney is. */
	chimney?: Triple;
	/** Where the picture has its middle, from top to bottom. */
	middle: number;
	/** Triangles, with `vertexSize` numbers for each corner. */
	mesh: Float32Array;
	/** What keeps light out, in a box of `solidSize`. */
	solid: Uint8Array;
};

export const vertexParts = [3, 3, 3, 3];
export const vertexSize = vertexParts.reduce((sum, part) => sum + part);
export const solidSize: Triple = [16, 16, 32];

const kinds: Kind[] = ['PLAIN', 'WATER', 'LEAF', 'WINDOW', 'CRYSTAL'];
/** The three sides that can be seen, each with the directions its corners go. */
const sides: { out: Triple; across: Triple; up: Triple }[] = [
	{ out: [1, 0, 0], across: [0, 1, 0], up: [0, 0, 1] },
	{ out: [0, 1, 0], across: [1, 0, 0], up: [0, 0, 1] },
	{ out: [0, 0, 1], across: [1, 0, 0], up: [0, 1, 0] }
];

/** Nobody built lamps in the desert, so there are torches in these columns. */
const torches = [
	[7, 7],
	[2, 5]
] as const;

export const columnOf = (x: number, y: number) => x + y * size;

export const topAt = ({ tops }: Landscape, x: number, y: number) => {
	const inside = (at: number) => Math.min(size - 1, Math.max(0, Math.floor(at)));
	return tops[columnOf(inside(x), inside(y))]!.z + 1;
};

const neighbours = (column: number) => {
	const x = column % size;
	const y = Math.floor(column / size);
	return [
		[x + 1, y],
		[x - 1, y],
		[x, y + 1],
		[x, y - 1]
	]
		.filter(([a, b]) => a! >= 0 && b! >= 0 && a! < size && b! < size)
		.map(([a, b]) => columnOf(a!, b!));
};

/** Where somebody can go from a column. One block up or down is fine. */
export const waysFrom = ({ tops, paths }: Pick<Landscape, 'tops' | 'paths'>, column: number) =>
	neighbours(column).filter(
		(next) => paths.includes(next) && Math.abs(tops[next]!.z - tops[column]!.z) <= 1
	);

const known = new Map<Picture, Landscape>();

export function landscapeOf(picture: Picture): Landscape {
	const before = known.get(picture);
	if (before) return before;
	const plan = plans[picture];
	const blocks: Block[] = [];
	const places = new Map<string, Block>();
	const put = (block: Block) => {
		blocks.push(block);
		places.set(`${block.x},${block.y},${block.z}`, block);
	};
	plan.layers.forEach((layer, height) =>
		[...layer].forEach((letter, column) => {
			const block = plan.blocks[letter];
			if (!block) return;
			const [color, kind] = block;
			const [x, y] = [column % size, Math.floor(column / size)];
			put({ x, y, z: plan.bottom + height, color: colorOf(color), kind });
		})
	);

	// The still pictures end in a flat slab. What floats has rock hanging from it.
	const stone = colorOf(plan.blocks.a![0]);
	for (let x = 0; x < size; x++) {
		for (let y = 0; y < size; y++) {
			const depth = Math.round(4.9 - Math.hypot(x - 4, y - 4) * 1.02 + chance(x, y, 3) * 1.7);
			for (let down = 1; down <= depth; down++) {
				const color = times(stone, 1 - down * 0.05 - chance(x, y, down) * 0.07);
				put({ x, y, z: plan.bottom - down, color, kind: 'PLAIN' });
			}
		}
	}

	const at = (x: number, y: number, z: number) => places.get(`${x},${y},${z}`);
	const isSolid = (x: number, y: number, z: number) => (at(x, y, z)?.kind ?? 'WATER') !== 'WATER';

	const mesh: number[] = [];
	for (const block of blocks) {
		for (const { out, across, up } of sides) {
			const next = at(block.x + out[0], block.y + out[1], block.z + out[2]);
			if (next && (next.kind !== 'WATER' || block.kind === 'WATER')) continue;
			/** A corner of this side, and how open it is. Corners in a nook are darker. */
			const corner = (a: number, b: number) => {
				const beside = (alongA: number, alongB: number) =>
					isSolid(
						block.x + out[0] + across[0] * alongA + up[0] * alongB,
						block.y + out[1] + across[1] * alongA + up[1] * alongB,
						block.z + out[2] + across[2] * alongA + up[2] * alongB
					);
				const [one, other] = [beside(a, 0), beside(0, b)];
				const closed = one && other ? 3 : +one + +other + +beside(a, b);
				const place = ([block.x, block.y, block.z] as const).map(
					(from, axis) => from + 0.5 + (out[axis]! + across[axis]! * a + up[axis]! * b) / 2
				);
				return { place, open: 1 - closed / 3 };
			};
			const corners = [corner(-1, -1), corner(1, -1), corner(1, 1), corner(-1, 1)] as const;
			// Cut along the brighter diagonal, or else the dark nooks look torn.
			const order =
				corners[0].open + corners[2].open > corners[1].open + corners[3].open
					? ([0, 1, 2, 0, 2, 3] as const)
					: ([1, 2, 3, 1, 3, 0] as const);
			for (const index of order) {
				const { place, open } = corners[index];
				const floats = +(block.kind === 'WATER' && place[2]! > block.z);
				mesh.push(...place, ...out, ...block.color, open, kinds.indexOf(block.kind), floats);
			}
		}
	}

	const solid = new Uint8Array(solidSize[0] * solidSize[1] * solidSize[2]);
	for (const { x, y, z, kind } of blocks) {
		if (kind !== 'WATER') solid[x + 3 + (y + 3) * 16 + (z + 12) * 256] = 255;
	}

	const tops: Block[] = [];
	for (const block of blocks) {
		const column = columnOf(block.x, block.y);
		if (!tops[column] || block.z > tops[column].z) tops[column] = block;
	}

	const lamps =
		picture === 'DESERT'
			? torches.map(([x, y]): Triple => [x + 0.5, y + 0.5, tops[columnOf(x, y)]!.z + 1.85])
			: blocks
					.filter(({ kind }) => kind === 'WINDOW')
					.map(({ x, y, z }): Triple =>
						isSolid(x + 1, y, z) ? [x + 0.5, y + 1.7, z + 0.5] : [x + 1.7, y + 0.5, z + 0.5]
					);

	const ground = colorOf(plan.blocks.c![0]).join();
	const isFree = (column: number) => {
		const [x, y] = [column % size, Math.floor(column / size)];
		// Snow also lies on the roof of the house, and nobody can be seen behind it.
		const isTaken =
			picture === 'DESERT'
				? torches.some((torch) => torch[0] === x && torch[1] === y)
				: x < 4 && y < 4;
		return !isTaken && tops[column]!.color.join() === ground;
	};
	const heights = blocks.flatMap(({ x, y, z }) => {
		const down = (x + y + 1 - size) * 8 - z * 15;
		return [down - 23, down + 8];
	});

	const landscape: Landscape = {
		picture,
		bottom: plan.bottom,
		stone,
		water: blocks.filter(({ kind }) => kind === 'WATER'),
		tops,
		paths: pathsOn(tops, isFree),
		lamps,
		crystals: blocks.filter(({ x, y, z, kind }) => kind === 'CRYSTAL' && !at(x, y, z + 1)),
		// The ridge of the roof is above the middle of the house, and the desert has none.
		chimney: picture === 'DESERT' ? undefined : [2.5, 1.5, tops[columnOf(2, 2)]!.z],
		middle: (Math.min(...heights) + Math.max(...heights)) / 2 - 8,
		mesh: new Float32Array(mesh),
		solid
	};
	known.set(picture, landscape);
	return landscape;
}

/** The free columns, without the corners that are too small to walk around in. */
function pathsOn(tops: Block[], isFree: (column: number) => boolean) {
	const free = tops.map((_, column) => column).filter(isFree);
	const seen = new Set<number>();
	const paths: number[] = [];
	for (const start of free) {
		if (seen.has(start)) continue;
		const part = [start];
		seen.add(start);
		for (const column of part) {
			for (const next of waysFrom({ tops, paths: free }, column)) {
				if (!seen.has(next)) {
					seen.add(next);
					part.push(next);
				}
			}
		}
		if (part.length > 3) paths.push(...part);
	}
	return paths;
}
