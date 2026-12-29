<script lang="ts">
	import type { Server } from '#lib/api/client.ts';
	import { worlds } from './worlds.ts';

	let { world, width }: { world: Server['world']; width: number } = $props();

	const look = $derived(worlds[world]);
</script>

<!-- The picture only decorates. The name of the server is always next to it. -->
<img src={look.picture} alt="" {width} height={Math.round(width / look.ratio)} />

<style>
	img {
		display: block;
		flex: none;
		height: auto;
		max-width: 100%;
	}
</style>
