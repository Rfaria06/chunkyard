<script lang="ts">
	import Face from '#lib/ui/Face.svelte';

	let { names, size }: { names: string[]; size: number } = $props();
</script>

<ul>
	{#each names as name (name)}
		<li title={name}><Face id={name} {size} /><span>{name}</span></li>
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
