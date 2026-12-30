<script lang="ts">
	import { goto } from '$app/navigation';
	import { api, ask, type Job, type Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Deletion from './Deletion.svelte';

	let { server }: { server: Server } = $props();

	const words = t.archive;
	const playing = $derived(server.status.players.length);
	const busy = $derived(live.jobs.some((job) => job.server === server.id));

	let problem = $state('');
	let archiving: Dialog;
	let deletion: Deletion;

	async function run(request: () => Promise<Job>) {
		problem = '';
		try {
			live.putJob(await request());
			await goto('/');
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	const path = $derived({ params: { path: { id: server.id } } });

	const archive = () => {
		archiving.close();
		return run(() => ask(api.POST('/api/v1/servers/{id}/archive', path)));
	};

	const remove = () => run(() => ask(api.DELETE('/api/v1/servers/{id}', path)));
</script>

<section>
	<div>
		<h2>{words.title}</h2>
		<p class="muted">{words.about}</p>
		{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	</div>
	<Button quiet disabled={busy} onclick={() => deletion.open(server)}>{words.deleteServer}</Button>
	<Button disabled={busy} onclick={() => archiving.open()}>{words.archive}</Button>
</section>

<Dialog bind:this={archiving} title={words.archiving.title(server.name)}>
	<p>{words.archiving.text}</p>
	<p>{words.archiving.backups}</p>
	{#if playing}<p>{words.archiving.playing(playing)}</p>{/if}
	{#snippet actions()}
		<Button onclick={archive}>{words.archiving.go}</Button>
		<Button main onclick={() => archiving.close()}>{words.archiving.stay}</Button>
	{/snippet}
</Dialog>

<Deletion bind:this={deletion} canArchive ondelete={remove} />

<style>
	section {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 24px;
		padding: 20px 22px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	div {
		display: flex;
		flex: 1 1 320px;
		flex-direction: column;
		gap: 6px;
	}

	.problem {
		color: var(--warning);
	}
</style>
