<script lang="ts" module>
	import type { IconName } from './Icon.svelte';

	export type MenuItem = {
		name: string;
		icon: IconName;
		href?: string;
		/** For a page that is not part of this app. */
		outside?: boolean;
		download?: string;
		run?: () => void;
	};
</script>

<script lang="ts">
	import Icon from './Icon.svelte';

	let { label, items }: { label: string; items: MenuItem[] } = $props();

	const id = $props.id();
	let menu: HTMLElement;
</script>

<button
	type="button"
	class="open"
	popovertarget={id}
	aria-label={label}
	title={label}
	style:anchor-name="--{id}"
>
	<Icon name="more" />
</button>
<div {id} popover bind:this={menu} style:position-anchor="--{id}">
	{#each items as { name, icon, href, outside, download, run } (name)}
		{#if href}
			<a
				{href}
				{download}
				target={outside ? '_blank' : undefined}
				rel={outside ? 'noreferrer' : undefined}
				onclick={() => menu.hidePopover()}
			>
				<Icon name={icon} />{name}
			</a>
		{:else}
			<button
				type="button"
				onclick={() => {
					menu.hidePopover();
					run?.();
				}}
			>
				<Icon name={icon} />{name}
			</button>
		{/if}
	{/each}
</div>

<style>
	button {
		border: 0;
		background: none;
		cursor: pointer;
	}

	.open {
		display: grid;
		place-items: center;
		width: var(--target);
		height: var(--target);
		padding: 0;
		border-radius: 8px;
		color: var(--text-soft);
	}

	.open:hover {
		background: var(--line);
		color: var(--text);
	}

	[popover] {
		position-area: bottom span-left;
		position-try-fallbacks: flip-block;
		min-width: 200px;
		margin: 4px 0;
		padding: 8px;
		border: 1px solid #333;
		border-radius: 12px;
		background: var(--card);
		color: var(--text);
	}

	[popover] a,
	[popover] button {
		display: flex;
		align-items: center;
		gap: 12px;
		width: 100%;
		min-height: var(--target);
		padding: 0 10px;
		border-radius: 8px;
		text-decoration: none;
	}

	[popover] a:hover,
	[popover] button:hover {
		background: var(--line);
	}
</style>
