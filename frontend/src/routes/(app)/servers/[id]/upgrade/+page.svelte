<script lang="ts">
	import { goto, invalidate } from '$app/navigation';
	import { api, ask, type ModFit, type Upgrades } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import ModPicture from '#lib/mods/ModPicture.svelte';
	import { sizeOf } from '#lib/size.ts';
	import { moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Switch from '#lib/ui/Switch.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';

	let { data } = $props();

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const id = $derived(data.server.id);
	const now = $derived(server.status.state);
	const playing = $derived(server.status.players.length);
	/** The newest answer, until the page is loaded again. */
	let upgrades = $derived<Upgrades>(data.upgrades);
	const check = $derived(data.check);
	const words = $derived(t.mods.words[server.kind]);
	const software = $derived(t.mods.software[server.kind]);

	const missing = $derived(
		check?.mods.filter(({ fit }) => fit !== 'READY' && fit !== 'UNKNOWN') ?? []
	);
	const unknown = $derived(check?.mods.filter(({ fit }) => fit === 'UNKNOWN') ?? []);
	const ready = $derived(check?.mods.filter(({ fit }) => fit === 'READY').length ?? 0);
	const namesOf = (mods: ModFit[]) => mods.map(({ name }) => name);
	/** What is part of the world, and not only of how it plays. */
	const lost = $derived(missing.filter(({ friends }) => friends === 'NEED_IT'));

	let problem = $state('');
	let busy = $state(false);
	/** The version that somebody has just asked for, until it is clear what became of it. */
	let asked = $state<string>();
	const moving = $derived(asked ?? server.status.step?.version);
	const canStart = $derived(['ONLINE', 'OFF', 'FAILED'].includes(now));
	/** It did not start with the new version, and is not yet back with the old one. */
	let failed = $state(false);
	$effect(() => {
		if (server.status.step?.what === 'TAKE_BACK') {
			failed = true;
			asked = undefined;
		}
	});
	const returning = $derived(
		failed || live.jobs.some((job) => job.kind === 'GO_BACK' && job.server === id)
	);
	/** Nothing on this page counts until the server is back. */
	const settled = $derived(!moving && !returning);
	let confirmation: Dialog;
	let undoing: Dialog;

	// The server says itself how it went on.
	let before: string | undefined;
	$effect(() => {
		const state = `${server.version} ${now}`;
		if (before !== undefined && before !== state && canStart) {
			invalidate('app:upgrades').then(() => {
				asked = undefined;
				failed = false;
			});
		}
		before = state;
	});

	const path = $derived({ params: { path: { id } } });
	const pathTo = (version: string) => ({ params: { path: { id, version } } });

	async function run(request: () => Promise<unknown>) {
		problem = '';
		busy = true;
		try {
			await request();
			live.refresh();
		} catch (failure) {
			problem = (failure as Error).message;
		} finally {
			busy = false;
		}
	}

	const upgrade = (version: string) =>
		run(async () => {
			confirmation.close();
			asked = version;
			try {
				const body = { anyway: missing.length > 0 };
				const address = '/api/v1/servers/{id}/upgrades/{version}';
				await ask(api.POST(address, { ...pathTo(version), body }));
			} catch (failure) {
				asked = undefined;
				throw failure;
			}
		});

	const undo = () =>
		run(async () => {
			undoing.close();
			live.putJob(await ask(api.POST('/api/v1/servers/{id}/upgrades/undo', path)));
		});

	const remind = (version: string, on: boolean) =>
		run(async () => {
			const address = '/api/v1/servers/{id}/upgrades/{version}/reminder';
			upgrades = await ask(api.PUT(address, { ...pathTo(version), body: { on } }));
		});

	/** What can be checked may be another version then, so the page loads again. */
	const wantUnfinished = (on: boolean) =>
		run(async () => {
			const address = '/api/v1/servers/{id}/upgrades/unfinished';
			await ask(api.PUT(address, { ...path, body: { on } }));
			await invalidate('app:upgrades');
		});

	async function stay(version: string) {
		await remind(version, false);
		if (!problem) await goto(pageOf(server));
	}

	const choose = (version: string) => goto(`?version=${version}`, { replace: true, reset: false });

	function resultOf({ fit, others }: ModFit) {
		if (fit === 'NO_VERSION') return t.upgrade.fits.NO_VERSION(check?.version ?? '');
		return fit === 'NEEDS_OTHERS'
			? t.upgrade.fits.NEEDS_OTHERS(others)
			: t.upgrade.fits.CONFLICT(others);
	}
</script>

{#snippet good(text: string)}
	<span class="result"><i class="good"><Icon name="done" size={20} /></i>{text}</span>
{/snippet}

{#snippet bad(text: string)}
	<span class="result bad"><Icon name="tasks" size={20} />{text}</span>
{/snippet}

<div class="page">
	{#if upgrades.setback && settled}
		{const { version, why } = $derived(upgrades.setback)}
		<section class="notice" role="alert">
			<div class="words">
				<p class="bad">
					{#if why.takenBack}
						{t.upgrade.setback.takenBack(server.name, version, server.version)}
					{:else}
						{t.upgrade.setback.notMade(server.name, server.version)}
						{why.problem.message}
					{/if}
				</p>
				{#if why.said.length}
					<p>{t.mods.setback.said}</p>
					<ul>
						{#each why.said as line (line)}<li>{line}</li>{/each}
					</ul>
				{:else if why.takenBack}
					<p class="muted">{t.upgrade.setback.console}</p>
				{/if}
			</div>
			<div class="buttons">
				{#if why.takenBack}
					<Button href="{pageOf(server)}/console">{t.server.openConsole}</Button>
				{/if}
				{#if upgrades.newer.includes(version)}
					<Button disabled={busy} onclick={() => remind(version, false)}>
						{t.upgrade.setback.close}
					</Button>
				{/if}
			</div>
		</section>
	{/if}

	<div class="verdict">
		{#if moving}
			<h1>{t.upgrade.moving(server.name, moving)}</h1>
			<p>{t.upgrade.movingText}</p>
		{:else if returning}
			<h1>{t.upgrade.returning(server.name)}</h1>
			<p>{t.upgrade.returningText}</p>
		{:else if !check}
			<h1>{t.upgrade.newest(server.name)}</h1>
			<p>{t.upgrade.newestText}</p>
		{:else if !check.software}
			<h1>{t.upgrade.software(software, check.version)}</h1>
			<p>{t.upgrade.softwareText}</p>
		{:else if missing.length}
			<h1>{t.upgrade.missing(missing.length, check.version, words)}</h1>
			<p>{t.upgrade.missingText}</p>
		{:else if !check.enoughRoom}
			<h1>{t.upgrade.noRoom}</h1>
			<p>{t.upgrade.noRoomText}</p>
		{:else}
			<h1>{t.upgrade.ready(server.name, check.version)}</h1>
			<p>{t.upgrade.readyText}</p>
		{/if}
		{#if check && !check.finished && settled}
			<p class="bad">{t.upgrade.notFinished(check.version)}</p>
		{/if}
		{#if problem}<p class="bad" role="alert">{problem}</p>{/if}
		{#if check && settled}
			<div class="buttons">
				{#if check.ready && check.enoughRoom}
					<Button main disabled={busy || !canStart} onclick={() => confirmation.open()}>
						{t.upgrade.upgrade}
					</Button>
					<Button disabled={busy} onclick={() => stay(check.version)}>
						{t.upgrade.stay(server.version)}
					</Button>
				{:else if check.ready}
					<Button main disabled={busy} onclick={() => invalidate('app:upgrades')}>
						{t.upgrade.checkAgain}
					</Button>
				{:else}
					<Button main href={pageOf(server)}>{t.upgrade.keepWaiting}</Button>
					{#if check.software && check.enoughRoom}
						<Button disabled={busy || !canStart} onclick={() => confirmation.open()}>
							{t.upgrade.without(missing.length)}
						</Button>
					{/if}
				{/if}
				{#if upgrades.newer.length > 1}
					<label>
						<span class="muted">{t.upgrade.version}</span>
						<select
							value={check.version}
							onchange={({ currentTarget }) => choose(currentTarget.value)}
						>
							{#each upgrades.newer as version (version)}<option>{version}</option>{/each}
						</select>
					</label>
				{/if}
			</div>
			{#if upgrades.next?.version === check.version}
				{#if !upgrades.reminder}
					<p class="muted reminder">
						{t.upgrade.silent(check.version)}
						<Button quiet disabled={busy} onclick={() => remind(check.version, true)}>
							{t.upgrade.remind}
						</Button>
					</p>
				{:else if !check.ready}
					<Button quiet disabled={busy} onclick={() => remind(check.version, false)}>
						{t.upgrade.silence(check.version)}
					</Button>
				{/if}
			{/if}
		{/if}
	</div>

	{#if check && settled}
		<div class="table">
			<table>
				<thead>
					<tr>
						{#each Object.values(t.upgrade.columns) as column (column)}
							<th scope="col" class="mono">{column}</th>
						{/each}
					</tr>
				</thead>
				<tbody>
					{#each missing as mod (mod.name)}
						<tr>
							<th scope="row">
								<span class="mod">
									<ModPicture name={mod.name} project={mod.project} />{mod.name}
								</span>
							</th>
							<td>{@render bad(resultOf(mod))}</td>
							<td>{mod.friends === 'NEED_IT' ? t.upgrade.loses : t.upgrade.turnedOff}</td>
						</tr>
					{/each}
					{#if !check.software}
						<tr>
							<th scope="row">{software}</th>
							<td>{@render bad(t.upgrade.fits.NO_VERSION(check.version))}</td>
							<td>{t.upgrade.softwareLate}</td>
						</tr>
					{/if}
					{#each unknown as mod (mod.name)}
						<tr>
							<th scope="row"><span class="mod"><ModPicture name={mod.name} />{mod.name}</span></th>
							<td>
								<span class="result">
									<i><Icon name="warning" size={20} /></i>{t.upgrade.fits.UNKNOWN}
								</span>
							</td>
							<td>{t.upgrade.unknownText}</td>
						</tr>
					{/each}
					{#if ready}
						<tr>
							<th scope="row">
								{t.upgrade.others(ready, ready === check.mods.length, words)}
							</th>
							<td>{@render good(t.upgrade.isReady)}</td>
							<td>{t.upgrade.together}</td>
						</tr>
					{/if}
					{#if check.software}
						<tr>
							<th scope="row">{t.upgrade.softwareAndJava(software)}</th>
							<td>{@render good(t.upgrade.isReady)}</td>
							<td>
								{check.java === server.java
									? t.upgrade.handled
									: t.upgrade.newJava(server.java, check.java)}
							</td>
						</tr>
					{/if}
					<tr>
						<th scope="row">{t.upgrade.disk}</th>
						{#if check.enoughRoom}
							<td>{@render good(t.upgrade.isReady)}</td>
							<td>{t.upgrade.free(sizeOf(check.free))}</td>
						{:else}
							<td>{@render bad(t.upgrade.full)}</td>
							<td>{t.upgrade.needs(sizeOf(check.needed), sizeOf(check.free))}</td>
						{/if}
					</tr>
					<tr>
						<th scope="row">{t.upgrade.games}</th>
						<td>{@render good(t.upgrade.gamesTold)}</td>
						<td>{t.upgrade.gamesMove(server.version, check.version)}</td>
					</tr>
				</tbody>
			</table>
		</div>
	{/if}

	{#if upgrades.last && settled}
		{const { from, at, by } = $derived(upgrades.last)}
		<section class="notice">
			<div class="words">
				<h2>{t.upgrade.later}</h2>
				<p class="muted">{t.upgrade.done(by ?? t.app, from, server.version, moment(at))}</p>
			</div>
			<Button disabled={busy || !canStart} onclick={() => undoing.open()}>{t.upgrade.undo}</Button>
		</section>
	{:else if check && !returning}
		<section class="notice">
			<div class="words">
				<h2>{t.upgrade.later}</h2>
				<p class="muted">{t.upgrade.laterText}</p>
			</div>
		</section>
	{/if}

	{#if settled}
		<section class="notice">
			<div class="words">
				<h2>{t.upgrade.unfinished.title}</h2>
				<p class="muted">{t.upgrade.unfinished.text}</p>
			</div>
			<Switch
				label={t.upgrade.unfinished.label}
				checked={upgrades.unfinished}
				disabled={busy}
				onchange={wantUnfinished}
			/>
		</section>
	{/if}
</div>

<Dialog bind:this={confirmation} title={check ? t.upgrade.confirm.title(check.version) : ''}>
	<p>{t.upgrade.confirm.text}</p>
	{#if check && !check.finished}<p class="bad">{t.upgrade.notFinished(check.version)}</p>{/if}
	{#if missing.length}<p>{t.upgrade.confirm.without(namesOf(missing))}</p>{/if}
	{#if lost.length}<p class="bad">{t.upgrade.confirm.loses(namesOf(lost))}</p>{/if}
	{#if playing}<p>{t.world.confirm.playing(playing)}</p>{/if}
	{#if check}<p>{t.upgrade.confirm.friends(check.version)}</p>{/if}
	<p class="muted">{t.upgrade.confirm.undo}</p>
	{#snippet actions()}
		<Button main={missing.length > 0} onclick={() => confirmation.close()}>
			{t.upgrade.confirm.later}
		</Button>
		<Button main={!missing.length} onclick={() => check && upgrade(check.version)}>
			{t.upgrade.upgrade}
		</Button>
	{/snippet}
</Dialog>

<Dialog
	bind:this={undoing}
	title={upgrades.last ? t.upgrade.undoing.title(upgrades.last.from) : ''}
>
	{#if upgrades.last}
		{const { from, playedMinutes } = $derived(upgrades.last)}
		<p>
			{playedMinutes ? t.upgrade.undoing.played(playedMinutes) : t.upgrade.undoing.notPlayed}
			{t.upgrade.undoing.text}
		</p>
		{#if playing}
			<p>{t.world.confirm.playing(playing)}</p>
		{:else if now === 'ONLINE'}
			<p>{t.world.confirm.online}</p>
		{/if}
		<p>{t.upgrade.undoing.friends(from)}</p>
	{/if}
	{#snippet actions()}
		<Button onclick={undo}>{t.world.confirm.go}</Button>
		<Button main onclick={() => undoing.close()}>{t.world.confirm.stay}</Button>
	{/snippet}
</Dialog>

<style>
	.page {
		display: flex;
		flex-direction: column;
		gap: 22px;
	}

	.verdict {
		display: flex;
		flex-direction: column;
		align-items: flex-start;
		gap: 14px;
	}

	.verdict > p {
		max-width: 62ch;
		font-size: 15px;
	}

	.reminder {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 0 12px;
	}

	.buttons,
	label {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 16px;
	}

	label {
		gap: 10px;
		font-size: 13px;
	}

	.notice {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 12px 24px;
		padding: 18px 22px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	.words {
		display: flex;
		flex: 1 1 320px;
		flex-direction: column;
		gap: 6px;
		min-width: 0;
		overflow-wrap: anywhere;
	}

	ul {
		margin: 0;
		padding-left: 18px;
	}

	.table {
		padding: 6px 22px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	table {
		width: 100%;
		border-spacing: 0;
	}

	th,
	td {
		width: 33%;
		padding: 12px 12px 12px 0;
		border-bottom: 1px solid var(--line);
		text-align: left;
	}

	thead th {
		padding: 10px 12px 10px 0;
	}

	tbody th {
		font-weight: 500;
	}

	tbody tr:last-child > * {
		border-bottom: 0;
	}

	.mod,
	.result {
		display: flex;
		align-items: center;
		gap: 12px;
		overflow-wrap: anywhere;
	}

	.result {
		gap: 8px;
	}

	i {
		display: flex;
		color: var(--text-muted);
	}

	.good {
		color: var(--good);
	}

	.bad {
		color: var(--warning);
	}

	.result.bad {
		font-weight: 500;
	}

	/* A table does not fit on a phone, so everything that was checked becomes a block of its own. */
	@media (max-width: 760px) {
		thead {
			display: none;
		}

		tr {
			display: flex;
			flex-direction: column;
			gap: 6px;
			padding: 14px 0;
			border-bottom: 1px solid var(--line);
		}

		tbody tr:last-child {
			border-bottom: 0;
		}

		th,
		td,
		tbody th {
			width: auto;
			padding: 0;
			border: 0;
		}

		td:last-child {
			color: var(--text-muted);
			font-size: 13px;
		}
	}
</style>
