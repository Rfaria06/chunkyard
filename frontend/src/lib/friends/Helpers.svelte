<script lang="ts">
	import { api, ask, type Me, type Person } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { serverOf } from '#lib/tasks/words.ts';
	import { moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Card from '#lib/ui/Card.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Face from '#lib/ui/Face.svelte';
	import ServerChoice from './ServerChoice.svelte';

	let { people, me, onchange }: { people: Person[]; me: Me; onchange: () => Promise<void> } =
		$props();

	const words = t.friends.helpers;
	/** Whoever is an admin does not need to be asked for help. */
	const others = $derived(people.filter(({ admin }) => !admin));
	const admins = $derived(people.filter(({ admin }) => admin));

	let person = $state.raw<Person>();
	let chosen = $state<string[]>([]);
	let problem = $state('');
	let busy = $state(false);
	let choosing: Dialog;

	function choose(helper: Person) {
		person = helper;
		chosen = helper.servers.filter((id) => serverOf(id));
		problem = '';
		choosing.open();
	}

	async function save(event: SubmitEvent) {
		event.preventDefault();
		if (!person) return;
		problem = '';
		busy = true;
		try {
			const path = { params: { path: { person: person.id } } };
			await ask(api.PUT('/api/v1/access/{person}', { ...path, body: { servers: chosen } }));
			await onchange();
			choosing.close();
		} catch (failure) {
			problem = (failure as Error).message;
		} finally {
			busy = false;
		}
	}

	function helpOf({ servers }: Person) {
		const names = servers.flatMap((id) => serverOf(id)?.name ?? []);
		return names.length ? words.helpsOn(names) : words.nothing;
	}
</script>

<Card title={words.title}>
	<p class="muted intro">{others.length ? words.text : words.nobody}</p>
	<ul>
		{#each [...others, ...admins] as helper (helper.id)}
			<li>
				<span class="person"><Face id={helper.name} size={30} />{helper.name}</span>
				<div>
					<p>
						{helper.id === me.id ? words.you : helper.admin ? words.everything : helpOf(helper)}
					</p>
					<p class="muted small">{words.lastHere(moment(helper.lastSeen))}</p>
				</div>
				{#if !helper.admin && live.servers.length}
					<Button onclick={() => choose(helper)}>{words.choose}</Button>
				{/if}
			</li>
		{/each}
	</ul>
	<div class="rules">
		<div>
			<h3>{words.can}</h3>
			<p class="muted">{words.canText}</p>
		</div>
		<div>
			<h3>{words.cannot}</h3>
			<p class="muted">{words.cannotText}</p>
		</div>
	</div>
</Card>

<Dialog bind:this={choosing} title={person ? words.choosing(person.name) : ''}>
	<p class="muted">{words.canText}</p>
	<form id="choosing" onsubmit={save}>
		<ServerChoice label={t.activity.server} bind:chosen />
	</form>
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{#snippet actions()}
		<Button onclick={() => choosing.close()}>{t.dialog.cancel}</Button>
		<Button main submit form="choosing" disabled={busy}>{words.save}</Button>
	{/snippet}
</Dialog>

<style>
	.intro {
		max-width: 75ch;
		margin-top: 8px;
	}

	ul {
		margin: 14px 0 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 8px 24px;
		padding: 12px 0;
		border-top: 1px solid var(--line);
	}

	.person {
		display: flex;
		flex: 0 1 240px;
		align-items: center;
		gap: 12px;
		font-weight: 500;
		overflow-wrap: anywhere;
	}

	li div {
		flex: 1 1 220px;
	}

	.small,
	.rules p {
		font-size: 13px;
	}

	.rules {
		display: flex;
		flex-wrap: wrap;
		gap: 16px 48px;
		padding-top: 18px;
		border-top: 1px solid var(--line);
	}

	.rules div {
		flex: 1 1 280px;
	}

	h3 {
		margin: 0 0 4px;
		font-size: 14px;
		font-weight: 500;
	}

	.problem {
		color: var(--warning);
	}
</style>
