import { worlds } from '../worlds.ts';
import { landscapeOf, type Landscape } from './landscape.ts';
import { blend, colorOf, cssOf, mix, smooth } from './numbers.ts';
import { People } from './people.ts';
import type { Picture } from './plans.ts';
import { Renderer, view } from './renderer.ts';
import { decorate, flashAt, thunder } from './scenery.ts';
import { glowAt, hangSky, hourNow, lightAt, nightAt } from './sky.ts';

/** How a server is doing, as far as an island can show it. */
export type Mood = 'AWAKE' | 'PAUSED' | 'STRUGGLING' | 'RISING' | 'ASLEEP';

type Feel = {
	/** How fast time goes by. */
	pace: number;
	/** How colourful and how bright it is, and how much of it is amber. */
	color: number;
	bright: number;
	amber: number;
	/** What decorate() is told. */
	water: number;
	life: number;
	storm: number;
	/** How many blocks higher it floats than usual. */
	lift: number;
};

const awake: Feel = {
	pace: 1,
	color: 1,
	bright: 1,
	amber: 0,
	water: 1,
	life: 1,
	storm: 0,
	lift: 0
};

/** `since` is how many seconds it feels like that. */
function feelOf(mood: Mood, since: number): Feel {
	switch (mood) {
		case 'AWAKE':
			return awake;
		case 'PAUSED':
			return { ...awake, pace: 0, color: 0.9, bright: 1.04, amber: 0.14, lift: -0.2 };
		case 'STRUGGLING':
			return { ...awake, color: 0.8, bright: 1, storm: 1, lift: -0.2 };
		case 'ASLEEP':
			return { ...awake, pace: 0, color: 0.3, water: 0, life: 0, lift: -0.8 };
		case 'RISING': {
			// Nobody knows how long a start takes. So it comes closer more and more slowly, and only arrives with the server.
			const share = 1 - Math.exp(-since / 12);
			return {
				...awake,
				color: mix(0.45, 1, share),
				bright: mix(0.8, 1, share),
				water: smooth(0.5, 1.1, share),
				life: smooth(0.6, 1.2, share),
				lift: -3.2 * (1 - share) ** 1.5 - 0.4
			};
		}
	}
}

function hourOf(mood: Mood, since: number) {
	switch (mood) {
		case 'PAUSED':
			return 0.46;
		case 'ASLEEP':
			return 0.72;
		case 'RISING':
			return (0.985 + 0.075 * (1 - Math.exp(-since / 12))) % 1;
		default:
			return hourNow();
	}
}

const amberGlow = colorOf('#4a3512');

type Settings = {
	picture: Picture;
	mood: Mood;
	/** Who walks around on it. */
	names: string[];
	/** Whether these are no real names, so that nobody looks for their skins. */
	madeUp: boolean;
	onGlow: (color: string) => void;
	/** The first picture is there. */
	onDrawn: () => void;
	/** It cannot be drawn anymore. */
	onLost: () => void;
};

/** One island in a canvas. All of them share one renderer, and only move while they can be seen. */
export class Island {
	private readonly land: Landscape;
	private readonly people: People;
	private readonly paper: CanvasRenderingContext2D;
	private mood: Mood;
	private feel: Feel;
	/** Goes by for the island, so it stops when a server is paused. Two of the same world should not look the same. */
	private time = 10 + Math.random() * 60;
	/** Goes by for whoever looks at it. */
	private clock = 0;
	private moodSince = 0;
	private hour: number;
	private glow = '';
	private isDrawn = false;
	/** Something has changed, although nothing moves. */
	isStale = true;
	isVisible = false;

	constructor(
		readonly canvas: HTMLCanvasElement,
		private readonly renderer: Renderer,
		readonly settings: Settings
	) {
		const { picture, mood, names, madeUp } = settings;
		this.land = landscapeOf(picture);
		this.paper = canvas.getContext('2d')!;
		this.mood = mood;
		this.feel = { ...feelOf(mood, 0) };
		this.hour = hourOf(mood, 0);
		this.people = new People(this.land, renderer.skins, madeUp, () => (this.isStale = true));
		this.people.set(names);
		this.people.settle();
	}

	change(mood: Mood, names: string[]) {
		if (mood !== this.mood) {
			this.mood = mood;
			this.moodSince = this.clock;
		}
		this.people.set(names);
		this.isStale = true;
	}

	/** Goes on by some seconds, and draws what has changed. */
	advance(passed: number) {
		const since = this.clock - this.moodSince;
		const goal = feelOf(this.mood, since);
		const share = 1 - Math.exp(-passed * 3);
		let isMoving = goal.pace > 0 || !this.people.isSettled;
		for (const key of Object.keys(goal) as (keyof Feel)[]) {
			this.feel[key] = mix(this.feel[key], goal[key], share);
			if (Math.abs(this.feel[key] - goal[key]) > 0.002) isMoving = true;
			else this.feel[key] = goal[key];
		}
		// The sun never goes back. If it has to be somewhere else, a day goes by quickly.
		const ahead = (hourOf(this.mood, since) - this.hour + 1) % 1;
		if (ahead < 0.98) {
			this.hour = (this.hour + (ahead < 0.0005 ? ahead : ahead * share)) % 1;
			if (ahead > 0.0005) isMoving = true;
		}
		this.clock += passed;
		this.time += passed * this.feel.pace;
		this.people.move(passed, passed * this.feel.pace);
		if (isMoving || this.isStale) this.draw();
		this.isStale = false;
	}

	private draw() {
		const { canvas, renderer, land, feel, hour, time, clock, settings } = this;
		const width = Math.round(canvas.clientWidth * Math.min(window.devicePixelRatio, 2));
		if (!width) return;
		const height = Math.round((width / view.width) * view.height);
		if (canvas.width !== width || canvas.height !== height) {
			canvas.width = width;
			canvas.height = height;
		}
		const lift = feel.lift + Math.sin(time * 0.9) * 0.22;
		hangSky(renderer.boxes, land, hour, feel.storm, time, lift);
		decorate(renderer.boxes, land, time, feel);
		thunder(renderer.boxes, land, clock, feel.storm);
		this.people.draw(renderer.figures, time);
		const night = nightAt(hour);
		const flicker = 0.9 + 0.1 * Math.sin(time * 7) * Math.sin(time * 3.1);
		renderer.draw(
			this.paper,
			land,
			{
				...lightAt(hour, feel.storm),
				grade: [feel.color, feel.bright, feel.amber],
				glow: feel.life * mix(0.6, 1, Math.max(night, feel.storm)),
				lamp: feel.life * mix(0.15, 1.25, Math.max(night, feel.storm * 0.5)) * flicker,
				lampColor: settings.picture === 'CRYSTAL' ? [0.45, 1, 0.9] : [1, 0.66, 0.3],
				flash: flashAt(clock, feel.storm)
			},
			time,
			lift
		);
		this.shine();
		if (!this.isDrawn) {
			this.isDrawn = true;
			settings.onDrawn();
		}
	}

	private shine() {
		const { feel, hour, settings } = this;
		const sky = glowAt(hour, colorOf(worlds[settings.picture].glow), feel.storm);
		const gray = (sky[0] + sky[1] + sky[2]) / 3;
		const glow = cssOf(
			blend(blend([gray, gray, gray], sky, feel.color), amberGlow, feel.amber * 2)
		);
		if (glow === this.glow) return;
		this.glow = glow;
		settings.onGlow(glow);
	}
}

const islands = new Set<Island>();
let renderer: Renderer | undefined;
let frame = 0;
let last = 0;

const watcher = new IntersectionObserver((entries) => {
	for (const { target, isIntersecting } of entries) {
		for (const island of islands) {
			if (island.canvas !== target) continue;
			island.isVisible = isIntersecting;
			island.isStale = true;
		}
	}
});
const sizes = new ResizeObserver(() => {
	for (const island of islands) island.isStale = true;
});

function goOn(now: number) {
	frame = requestAnimationFrame(goOn);
	// Some screens show 120 pictures a second, which costs twice the power and looks no better here.
	if (now - last < 12) return;
	// After a while in the background, nothing jumps ahead.
	const passed = Math.min(0.05, (now - last) / 1000);
	last = now;
	for (const island of islands) if (island.isVisible) island.advance(passed);
}

function giveUp() {
	cancelAnimationFrame(frame);
	renderer = undefined;
	for (const { settings } of [...islands]) settings.onLost();
}

/** Starts to draw an island, which `remove` ends. Fails if the browser cannot draw in 3D. */
export function add(canvas: HTMLCanvasElement, settings: Settings) {
	renderer ??= new Renderer(giveUp);
	const island = new Island(canvas, renderer, settings);
	if (!islands.size) frame = requestAnimationFrame(goOn);
	islands.add(island);
	watcher.observe(canvas);
	sizes.observe(canvas);
	// Not only with the next frame, or else it flickers when somebody goes to another page.
	island.advance(0);
	return {
		change: (mood: Mood, names: string[]) => island.change(mood, names),
		remove() {
			islands.delete(island);
			watcher.unobserve(canvas);
			sizes.unobserve(canvas);
			if (!islands.size) cancelAnimationFrame(frame);
		}
	};
}
