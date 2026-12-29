<script lang="ts">
	import type { Snippet } from 'svelte';

	type Props = { name: string; value: string; rest?: string; children?: Snippet };

	let { name, value, rest, children }: Props = $props();
</script>

<section>
	<h2>{name}</h2>
	<p class="value">
		{value}{#if rest}{' '}<span>{rest}</span>{/if}
	</p>
	{@render children?.()}
</section>

<style>
	section {
		display: flex;
		flex-direction: column;
		align-items: flex-start;
		gap: 6px;
		padding: 16px 20px 18px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	h2 {
		color: #bdbdbd;
		font-size: 14px;
		font-weight: 400;
		letter-spacing: 0;
		line-height: 1.45;
	}

	.value {
		font-size: 26px;
		line-height: 1.15;
		letter-spacing: -0.02em;
	}

	span {
		color: var(--text-dim);
	}
</style>
