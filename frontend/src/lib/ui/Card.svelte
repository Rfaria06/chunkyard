<script lang="ts">
	import type { Snippet } from 'svelte';

	let { title, children }: { title: string; children: Snippet } = $props();
</script>

<section>
	<h2>{title}</h2>
	{@render children()}
</section>

<style>
	section {
		padding: 20px 22px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}
</style>
