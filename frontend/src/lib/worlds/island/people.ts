import type { Figures } from './batch.ts';
import { waysFrom, type Landscape } from './landscape.ts';
import { chance, clamp, mix, smooth, type Triple } from './numbers.ts';
import { size as columns } from './plans.ts';
import type { Skins } from './skins.ts';

/** More would step on each other's feet. */
const most = 10;
/** How large a pixel of a skin is. People are 32 of them high. */
const pixel = 0.062;

type Person = {
	name: string;
	/** Goes to 1 when they come, and back to 0 when they leave. */
	size: number;
	isLeaving: boolean;
	from: number;
	to: number;
	/** How much of the way they have gone. */
	gone: number;
	/** How many seconds they still look around. */
	rest: number;
	turn: number;
};

/** The little figures that walk around for everybody who is playing. */
export class People {
	private people: Person[] = [];

	constructor(
		private readonly land: Landscape,
		private readonly skins: Skins,
		private readonly madeUp: boolean,
		private readonly onSkin: () => void
	) {}

	set(names: string[]) {
		const here = names.slice(0, most);
		for (const person of this.people) person.isLeaving = !here.includes(person.name);
		for (const name of here) {
			if (this.people.some((person) => person.name === name)) continue;
			const { paths } = this.land;
			const free = paths.filter((column) => !this.isTaken(column));
			const at = free[Math.floor(Math.random() * free.length)] ?? paths[0]!;
			const turn = Math.random() * Math.PI * 2;
			const rest = Math.random() * 2;
			this.people.push({ name, size: 0, isLeaving: false, from: at, to: at, gone: 1, rest, turn });
		}
	}

	/** Whether nobody is just coming or leaving. */
	get isSettled() {
		return this.people.every(({ size, isLeaving }) => !isLeaving && size === 1);
	}

	/** Lets everybody be there already. */
	settle() {
		this.people = this.people.filter(({ isLeaving }) => !isLeaving);
		for (const person of this.people) person.size = 1;
	}

	move(passed: number, inTheirTime: number) {
		for (const person of this.people) {
			person.size = clamp(person.size + (person.isLeaving ? -passed : passed) * 2.5);
			this.walk(person, inTheirTime);
		}
		this.people = this.people.filter(({ size, isLeaving }) => size > 0 || !isLeaving);
	}

	private isTaken(column: number, by?: Person) {
		return this.people.some(
			(person) => person !== by && (person.from === column || person.to === column)
		);
	}

	private walk(person: Person, passed: number) {
		if (person.rest > 0) {
			person.rest -= passed;
			return;
		}
		person.gone += passed * 2.1;
		if (person.gone >= 1) {
			const before = person.from;
			person.from = person.to;
			const ways = waysFrom(this.land, person.to).filter((column) => !this.isTaken(column, person));
			const onwards = ways.filter((column) => column !== before);
			const choice = onwards.length ? onwards : ways;
			if (!choice.length || Math.random() < 0.22) {
				person.gone = 1;
				person.rest = 0.4 + Math.random() * 1.8;
				return;
			}
			person.gone = 0;
			person.to = choice[Math.floor(Math.random() * choice.length)]!;
		}
		const goal = Math.atan2(
			Math.floor(person.to / columns) - Math.floor(person.from / columns),
			(person.to % columns) - (person.from % columns)
		);
		const missing = Math.atan2(Math.sin(goal - person.turn), Math.cos(goal - person.turn));
		person.turn += missing * Math.min(1, passed * 12);
	}

	draw(figures: Figures, time: number) {
		this.people.forEach((person, index) => {
			const isWalking = person.from !== person.to && person.rest <= 0;
			const gone = isWalking ? clamp(person.gone) : 1;
			const from = this.land.tops[person.from]!;
			const to = this.land.tops[person.to]!;
			const climb = to.z - from.z;
			// Up at the beginning of a step, and down at its end.
			const height = climb > 0 ? smooth(0, 0.55, gone) : climb < 0 ? smooth(0.45, 1, gone) : gone;
			const hop = climb ? Math.sin(gone * Math.PI) * 0.3 : 0;
			const at: Triple = [
				mix(from.x, to.x, gone) + 0.5,
				mix(from.y, to.y, gone) + 0.5,
				mix(from.z, to.z, height) + 1 + hop
			];
			const swing = isWalking ? Math.sin((gone + (person.to % 2)) * Math.PI) * 0.75 : 0;
			const look = isWalking ? 0 : Math.sin(time * 1.4 + chance(index) * 6) * 0.5;
			this.drawOne(figures, person, at, swing, look);
		});
	}

	private drawOne(
		figures: Figures,
		{ name, size, turn }: Person,
		at: Triple,
		swing: number,
		look: number
	) {
		const { place, slim } = this.skins.of(name, this.madeUp, this.onSkin);
		const scale = pixel * size;
		const arm = slim ? 3 : 4;
		/** `side` and `up` are where it is joined to the rest, and `hang` is where its middle is from there. */
		const part = (
			[side, up, hang]: Triple,
			[deep, wide, high]: Triple,
			[inner, outer]: [[number, number], [number, number]],
			swinging = 0,
			looking = 0,
			larger = 1
		) => {
			const joint: Triple = [
				at[0] - Math.sin(turn) * side * scale,
				at[1] + Math.cos(turn) * side * scale,
				at[2] + up * scale
			];
			for (const [corner, inflated] of [
				[inner, 0],
				[outer, 0.6]
			] as const) {
				const size = [deep, wide, high, swinging];
				const skin = [...corner, place, inflated];
				figures.add(...joint, turn + looking, ...size, ...skin, scale * larger, hang);
			}
		};
		// The right side first, as in the pictures.
		part(
			[2, 12, -6],
			[4, 4, 12],
			[
				[0, 16],
				[0, 32]
			],
			swing
		);
		part(
			[-2, 12, -6],
			[4, 4, 12],
			[
				[16, 48],
				[0, 48]
			],
			-swing
		);
		part(
			[0, 12, 6],
			[4, 8, 12],
			[
				[16, 16],
				[16, 32]
			]
		);
		part(
			[4 + arm / 2, 22, -4],
			[4, arm, 12],
			[
				[40, 16],
				[40, 32]
			],
			-swing
		);
		part(
			[-4 - arm / 2, 22, -4],
			[4, arm, 12],
			[
				[32, 48],
				[48, 48]
			],
			swing
		);
		// The head is a bit too large, because that is how friends recognise each other.
		part(
			[0, 24, 4],
			[8, 8, 8],
			[
				[0, 0],
				[32, 0]
			],
			0,
			look,
			1.2
		);
	}
}
