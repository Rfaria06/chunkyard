<script lang="ts">
	import { goto } from '$app/navigation';
	import { t } from '#lib/i18n/index.ts';
	import Icon from './Icon.svelte';
	import type { Destination } from './navigation.ts';

	let { destinations }: { destinations: Destination[] } = $props();

	let dialog: HTMLDialogElement;
	let words = $state('');
	let marked = $state(0);

	const found = $derived(
		destinations.filter(({ name }) => name.toLowerCase().includes(words.trim().toLowerCase()))
	);

	export function open() {
		words = '';
		marked = 0;
		dialog.showModal();
	}

	function go(destination: Destination | undefined) {
		if (destination) {
			dialog.close();
			goto(destination.href);
		}
	}

	function onkeydown(event: KeyboardEvent) {
		if (event.key === 'ArrowDown') {
			marked = Math.min(marked + 1, found.length - 1);
		} else if (event.key === 'ArrowUp') {
			marked = Math.max(marked - 1, 0);
		} else if (event.key === 'Enter') {
			go(found[marked]);
		} else {
			return;
		}
		event.preventDefault();
	}
</script>

<svelte:window
	onkeydown={(event) => {
		if (event.key.toLowerCase() === 'k' && (event.metaKey || event.ctrlKey)) {
			event.preventDefault();
			open();
		}
	}}
/>

<dialog
	bind:this={dialog}
	aria-label={t.search.open}
	onclick={(event) => event.target === dialog && dialog.close()}
>
	<label>
		<span class="muted"><Icon name="search" size={16} /></span>
		<input
			bind:value={words}
			{onkeydown}
			oninput={() => (marked = 0)}
			placeholder={t.search.placeholder}
			aria-label={t.search.open}
			role="combobox"
			aria-expanded="true"
			aria-controls="found"
			aria-activedescendant={found[marked] ? `found-${marked}` : undefined}
			autocomplete="off"
		/>
	</label>
	<div id="found" role="listbox" aria-label={t.search.open}>
		{#each found as destination, index (destination.href)}
			<button
				type="button"
				role="option"
				id="found-{index}"
				tabindex="-1"
				aria-selected={index === marked}
				onpointermove={() => (marked = index)}
				onclick={() => go(destination)}
			>
				<Icon name={destination.icon} />{destination.name}
			</button>
		{:else}
			<p class="muted">{t.search.nothing}</p>
		{/each}
	</div>
</dialog>

<style>
	dialog {
		width: min(520px, calc(100vw - 32px));
		margin-top: 14vh;
		padding: 0;
		border: 1px solid #333;
		border-radius: 14px;
		background: var(--card);
		color: var(--text);
	}

	dialog::backdrop {
		background: rgb(0 0 0 / 0.6);
	}

	label {
		display: flex;
		align-items: center;
		gap: 12px;
		padding: 0 18px;
		border-bottom: 1px solid var(--line);
	}

	label span {
		display: flex;
	}

	input {
		flex: 1;
		min-width: 0;
		height: 52px;
		border: 0;
		outline: 0;
		background: none;
		font-size: 15px;
	}

	input::placeholder {
		color: var(--text-dim);
		opacity: 1;
	}

	#found {
		padding: 8px;
	}

	#found button {
		display: flex;
		align-items: center;
		gap: 12px;
		width: 100%;
		min-height: var(--target);
		padding: 0 10px;
		border: 0;
		border-radius: 8px;
		background: none;
		color: var(--text-soft);
		cursor: pointer;
	}

	#found button[aria-selected='true'] {
		background: var(--line);
		color: var(--text);
	}

	#found p {
		padding: 8px 10px;
	}
</style>
