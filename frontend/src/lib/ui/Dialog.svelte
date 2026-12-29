<script lang="ts">
	import type { Snippet } from 'svelte';

	type Props = { title: string; children: Snippet; actions: Snippet };

	let { title, children, actions }: Props = $props();

	let dialog: HTMLDialogElement;
	const id = $props.id();

	export function open() {
		dialog.showModal();
	}

	export function close() {
		dialog.close();
	}
</script>

<dialog
	bind:this={dialog}
	aria-labelledby={id}
	onclick={(event) => event.target === dialog && dialog.close()}
>
	<div class="content">
		<h2 {id}>{title}</h2>
		{@render children()}
		<div class="actions">{@render actions()}</div>
	</div>
</dialog>

<style>
	dialog {
		width: min(520px, calc(100vw - 32px));
		padding: 0;
		border: 1px solid #333;
		border-radius: 14px;
		background: var(--card);
		color: var(--text);
	}

	dialog::backdrop {
		background: rgb(0 0 0 / 0.6);
	}

	.content {
		display: flex;
		flex-direction: column;
		gap: 12px;
		padding: 24px;
	}

	h2 {
		font-size: 20px;
		font-weight: 400;
		line-height: 1.3;
		text-wrap: balance;
	}

	.actions {
		display: flex;
		flex-wrap: wrap;
		justify-content: flex-end;
		gap: 10px;
		margin-top: 8px;
	}
</style>
