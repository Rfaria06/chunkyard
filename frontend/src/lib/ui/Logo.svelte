<script lang="ts">
	let { size = 30 }: { size?: number } = $props();
</script>

<svg aria-hidden="true" viewBox="0 0 28 30" width={(size * 28) / 30} height={size}>
	<path fill="#7DB648" d="M14 1l13 7-13 7L1 8z" />
	<path fill="#8C6A48" d="M1 8l13 7v14L1 22z" />
	<path fill="#64492F" d="M27 8l-13 7v14l13-7z" />
</svg>
