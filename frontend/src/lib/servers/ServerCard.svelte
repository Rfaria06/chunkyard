<script lang="ts">
	import type { Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { shortDay } from '#lib/time.svelte.ts';
	import { pageOf } from '#lib/ui/navigation.ts';
	import Island, { moodOf } from '#lib/worlds/Island.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';
	import Controls from './Controls.svelte';
	import Leaving from './Leaving.svelte';
	import Players from './Players.svelte';
	import Status from './Status.svelte';
	import Steps from './Steps.svelte';

	let { server }: { server: Server } = $props();

	let glow = $state<string>();

	const status = $derived(server.status);
	const about = $derived(
		status.state === 'OFF' && server.lastPlayed
			? t.servers.lastPlayed(shortDay(server.lastPlayed))
			: t.server.kinds[server.kind]
	);
</script>

<article style:--glow={glow ?? worlds[server.picture].glow}>
	<div class="words">
		<div>
			<Status {server} />
			<h2><a href={pageOf(server)}>{server.name}</a> <span>{server.version}</span></h2>
			<p class="muted">{status.problem?.message ?? about}</p>
			<p class="port">{t.server.portShort(server.port)}</p>
		</div>
		{#if status.state === 'ONLINE'}
			<div class="players">
				{#if status.players.length}<Players names={status.players} size={28} />{/if}
				<span class="mono">
					{#if status.paused}
						{t.server.pausedShort}
					{:else if status.players.length}
						{t.server.playingCount(status.players.length)}
					{:else}
						{t.server.nobody}
					{/if}
				</span>
			</div>
		{:else if ['PREPARING', 'STARTING', 'GOING_BACK'].includes(status.state)}
			<Steps {server} />
		{:else if status.state === 'LEAVING'}
			<Leaving {server} />
		{:else}
			<Controls {server} />
		{/if}
	</div>
	<div class="island">
		<Island
			picture={server.picture}
			width={210}
			mood={moodOf(server)}
			names={status.players}
			bind:glow
		/>
	</div>
</article>

<style>
	article {
		display: flex;
		align-items: center;
		gap: 8px;
		overflow: clip;
		min-height: 316px;
		padding: 22px 20px 22px 24px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: radial-gradient(60% 95% at 80% 52%, var(--glow) 0%, var(--card) 100%);
	}

	.words {
		position: relative;
		z-index: 1;
		display: flex;
		flex: 1 1 200px;
		flex-direction: column;
		align-self: stretch;
		justify-content: space-between;
		gap: 16px;
		min-width: 0;
	}

	h2 {
		margin: 10px 0 4px;
		font-size: 28px;
		font-weight: 400;
		letter-spacing: -0.02em;
		overflow-wrap: anywhere;
	}

	h2 a {
		text-decoration: none;
	}

	h2 span {
		color: var(--text-dim);
	}

	.port {
		margin-top: 4px;
		color: var(--text-dim);
		font: 13px var(--mono);
	}

	.players {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 16px;
	}

	.island {
		flex: 0 1 210px;
		min-width: 0;
	}

	@media (max-width: 480px) {
		.island {
			flex-basis: 120px;
		}
	}
</style>
