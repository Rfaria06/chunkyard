<script lang="ts">
	import {
		api,
		ask,
		upload,
		type ModpackCheck,
		type Server,
		type ServerModpack
	} from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { plain } from '#lib/mods/news.ts';
	import { sizeOf } from '#lib/size.ts';
	import { moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import ModpackPicture from './ModpackPicture.svelte';

	type Props = { server: Server; modpack: ServerModpack; onchange: () => void };

	let { server, modpack, onchange }: Props = $props();

	const words = t.modpack;
	const now = $derived(server.status.state);
	const canStart = $derived(['ONLINE', 'OFF', 'FAILED'].includes(now));
	const playing = $derived(server.status.players.length);
	const path = $derived({ params: { path: { id: server.id } } });

	let problem = $state('');
	let busy = $state(false);
	let check = $state.raw<ModpackCheck>();
	let news = $state('');
	let percent = $state<number>();
	let updating: Dialog;
	let undoing: Dialog;
	let newsDialog: Dialog;
	let files = $state<HTMLInputElement>();

	/** The files that only a person can download, for the server itself or for its update. */
	const missing = $derived(modpack.missing.length ? modpack.missing : (check?.missing ?? []));
	/** What somebody has added and cannot come along. */
	const left = $derived(
		check?.mods.filter(({ fit }) => fit !== 'READY' && fit !== 'UNKNOWN').map(({ name }) => name) ??
			[]
	);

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
			onchange();
		}
	}

	const askToUpdate = () =>
		run(async () => {
			check = await ask(api.GET('/api/v1/servers/{id}/modpack/update', path));
			if (!check.missing.length) updating.open();
		});

	const update = () =>
		run(async () => {
			updating.close();
			await ask(api.POST('/api/v1/servers/{id}/modpack/update', path));
			check = undefined;
		});

	const undo = () =>
		run(async () => {
			undoing.close();
			live.putJob(await ask(api.POST('/api/v1/servers/{id}/modpack/update/undo', path)));
		});

	const remind = (on: boolean) =>
		run(() =>
			ask(api.PUT('/api/v1/servers/{id}/modpack/update/reminder', { ...path, body: { on } }))
		);

	const readNews = () =>
		run(async () => {
			const answer = await ask(api.GET('/api/v1/servers/{id}/modpack/update/news', path));
			news = plain(answer.text);
			newsDialog.open();
		});

	const start = () => run(() => ask(api.POST('/api/v1/servers/{id}/start', path)));

	const bring = (chosen: FileList | null | undefined) =>
		run(async () => {
			try {
				for (const file of chosen ?? []) {
					percent = 0;
					await upload(
						`/api/v1/servers/${server.id}/modpack/files?name=${encodeURIComponent(file.name)}`,
						'application/octet-stream',
						file,
						(sent) => (percent = sent)
					);
				}
				if (check) check = await ask(api.GET('/api/v1/servers/{id}/modpack/update', path));
			} finally {
				percent = undefined;
				if (files) files.value = '';
			}
		});
</script>

{#if modpack.setback}
	{const { version, why } = $derived(modpack.setback)}
	<section role="alert">
		<div class="words">
			<p class="problem">
				{why.takenBack
					? words.setback.takenBack(server.name, version, modpack.number)
					: `${words.setback.notMade(server.name, modpack.number)} ${why.problem.message}`}
			</p>
			{#if why.said.length}
				<p>{t.mods.setback.said}</p>
				<ul>
					{#each why.said as line (line)}<li>{line}</li>{/each}
				</ul>
			{/if}
		</div>
		<div class="buttons">
			{#if why.takenBack}
				<Button href="/servers/{server.id}/console">{t.server.openConsole}</Button>
			{/if}
			<Button disabled={busy} onclick={() => remind(false)}>{words.setback.close}</Button>
		</div>
	</section>
{/if}

<section aria-label={words.label}>
	<ModpackPicture {modpack} size={64} />
	<div class="words">
		<h2>
			<a href={modpack.page} target="_blank" rel="noreferrer">{modpack.name}</a>
			<span>{modpack.number}</span>
		</h2>
		<p class="muted">{modpack.installed ? words.text(modpack.mods) : words.notYet}</p>
		{#if modpack.leftOut.length}<p class="muted">{words.leftOut(modpack.leftOut)}</p>{/if}
		{#if modpack.last}
			<p class="muted">
				{words.done(modpack.last.by ?? t.app, modpack.last.from, moment(modpack.last.at))}
			</p>
		{/if}
		{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	</div>
	<div class="buttons">
		{#if modpack.last}
			<Button quiet disabled={busy || !canStart} onclick={() => undoing.open()}>
				{words.undo}
			</Button>
		{/if}
		{#if modpack.newer}
			<Button quiet disabled={busy} onclick={readNews}>{t.mods.whatIsNew}</Button>
			{#if modpack.reminder}
				<Button quiet disabled={busy} onclick={() => remind(false)}>
					{words.stay(modpack.number)}
				</Button>
			{/if}
			<Button main={modpack.reminder} disabled={busy || !canStart} onclick={askToUpdate}>
				{words.update(modpack.newer.number)}
			</Button>
		{/if}
	</div>

	{#if missing.length || percent !== undefined}
		<div class="missing">
			<p>{words.missing(missing.length)}</p>
			<ol>
				{#each missing as { file, page } (file)}
					<li>
						{#if page}
							<a href={page} target="_blank" rel="noreferrer">{file}</a>
						{:else}{file}{/if}
					</li>
				{/each}
			</ol>
			<input
				bind:this={files}
				type="file"
				id="modpack-files"
				multiple
				disabled={busy}
				onchange={() => bring(files?.files)}
			/>
			<label for="modpack-files">
				{#if percent === undefined}
					{words.bring}
				{:else}
					{t.mods.uploading} <span class="mono">{t.server.steps.percent(percent)}</span>
				{/if}
			</label>
		</div>
	{:else if !modpack.installed && (now === 'OFF' || now === 'FAILED')}
		<Button main disabled={busy} onclick={start}>{t.mods.start}</Button>
	{/if}
</section>

<Dialog bind:this={updating} title={check ? words.updating.title(modpack.name, check.number) : ''}>
	{#if check}
		{const differs = $derived(check.minecraft !== server.version)}
		<p>{words.updating.text}</p>
		{#if differs}<p>{words.updating.minecraft(server.version, check.minecraft)}</p>{/if}
		{#if left.length}<p class="problem">{words.updating.left(left)}</p>{/if}
		{#if !check.enoughRoom}
			<p class="problem">
				{t.upgrade.noRoom}
				{t.upgrade.needs(sizeOf(check.needed), sizeOf(check.free))}.
			</p>
		{/if}
		{#if playing}<p>{t.world.confirm.playing(playing)}</p>{/if}
		<p>{words.updating.friends(check.number)}</p>
		<p class="muted">{t.upgrade.confirm.undo}</p>
	{/if}
	{#snippet actions()}
		<Button onclick={() => updating.close()}>{t.upgrade.confirm.later}</Button>
		<Button main disabled={!check?.enoughRoom} onclick={update}>{t.mods.update}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={undoing} title={modpack.last ? words.undoing.title(modpack.last.from) : ''}>
	{#if modpack.last}
		{const { from, playedMinutes } = $derived(modpack.last)}
		<p>
			{playedMinutes ? t.upgrade.undoing.played(playedMinutes) : t.upgrade.undoing.notPlayed}
			{t.upgrade.undoing.text}
		</p>
		<p>{words.undoing.friends(from)}</p>
	{/if}
	{#snippet actions()}
		<Button onclick={undo}>{t.world.confirm.go}</Button>
		<Button main onclick={() => undoing.close()}>{t.world.confirm.stay}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={newsDialog} title="{modpack.name} {modpack.newer?.number ?? ''}">
	<p class="news">{news || t.mods.news.empty}</p>
	{#snippet actions()}
		<Button main onclick={() => newsDialog.close()}>{t.dialog.close}</Button>
	{/snippet}
</Dialog>

<style>
	section {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 14px 20px;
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

	h2 a {
		text-decoration: none;
	}

	h2 a:hover {
		text-decoration: underline;
	}

	h2 span {
		color: var(--text-dim);
	}

	.muted {
		font-size: 13px;
	}

	.problem {
		color: var(--warning);
	}

	ul,
	ol {
		margin: 0;
		padding-left: 18px;
	}

	.buttons {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 10px 16px;
	}

	.missing {
		display: flex;
		flex-basis: 100%;
		flex-direction: column;
		gap: 10px;
		padding-top: 14px;
		border-top: 1px solid var(--line);
	}

	.missing li {
		padding: 3px 0;
		overflow-wrap: anywhere;
	}

	input {
		position: absolute;
		width: 1px;
		height: 1px;
		opacity: 0;
	}

	label {
		align-self: flex-start;
		padding: 8px 14px;
		border: 1px solid #333;
		border-radius: 9px;
		background: linear-gradient(#262626, #1f1f1f);
		font-size: 13px;
		font-weight: 500;
		cursor: pointer;
	}

	input:focus-visible + label {
		outline: 3px solid var(--text);
		outline-offset: 2px;
	}

	.news {
		overflow-y: auto;
		max-height: 50vh;
		overflow-wrap: anywhere;
		white-space: pre-wrap;
	}
</style>
