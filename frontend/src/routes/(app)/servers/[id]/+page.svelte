<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { page } from '$app/state';
	import Recent from '#lib/activity/Recent.svelte';
	import { api, ask } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import Day from '#lib/servers/Day.svelte';
	import Players from '#lib/servers/Players.svelte';
	import Reach from '#lib/servers/Reach.svelte';
	import { ago } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Copy from '#lib/ui/Copy.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Tile from '#lib/ui/Tile.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';
	import { waitsFor } from '#lib/upgrades/words.ts';

	let { data } = $props();

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const status = $derived(server.status);
	const health = $derived(server.health);
	/** From 75% on, Chunkyard also asks the server whether it keeps up. */
	const processor = $derived.by(() => {
		if (!health) return undefined;
		if (health.processor >= 95) return { color: 'var(--bad)', words: t.server.processorFull };
		if (health.processor >= 75) return { color: 'var(--warning)', words: t.server.processorNearly };
		return { color: 'var(--good)', words: t.server.processorFine };
	});
	const upgrades = $derived(data.upgrades);
	const nextVersion = $derived(upgrades?.next?.version ?? upgrades?.newer[0]);
	/** How far the next version is, or what else there is to do about versions. */
	const progress = $derived.by(() => {
		if (!nextVersion) return upgrades?.last ? t.upgrade.undo : t.server.versions;
		const next = upgrades?.next;
		if (!next) return t.server.nextUnknown;
		if (next.ready) return t.server.nextReady;
		return t.server.nextWaits(waitsFor(server.kind, next.software ? next.missing : 0));
	});
	const lastBackup = $derived(data.backups?.[0] && ago(data.backups[0].at));

	let problem = $state('');
	let renewing: Dialog;

	async function renew() {
		renewing.close();
		problem = '';
		try {
			const path = { params: { path: { id: server.id } } };
			await ask(api.POST('/api/v1/servers/{id}/join-link', path));
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	// The server has another version, or went back to the one before.
	let before: string | undefined;
	$effect(() => {
		if (before !== undefined && before !== server.version + status.state) {
			invalidate('app:upgrades');
		}
		before = server.version + status.state;
	});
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
			<p class="muted">{t.server.nobodyNow}</p>
			<Button quiet href="{pageOf(server)}/players">{t.server.whoCanJoin}</Button>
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
	{#if data.modpack}
		{const { name, number, newer } = $derived(data.modpack)}
		<Tile name={t.server.modpack} value={number}>
			<p class="muted">{name}. {t.server.modpackMinecraft(server.version)}.</p>
			<Button quiet href="{pageOf(server)}/mods">
				{newer ? t.server.modpackNewer(newer.number) : t.attention.look}
			</Button>
		</Tile>
	{:else if upgrades}
		<Tile
			name={nextVersion ? t.server.nextVersion : t.server.minecraft}
			value={nextVersion ?? server.version}
		>
			{#if !nextVersion}<p class="muted">{t.server.newest}</p>{/if}
			{#if isAdmin()}
				<Button quiet href="{pageOf(server)}/upgrade">{progress}</Button>
			{:else if nextVersion}
				<p class="muted">{progress}</p>
			{/if}
		</Tile>
	{/if}
	{#if status.state === 'ONLINE'}
		<Tile
			name={t.server.processor}
			value={health ? t.server.percent(health.processor) : '…'}
			rest={health && t.server.processorOf}
		>
			{#if health && processor}
				<p class="verdict" style:color={processor.color}>{processor.words}</p>
				<p class="muted">
					{status.paused
						? t.server.processorPaused
						: t.server.processorText(health.speed, health.ofComputer)}
				</p>
			{:else}
				<p class="muted">{t.server.measuring}</p>
			{/if}
		</Tile>
	{/if}
	<Tile
		name={t.server.memory}
		value={health ? t.server.memoryUsed(health.memory) : t.server.gigabytes(server.memory)}
		rest={health && t.server.memoryOf(health.mostMemory)}
	>
		{#if health}
			<p class="verdict" style:color={health.memoryShort ? 'var(--warning)' : 'var(--good)'}>
				{health.memoryShort ? t.server.memoryShort : t.server.memoryFine}
			</p>
		{/if}
		<p class="muted">{t.server.memoryText(server.java)}</p>
	</Tile>
	<Tile name={t.server.joinPage} value={t.server.joinPageValue}>
		<p class="muted">
			{#if upgrades}{t.server.friendsNeed(upgrades.friends)}{/if}
			{t.server.joinPageText}
		</p>
		<div class="link">
			<Copy text={page.url.origin + server.joinPage} label={t.server.copyLink} />
			{#if isAdmin()}
				<Button quiet onclick={() => renewing.open()}>{t.server.newLink}</Button>
			{/if}
		</div>
		{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	</Tile>
	<Tile name={t.server.port} value={String(server.port)}>
		<p class="muted">{t.server.portText}</p>
		{#if isAdmin()}<Reach {server} />{/if}
	</Tile>
</div>
<div class="more">
	<Day {server} />
	<Recent server={server.id} />
</div>

<Dialog bind:this={renewing} title={t.server.renewing.title}>
	<p>{t.server.renewing.text}</p>
	{#snippet actions()}
		<Button onclick={renew}>{t.server.renewing.go}</Button>
		<Button main onclick={() => renewing.close()}>{t.server.renewing.stay}</Button>
	{/snippet}
</Dialog>

<style>
	.link {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 8px 16px;
	}

	.problem {
		color: var(--warning);
	}

	.tiles {
		display: grid;
		grid-template-columns: repeat(auto-fit, minmax(min(100%, 230px), 1fr));
		gap: 16px;
		margin-bottom: 16px;
	}

	.more {
		display: grid;
		grid-template-columns: repeat(auto-fit, minmax(min(100%, 400px), 1fr));
		gap: 16px;
		margin-top: 16px;
	}

	p {
		font-size: 13px;
	}

	.verdict {
		font-family: var(--mono);
	}
</style>
