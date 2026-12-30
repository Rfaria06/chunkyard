<script lang="ts">
	import type { Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Progress from '#lib/ui/Progress.svelte';

	let { server }: { server: Server } = $props();

	const job = $derived(live.jobs.find((job) => job.server === server.id));
	const words = $derived(
		job?.kind === 'DELETE_SERVER' ? t.archive.deletingNow : t.archive.archivingNow
	);
</script>

<div>
	<p class="muted">
		{words}
		{#if job}<span class="mono">{t.server.steps.percent(job.percent)}</span>{/if}
	</p>
	{#if job}<Progress percent={job.percent} label={words} />{/if}
</div>

<style>
	div {
		display: flex;
		flex-direction: column;
		gap: 10px;
		width: min(100%, 260px);
	}
</style>
