<script lang="ts">
	import { live } from '#lib/live.svelte.ts';
	import Dot from '#lib/ui/Dot.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { label, chosen = $bindable() }: { label: string; chosen: string[] } = $props();
</script>

<fieldset>
	<legend>{label}</legend>
	{#each live.servers as server (server.id)}
		<label>
			<input type="checkbox" value={server.id} bind:group={chosen} />
			<Dot color={worlds[server.picture].dot} size={8} />{server.name}
		</label>
	{/each}
</fieldset>

<style>
	fieldset {
		margin: 0;
		padding: 0;
		border: 0;
	}

	legend {
		margin-bottom: 4px;
		padding: 0;
		font-weight: 500;
	}

	label {
		display: flex;
		align-items: center;
		gap: 12px;
		min-height: var(--target);
		overflow-wrap: anywhere;
	}

	input {
		flex: none;
		width: 22px;
		height: 22px;
		margin: 0;
		accent-color: var(--text);
	}
</style>
