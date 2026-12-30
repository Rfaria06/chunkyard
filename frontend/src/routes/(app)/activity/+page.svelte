<script lang="ts">
	import { api, ask, type Activity, type Setting } from '#lib/api/client.ts';
	import Entry from '#lib/activity/Entry.svelte';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import { serverOf } from '#lib/tasks/words.ts';
	import { dayOf } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Card from '#lib/ui/Card.svelte';
	import Page from '#lib/ui/Page.svelte';

	let { data } = $props();

	/** As many as the backend gives at once. */
	const page = 50;
	const topics = ['ALL', 'CHANGES', 'PLAYERS', 'BACKUPS'] as const;
	/** Nobody can have a name with a space in front. */
	const chunkyard = ' chunkyard';

	let who = $state('');
	let server = $state('');
	let topic = $state<(typeof topics)[number]>('ALL');

	let entries = $state.raw<Activity[]>();
	let more = $state(false);
	let problem = $state('');

	const query = $derived({
		by: who && who !== chunkyard ? who : undefined,
		unasked: who === chunkyard || undefined,
		server: server || undefined,
		topic: topic === 'ALL' ? undefined : topic
	});
	const isFiltered = $derived(Boolean(who || server || topic !== 'ALL'));

	const days = $derived(
		[...Map.groupBy(entries ?? [], ({ at }) => dayOf(at))].map(([day, entries]) => ({
			day,
			entries
		}))
	);

	/** What each thing was changed to for the last time, as only that can be taken back. */
	const newest = $derived.by(() => {
		const seen = new Set<string>();
		return new Set(
			(entries ?? []).flatMap((entry) => {
				const key = keyOf(entry);
				if (!key || seen.has(key)) return [];
				seen.add(key);
				return entry.id;
			})
		);
	});

	function keyOf({ what, server, about, target }: Activity) {
		if (what === 'SETTING_CHANGED') return `${server} ${about}`;
		return what.startsWith('HELPER_') ? `${server} ${target}` : undefined;
	}

	async function load(wanted: typeof query, before?: string) {
		problem = '';
		try {
			const found = await ask(
				api.GET('/api/v1/activity', { params: { query: { ...wanted, before } } })
			);
			// Somebody can have chosen something else meanwhile.
			if (wanted !== query) return;
			entries = before ? [...(entries ?? []), ...found] : found;
			more = found.length === page;
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	$effect(() => {
		load(query);
	});

	// Asked again, because the backend knows best what fits.
	let last: Activity | undefined;
	$effect(() => {
		if (live.happened && live.happened !== last) {
			last = live.happened;
			load(query);
		}
	});

	const canUndo = (entry: Activity) =>
		isAdmin() && newest.has(entry.id) && serverOf(entry.server) !== undefined;

	async function undo(entry: Activity) {
		problem = '';
		const id = entry.server!;
		try {
			if (entry.what === 'SETTING_CHANGED') {
				const path = { params: { path: { id, setting: entry.about as Setting['name'] } } };
				const body = { value: entry.before };
				await ask(api.PUT('/api/v1/servers/{id}/settings/{setting}', { ...path, body }));
			} else {
				const people = await ask(api.GET('/api/v1/access'));
				const person = people.find((one) => one.id === entry.target);
				const others = person?.servers.filter((one) => one !== id) ?? [];
				const servers = entry.what === 'HELPER_ADDED' ? others : [...others, id];
				const path = { params: { path: { person: entry.target! } } };
				await ask(api.PUT('/api/v1/access/{person}', { ...path, body: { servers } }));
			}
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}
</script>

<Page icon="activity" name={t.activity.page}>
	<div class="filters">
		<label>
			{t.activity.who}
			<select bind:value={who}>
				<option value="">{t.activity.everyone}</option>
				<option value={chunkyard}>{t.app}</option>
				{#each data.people as name (name)}<option>{name}</option>{/each}
			</select>
		</label>
		{#if live.servers.length > 1}
			<label>
				{t.activity.server}
				<select bind:value={server}>
					<option value="">{t.activity.allServers}</option>
					{#each live.servers as { id, name } (id)}<option value={id}>{name}</option>{/each}
				</select>
			</label>
		{/if}
		<label>
			{t.activity.what}
			<select bind:value={topic}>
				{#each topics as value (value)}
					<option {value}>{t.activity.topics[value]}</option>
				{/each}
			</select>
		</label>
	</div>

	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}

	{#each days as { day, entries } (day)}
		<Card title={day}>
			<ul>
				{#each entries as entry (entry.id)}
					<Entry activity={entry} onundo={canUndo(entry) ? () => undo(entry) : undefined} />
				{/each}
			</ul>
		</Card>
	{/each}

	{#if entries && !entries.length}
		{#if isFiltered}
			<p class="muted">{t.activity.nothing}</p>
		{:else}
			<Card title={t.activity.empty}><p class="muted">{t.activity.emptyText}</p></Card>
		{/if}
	{/if}
	{#if more}
		<div>
			<Button onclick={() => load(query, entries?.at(-1)?.at)}>{t.activity.older}</Button>
		</div>
	{/if}
</Page>

<style>
	.filters {
		display: flex;
		flex-wrap: wrap;
		gap: 12px 24px;
	}

	label {
		display: flex;
		align-items: center;
		gap: 10px;
		color: var(--text-muted);
	}

	select {
		max-width: 200px;
	}

	ul {
		margin: 12px 0 -10px;
		padding: 0;
		list-style: none;
	}

	.problem {
		color: var(--warning);
	}
</style>
