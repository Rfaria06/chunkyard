<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { api, ask, type Backup, type Job } from '#lib/api/client.ts';
	import { describe } from '#lib/backups/describe.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import { sizeOf } from '#lib/size.ts';
	import { clock, dayOf, moment, shortDay } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Menu, { type MenuItem } from '#lib/ui/Menu.svelte';
	import Progress from '#lib/ui/Progress.svelte';
	import Worlds from '#lib/worlds/Worlds.svelte';
	import { nameOf } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const playing = $derived(server.status.players.length);
	const job = $derived(live.jobs.find((running) => running.server === server.id));
	/** Offers the way back for as long as nothing else was saved. */
	const undo = $derived.by(() => {
		const newest = data.backups[0];
		return !job && newest?.reason === 'BEFORE_GOING_BACK' && !newest.damaged ? newest : undefined;
	});
	const world = $derived(data.worlds.find(({ inUse }) => inUse));
	const isOther = (backup: Backup) => world !== undefined && backup.world !== world.id;
	const days = $derived(
		[...Map.groupBy(data.backups, ({ at }) => dayOf(at))].map(([day, backups]) => ({
			day,
			backups
		}))
	);

	let problem = $state('');
	let chosen = $state.raw<Backup>();
	let name = $state('');
	let confirmation: Dialog;
	let naming: Dialog;
	let deletion: Dialog;

	const failed = $derived(problem || (!job && data.lastJob?.end?.problem?.message));

	$effect(() => {
		if (live.ended?.server === data.server.id) {
			invalidate('app:backups');
		}
	});

	function choose(backup: Backup, dialog: Dialog) {
		chosen = backup;
		name = backup.name ?? '';
		dialog.open();
	}

	async function run(request: () => Promise<Job | unknown>) {
		problem = '';
		try {
			await request();
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	const pathTo = (backup: Backup) => ({
		params: { path: { id: server.id, backup: backup.id } }
	});

	const backUp = () =>
		run(async () => {
			const path = { params: { path: { id: server.id } } };
			live.putJob(await ask(api.POST('/api/v1/servers/{id}/backups', path)));
		});

	const stop = (running: Job) =>
		run(() => ask(api.POST('/api/v1/jobs/{id}/stop', { params: { path: { id: running.id } } })));

	const goBack = (backup: Backup) =>
		run(async () => {
			confirmation.close();
			const path = pathTo(backup);
			live.putJob(await ask(api.POST('/api/v1/servers/{id}/backups/{backup}/restore', path)));
		});

	const rename = (backup: Backup, name?: string) =>
		run(async () => {
			naming.close();
			const request = { ...pathTo(backup), body: { name } };
			await ask(api.PUT('/api/v1/servers/{id}/backups/{backup}/name', request));
			await invalidate('app:backups');
		});

	const remove = (backup: Backup) =>
		run(async () => {
			deletion.close();
			await ask(api.DELETE('/api/v1/servers/{id}/backups/{backup}', pathTo(backup)));
			await invalidate('app:backups');
		});

	function menu(backup: Backup): MenuItem[] {
		return [
			{
				name: t.world.download,
				icon: 'download',
				href: `/api/v1/servers/${server.id}/backups/${backup.id}/download`,
				download: t.world.downloadName(server.name, shortDay(backup.at), clock(backup.at))
			},
			{
				name: backup.name ? t.world.rename : t.world.keep,
				icon: backup.name ? 'edit' : 'keep',
				run: () => choose(backup, naming)
			},
			...(backup.name
				? [{ name: t.world.stopKeeping, icon: 'keep' as const, run: () => rename(backup) }]
				: []),
			{ name: t.world.delete, icon: 'delete', run: () => choose(backup, deletion) }
		];
	}
</script>

<div class="page">
	<header>
		<div>
			<h1>
				{!data.backups.length ? t.world.empty : isAdmin() ? t.world.title : t.world.titleHelper}
			</h1>
			<p class="muted">
				{!data.backups.length
					? t.world.emptyText(data.hours)
					: isAdmin()
						? t.world.text
						: t.world.textHelper}
			</p>
		</div>
		{#if isAdmin()}
			<Button main disabled={job !== undefined} onclick={backUp}>{t.world.backUpNow}</Button>
		{/if}
	</header>

	{#if failed}<p class="problem" role="alert">{failed}</p>{/if}

	{#if job?.kind === 'BACK_UP' || job?.kind === 'DELETE_WORLD'}
		<section class="notice" aria-live="polite">
			<div class="running">
				<p>
					{job.kind === 'BACK_UP' ? t.world.backingUp : t.worlds.savingBefore}
					<span class="mono">{t.server.steps.percent(job.percent)}</span>
				</p>
				<Progress percent={job.percent} label={t.world.backUpNow} />
			</div>
			{#if isAdmin()}<Button quiet onclick={() => stop(job)}>{t.world.stop}</Button>{/if}
		</section>
	{:else if undo && isAdmin()}
		<section class="notice">
			<p>{t.world.wentBack(server.name, moment(undo.wentTo ?? undo.at))}</p>
			<Button onclick={() => choose(undo, confirmation)}>{t.world.undo}</Button>
		</section>
	{/if}

	<div class="columns">
		<div class="days">
			{#each days as { day, backups } (day)}
				<section>
					<h2>{day}</h2>
					<ul>
						{#each backups as backup (backup.id)}
							<li>
								<time class="mono" datetime={backup.at}>{clock(backup.at)}</time>
								<p>
									{describe(backup)}
									{#if isOther(backup)}<span class="badge">{nameOf(backup.worldName)}</span>{/if}
									{#if backup.version !== server.version && backup.reason !== 'BEFORE_UPGRADE'}
										<span class="badge">{backup.version}</span>
									{/if}
									{#if backup.name}<span class="badge">{t.world.kept}</span>{/if}
									{#if backup.damaged}<span class="badge bad">{t.world.damaged}</span>{/if}
									<span class="mono size">{sizeOf(backup.size)}</span>
								</p>
								{#if isAdmin()}
									<div class="actions">
										<Button
											disabled={backup.damaged || job !== undefined}
											onclick={() => choose(backup, confirmation)}
										>
											{t.world.goBack}
										</Button>
										<Menu label={t.world.more(moment(backup.at))} items={menu(backup)} />
									</div>
								{/if}
							</li>
						{/each}
					</ul>
				</section>
			{/each}
		</div>
		<Worlds {server} worlds={data.worlds} {job} />
	</div>
</div>

<Dialog bind:this={confirmation} title={chosen ? t.world.confirm.title(moment(chosen.at)) : ''}>
	<p>{t.world.confirm.text}</p>
	{#if chosen && world && isOther(chosen)}
		<p>{t.world.confirm.otherWorld(nameOf(chosen.worldName), nameOf(world.name))}</p>
	{/if}
	{#if chosen && chosen.version !== server.version}
		<p>{t.world.confirm.otherVersion(chosen.version)}</p>
	{/if}
	{#if playing}
		<p>{t.world.confirm.playing(playing)}</p>
	{:else if server.status.state === 'ONLINE'}
		<p>{t.world.confirm.online}</p>
	{/if}
	<p class="muted">{t.world.confirm.people}</p>
	{#snippet actions()}
		<Button onclick={() => chosen && goBack(chosen)}>{t.world.confirm.go}</Button>
		<Button main onclick={() => confirmation.close()}>{t.world.confirm.stay}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={naming} title={t.world.naming.title}>
	<p class="muted">{t.world.naming.text}</p>
	<form
		id="naming"
		onsubmit={(event) => {
			event.preventDefault();
			if (chosen) rename(chosen, name);
		}}
	>
		<input
			class="text"
			bind:value={name}
			aria-label={t.world.naming.name}
			placeholder={t.world.naming.example}
			maxlength="60"
			required
			autocomplete="off"
		/>
	</form>
	{#snippet actions()}
		<Button onclick={() => naming.close()}>{t.dialog.cancel}</Button>
		<Button main submit form="naming">{t.world.naming.save}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={deletion} title={chosen ? t.world.deleting.title(moment(chosen.at)) : ''}>
	<p>{t.world.deleting.text}</p>
	{#snippet actions()}
		<Button onclick={() => chosen && remove(chosen)}>{t.world.deleting.delete}</Button>
		<Button main onclick={() => deletion.close()}>{t.world.deleting.keep}</Button>
	{/snippet}
</Dialog>

<style>
	.page {
		display: flex;
		flex-direction: column;
		gap: 22px;
	}

	.columns {
		display: flex;
		flex-wrap: wrap;
		align-items: flex-start;
		gap: 22px 56px;
	}

	.days {
		display: flex;
		flex: 3 1 480px;
		flex-direction: column;
		gap: 22px;
		min-width: 0;
	}

	.columns > :global(aside) {
		flex: 1 1 280px;
		min-width: 0;
	}

	header {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 16px;
	}

	header div {
		display: flex;
		flex: 1 1 320px;
		flex-direction: column;
		gap: 6px;
	}

	h1 {
		font-size: 24px;
	}

	section {
		padding: 18px 22px 8px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	.notice {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 12px 24px;
		padding: 16px 22px;
	}

	.running {
		display: flex;
		flex: 1 1 260px;
		flex-direction: column;
		gap: 10px;
	}

	ul {
		margin: 10px 0 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 8px 20px;
		padding: 12px 0;
		border-top: 1px solid var(--line);
	}

	time {
		flex: 0 0 56px;
	}

	li p {
		display: flex;
		flex: 1 1 200px;
		flex-wrap: wrap;
		align-items: center;
		gap: 4px 12px;
		min-width: 0;
		overflow-wrap: anywhere;
	}

	.size {
		margin-left: auto;
	}

	.badge {
		padding: 3px 9px;
		border-radius: 7px;
		background: #2a2a2a;
		box-shadow: inset 0 0 0 1px #303030;
		font-size: 13px;
		white-space: nowrap;
	}

	.bad,
	.problem {
		color: var(--warning);
	}

	.actions {
		display: flex;
		align-items: center;
		gap: 4px;
	}

	@media (max-width: 760px) {
		.actions {
			justify-content: space-between;
			width: 100%;
		}
	}
</style>
