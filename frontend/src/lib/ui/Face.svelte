<script lang="ts">
	let { id, size = 26 }: { id: string; size?: number } = $props();

	const skins = ['#E8B48C', '#F0C8A0', '#8A5A3C', '#C68A5E', '#F3CFB0'];
	const hairs = ['#3B2A20', '#D9A238', '#23232B', '#8C4A20', '#A33A45', '#6B6B72'];
	const eyes = ['#4A3A2E', '#2F56A8', '#3F7A5A', '#3E3E46'];

	/** The same person always gets the same face. */
	const number = $derived([...id].reduce((sum, char) => (sum * 31 + char.charCodeAt(0)) >>> 0, 7));
	const skin = $derived(skins[number % skins.length]);
	const hair = $derived(hairs[(number >>> 4) % hairs.length]);
	const eye = $derived(eyes[(number >>> 9) % eyes.length]);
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
