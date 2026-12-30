<script lang="ts">
	import { api, type Activity } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Card from '#lib/ui/Card.svelte';
	import Entry from './Entry.svelte';

	let { server }: { server: string } = $props();

	const few = 6;

	let entries = $state.raw<Activity[]>();

	async function load(id: string) {
		const query = { server: id };
		const answer = await api.GET('/api/v1/activity', { params: { query } }).catch(() => undefined);
		if (id === server) entries = answer?.data ?? entries;
	}

	$effect(() => {
		load(server);
	});

	$effect(() => {
		if (live.happened?.server === server) load(server);
	});
</script>

<Card title={t.server.whatHappened}>
	{#if entries?.length}
		<ul>
			{#each entries.slice(0, few) as entry (entry.id)}<Entry activity={entry} short />{/each}
		</ul>
		<Button quiet href="/activity">{t.server.allActivity}</Button>
	{:else if entries}
		<p class="muted">{t.server.nothingYet}</p>
	{/if}
</Card>

<style>
	ul {
		margin: 12px 0 6px;
		padding: 0;
		list-style: none;
	}

	p {
		margin-top: 8px;
		font-size: 13px;
	}
</style>
