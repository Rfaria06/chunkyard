<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Sidebar from '#lib/ui/Sidebar.svelte';

	let { data, children } = $props();

	$effect(() => live.start(data.servers));
</script>

<div class="app">
	<Sidebar me={data.me} />
	<div class="page">
		{#if !live.connected}<p class="lost" role="status">{t.connection.lost}</p>{/if}
		{@render children()}
	</div>
</div>

<style>
	.app {
		display: flex;
		min-height: 100vh;
	}

	.page {
		flex: 1;
		min-width: 0;
	}

	.lost {
		position: sticky;
		z-index: 1;
		top: 0;
		padding: 10px 28px;
		border-bottom: 1px solid var(--line);
		background: var(--card);
		color: var(--warning);
		font-size: 13px;
	}

	@media (max-width: 760px) {
		.app {
			flex-direction: column;
		}
	}
</style>
