import type { Triple } from './numbers.ts';

/** Collects what is drawn many times in different places, as plain numbers for the graphics card. */
export class Batch {
	readonly size: number;
	readonly numbers: Float32Array;
	count = 0;

	constructor(
		readonly parts: number[],
		readonly most: number
	) {
		this.size = parts.reduce((sum, part) => sum + part);
		this.numbers = new Float32Array(this.size * most);
	}

	/** What does not fit anymore is left out. */
	add(...numbers: number[]) {
		if (this.count < this.most) this.numbers.set(numbers, this.size * this.count++);
	}
}

export class Boxes extends Batch {
	constructor() {
		super([4, 4, 3], 900);
	}

	/** With `glow`, its color stays the same in every light. */
	put(at: Triple, [x, y, z]: Triple, color: Triple, glow = 0, turn = 0) {
		if (Math.min(x, y, z) > 0.001) this.add(...at, turn, x, y, z, glow, ...color);
	}

	cube(at: Triple, size: number, color: Triple, glow = 0, turn = 0) {
		this.put(at, [size, size, size], color, glow, turn);
	}
}

/** The parts of people. The shader explains the numbers. */
export class Figures extends Batch {
	constructor() {
		super([4, 4, 4, 2], 400);
	}
}
