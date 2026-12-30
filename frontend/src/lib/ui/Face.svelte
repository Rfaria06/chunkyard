<script lang="ts">
	import { looksOf } from './face.ts';

	let { id, size = 26 }: { id: string; size?: number } = $props();

	const { skin, hair, eye } = $derived(looksOf(id));
</script>

<svg aria-hidden="true" viewBox="0 0 8 8" width={size} height={size} shape-rendering="crispEdges">
	<path fill={skin} d="M0 0h8v8H0z" />
	<path fill={hair} d="M0 0h8v2H0zM0 2h1v1H0zM7 2h1v3H7z" />
	<path fill="#fff" d="M1 4h1v1H1zM6 4h1v1H6z" />
	<path fill={eye} d="M2 4h1v1H2zM5 4h1v1H5z" />
	<path fill="#000" opacity="0.3" d="M3 6h2v1H3z" />
</svg>

<style>
	svg {
		flex: none;
		border-radius: 6px;
	}
</style>
