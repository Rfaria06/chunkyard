<script lang="ts">
	import type { Snippet } from 'svelte';
	import type { HTMLAnchorAttributes } from 'svelte/elements';

	type Props = HTMLAnchorAttributes & {
		/** The one thing most people want to do on this screen. */
		main?: boolean;
		/** Looks like a link, for what matters least. */
		quiet?: boolean;
		submit?: boolean;
		/** The id of the form to submit, if the button is not inside of it. */
		form?: string;
		disabled?: boolean;
		/** For people who cannot see what the button belongs to. */
		label?: string;
		onclick?: () => void;
		children: Snippet;
	};

	let {
		main = false,
		quiet = false,
		submit = false,
		form,
		disabled = false,
		label,
		href,
		onclick,
		children,
		...rest
	}: Props = $props();
</script>

{#if href}
	<a class={['button', { main, quiet }]} {href} aria-label={label} {...rest}>
		{@render children()}
	</a>
{:else}
	<button
		type={submit ? 'submit' : 'button'}
		{form}
		class={['button', { main, quiet }]}
		{disabled}
		aria-label={label}
		{onclick}
	>
		{@render children()}
	</button>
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

	.quiet,
	.quiet:hover {
		padding: 0;
		border: 0;
		background: none;
		color: #c4c4c4;
		text-decoration: underline;
		text-decoration-color: #555;
		text-underline-offset: 4px;
	}

	.quiet:hover {
		color: var(--text);
	}

	.button:disabled {
		opacity: 0.5;
		cursor: default;
	}
</style>
