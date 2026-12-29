<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { page } from '$app/state';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Players from '#lib/servers/Players.svelte';
	import { ago } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Copy from '#lib/ui/Copy.svelte';
	import Tile from '#lib/ui/Tile.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';

	let { data } = $props();

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const status = $derived(server.status);
	const lastBackup = $derived(data.backups?.[0] && ago(data.backups[0].at));

	$effect(() => {
		if (live.ended?.server === data.server.id) {
			invalidate('app:backups');
		}
	});
</script>

<div class="tiles">
	<Tile
		name={t.server.playing}
		value={String(status.players.length)}
		rest={status.state === 'ONLINE' ? t.server.playingOf(status.maxPlayers) : undefined}
	>
		{#if status.players.length}
			<Players names={status.players} size={24} />
		{:else}
			<p class="muted">{t.server.allowlist}</p>
			<code>{t.server.allowlistCommand}</code>
			<Button quiet href="{pageOf(server)}/console">{t.server.openConsole}</Button>
		{/if}
	</Tile>
	{#if data.backups}
		<Tile
			name={t.server.lastBackup}
			value={lastBackup?.value ?? t.server.noBackup}
			rest={lastBackup?.unit}
		>
			{#if !lastBackup}<p class="muted">{t.server.noBackupText}</p>{/if}
			<Button quiet href="{pageOf(server)}/world">
				{lastBackup ? t.server.goBackInTime : t.world.backUpNow}
			</Button>
		</Tile>
	{/if}
	<Tile name={t.server.joinPage} value={t.server.joinPageValue}>
		<p class="muted">{t.server.joinPageText}</p>
		<Copy text={page.url.origin + server.joinPage} label={t.server.copyLink} />
	</Tile>
	<Tile name={t.server.memory} value={t.server.gigabytes(server.memory)}>
		<p class="mono">{t.server.memoryText(server.java)}</p>
	</Tile>
</div>

<style>
	.tiles {
		display: grid;
		grid-template-columns: repeat(auto-fit, minmax(min(100%, 260px), 1fr));
		gap: 16px;
	}

	p {
		font-size: 13px;
	}

	code {
		padding: 3px 8px;
		border-radius: 6px;
		background: var(--line);
		font: 13px var(--mono);
	}
</style>
