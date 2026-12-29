<script lang="ts">
	import type { Snippet } from 'svelte';
	import type { HTMLAnchorAttributes } from 'svelte/elements';

	type Props = HTMLAnchorAttributes & {
		main?: boolean;
		onclick?: () => void;
		children: Snippet;
	};

	let { main = false, href, onclick, children, ...rest }: Props = $props();
</script>

{#if href}
	<a class={['button', { main }]} {href} {...rest}>{@render children()}</a>
{:else}
	<button type="button" class={['button', { main }]} {onclick}>{@render children()}</button>
{/if}

<style>
	.button {
		display: inline-flex;
		align-items: center;
		justify-content: center;
		gap: 8px;
		min-height: var(--target);
		padding: 0 14px;
		border: 1px solid #333;
		border-radius: 9px;
		background: linear-gradient(#262626, #1f1f1f);
		color: var(--text);
		font-size: 13px;
		font-weight: 500;
		text-decoration: none;
		white-space: nowrap;
		cursor: pointer;
	}

	.button:hover {
		background: linear-gradient(#2e2e2e, #262626);
	}

	.main {
		border: 0;
		background: linear-gradient(#fafafa, #d9d9d9);
		color: #121212;
	}

	.main:hover {
		background: #fff;
	}
</style>
