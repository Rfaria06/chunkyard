<script lang="ts">
	import type { ModpackOffer } from '#lib/api/client.ts';
	import World from '#lib/worlds/World.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	type Props = { modpack: Pick<ModpackOffer, 'source' | 'project'>; size: number };

	let { modpack, size }: Props = $props();

	const address = $derived(
		`/api/v1/catalog/modpacks/${modpack.source}/${encodeURIComponent(modpack.project)}/picture`
	);
	/** The address that did not load, because not every modpack has a picture. */
	let missing = $state<string>();
</script>

{#if missing === address}
	<World picture="CRYSTAL" width={size * worlds.CRYSTAL.ratio} />
{:else}
	<img
		src={address}
		alt=""
		width={size}
		height={size}
		loading="lazy"
		onerror={() => (missing = address)}
	/>
{/if}

<style>
	img {
		flex: none;
		border-radius: 14%;
		object-fit: cover;
	}
</style>
