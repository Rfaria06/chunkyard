<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';

	type Doomed = { id: string; name: string };

	type Props = {
		/** Whether the server is not in the archive yet, which would be the better place for it. */
		canArchive?: boolean;
		ondelete: (id: string) => void;
	};

	let { canArchive = false, ondelete }: Props = $props();

	const words = t.archive.deleting;

	let server = $state.raw<Doomed>();
	let typed = $state('');
	let dialog: Dialog;

	const matches = $derived(typed.trim() === server?.name.trim());

	export function open(doomed: Doomed) {
		server = doomed;
		typed = '';
		dialog.open();
	}

	function remove(event: SubmitEvent) {
		event.preventDefault();
		if (server && matches) {
			dialog.close();
			ondelete(server.id);
		}
	}
</script>

<Dialog bind:this={dialog} title={server ? words.title(server.name) : ''}>
	<p>{words.text}</p>
	{#if canArchive}<p>{words.instead}</p>{/if}
	<form id="deletion" onsubmit={remove}>
		<label>
			{server && words.type(server.name)}
			<input class="text" bind:value={typed} required autocomplete="off" spellcheck="false" />
		</label>
	</form>
	{#snippet actions()}
		<Button submit form="deletion" disabled={!matches}>{words.go}</Button>
		<Button main onclick={() => dialog.close()}>{words.keep}</Button>
	{/snippet}
</Dialog>

<style>
	label {
		display: flex;
		flex-direction: column;
		gap: 6px;
		font-weight: 500;
	}
</style>
