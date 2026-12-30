<!-- Nobody can see from inside of their own network whether friends get through, so somebody outside has a look. -->
<script lang="ts">
	import { api, ask, type Connection, type Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';

	let { server }: { server: Server } = $props();

	const words = t.server.reach;
	const online = $derived(server.status.state === 'ONLINE');
	const host = $derived(server.address.replace(/:\d+$/, ''));

	let dialog: Dialog;
	let answer = $state.raw<Connection>();
	let problem = $state('');
	let checking = $state(false);

	function open() {
		answer = undefined;
		problem = '';
		dialog.open();
	}

	async function check() {
		checking = true;
		problem = '';
		try {
			const path = { params: { path: { id: server.id } } };
			answer = await ask(api.POST('/api/v1/servers/{id}/connection-check', path));
		} catch (failure) {
			answer = undefined;
			problem = (failure as Error).message;
		} finally {
			checking = false;
		}
	}
</script>

<Button quiet onclick={open}>{words.open}</Button>

<Dialog bind:this={dialog} title={answer ? words.title[answer.result] : words.open}>
	{#if !answer}
		<p>{online ? words.text(server.address) : words.offline}</p>
	{:else if answer.result === 'REACHED'}
		<p>{words.reached(server.address)}</p>
	{:else if answer.result === 'ONLY_AT_HOME'}
		<p>{words.onlyAtHome(host)}</p>
		<p class="muted">{words.change}</p>
	{:else}
		<p>{words.notReached(server.address)}</p>
		<ol>
			<li>{words.router(server.port)}</li>
			<li>{words.firewall(server.port)}</li>
			{#if answer.leadsTo && answer.leadsTo !== host}
				<li>{words.leadsTo(host, answer.leadsTo)}</li>
			{:else if !answer.leadsTo}
				<li>{words.leadsNowhere(host)}</li>
			{/if}
			<li>{words.shared}</li>
		</ol>
		<p class="muted">{words.wait}</p>
	{/if}
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{#snippet actions()}
		<Button main={answer && answer.result !== 'NOT_REACHED'} onclick={() => dialog.close()}>
			{t.dialog.close}
		</Button>
		{#if answer?.result !== 'ONLY_AT_HOME' && answer?.result !== 'REACHED'}
			<Button main disabled={checking || !online} onclick={check}>
				{checking ? words.checking : answer ? words.again : words.check}
			</Button>
		{/if}
	{/snippet}
</Dialog>

<style>
	ol {
		display: flex;
		flex-direction: column;
		gap: 8px;
		margin: 0;
		padding-left: 18px;
		font-size: 14px;
	}

	.problem {
		color: var(--warning);
	}
</style>
