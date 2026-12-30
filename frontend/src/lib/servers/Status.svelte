<script lang="ts">
	import type { Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import Dot from '#lib/ui/Dot.svelte';

	let { server, counting = false }: { server: Server; counting?: boolean } = $props();

	const status = $derived(server.status);
	const playing = $derived(counting ? status.players.length : 0);
	const health = $derived(status.paused ? undefined : server.health);
	const words = $derived(
		[
			status.paused ? t.server.paused : t.server.state[status.state],
			playing && t.server.playingShort(playing),
			health?.trouble && t.server.struggling,
			health && !health.trouble && !counting && t.server.runningWell
		].filter(Boolean)
	);

	const colors: Record<Server['status']['state'], string> = {
		OFF: '#6e6e6e',
		PREPARING: 'var(--warning)',
		STARTING: 'var(--warning)',
		ONLINE: 'var(--good)',
		STOPPING: 'var(--warning)',
		GOING_BACK: 'var(--warning)',
		LEAVING: 'var(--warning)',
		FAILED: 'var(--bad)'
	};
</script>

<p class="mono" role="status">
	<Dot color={status.paused ? 'var(--warning)' : colors[status.state]} />{words.join(', ')}
</p>

<style>
	p {
		display: flex;
		align-items: center;
		gap: 8px;
	}
</style>
