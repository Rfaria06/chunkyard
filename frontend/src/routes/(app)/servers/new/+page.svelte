<script lang="ts">
	import { goto } from '$app/navigation';
	import { api, ask, type Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Licence from '#lib/ui/Licence.svelte';
	import Page from '#lib/ui/Page.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';
	import World from '#lib/worlds/World.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	const words = t.newServer.kinds;
	const kinds = [
		{ kind: 'VANILLA', name: words.vanilla, text: words.vanillaText, picture: 'MEADOW' },
		{ kind: 'PAPER', name: words.plugins, text: words.pluginsText, picture: 'DESERT' },
		{ kind: 'MODS', name: words.mods, text: words.modsText, picture: 'SNOW' },
		{ kind: 'MODPACK', name: words.modpack, text: words.modpackText, picture: 'CRYSTAL' }
	] as const;
	type Card = (typeof kinds)[number]['kind'];
	/** Most mods are only made for one of these. */
	const loaders = ['FABRIC', 'NEOFORGE', 'FORGE'] as const;

	let chosen = $derived<Card>(data.modpack ? 'MODPACK' : 'VANILLA');
	let loader = $state<(typeof loaders)[number]>('FABRIC');
	/** Decides about everything that somebody could choose otherwise. */
	const modpack = $derived(chosen === 'MODPACK' ? data.modpack : undefined);
	const kind = $derived<Server['kind']>(
		chosen === 'MODS' ? loader : chosen === 'MODPACK' ? 'VANILLA' : chosen
	);
	const unfinished = $derived(
		data.options.kinds.find((options) => options.kind === kind)?.unfinished ?? []
	);
	const versionsOf = (kind: Server['kind']) =>
		data.options.kinds.find((options) => options.kind === kind)?.versions ?? [];
	const canRun = (card: Card) =>
		card === 'MODPACK' ||
		(card === 'MODS' ? loaders : [card]).some((kind) => versionsOf(kind).length);
	const versions = $derived(versionsOf(kind));
	const newestName = $derived(
		versions[0] === versionsOf('VANILLA')[0]
			? t.newServer.newest(versions[0]!)
			: t.newServer.newestReady(versions[0]!)
	);
	const start = $derived(chosen !== 'MODS' && !modpack?.missing.length);
	const suggestedMemory = $derived(modpack?.memory ?? data.options.suggestedMemory);
	const amounts = $derived(
		[2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 16, 20, 24, 32, 48, 64]
			.map((gigabytes) => gigabytes * 1024)
			.filter((amount) => amount >= data.options.minMemory && amount <= data.options.maxMemory)
	);

	let name = $derived(data.modpack?.name.slice(0, 40) ?? '');
	let licenceAccepted = $state(false);
	// Undefined means that Chunkyard chooses, also if a newer version comes out before the form is sent.
	let version = $state<string>();
	let memory = $state<number>();
	let changing = $state(false);
	let creating = $state(false);
	let problem = $state('');

	function choose(card: Card) {
		version = undefined;
		memory = undefined;
		if (card === 'MODPACK' && !data.modpack) goto('/modpacks');
	}

	async function create(event: SubmitEvent) {
		event.preventDefault();
		creating = true;
		problem = '';
		try {
			const { source, project } = modpack ?? {};
			const body = project
				? { name, modpack: { source, project }, memory, licenceAccepted }
				: { name, kind, version, memory, start, licenceAccepted };
			const server = await ask(api.POST('/api/v1/servers', { body }));
			live.add(server);
			await goto(start ? pageOf(server) : `${pageOf(server)}/mods`);
		} catch (failure) {
			problem = (failure as Error).message;
			creating = false;
		}
	}
</script>

{#snippet browse()}
	<Button href="/servers/import">{t.newServer.import}</Button>
	<Button href="/modpacks">{t.newServer.browse}</Button>
{/snippet}

<Page icon="servers" name={t.servers.new} title={t.newServer.title} action={browse}>
	<form onsubmit={create}>
		<fieldset class={{ decided: modpack }}>
			<legend>{t.newServer.kind}</legend>
			{#each kinds as { kind: value, name, text, picture } (picture)}
				{const missing = $derived(canRun(value) ? '' : words.unreachable)}
				<label class={['kind', { later: missing }]} style:--glow={worlds[picture].glow}>
					<span class="picture">
						<World {picture} width={130} />
						<input
							type="radio"
							name="kind"
							{value}
							bind:group={chosen}
							onchange={() => choose(value)}
							disabled={missing !== ''}
						/>
					</span>
					<span class="kind-name">
						{name}{#if missing}<span class="mono">{missing}</span>{/if}
					</span>
					<span class="kind-text">{text}</span>
				</label>
			{/each}
		</fieldset>

		<div class="columns">
			<div class="wishes">
				<div class="field">
					<label for="name">{t.newServer.name}</label>
					<input
						id="name"
						class="text"
						bind:value={name}
						placeholder={t.newServer.nameExample}
						maxlength="40"
						required
						autocomplete="off"
					/>
				</div>
				<Licence bind:accepted={licenceAccepted} />
				<div class="send">
					<Button main submit disabled={creating}>
						{start
							? t.newServer.create
							: modpack
								? t.newServer.createWithFiles
								: t.newServer.createAndChoose}
					</Button>
					<p class="muted">
						{#if modpack}
							{start
								? t.newServer.waitForModpack
								: t.newServer.waitForFiles(modpack.missing.length)}
						{:else}
							{start ? t.newServer.wait : t.newServer.waitForMods}
						{/if}
					</p>
				</div>
				{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
			</div>

			<section>
				<header>
					<h2>{t.newServer.chosen}</h2>
					{#if !changing}
						<Button quiet onclick={() => (changing = true)}>{t.newServer.change}</Button>
					{/if}
				</header>
				<dl>
					{#if modpack}
						<div>
							<dt>{t.newServer.modpack}</dt>
							<dd>{modpack.name} {modpack.number}</dd>
						</div>
					{/if}
					{#if chosen === 'MODS'}
						<div>
							<dt><label for="loader">{t.newServer.modsFor}</label></dt>
							<dd>
								{#if changing}
									<select id="loader" bind:value={loader} onchange={() => (version = undefined)}>
										{#each loaders as loader (loader)}
											<option value={loader} disabled={!versionsOf(loader).length}>
												{t.mods.software[loader]}
											</option>
										{/each}
									</select>
								{:else}
									{t.mods.software[loader]}
								{/if}
							</dd>
							{#if changing}<p class="muted">{t.newServer.modsForText}</p>{/if}
						</div>
					{/if}
					<div>
						<dt><label for="version">{t.newServer.version}</label></dt>
						<dd>
							{#if modpack}
								{t.newServer.decidedByModpack(modpack.minecraft)}
							{:else if changing}
								<select id="version" bind:value={version}>
									<option value={undefined}>{newestName}</option>
									{#each versions.slice(1) as older (older)}
										<option value={older}>{older}</option>
									{/each}
									{#if unfinished.length}
										<optgroup label={t.newServer.unfinished}>
											{#each unfinished as early (early)}
												<option value={early}>{early}</option>
											{/each}
										</optgroup>
									{/if}
								</select>
							{:else}
								{newestName}
							{/if}
						</dd>
						{#if version && unfinished.includes(version)}
							<p class="tight">{t.newServer.unfinishedText}</p>
						{/if}
					</div>
					<div>
						<dt>{t.newServer.world}</dt>
						<dd>{t.newServer.worldNew}</dd>
					</div>
					<div>
						<dt><label for="memory">{t.newServer.memory}</label></dt>
						<dd>
							{#if changing}
								<select
									id="memory"
									bind:value={() => memory ?? suggestedMemory, (chosen) => (memory = chosen)}
								>
									{#each amounts as amount (amount)}
										<option value={amount}>{t.server.gigabytes(amount)}</option>
									{/each}
								</select>
							{:else}
								{t.server.gigabytes(suggestedMemory)}
							{/if}
						</dd>
						{#if modpack?.fit === 'TIGHT'}
							<p class="tight">{t.newServer.memoryTight}</p>
						{/if}
					</div>
					<div>
						<dt>{t.newServer.whoCanJoin}</dt>
						<dd>{t.newServer.onlyAdded}</dd>
					</div>
				</dl>
			</section>
		</div>
	</form>
</Page>

<style>
	form {
		display: flex;
		flex-direction: column;
		gap: 22px;
	}

	fieldset {
		display: grid;
		grid-template-columns: repeat(auto-fit, minmax(min(100%, 240px), 1fr));
		gap: 16px;
		margin: 0;
		padding: 0;
		border: 0;
	}

	legend {
		position: absolute;
		opacity: 0;
	}

	.kind {
		display: flex;
		flex-direction: column;
		gap: 6px;
		padding: 18px 20px 20px;
		border-radius: 16px;
		background: radial-gradient(75% 75% at 50% 34%, var(--glow) 0%, var(--card) 100%);
		box-shadow: inset 0 0 0 1px #282828;
		cursor: pointer;
	}

	.kind:has(:checked) {
		outline: 1.5px solid var(--text);
		outline-offset: 3px;
	}

	.later {
		cursor: default;
	}

	.later .picture {
		opacity: 0.45;
	}

	.picture {
		display: flex;
		align-items: flex-start;
		justify-content: space-between;
		gap: 8px;
		height: 164px;
	}

	.picture > :global(img) {
		align-self: flex-end;
	}

	[type='radio'] {
		flex: none;
		width: 24px;
		height: 24px;
		margin: 0;
		accent-color: var(--text);
	}

	/* On a phone, the others would only push what matters now off the screen. */
	@media (max-width: 760px) {
		.decided .kind:not(:has(:checked)) {
			display: none;
		}
	}

	.kind-name {
		display: flex;
		flex-wrap: wrap;
		align-items: baseline;
		justify-content: space-between;
		gap: 0 12px;
		font-size: 15px;
		font-weight: 500;
	}

	.kind-text,
	.send p {
		font-size: 13px;
	}

	.columns {
		display: flex;
		flex-wrap: wrap;
		gap: 32px 64px;
	}

	.wishes,
	section {
		flex: 1 1 380px;
		min-width: 0;
	}

	.wishes {
		display: flex;
		flex-direction: column;
		gap: 20px;
	}

	.field {
		display: flex;
		flex-direction: column;
		gap: 8px;
	}

	.field label {
		font-size: 15px;
		font-weight: 500;
	}

	.send {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 16px;
	}

	.problem,
	.tight {
		color: var(--warning);
	}

	header {
		display: flex;
		align-items: center;
		justify-content: space-between;
		min-height: var(--target);
	}

	dl {
		margin: 0;
	}

	dl div {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 2px 16px;
		min-height: 43px;
		border-top: 1px solid var(--line);
	}

	dl p {
		flex-basis: 100%;
		padding-bottom: 10px;
		font-size: 13px;
	}

	dt {
		color: var(--text-muted);
	}

	dd {
		margin: 0;
		font-weight: 500;
	}
</style>
