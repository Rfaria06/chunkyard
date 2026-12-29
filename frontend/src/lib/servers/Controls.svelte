<script lang="ts">
	import type { Snippet } from 'svelte';
	import { api, ask, type Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Button from '#lib/ui/Button.svelte';

	type Props = { server: Server; main?: boolean; children?: Snippet };

	let { server, main = false, children }: Props = $props();

	let problem = $state('');
	const now = $derived(server.status.state);

	async function run(action: 'start' | 'stop' | 'restart') {
		problem = '';
		try {
			const path = { params: { path: { id: server.id } } };
			live.put(await ask(api.POST(`/api/v1/servers/{id}/${action}`, path)));
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}
</script>

<div>
	{#if now === 'OFF' || now === 'FAILED'}
		<Button {main} onclick={() => run('start')}>
			{now === 'OFF' ? t.server.start : t.server.tryAgain}
		</Button>
	{/if}
	{#if now === 'ONLINE'}
		<Button onclick={() => run('restart')}>{t.server.restart}</Button>
	{/if}
	{#if now === 'ONLINE' || now === 'STARTING'}
		<Button onclick={() => run('stop')}>{t.server.stop}</Button>
	{/if}
	{@render children?.()}
</div>
{#if problem}<p role="alert">{problem}</p>{/if}

<style>
	div {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 16px;
	}

	div:empty {
		display: none;
	}

	p {
		color: var(--warning);
	}
</style>
