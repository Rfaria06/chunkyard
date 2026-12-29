<script lang="ts">
	import type { Snippet } from 'svelte';
	import { t } from '#lib/i18n/index.ts';
	import Icon, { type IconName } from './Icon.svelte';

	type Props = {
		icon: IconName;
		name: string;
		title?: string;
		/** Shown next to the title, for example how many there are. */
		count?: number;
		text?: string;
		/** The main button of the page. */
		action?: Snippet;
		children: Snippet;
	};

	let { icon, name, title = name, count, text, action, children }: Props = $props();
</script>

<svelte:head>
	<title>{name} · {t.app}</title>
</svelte:head>

<p class="where"><span class="muted"><Icon name={icon} size={16} /></span>{name}</p>
<main>
	<header>
		<div>
			<h1>
				{title}{#if count}{' '}<span>{count}</span>{/if}
			</h1>
			{#if text}<p class="muted">{text}</p>{/if}
		</div>
		{@render action?.()}
	</header>
	{@render children()}
</main>

<style>
	.where,
	main {
		max-width: 1200px;
		margin: 0 auto;
		padding: 20px 28px 0;
	}

	.where {
		display: flex;
		align-items: center;
		gap: 10px;
	}

	.where span {
		display: flex;
	}

	main {
		display: flex;
		flex-direction: column;
		gap: 22px;
		padding-bottom: 56px;
	}

	header {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 16px;
	}

	header div {
		display: flex;
		flex: 1 1 300px;
		flex-direction: column;
		gap: 8px;
	}

	h1 span {
		color: var(--text-dim);
	}
</style>
