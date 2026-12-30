<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { api, ask, upload, type Job, type Server, type World } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import { sizeOf } from '#lib/size.ts';
	import Button from '#lib/ui/Button.svelte';
	import Choice from '#lib/ui/Choice.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Menu, { type MenuItem } from '#lib/ui/Menu.svelte';
	import Progress from '#lib/ui/Progress.svelte';
	import Picture from './World.svelte';
	import { nameOf, worlds as looks } from './worlds.ts';

	let { server, worlds, job }: { server: Server; worlds: World[]; job?: Job } = $props();

	const inUse = $derived(worlds.find((world) => world.inUse));
	const others = $derived(worlds.filter((world) => !world.inUse));
	const playing = $derived(server.status.players.length);
	const isOff = $derived(['OFF', 'FAILED'].includes(server.status.state));

	let problem = $state('');
	let kind = $state('new');
	let name = $state('');
	let seed = $state('');
	let files = $state<FileList>();
	/** How much of the file has arrived, or nothing while none is sent. */
	let percent = $state<number>();
	let busy = $state(false);
	let chosen = $state.raw<World>();

	let adding: Dialog;
	let switching: Dialog;
	let naming: Dialog;
	let deletion: Dialog;

	// Minecraft creates a new world while it starts, and says when it was played when it ends.
	const now = $derived(server.status.state);
	let before: string | undefined;
	$effect(() => {
		if (before !== undefined && before !== now && ['ONLINE', 'OFF'].includes(now)) {
			invalidate('app:worlds');
		}
		before = now;
	});

	const id = $derived(server.id);
	const pathTo = (world: World) => ({ params: { path: { id, world: world.id } } });

	function choose(world: World, dialog: Dialog) {
		chosen = world;
		name = nameOf(world.name);
		problem = '';
		dialog.open();
	}

	function startAdding() {
		kind = 'new';
		name = '';
		seed = '';
		files = undefined;
		problem = '';
		adding.open();
	}

	/** Most people name the file after the world. */
	function nameAfterFile() {
		name = (files?.[0]?.name ?? '').replace(/\.zip$/i, '').slice(0, 40);
	}

	/** Returns whether it worked. What went wrong is shown where the person is looking. */
	async function run(request: () => Promise<unknown>) {
		problem = '';
		busy = true;
		try {
			await request();
			await invalidate('app:worlds');
			return true;
		} catch (failure) {
			problem = (failure as Error).message;
			return false;
		} finally {
			busy = false;
			percent = undefined;
		}
	}

	async function add(event: SubmitEvent) {
		event.preventDefault();
		let added: World | undefined;
		const file = files?.[0];
		const worked = await run(async () => {
			if (kind === 'upload' && file) {
				percent = 0;
				const wish = name.trim() ? `?name=${encodeURIComponent(name.trim())}` : '';
				const path = `/api/v1/servers/${id}/worlds/upload${wish}`;
				added = await upload<World>(path, 'application/zip', file, (sent) => (percent = sent));
			} else {
				const body = { name, seed: seed || undefined };
				const path = { params: { path: { id } } };
				added = await ask(api.POST('/api/v1/servers/{id}/worlds', { ...path, body }));
			}
		});
		if (worked && added) {
			adding.close();
			choose(added, switching);
		}
	}

	async function use(world: World) {
		switching.close();
		await run(() => ask(api.POST('/api/v1/servers/{id}/worlds/{world}/use', pathTo(world))));
	}

	async function rename(event: SubmitEvent) {
		event.preventDefault();
		const world = chosen;
		if (
			world &&
			(await run(() =>
				ask(
					api.PUT('/api/v1/servers/{id}/worlds/{world}/name', { ...pathTo(world), body: { name } })
				)
			))
		) {
			naming.close();
		}
	}

	async function remove(world: World) {
		deletion.close();
		await run(async () => {
			live.putJob(await ask(api.DELETE('/api/v1/servers/{id}/worlds/{world}', pathTo(world))));
		});
	}

	const menu = (world: World): MenuItem[] => [
		{ name: t.worlds.rename, icon: 'edit', run: () => choose(world, naming) },
		...(world.inUse || job
			? []
			: [{ name: t.worlds.delete, icon: 'delete' as const, run: () => choose(world, deletion) }])
	];

	const about = (world: World) =>
		world.lastPlayed ? t.worlds.notInUse(sizeOf(world.size)) : t.worlds.fresh;
</script>

<aside>
	<h2>{t.worlds.title}</h2>
	{#if inUse}
		<div class="in-use" style:--glow={looks[inUse.picture].glow}>
			<Picture picture={inUse.picture} width={190} />
			<div class="line">
				<div class="words">
					<p class="name">{nameOf(inUse.name)}</p>
					<p class="small">
						{isOff && !inUse.lastPlayed ? t.worlds.next : t.worlds.inUse(sizeOf(inUse.size))}
					</p>
				</div>
				{#if isAdmin()}
					<Menu label={t.worlds.more(nameOf(inUse.name))} items={menu(inUse)} />
				{/if}
			</div>
		</div>
	{/if}
	{#each others as world (world.id)}
		<div class="line">
			<Picture picture={world.picture} width={64} />
			<div class="words">
				<p class="name">{nameOf(world.name)}</p>
				<p class="small muted">{about(world)}</p>
			</div>
			{#if isAdmin()}
				<Button quiet disabled={busy} onclick={() => choose(world, switching)}>
					{t.worlds.switch}
				</Button>
				<Menu label={t.worlds.more(nameOf(world.name))} items={menu(world)} />
			{/if}
		</div>
	{/each}
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{#if isAdmin()}
		<Button onclick={startAdding}><Icon name="add" size={16} />{t.worlds.add}</Button>
	{/if}
</aside>

<Dialog bind:this={adding} title={t.worlds.adding.title}>
	<div>
		<Choice
			label={t.worlds.adding.kind}
			choices={[
				{ value: 'new', name: t.worlds.adding.new },
				{ value: 'upload', name: t.worlds.adding.upload }
			]}
			value={kind}
			disabled={busy}
			onchange={(value) => (kind = value)}
		/>
	</div>
	<form id="adding" onsubmit={add}>
		{#if kind === 'upload'}
			<label>
				{t.worlds.adding.file}
				<input
					type="file"
					accept=".zip"
					bind:files
					onchange={nameAfterFile}
					required
					disabled={busy}
				/>
				<small>{t.worlds.adding.fileText}</small>
			</label>
		{/if}
		<label>
			{t.worlds.adding.name}
			<input
				class="text"
				bind:value={name}
				placeholder={t.worlds.adding.example}
				maxlength="40"
				required={kind === 'new'}
				disabled={busy}
				autocomplete="off"
			/>
		</label>
		{#if kind === 'new'}
			<label>
				{t.worlds.adding.seed}
				<input class="text" bind:value={seed} maxlength="100" disabled={busy} autocomplete="off" />
				<small>{t.worlds.adding.seedText}</small>
			</label>
		{/if}
	</form>
	{#if percent !== undefined}
		<div class="sending" aria-live="polite">
			<p>
				{#if percent < 100}
					{t.worlds.adding.sending}
					<span class="mono">{t.server.steps.percent(percent)}</span>
				{:else}
					{t.worlds.adding.unpacking}
				{/if}
			</p>
			<Progress {percent} label={t.worlds.adding.sending} />
		</div>
	{/if}
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{#snippet actions()}
		<Button disabled={busy} onclick={() => adding.close()}>{t.dialog.cancel}</Button>
		<Button main submit form="adding" disabled={busy}>
			{kind === 'new' ? t.worlds.adding.create : t.worlds.adding.send}
		</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={switching} title={chosen ? t.worlds.switching.title(nameOf(chosen.name)) : ''}>
	<p>{inUse && t.worlds.switching.text(nameOf(inUse.name))}</p>
	{#if isOff}
		<p>{t.worlds.switching.off}</p>
	{:else if playing}
		<p>{t.world.confirm.playing(playing)}</p>
	{:else}
		<p>{t.world.confirm.online}</p>
	{/if}
	{#snippet actions()}
		<Button onclick={() => chosen && use(chosen)}>{t.worlds.switching.go}</Button>
		<Button main onclick={() => switching.close()}>{t.worlds.switching.stay}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={naming} title={t.worlds.naming.title}>
	<form id="naming-world" onsubmit={rename}>
		<input
			class="text"
			bind:value={name}
			aria-label={t.worlds.adding.name}
			maxlength="40"
			required
			autocomplete="off"
		/>
	</form>
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{#snippet actions()}
		<Button onclick={() => naming.close()}>{t.dialog.cancel}</Button>
		<Button main submit form="naming-world" disabled={busy}>{t.worlds.naming.save}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={deletion} title={chosen ? t.worlds.deleting.title(nameOf(chosen.name)) : ''}>
	<p>{t.worlds.deleting.text}</p>
	{#snippet actions()}
		<Button onclick={() => chosen && remove(chosen)}>{t.worlds.deleting.delete}</Button>
		<Button main onclick={() => deletion.close()}>{t.worlds.deleting.keep}</Button>
	{/snippet}
</Dialog>

<style>
	aside {
		display: flex;
		flex-direction: column;
		gap: 14px;
	}

	.in-use {
		display: flex;
		flex-direction: column;
		align-items: center;
		gap: 10px;
		padding: 18px 20px;
		border-radius: 16px;
		background: radial-gradient(75% 75% at 50% 34%, var(--glow) 0%, var(--card) 100%);
		box-shadow: inset 0 0 0 1px #282828;
	}

	.line {
		display: flex;
		align-items: center;
		gap: 10px;
		width: 100%;
	}

	.words {
		flex: 1;
		min-width: 0;
	}

	.name {
		font-weight: 500;
		overflow-wrap: anywhere;
	}

	.small,
	small {
		font-size: 13px;
	}

	form,
	label,
	.sending {
		display: flex;
		flex-direction: column;
	}

	form {
		gap: 16px;
	}

	label {
		gap: 6px;
		font-weight: 500;
	}

	small {
		color: var(--text-muted);
		font-weight: 400;
	}

	input[type='file'] {
		max-width: 100%;
		font-weight: 400;
	}

	::file-selector-button {
		min-height: var(--target);
		margin-right: 12px;
		padding: 0 14px;
		border: 1px solid #333;
		border-radius: 9px;
		background: linear-gradient(#262626, #1f1f1f);
		color: var(--text);
		font: 500 13px var(--sans);
		cursor: pointer;
	}

	.sending {
		gap: 10px;
	}

	.problem {
		color: var(--warning);
	}
</style>
