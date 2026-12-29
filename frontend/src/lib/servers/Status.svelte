<script lang="ts">
	import type { Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import Dot from '#lib/ui/Dot.svelte';

	let { server }: { server: Server } = $props();

	const colors: Record<Server['status']['state'], string> = {
		OFF: '#6e6e6e',
		PREPARING: 'var(--warning)',
		STARTING: 'var(--warning)',
		ONLINE: 'var(--good)',
		STOPPING: 'var(--warning)',
		GOING_BACK: 'var(--warning)',
		FAILED: 'var(--bad)'
	};
</script>

<p class="mono" role="status">
	<Dot color={colors[server.status.state]} />{t.server.state[server.status.state]}
</p>

<style>
	p {
		display: flex;
		align-items: center;
		gap: 8px;
	}
</style>
