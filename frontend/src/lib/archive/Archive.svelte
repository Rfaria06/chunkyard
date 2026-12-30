<script lang="ts">
	import { api, ask, type ArchivedServer, type Job } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { sizeOf } from '#lib/size.ts';
	import { shortDay } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Licence from '#lib/ui/Licence.svelte';
	import Menu, { type MenuItem } from '#lib/ui/Menu.svelte';
	import Progress from '#lib/ui/Progress.svelte';
	import World from '#lib/worlds/World.svelte';
	import Deletion from './Deletion.svelte';

	const few = 3;
	const words = t.archive;

	let servers = $state.raw<ArchivedServer[]>([]);
	let showingAll = $state(false);
	let problem = $state('');
	let chosen = $state.raw<ArchivedServer>();
	let licenceAccepted = $state(false);
	let returning: Dialog;
	let deletion: Deletion;

	const shown = $derived(showingAll ? servers : servers.slice(0, few));

	async function load() {
		servers = (await api.GET('/api/v1/archive').catch(() => undefined))?.data ?? servers;
	}

	// Every server that comes or goes can come from here or go to here.
	const known = $derived(live.servers.map(({ id }) => id).join());
	$effect(() => {
		void known;
		void live.ended;
		load();
	});

	const jobOf = ({ id }: ArchivedServer) => live.jobs.find((job) => job.server === id);
	/** Why the last try did not work, for as long as the page is open. */
	const failureOf = ({ id }: ArchivedServer) =>
		live.ended?.server === id ? live.ended.end?.problem?.message : undefined;

	async function run(request: () => Promise<Job>) {
		problem = '';
		try {
			live.putJob(await request());
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	const bringBack = (server: ArchivedServer) =>
		run(() => {
			returning.close();
			const path = { params: { path: { id: server.id } } };
			return ask(
				api.POST('/api/v1/archive/{id}/bring-back', { ...path, body: { licenceAccepted } })
			);
		});

	const remove = (id: string) =>
		run(() => ask(api.DELETE('/api/v1/archive/{id}', { params: { path: { id } } })));

	function askToBringBack(server: ArchivedServer) {
		chosen = server;
		licenceAccepted = false;
		if (server.found) returning.open();
		else bringBack(server);
	}

	const menu = (server: ArchivedServer): MenuItem[] => [
		...(server.size === undefined
			? []
			: [
					{
						name: words.download,
						icon: 'download' as const,
						href: `/api/v1/archive/${server.id}/download`,
						download: `${server.name}.zip`
					}
				]),
		{ name: words.delete, icon: 'delete', run: () => deletion.open(server) }
	];
</script>

{#if problem}<p class="problem" role="alert">{problem}</p>{/if}

{#each shown as server (server.id)}
	{const job = $derived(jobOf(server))}
	{const failure = $derived(failureOf(server))}
	<section aria-label={server.name}>
		<World picture={server.picture} width={72} />
		<div class="words">
			<h2>
				{server.name} <span>{server.version}</span>
				<span class="mono">{server.found ? words.found : words.archived}</span>
			</h2>
			<p class="muted">
				{#if server.size === undefined}
					{words.unreadable}
				{:else}
					{server.found ? words.foundText : words.text}
					{words.since(shortDay(server.at), sizeOf(server.size))}.
				{/if}
			</p>
			{#if failure}<p class="problem" role="alert">{failure}</p>{/if}
			{#if job}
				<Progress percent={job.percent} label={words.returning} />
			{/if}
		</div>
		<div class="buttons">
			<Button
				disabled={job !== undefined || server.size === undefined}
				onclick={() => askToBringBack(server)}
			>
				{job?.kind === 'BRING_BACK' ? words.returning : words.bringBack}
			</Button>
			{#if !job}<Menu label={words.more(server.name)} items={menu(server)} />{/if}
		</div>
	</section>
{/each}
{#if shown.length < servers.length}
	<div>
		<Button quiet onclick={() => (showingAll = true)}>{words.showAll(servers.length)}</Button>
	</div>
{/if}

<Dialog bind:this={returning} title={chosen ? words.returningDialog.title(chosen.name) : ''}>
	<p>{words.returningDialog.text}</p>
	<form
		id="returning"
		onsubmit={(event) => {
			event.preventDefault();
			if (chosen) bringBack(chosen);
		}}
	>
		<Licence bind:accepted={licenceAccepted} />
	</form>
	{#snippet actions()}
		<Button onclick={() => returning.close()}>{words.returningDialog.later}</Button>
		<Button main submit form="returning">{words.bringBack}</Button>
	{/snippet}
</Dialog>

<Deletion bind:this={deletion} ondelete={remove} />

<style>
	section {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 20px;
		padding: 16px 22px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	section > :global(img) {
		opacity: 0.6;
	}

	.words {
		display: flex;
		flex: 1 1 260px;
		flex-direction: column;
		gap: 6px;
		min-width: 0;
	}

	.words p {
		font-size: 13px;
	}

	h2 {
		overflow-wrap: anywhere;
	}

	h2 span {
		color: var(--text-dim);
		font-weight: 400;
	}

	.buttons {
		display: flex;
		align-items: center;
		gap: 4px;
	}

	.problem {
		color: var(--warning);
	}
</style>
