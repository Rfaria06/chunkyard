<script lang="ts">
	import type { Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import Icon from '#lib/ui/Icon.svelte';

	let { server }: { server: Server } = $props();

	const names = $derived([
		t.server.steps.minecraft(server.version),
		t.server.steps.java(server.java),
		t.server.steps.start
	]);
	const download = $derived(server.status.download);
	const current = $derived(
		server.status.state === 'STARTING' ? 2 : download?.what === 'JAVA' ? 1 : 0
	);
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
			{#if index === current && download}
				<progress max="100" value={download.percent} aria-label={name}></progress>
				<span class="mono">{t.server.steps.percent(download.percent)}</span>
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
