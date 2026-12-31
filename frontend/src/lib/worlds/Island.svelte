<script lang="ts" module>
	import { MediaQuery } from 'svelte/reactivity';
	import type { Server } from '#lib/api/client.ts';
	import type { Mood } from './island/island.ts';

	const wantsStillness = new MediaQuery('(prefers-reduced-motion: reduce)');
	/** Once it has been loaded, islands are there at once. */
	let studio: typeof import('./island/island.ts') | undefined;

	/** What the island of a server shows. */
	export function moodOf({ status, health }: Server): Mood {
		switch (status.state) {
			case 'ONLINE':
				return status.paused ? 'PAUSED' : health?.trouble ? 'STRUGGLING' : 'AWAKE';
			case 'PREPARING':
			case 'STARTING':
			case 'GOING_BACK':
				return 'RISING';
			default:
				return 'ASLEEP';
		}
	}
</script>

<script lang="ts">
	import { untrack } from 'svelte';
	import World from './World.svelte';
	import { worlds } from './worlds.ts';

	let {
		picture,
		width,
		mood,
		names = [],
		madeUp = false,
		glow = $bindable()
	}: {
		picture: Server['picture'];
		width: number;
		mood: Mood;
		/** Who is playing. Each of them walks around on the island in their skin. */
		names?: string[];
		/** Whether these are no real names, so that nobody looks for their skins. */
		madeUp?: boolean;
		/** The color for the background around it. */
		glow?: string;
	} = $props();

	let canvas = $state<HTMLCanvasElement>();
	let island = $state.raw<ReturnType<typeof import('./island/island.ts').add>>();
	let isDrawn = $state(false);
	let isLost = $state(false);
	const isStill = $derived(isLost || wantsStillness.current);

	$effect(() => {
		if (!canvas) return;
		const place = canvas;
		const settings = {
			picture,
			madeUp,
			...untrack(() => ({ mood, names })),
			onGlow: (color: string) => (glow = color),
			onDrawn: () => (isDrawn = true),
			onLost: () => (isLost = true)
		};
		let isGone = false;
		const begin = () => {
			if (isGone || !studio) return;
			try {
				island = studio.add(place, settings);
			} catch {
				isLost = true;
			}
		};
		if (studio) {
			begin();
		} else {
			import('./island/island.ts').then(
				(loaded) => {
					studio = loaded;
					begin();
				},
				() => (isLost = true)
			);
		}
		return () => {
			isGone = true;
			island?.remove();
			island = undefined;
			isDrawn = false;
			glow = undefined;
		};
	});

	$effect(() => island?.change(mood, names));
</script>

<!-- It takes the place of the still picture, and has the sky, the clouds and the waterfall around that. -->
<div
	style:--width="{width}px"
	style:--ratio={worlds[picture].ratio}
	class={{ drawn: isDrawn && !isStill }}
>
	<World {picture} {width} />
	{#if !isStill}<canvas bind:this={canvas} aria-hidden="true"></canvas>{/if}
</div>

<style>
	div {
		position: relative;
		flex: none;
		width: var(--width);
		max-width: 100%;
		aspect-ratio: var(--ratio);
	}

	.drawn > :global(img) {
		visibility: hidden;
	}

	/* An island is 254 units wide, and the canvas shows 364 by 410 of them. */
	canvas {
		position: absolute;
		top: 50%;
		left: 50%;
		width: calc(100% * 364 / 254);
		max-width: none;
		aspect-ratio: 364 / 410;
		transform: translate(-50%, -50%);
		pointer-events: none;
	}
</style>
