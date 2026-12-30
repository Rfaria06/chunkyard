<script lang="ts">
	import { invalidate } from '$app/navigation';
	import {
		api,
		ask,
		upload,
		type Mod,
		type ModCheck,
		type ModOffer,
		type Mods,
		type Refusal
	} from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import BringFiles from '#lib/mods/BringFiles.svelte';
	import Find from '#lib/mods/Find.svelte';
	import ServerModpack from '#lib/modpacks/ServerModpack.svelte';
	import ModPicture from '#lib/mods/ModPicture.svelte';
	import { plain } from '#lib/mods/news.ts';
	import { moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Menu, { type MenuItem } from '#lib/ui/Menu.svelte';

	let { data } = $props();

	const shownAtFirst = 10;

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const id = $derived(data.server.id);
	/** The newest answer, until the page is loaded again. */
	let list = $derived<Mods>(data.list);
	const words = $derived(t.mods.words[server.kind]);
	const now = $derived(server.status.state);
	const isOff = $derived(now === 'OFF' || now === 'FAILED');
	const playing = $derived(server.status.players.length);

	/** With the ones that are on their way, but without those that go. */
	const count = $derived(list.mods.filter(({ waiting }) => waiting !== 'REMOVE').length);
	const softwareReady = $derived(list.newBuild && !list.newBuild.waiting);
	const updates = $derived(
		list.mods.filter(({ update }) => update).length + (softwareReady ? 1 : 0)
	);
	const changes = $derived(
		list.mods.filter(({ waiting }) => waiting).length || (list.waiting ? 1 : 0)
	);
	/** What needs a look comes first. */
	const sorted = $derived(
		[...list.mods].sort(
			(one, other) =>
				Number(!!other.waiting) - Number(!!one.waiting) ||
				Number(!!other.update) - Number(!!one.update)
		)
	);
	const there = $derived(
		new Set(list.mods.flatMap(({ project, waiting }) => (waiting !== 'REMOVE' && project) || []))
	);

	/** A modpack from somebody else is not ours to pass on, and friends install no plugins. */
	const sharable = $derived(
		['FABRIC', 'NEOFORGE', 'FORGE'].includes(server.kind) &&
			!data.modpack &&
			!!list.build &&
			list.mods.some(({ on, waiting }) => on && waiting !== 'ADD')
	);

	let problem = $state('');
	let busy = $state(false);
	let showingAll = $state(false);
	let adding = $state<string>();
	let percent = $state<number>();
	let dropping = $state(false);
	let chosen = $state.raw<Mod>();
	let news = $state('');
	let conflict = $state.raw<{ name: string; others: string[] }>();
	/** What only a person can download, for a mod that they want, and what happens when all of it is there. */
	let byHand = $state.raw<{
		name: string;
		project: string;
		files: ModCheck['byHand'];
		goOn: () => void;
	}>();
	let byHandProblem = $state('');
	let newsDialog: Dialog;
	let removal: Dialog;
	let conflictDialog: Dialog;
	let byHandDialog: Dialog;
	let files = $state<HTMLInputElement>();

	const rows = $derived(showingAll ? sorted : sorted.slice(0, Math.max(shownAtFirst, changes)));

	$effect(() => {
		if (live.ended?.server === data.server.id && live.ended.kind === 'LOOK_FOR_UPDATES') {
			invalidate('app:mods');
		}
	});

	/** The page may be loading what was there before, and that must not have the last word. */
	function show(newest: Mods) {
		list = newest;
		invalidate('app:mods');
	}

	/** @param bring what to do if somebody has to download something first */
	async function run(request: () => Promise<Mods>, bring?: () => Promise<void>) {
		problem = '';
		busy = true;
		try {
			show(await request());
			live.refresh();
			return true;
		} catch (failure) {
			if (bring && (failure as Refusal).code === 'mod_by_hand') {
				await bring();
			} else {
				problem = (failure as Error).message;
			}
			return false;
		} finally {
			busy = false;
		}
	}

	const path = $derived({ params: { path: { id } } });
	const pathTo = (mod: Mod) => ({ params: { path: { id, mod: mod.id } } });

	async function add(offer: ModOffer) {
		adding = offer.project;
		problem = '';
		const project = offer.project;
		try {
			show(await ask(api.POST('/api/v1/servers/{id}/mods', { ...path, body: { project } })));
		} catch (failure) {
			if ((failure as Refusal).code === 'mod_conflict') {
				await explainConflict(offer);
			} else if ((failure as Refusal).code === 'mod_by_hand') {
				await askForFiles(offer.name, project, () => add(offer));
			} else {
				problem = (failure as Error).message;
			}
		} finally {
			adding = undefined;
		}
	}

	const giveMemory = (amount: number) =>
		run(async () => {
			const setting = { params: { path: { id, setting: 'MEMORY' as const } } };
			const body = { value: String(amount) };
			await ask(api.PUT('/api/v1/servers/{id}/settings/{setting}', { ...setting, body }));
			return ask(api.GET('/api/v1/servers/{id}/mods', path));
		});

	const checkOf = (project: string) =>
		ask(
			api.GET('/api/v1/servers/{id}/mods/check', { params: { path: { id }, query: { project } } })
		);

	async function askForFiles(name: string, project: string, goOn: () => void) {
		byHand = { name, project, files: (await checkOf(project)).byHand, goOn };
		byHandProblem = '';
		byHandDialog.open();
	}

	async function bring(chosen: File[]) {
		if (!byHand) return;
		byHandProblem = '';
		try {
			for (const file of chosen) {
				percent = 0;
				const check: ModCheck = await upload<ModCheck>(
					`/api/v1/servers/${id}/mods/by-hand?project=${encodeURIComponent(byHand.project)}`,
					'application/java-archive',
					file,
					(sent) => (percent = sent)
				);
				byHand = { ...byHand, files: check.byHand };
			}
		} catch (failure) {
			byHandProblem = (failure as Error).message;
		} finally {
			percent = undefined;
		}
		if (!byHand.files.length) {
			byHandDialog.close();
			byHand.goOn();
		}
	}

	async function explainConflict({ name, project }: ModOffer) {
		const check = await checkOf(project);
		conflict = { name, others: check.conflicts };
		conflictDialog.open();
	}

	async function send(file: File | undefined) {
		if (!file) return;
		percent = 0;
		const query = `?name=${encodeURIComponent(file.name)}`;
		await run(() =>
			upload<Mods>(
				`/api/v1/servers/${id}/mods/upload${query}`,
				'application/java-archive',
				file,
				(sent) => (percent = sent)
			)
		);
		percent = undefined;
		if (files) files.value = '';
	}

	const updateAll = () => run(() => ask(api.POST('/api/v1/servers/{id}/mods/update', path)));

	const updateSoftware = () =>
		run(() => ask(api.POST('/api/v1/servers/{id}/mods/software/update', path)));

	const update = (mod: Mod): Promise<boolean> =>
		run(
			() => ask(api.POST('/api/v1/servers/{id}/mods/{mod}/update', pathTo(mod))),
			() => askForFiles(mod.name, mod.project ?? '', () => update(mod))
		);

	const turn = (mod: Mod, on: boolean) =>
		run(() => ask(api.PUT('/api/v1/servers/{id}/mods/{mod}/on', { ...pathTo(mod), body: { on } })));

	const undo = (mod: Mod) =>
		run(() => ask(api.DELETE('/api/v1/servers/{id}/mods/{mod}/change', pathTo(mod))));

	const leaveAll = () => run(() => ask(api.DELETE('/api/v1/servers/{id}/mods/changes', path)));

	const tryAgain = () => run(() => ask(api.POST('/api/v1/servers/{id}/mods/changes/retry', path)));

	const remove = (mod: Mod) => {
		removal.close();
		return run(() => ask(api.DELETE('/api/v1/servers/{id}/mods/{mod}', pathTo(mod))));
	};

	/** What it added to the world goes with it, so that deserves a question. */
	function askToRemove(mod: Mod) {
		if (mod.friends === 'NEED_IT') {
			chosen = mod;
			removal.open();
		} else {
			remove(mod);
		}
	}

	async function readNews(mod: Mod) {
		chosen = mod;
		problem = '';
		try {
			const answer = await ask(api.GET('/api/v1/servers/{id}/mods/{mod}/news', pathTo(mod)));
			news = plain(answer.text);
			newsDialog.open();
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	async function start() {
		problem = '';
		try {
			const action = isOff ? 'start' : 'restart';
			await ask(api.POST(`/api/v1/servers/{id}/${action}`, path));
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	function menu(mod: Mod): MenuItem[] {
		const items: MenuItem[] = [];
		if (mod.update && isAdmin()) {
			items.push({ name: t.mods.whatIsNew, icon: 'news', run: () => readNews(mod) });
		}
		if (mod.page) {
			items.push({ name: t.mods.about, icon: 'open', href: mod.page, outside: true });
		}
		if (isAdmin() && !mod.waiting && !mod.neededBy.length) {
			if (mod.update && !mod.outdated) {
				items.push({
					name: mod.on ? t.mods.turnOff : t.mods.turnOn,
					icon: 'off',
					run: () => turn(mod, !mod.on)
				});
			}
			if (mod.outdated && !mod.update) {
				items.push({ name: t.mods.tryAnyway, icon: 'off', run: () => turn(mod, true) });
			}
			if (!mod.packed) {
				items.push({ name: t.mods.remove, icon: 'delete', run: () => askToRemove(mod) });
			}
		}
		return items;
	}

	function versionOf({ waiting, next, update, on, outdated, packed, project }: Mod) {
		if (waiting) {
			return waiting === 'UPDATE' ? t.mods.waiting.UPDATE(next ?? '') : t.mods.waiting[waiting];
		}
		if (outdated && !update) return t.mods.outdated(server.version);
		if (!on && !outdated) return t.mods.turnedOff;
		if (update) return t.mods.updateReady;
		if (packed) return t.mods.packed;
		return project ? t.mods.current : t.mods.unknown;
	}

	function drop(event: DragEvent) {
		event.preventDefault();
		dropping = false;
		send(event.dataTransfer?.files[0]);
	}
</script>

<div
	class="page"
	role="region"
	aria-label={t.mods.tab(words)}
	ondragover={(event) => {
		event.preventDefault();
		dropping = true;
	}}
	ondragleave={() => (dropping = false)}
	ondrop={(event) => (isAdmin() ? drop(event) : event.preventDefault())}
>
	<header>
		<div>
			<h1>
				{count ? t.mods.count(count, words) : t.mods.none(words)}
				{#if updates}<span>{t.mods.haveUpdates(updates)}</span>{/if}
			</h1>
			<p class="muted">
				{#if !count && data.modpack}
					{t.modpack.notYet}
				{:else if !count}
					{t.mods.noneText}
				{:else if !updates && !data.modpack?.newer && list.lookedAt && !list.waiting}
					{t.mods.upToDate(moment(list.lookedAt))}
				{:else}
					{t.mods.text}
				{/if}
			</p>
		</div>
		{#if updates && isAdmin()}
			<Button main={!list.waiting} disabled={busy} onclick={updateAll}>
				{t.mods.updateAll(updates)}
			</Button>
		{/if}
	</header>

	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}

	{#if data.modpack}
		<ServerModpack {server} modpack={data.modpack} onchange={() => invalidate('app:mods')} />
	{/if}

	{#if list.setback}
		{const setback = $derived(list.setback)}
		<section class="notice" role="alert">
			<div class="words">
				<p class="problem">
					{#if setback.takenBack}
						{t.mods.setback.takenBack(server.name)}
					{:else if setback.problem.code === 'mods_keep_it_down'}
						{t.mods.setback.notStarted(server.name)}
					{:else}
						{t.mods.setback.notMade(server.name)}
						{setback.problem.message}
					{/if}
				</p>
				{#if setback.said.length}
					<p>{t.mods.setback.said}</p>
					<ul>
						{#each setback.said as line (line)}<li>{line}</li>{/each}
					</ul>
				{/if}
				{#if setback.takenBack}
					<p class="muted">{t.mods.setback.whatNow}</p>
				{:else if setback.problem.code === 'mods_keep_it_down'}
					<p class="muted">{t.mods.setback.whatNowNew}</p>
				{/if}
			</div>
			<div class="buttons">
				{#if !isAdmin()}
					<!-- Only an admin can do something about it. -->
				{:else if list.stopped}
					<Button disabled={busy} onclick={tryAgain}>{t.mods.setback.tryAgain}</Button>
					<Button main disabled={busy} onclick={leaveAll}>{t.mods.leaveAll}</Button>
				{:else if !setback.takenBack && setback.problem.code === 'mods_keep_it_down'}
					<Button href="/servers/{id}/console">{t.server.openConsole}</Button>
				{/if}
			</div>
		</section>
	{/if}

	{#if list.notLoaded.length && !isOff}
		<section class="notice" role="alert">
			<div class="words">
				<p class="problem">{t.mods.notLoaded(server.name, words)}</p>
				<ul>
					{#each list.notLoaded as { name, reason } (name)}
						<li>
							<b>{name}</b>{#if reason}. {reason}{/if}
						</li>
					{/each}
				</ul>
			</div>
		</section>
	{/if}

	{#if list.waiting && !list.stopped}
		<section class="notice" aria-live="polite">
			<div class="words">
				<p>{t.mods.changes(changes, isOff)}</p>
				<p class="muted">
					{#if playing}
						{t.serverSettings.waitingPlaying(playing)}
					{:else}
						{list.build ? t.mods.changesText : t.mods.firstText}
					{/if}
				</p>
			</div>
			<div class="buttons">
				{#if isAdmin()}
					<Button quiet disabled={busy} onclick={leaveAll}>{t.mods.leaveAll}</Button>
				{/if}
				<Button main disabled={busy || !(isOff || now === 'ONLINE')} onclick={start}>
					{isOff ? t.mods.start : t.mods.restart}
				</Button>
			</div>
		</section>
	{/if}

	{#if list.moreMemory && isAdmin()}
		{const memory = $derived(t.server.gigabytes(list.moreMemory))}
		<section class="notice">
			<div class="words">
				<p>{t.mods.moreMemory(memory, t.mods.count(count, words))}</p>
				<p class="muted">{t.mods.moreMemoryText}</p>
			</div>
			<Button disabled={busy} onclick={() => giveMemory(list.moreMemory!)}>
				{t.mods.giveIt(memory)}
			</Button>
		</section>
	{/if}

	{#if isAdmin()}
		<Find
			{server}
			sources={data.sources}
			suggest={!list.mods.length && !data.modpack}
			{there}
			{adding}
			onadd={add}
		/>

		<div class="upload">
			<input
				bind:this={files}
				type="file"
				accept=".jar"
				id="file"
				disabled={percent !== undefined}
				onchange={() => send(files?.files?.[0])}
			/>
			<label for="file">
				{#if percent !== undefined}
					{t.mods.uploading}
					<span class="mono">{t.server.steps.percent(percent)}</span>
				{:else}
					{dropping ? t.mods.drop : t.mods.upload}
				{/if}
			</label>
		</div>

		{#if sharable}
			<p class="share">
				<a href="/api/v1/servers/{id}/mods/pack" download="{server.name}.mrpack">{t.mods.share}</a>
				<span class="muted">{t.mods.shareText}</span>
			</p>
		{/if}
	{/if}

	{#if list.mods.length || softwareReady}
		<div class="table">
			<table>
				<thead>
					<tr>
						<th scope="col" class="mono">{t.mods.columns.installed}</th>
						<th scope="col" class="mono">{t.mods.columns.friends}</th>
						<th scope="col" class="mono">{t.mods.columns.version}</th>
						<th scope="col"><span class="hidden">{t.mods.columns.action}</span></th>
					</tr>
				</thead>
				<tbody>
					{#if list.newBuild && softwareReady && isAdmin()}
						<tr>
							<th scope="row">
								<span class="mod">
									<ModPicture name={t.mods.software[server.kind]} />
									<span>
										{t.mods.software[server.kind]}
										<small>{t.mods.loads(words)}</small>
									</span>
								</span>
							</th>
							<td>{t.mods.friends.NOTHING}</td>
							<td>{t.mods.updateReady}<small>{list.build} → {list.newBuild.name}</small></td>
							<td>
								<span class="actions">
									<Button disabled={busy} onclick={updateSoftware}>{t.mods.update}</Button>
								</span>
							</td>
						</tr>
					{/if}
					{#each rows as mod (mod.id)}
						<tr class={{ off: !mod.on && !mod.waiting }}>
							<th scope="row">
								<span class="mod">
									<ModPicture name={mod.name} project={mod.project} />
									<span>
										{mod.name}
										{#if mod.neededBy.length}
											<small>{t.mods.neededBy(mod.neededBy)}</small>
										{/if}
									</span>
								</span>
							</th>
							<td>{t.mods.friends[mod.friends]}</td>
							<td class={{ waiting: mod.waiting }}>
								{versionOf(mod)}
								<small>
									{#if mod.waiting}
										{isOff ? t.mods.withNextStart : t.mods.afterRestart}
									{:else if mod.update}
										{mod.number} → {mod.update.number}
									{:else}
										{mod.number}
									{/if}
								</small>
							</td>
							<td>
								<span class="actions">
									{#if !isAdmin()}
										<!-- Helpers can only see what is there. -->
									{:else if mod.waiting === 'ADD' && mod.neededBy.length}
										<!-- It goes on its own if the other one is not wanted anymore. -->
									{:else if mod.waiting}
										<Button quiet disabled={busy} onclick={() => undo(mod)}>{t.mods.undo}</Button>
									{:else if mod.update}
										<Button disabled={busy} onclick={() => update(mod)}>{t.mods.update}</Button>
									{:else if !mod.outdated && (!mod.neededBy.length || !mod.on)}
										<Button quiet disabled={busy} onclick={() => turn(mod, !mod.on)}>
											{mod.on ? t.mods.turnOff : t.mods.turnOn}
										</Button>
									{/if}
									{#if menu(mod).length}
										<Menu label={t.mods.menu(mod.name)} items={menu(mod)} />
									{/if}
								</span>
							</td>
						</tr>
					{/each}
				</tbody>
			</table>
		</div>
		{#if rows.length < sorted.length}
			<Button onclick={() => (showingAll = true)}>
				{t.mods.showMore(sorted.length - rows.length)}
			</Button>
		{/if}
	{/if}
</div>

<Dialog bind:this={byHandDialog} title={byHand ? t.mods.byHand.title(byHand.name) : ''}>
	{#if byHand}
		<p>{t.mods.byHand.text(byHand.files.length)}</p>
		<BringFiles files={byHand.files} {percent} disabled={percent !== undefined} onchoose={bring} />
		{#if byHandProblem}<p class="problem" role="alert">{byHandProblem}</p>{/if}
	{/if}
	{#snippet actions()}
		<Button onclick={() => byHandDialog.close()}>{t.mods.byHand.later}</Button>
	{/snippet}
</Dialog>

<Dialog
	bind:this={newsDialog}
	title={chosen ? t.mods.news.title(chosen.name, chosen.update?.number ?? '') : ''}
>
	<p class="news">{news || t.mods.news.empty}</p>
	{#snippet actions()}
		<Button onclick={() => newsDialog.close()}>{t.mods.news.later}</Button>
		<Button
			main
			onclick={() => {
				newsDialog.close();
				if (chosen) update(chosen);
			}}
		>
			{t.mods.update}
		</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={removal} title={chosen ? t.mods.removing.title(chosen.name) : ''}>
	<p>{t.mods.removing.text}</p>
	{#snippet actions()}
		<Button onclick={() => chosen && remove(chosen)}>{t.mods.removing.remove}</Button>
		<Button main onclick={() => removal.close()}>{t.mods.removing.keep}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={conflictDialog} title={conflict ? t.mods.conflict.title(conflict.name) : ''}>
	<p>{conflict && t.mods.conflict.text(conflict.name, conflict.others)}</p>
	{#snippet actions()}
		<Button main onclick={() => conflictDialog.close()}>{t.mods.conflict.close}</Button>
	{/snippet}
</Dialog>

<style>
	.page {
		display: flex;
		flex-direction: column;
		gap: 22px;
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

	h1 span {
		color: var(--text-dim);
	}

	.problem {
		color: var(--warning);
	}

	.notice {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 12px 24px;
		padding: 16px 22px;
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

	.words ul {
		margin: 0;
		padding-left: 18px;
	}

	b {
		font-weight: 500;
	}

	.buttons {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 10px 16px;
	}

	.upload {
		margin-top: -8px;
	}

	.upload input {
		position: absolute;
		width: 1px;
		height: 1px;
		opacity: 0;
	}

	.share {
		display: flex;
		flex-wrap: wrap;
		gap: 2px 14px;
		margin-top: -8px;
		font-size: 13px;
	}

	.share a,
	.upload label {
		color: #c4c4c4;
		font-size: 13px;
		font-weight: 500;
		text-decoration: underline;
		text-decoration-color: #555;
		text-underline-offset: 4px;
		cursor: pointer;
	}

	.share a:hover,
	.upload label:hover {
		color: var(--text);
	}

	.upload input:focus-visible + label {
		outline: 3px solid var(--text);
		outline-offset: 2px;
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
		padding: 12px 12px 12px 0;
		border-bottom: 1px solid var(--line);
		text-align: left;
	}

	thead th {
		padding: 10px 12px 10px 0;
	}

	tbody tr:last-child > * {
		border-bottom: 0;
	}

	th:first-child {
		width: 38%;
	}

	th:nth-child(2) {
		width: 22%;
	}

	.hidden {
		position: absolute;
		overflow: hidden;
		width: 1px;
		height: 1px;
		clip-path: inset(50%);
	}

	.mod {
		display: flex;
		align-items: center;
		gap: 12px;
		font-weight: 500;
		overflow-wrap: anywhere;
	}

	small {
		display: block;
		color: var(--text-muted);
		font-size: 13px;
		font-weight: 400;
		overflow-wrap: anywhere;
	}

	.off .mod,
	.off td {
		color: var(--text-dim);
	}

	.waiting {
		color: var(--warning);
	}

	.actions {
		display: flex;
		align-items: center;
		justify-content: flex-end;
		gap: 12px;
	}

	.news {
		overflow-y: auto;
		max-height: 50vh;
		overflow-wrap: anywhere;
		white-space: pre-wrap;
	}

	/* A table does not fit on a phone, so every mod becomes a block of its own. */
	@media (max-width: 760px) {
		thead {
			display: none;
		}

		tr {
			display: grid;
			grid-template-columns: 1fr auto;
			align-items: center;
			gap: 8px 16px;
			padding: 14px 0;
			border-bottom: 1px solid var(--line);
		}

		tbody tr:last-child {
			border-bottom: 0;
		}

		th,
		td {
			padding: 0;
			border: 0;
		}

		tbody th:first-child {
			grid-column: 1 / -1;
			width: auto;
		}

		td:last-child {
			grid-row: 2 / span 2;
			grid-column: 2;
		}
	}
</style>
