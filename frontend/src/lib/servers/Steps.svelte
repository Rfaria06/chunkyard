<script lang="ts">
	import type { Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Icon from '#lib/ui/Icon.svelte';

	let { server }: { server: Server } = $props();

	/** What only runs after an installer has put it together. */
	const isInstalled = $derived(server.kind === 'NEOFORGE' || server.kind === 'FORGE');
	const install = $derived(
		isInstalled ? [t.server.steps.install(t.mods.software[server.kind])] : []
	);

	const goingBack = $derived(server.status.state === 'GOING_BACK');
	const step = $derived(server.status.step);
	/** Whether this start is about a change, which is still true when nothing but the start is left. */
	let changing = $state(false);
	/** The other version of Minecraft that it is about, if the server gets one. */
	let version = $state<string>();
	/** Whether the server gets a modpack or another version of it, and whether it is backed up for that. */
	let packing = $state<'NEW' | 'UPDATE'>();
	/** Somebody has brought it from somewhere else, and this is its first start. */
	let importing = $state(false);
	/** It goes on without a mod, and only has to start. */
	let leavingOut = $state(false);
	$effect(() => {
		if (!step) return;
		importing =
			step.what === 'UNPACK' || (importing && ['MINECRAFT', 'JAVA', 'INSTALL'].includes(step.what));
		if (step.what === 'MODPACK') {
			packing = 'NEW';
		} else if (step.what === 'BACK_UP' && packing) {
			packing = 'UPDATE';
		} else if (step.what === 'TAKE_BACK' || step.what === 'LEAVE_OUT') {
			packing = undefined;
		}
		leavingOut = step.what === 'LEAVE_OUT' || (leavingOut && step.what === 'MINECRAFT');
	});
	$effect(() => {
		if (step?.what === 'BACK_UP' || step?.what === 'CHANGE') {
			changing = true;
			version = step.version;
		} else if (step && !(version && ['MINECRAFT', 'JAVA', 'INSTALL'].includes(step.what))) {
			changing = false;
			version = undefined;
		}
	});
	const names = $derived.by(() => {
		if (goingBack) return [t.server.steps.saveCurrent, t.server.steps.goBack, t.server.steps.start];
		if (step?.what === 'TAKE_BACK') return [t.server.steps.takeBack, t.server.steps.start];
		if (leavingOut) return [t.server.steps.leaveOut, t.server.steps.start];
		if (packing) {
			return [
				t.server.steps.modpack,
				...(packing === 'UPDATE' ? [t.server.steps.backUp] : []),
				t.server.steps.modpackMods,
				t.server.steps.javaForIt,
				...install,
				t.server.steps.start
			];
		}
		if (version) {
			return [
				t.server.steps.backUp,
				t.server.steps.moveTo(version),
				t.server.steps.javaForIt,
				...install,
				t.server.steps.start
			];
		}
		if (changing) return [t.server.steps.backUp, t.server.steps.change, t.server.steps.start];
		return [
			...(importing ? [t.server.steps.unpack] : []),
			t.server.steps.minecraft(server.version),
			t.server.steps.java(server.java),
			...install,
			t.server.steps.start
		];
	});
	/** The first half of this job saves the current world, and the second replaces it. */
	const restored = $derived(
		live.jobs.find((job) => job.kind === 'GO_BACK' && job.server === server.id)?.percent ?? 0
	);
	const percent = $derived(goingBack ? (restored * 2) % 100 : step?.percent);
	const current = $derived.by(() => {
		if (goingBack) return restored < 50 ? 0 : 1;
		if (server.status.state === 'STARTING') return names.length - 1;
		if (step?.what === 'INSTALL') return names.length - 2;
		if (packing) {
			const mods = packing === 'UPDATE' ? 2 : 1;
			if (step?.what === 'JAVA' || step?.what === 'MINECRAFT') return mods + 1;
			return step?.what === 'CHANGE' ? mods : step?.what === 'BACK_UP' ? 1 : 0;
		}
		if (importing) return step?.what === 'UNPACK' ? 0 : step?.what === 'JAVA' ? 2 : 1;
		if (version && (step?.what === 'MINECRAFT' || step?.what === 'JAVA')) return 2;
		return step?.what === 'JAVA' || step?.what === 'CHANGE' ? 1 : 0;
	});
</script>

<ol aria-label={t.server.steps.label}>
	{#each names as name, index (index)}
		<li class={{ waiting: index > current }} aria-current={index === current ? 'step' : undefined}>
			<span class="mark">
				{#if index < current}
					<Icon name="done" size={16} />
				{:else}
					<i class={{ busy: index === current }}></i>
				{/if}
			</span>
			{name}
			{#if index === current && percent !== undefined}
				<progress max="100" value={percent} aria-label={name}></progress>
				<span class="mono">{t.server.steps.percent(percent)}</span>
			{/if}
		</li>
	{/each}
</ol>

<style>
	ol {
		display: flex;
		flex-direction: column;
		gap: 10px;
		margin: 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 4px 12px;
		min-height: 20px;
	}

	.waiting {
		color: var(--text-dim);
	}

	.mark {
		display: grid;
		place-items: center;
		width: 16px;
		color: var(--good);
	}

	i {
		width: 14px;
		height: 14px;
		border: 2px solid #3a3a3a;
		border-radius: 50%;
	}

	.busy {
		border-top-color: var(--text);
		animation: turn 1s linear infinite;
	}

	@keyframes turn {
		to {
			rotate: 1turn;
		}
	}

	@media (prefers-reduced-motion: reduce) {
		.busy {
			border-color: var(--text);
			animation: none;
		}
	}

	progress {
		width: 140px;
		height: 4px;
		border: 0;
		border-radius: 2px;
		background: #333;
		appearance: none;
	}

	progress::-webkit-progress-bar {
		border-radius: 2px;
		background: #333;
	}

	progress::-webkit-progress-value {
		border-radius: 2px;
		background: var(--text);
	}

	progress::-moz-progress-bar {
		border-radius: 2px;
		background: var(--text);
	}
</style>
