<script lang="ts">
	import PlayerFace from '#lib/ui/PlayerFace.svelte';

	let { names, size }: { names: string[]; size: number } = $props();
</script>

<ul>
	{#each names as name (name)}
		<li title={name}><PlayerFace {name} {size} /><span>{name}</span></li>
	{/each}
</ul>

<style>
	ul {
		display: flex;
		flex-wrap: wrap;
		gap: 6px;
		margin: 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
	}

	span {
		position: absolute;
		overflow: hidden;
		width: 1px;
		height: 1px;
		clip-path: inset(50%);
	}
</style>
