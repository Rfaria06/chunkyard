<script lang="ts">
	import Sidebar from '#lib/ui/Sidebar.svelte';

	let { data, children } = $props();
</script>

<div class="app">
	<Sidebar me={data.me} />
	<div class="page">{@render children()}</div>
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

	@media (max-width: 760px) {
		.app {
			flex-direction: column;
		}
	}
</style>
