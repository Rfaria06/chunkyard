<script lang="ts">
	import { untrack } from 'svelte';
	import { api, type Server, type ServerDay } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { clock, now } from '#lib/time.svelte.ts';

	let { server }: { server: Server } = $props();

	const minute = 60_000;
	const day = 24 * 60 * minute;
	/** Less than that would look like a lot has happened. */
	const least = 30 * minute;
	/** The server is looked at once a minute. If it was not, nobody knows what it did. */
	const gap = 2.5 * minute;

	let data = $state.raw<ServerDay>({ crowds: [], loads: [] });
	/** The moment that somebody points at, in milliseconds. */
	let pointed = $state<number>();

	const playing = $derived(server.status.players.length);

	// Players come and go at any time, and everything else is new once a minute.
	$effect(() => {
		void playing;
		void server.status.state;
		void Math.floor(now() / minute);
		const id = server.id;
		untrack(async () => {
			const { data: fresh } = await api.GET('/api/v1/servers/{id}/day', {
				params: { path: { id } }
			});
			if (fresh && id === server.id) {
				data = fresh;
			}
		});
	});

	const crowds = $derived(data.crowds.map(({ at, players }) => ({ at: Date.parse(at), players })));
	const loads = $derived(data.loads.map((load) => ({ ...load, at: Date.parse(load.at) })));
	const to = $derived(now());
	const from = $derived(
		Math.max(to - day, Math.min(to - least, crowds[0]?.at ?? to, loads[0]?.at ?? to))
	);
	const most = $derived(Math.max(0, ...crowds.map(({ players }) => players)));
	const mostMemory = $derived(
		Math.max(server.health?.mostMemory ?? server.memory, ...loads.map(({ memory }) => memory))
	);

	const x = (at: number) => (Math.max(0, (at - from) / (to - from)) * 1000).toFixed(1);
	const y = (share: number) => (100 - share * 100).toFixed(1);

	const playersPath = $derived.by(() => {
		const highest = Math.max(most, 1);
		let path = `M0 ${y((crowds[0] && crowds[0].at <= from ? crowds[0].players : 0) / highest)}`;
		for (const { at, players } of crowds) {
			path += `H${x(at)}V${y(players / highest)}`;
		}
		return `${path}H1000`;
	});

	function lineOf(share: (load: (typeof loads)[number]) => number) {
		let before = -Infinity;
		return loads
			.map((load) => {
				const start = load.at - before > gap ? 'M' : 'L';
				before = load.at;
				return `${start}${x(load.at)} ${y(share(load))}`;
			})
			.join('');
	}

	/** What is known about a moment. */
	const shown = $derived.by(() => {
		const at = pointed ?? to;
		const load = loads.findLast((load) => load.at <= at + minute / 2 && load.at > at - gap);
		return {
			players: crowds.findLast((crowd) => crowd.at <= at)?.players ?? 0,
			processor: load && t.server.percent(load.processor),
			memory: load && t.server.gigabytes(load.memory)
		};
	});

	const strips = $derived([
		{ name: t.server.players, value: String(shown.players), path: playersPath, color: '#62b5ff' },
		{
			name: t.server.processor,
			value: shown.processor,
			path: lineOf(({ processor }) => processor / 100),
			color: '#f0914a'
		},
		{
			name: t.server.memory,
			value: shown.memory,
			path: lineOf(({ memory }) => memory / mostMemory),
			color: '#8a8a8a'
		}
	]);

	const timeOf = (at: number) => clock(new Date(at).toISOString());
	const spoken = $derived(
		t.server.dayAt(
			pointed === undefined ? t.server.dayNow : timeOf(pointed),
			shown.players,
			shown.processor && shown.memory
				? { processor: shown.processor, memory: shown.memory }
				: undefined
		)
	);

	function point(event: PointerEvent & { currentTarget: HTMLElement }) {
		const box = event.currentTarget.getBoundingClientRect();
		const share = Math.min(1, Math.max(0, (event.clientX - box.left) / box.width));
		pointed = from + share * (to - from);
	}
</script>

<section>
	<h2>{t.server.day}</h2>
	{#if crowds.length || loads.length}
		<p class="most">{most} <span>{t.server.dayMost(most)}</span></p>
		<div class="strips">
			{#each strips as { name, value, path, color } (name)}
				<p class="mono"><i style:background={color}></i>{name}<b>{value ?? '–'}</b></p>
				<svg aria-hidden="true" viewBox="0 0 1000 100" preserveAspectRatio="none" fill="none">
					<path d="M0 100H1000" class="ground" />
					<path d={path} stroke={color} class="line" />
				</svg>
			{/each}
			{#if pointed !== undefined}
				<span class="at" style:left="{((pointed - from) / (to - from)) * 100}%"></span>
			{/if}
			<!-- Lies over all of it, so that a finger and the arrow keys can move through the day as well. -->
			<input
				type="range"
				aria-label={t.server.dayTime}
				aria-valuetext={spoken}
				min={from}
				max={to}
				step={minute}
				value={pointed ?? to}
				oninput={({ currentTarget }) => (pointed = currentTarget.valueAsNumber)}
				onpointermove={point}
				onpointerleave={() => (pointed = undefined)}
				onblur={() => (pointed = undefined)}
			/>
		</div>
		<p class="mono times">
			<span>{timeOf(from)}</span>
			<span>{pointed === undefined ? timeOf((from + to) / 2) : timeOf(pointed)}</span>
			<span>{t.server.dayNow}</span>
		</p>
	{:else}
		<p class="muted">{t.server.dayEmpty}</p>
	{/if}
</section>

<style>
	section {
		padding: 16px 20px 18px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	h2 {
		margin-bottom: 6px;
		color: #bdbdbd;
		font-size: 14px;
		font-weight: 400;
		letter-spacing: 0;
		line-height: 1.45;
	}

	.muted {
		font-size: 13px;
	}

	.most {
		font-size: 26px;
		line-height: 1.15;
		letter-spacing: -0.02em;
	}

	.most span {
		color: var(--text-dim);
	}

	.strips {
		position: relative;
		margin-top: 12px;
	}

	.strips p {
		display: flex;
		align-items: center;
		gap: 8px;
		padding: 8px 0 6px;
	}

	i {
		width: 12px;
		height: 2px;
		border-radius: 1px;
	}

	b {
		/* Stays readable where the line goes through. */
		z-index: 1;
		margin-left: auto;
		padding-left: 8px;
		background: var(--card);
		color: var(--text);
		font-weight: 400;
		font-variant-numeric: tabular-nums;
	}

	svg {
		display: block;
		width: 100%;
		height: 48px;
		overflow: visible;
	}

	path {
		vector-effect: non-scaling-stroke;
	}

	.ground {
		stroke: #2c2c2c;
		stroke-width: 1;
	}

	.line {
		stroke-width: 2;
		stroke-linecap: round;
		stroke-linejoin: round;
	}

	.at {
		position: absolute;
		top: 0;
		bottom: 0;
		width: 1px;
		background: #5a5a5a;
	}

	input {
		position: absolute;
		inset: 0;
		width: 100%;
		height: 100%;
		margin: 0;
		opacity: 0;
		cursor: crosshair;
		/* A finger can still scroll the page up and down. */
		touch-action: pan-y;
	}

	.strips:has(input:focus-visible) {
		outline: 3px solid var(--text);
		outline-offset: 6px;
		border-radius: 4px;
	}

	.times {
		display: flex;
		justify-content: space-between;
		margin-top: 10px;
	}
</style>
