<script lang="ts">
	type Props = { name: string; project?: string; size?: number };

	let { name, project, size = 30 }: Props = $props();

	const colors = ['#2f6b58', '#c4602f', '#7d5fb8', '#a87a1c', '#3a6aa8', '#a83a48'];

	/** The project whose picture did not load, because not every one has a picture. */
	let missing = $state<string>();
	/** Many pictures have holes, and nobody wants to see a letter through them. */
	let loaded = $state<string>();
	const isThere = $derived(project !== undefined && loaded === project);
	const color = $derived(
		colors[[...name].reduce((sum, letter) => sum + letter.codePointAt(0)!, 0) % colors.length]
	);
</script>

<span
	class="picture"
	style:width="{size}px"
	style:height="{size}px"
	style:background={isThere ? 'none' : color}
>
	{isThere ? '' : name.charAt(0).toUpperCase()}
	{#if project && missing !== project}
		<img
			src="/api/v1/catalog/mods/{project}/picture"
			alt=""
			loading="lazy"
			onload={() => (loaded = project)}
			onerror={() => (missing = project)}
		/>
	{/if}
</span>

<style>
	.picture {
		position: relative;
		display: grid;
		flex: none;
		place-items: center;
		overflow: hidden;
		border-radius: 7px;
		color: #fff;
		font-size: 13px;
		font-weight: 500;
	}

	/* The letter stays until there is something better to see. */
	img {
		position: absolute;
		width: 100%;
		height: 100%;
		object-fit: cover;
	}
</style>
