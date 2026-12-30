<script lang="ts">
	import { goto } from '$app/navigation';
	import { api, ask, upload, type FoundServer, type Server } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { sizeOf } from '#lib/size.ts';
	import Button from '#lib/ui/Button.svelte';
	import Card from '#lib/ui/Card.svelte';
	import Licence from '#lib/ui/Licence.svelte';
	import Page from '#lib/ui/Page.svelte';
	import Progress from '#lib/ui/Progress.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';

	const words = t.importing;
	const kinds = ['VANILLA', 'PAPER', 'FABRIC', 'NEOFORGE', 'FORGE'] as const;

	let percent = $state<number>();
	let found = $state.raw<FoundServer>();
	let problem = $state('');
	let dropping = $state(false);
	let creating = $state(false);

	let name = $state('');
	let kind = $state<Server['kind']>('VANILLA');
	let version = $state('');
	let memory = $state(0);
	let licenceAccepted = $state(false);

	/** Newest first, so the last one is the closest to what it was played with. */
	const versions = $derived(found?.kinds.find((one) => one.kind === kind)?.versions ?? []);
	const closest = $derived(found?.played ? versions.at(-1) : versions[0]);
	const amounts = $derived(
		[2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 16, 20, 24, 32, 48, 64]
			.map((gigabytes) => gigabytes * 1024)
			.filter((amount) => found && amount >= found.minMemory && amount <= found.maxMemory)
	);
	/** Without its mods, a part of the world would be gone after the first start. */
	const start = $derived(!(found?.lacksMods && ['FABRIC', 'NEOFORGE', 'FORGE'].includes(kind)));

	const contents = $derived.by(() => {
		if (!found) return '';
		const parts = [
			found.onlyWorld ? '' : words.worlds(found.worlds),
			found.mods ? words.mods(found.mods, t.mods.words[found.kind]) : '',
			sizeOf(found.size),
			found.played ? words.played(found.played) : ''
		];
		return parts.filter(Boolean).join(', ');
	});

	async function send(file: File | undefined) {
		if (!file || percent !== undefined) return;
		problem = '';
		percent = 0;
		try {
			const path = `/api/v1/imports?name=${encodeURIComponent(file.name)}`;
			const answer = await upload<FoundServer>(
				path,
				'application/zip',
				file,
				(sent) => (percent = sent)
			);
			found = answer;
			name = answer.name;
			memory = answer.suggestedMemory;
			choose(answer.kind);
		} catch (failure) {
			problem = (failure as Error).message;
		} finally {
			percent = undefined;
		}
	}

	function choose(wanted: Server['kind']) {
		kind = wanted;
		version = closest ?? '';
	}

	function startOver() {
		if (found) {
			api.DELETE('/api/v1/imports/{id}', { params: { path: { id: found.id } } });
		}
		found = undefined;
		problem = '';
	}

	async function create(event: SubmitEvent) {
		event.preventDefault();
		if (!found) return;
		creating = true;
		problem = '';
		try {
			const body = { name, upload: found.id, kind, version, memory, start, licenceAccepted };
			const server = await ask(api.POST('/api/v1/servers', { body }));
			live.add(server);
			await goto(start ? pageOf(server) : `${pageOf(server)}/mods`);
		} catch (failure) {
			problem = (failure as Error).message;
			creating = false;
		}
	}

	const nameOf = (version: string) => {
		if (version !== closest || !found?.played) return version;
		return version === found.played ? words.exact(version) : words.newer(version);
	};
</script>

<Page icon="servers" name={words.page} title={words.title} text={words.text}>
	{#if found}
		<form onsubmit={create}>
			<Card title={words.found(found.onlyWorld ? words.aWorld : words.aServer)}>
				<p class="muted">{contents}.</p>
				{#if found.lacksMods}<p class="problem">{words.lacksMods}</p>{/if}
			</Card>
			<div class="columns">
				<div class="wishes">
					<label>
						{t.newServer.name}
						<input class="text" bind:value={name} maxlength="40" required autocomplete="off" />
					</label>
					<Licence bind:accepted={licenceAccepted} />
					<div class="send">
						<Button main submit disabled={creating || !version}>
							{start ? words.start : words.chooseMods}
						</Button>
						<Button quiet onclick={startOver}>{words.other}</Button>
					</div>
					<p class="muted small">{words.wait}</p>
					{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
				</div>
				<dl>
					<div>
						<dt><label for="kind">{words.kind}</label></dt>
						<dd>
							<select
								id="kind"
								bind:value={() => kind, (wanted) => choose(wanted as Server['kind'])}
							>
								{#each kinds as one (one)}
									<option value={one}>
										{t.server.kinds[one]}{one === 'VANILLA' ? '' : ` (${t.mods.software[one]})`}
									</option>
								{/each}
							</select>
						</dd>
					</div>
					<div>
						<dt><label for="version">{t.newServer.version}</label></dt>
						<dd>
							{#if versions.length}
								<select id="version" bind:value={version}>
									{#each versions as one (one)}<option value={one}>{nameOf(one)}</option>{/each}
								</select>
							{/if}
						</dd>
						{#if !versions.length}
							<p class="problem">
								{found.played
									? words.noVersion(t.mods.software[kind], found.played)
									: t.newServer.kinds.unreachable}
							</p>
						{:else if found.played && version !== found.played}
							<p class="muted">{words.upgrades}</p>
						{/if}
					</div>
					<div>
						<dt><label for="memory">{t.newServer.memory}</label></dt>
						<dd>
							<select id="memory" bind:value={memory}>
								{#each amounts as amount (amount)}
									<option value={amount}>{t.server.gigabytes(amount)}</option>
								{/each}
							</select>
						</dd>
					</div>
				</dl>
			</div>
		</form>
	{:else}
		<div
			class={['zone', { dropping }]}
			role="region"
			aria-label={words.choose}
			ondragover={(event) => {
				event.preventDefault();
				dropping = true;
			}}
			ondragleave={() => (dropping = false)}
			ondrop={(event) => {
				event.preventDefault();
				dropping = false;
				send(event.dataTransfer?.files[0]);
			}}
		>
			{#if percent === undefined}
				<input
					id="zip"
					type="file"
					accept=".zip"
					onchange={(event) => send(event.currentTarget.files?.[0])}
				/>
				<label class="choose" for="zip">{dropping ? words.drop : words.choose}</label>
				<p class="muted small">{words.where}</p>
			{:else}
				<p aria-live="polite">
					{percent < 100 ? words.uploading : words.looking}
					{#if percent < 100}
						<span class="mono">{t.server.steps.percent(percent)}</span>
					{/if}
				</p>
				<div class="progress"><Progress {percent} label={words.uploading} /></div>
			{/if}
		</div>
		{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{/if}
</Page>

<style>
	.zone {
		display: flex;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		gap: 14px;
		min-height: 260px;
		padding: 24px;
		border: 1px dashed #3a3a3a;
		border-radius: 14px;
		background: var(--card);
		text-align: center;
	}

	.dropping {
		border-color: var(--text);
	}

	[type='file'] {
		position: absolute;
		opacity: 0;
		pointer-events: none;
	}

	.choose {
		display: inline-flex;
		align-items: center;
		min-height: 44px;
		padding: 0 22px;
		border-radius: 9px;
		background: linear-gradient(#fafafa, #d9d9d9);
		color: #121212;
		font-weight: 500;
		cursor: pointer;
	}

	[type='file']:focus-visible + .choose {
		outline: 3px solid var(--text);
		outline-offset: 2px;
	}

	.progress {
		width: min(100%, 360px);
	}

	form,
	.wishes {
		display: flex;
		flex-direction: column;
		gap: 22px;
	}

	form :global(section p) {
		margin-top: 8px;
	}

	.columns {
		display: flex;
		flex-wrap: wrap;
		gap: 32px 64px;
	}

	.wishes,
	dl {
		flex: 1 1 380px;
		min-width: 0;
	}

	.wishes {
		gap: 20px;
	}

	.wishes > label {
		display: flex;
		flex-direction: column;
		gap: 8px;
		font-size: 15px;
		font-weight: 500;
	}

	.send {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 20px;
	}

	.small {
		font-size: 13px;
	}

	dl {
		margin: 0;
	}

	dl div {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 6px 16px;
		padding: 10px 0;
		border-top: 1px solid var(--line);
	}

	dl p {
		flex-basis: 100%;
		font-size: 13px;
	}

	dt {
		color: var(--text-muted);
	}

	dd {
		margin: 0;
	}

	.problem {
		color: var(--warning);
	}
</style>
