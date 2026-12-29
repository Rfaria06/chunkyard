<script lang="ts">
	let { color, size = 7 }: { color: string; size?: number } = $props();
</script>

<span style:--color={color} style:--size="{size}px"></span>

<style>
	span {
		flex: none;
		width: var(--size);
		height: var(--size);
		border-radius: 50%;
		background: var(--color);
		box-shadow: 0 0 9px var(--color);
	}
</style>
