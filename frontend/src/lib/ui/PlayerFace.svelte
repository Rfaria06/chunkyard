<script lang="ts">
	import Face from './Face.svelte';

	let { name, size = 26 }: { name: string; size?: number } = $props();

	/** Whose skin could not be loaded. They get a face that is made up. */
	let missing = $state('');
	/** Skins from before 2014 often have a black box where newer ones have a hat, and Minecraft leaves it out. */
	let boxed = $state('');
	const skin = $derived(`/api/v1/minecraft-players/${encodeURIComponent(name)}/skin`);

	function lookAtHat({ currentTarget }: Event) {
		const picture = currentTarget as HTMLImageElement;
		if (picture.naturalHeight >= picture.naturalWidth) return;
		const paper = new OffscreenCanvas(8, 8).getContext('2d');
		paper?.drawImage(picture, -40, -8);
		const pixels = paper?.getImageData(0, 0, 8, 8).data ?? [];
		if (pixels.every((part, index) => index % 4 !== 3 || part === 255)) boxed = name;
	}
</script>

{#if missing === name}
	<Face id={name} {size} />
{:else}
	<span style:--size="{size}px">
		<img src={skin} alt="" onerror={() => (missing = name)} />
		<img src={skin} alt="" class={['hat', { boxed: boxed === name }]} onload={lookAtHat} />
	</span>
{/if}

<style>
	span {
		position: relative;
		flex: none;
		overflow: hidden;
		width: var(--size);
		height: var(--size);
		border-radius: 6px;
		background: #2a2a2a;
	}

	/* A skin is eight faces wide. The front of the head is the second in its second row, and the hat the sixth. */
	img {
		position: absolute;
		top: calc(-1 * var(--size));
		left: calc(-1 * var(--size));
		width: calc(8 * var(--size));
		max-width: none;
		image-rendering: pixelated;
	}

	.hat {
		left: calc(-5 * var(--size));
	}

	.boxed {
		display: none;
	}
</style>
