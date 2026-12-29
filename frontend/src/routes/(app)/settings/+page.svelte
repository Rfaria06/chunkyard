<script lang="ts">
	import { invalidateAll } from '$app/navigation';
	import { api, ask } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import About from '#lib/ui/About.svelte';
	import Button from '#lib/ui/Button.svelte';
	import Card from '#lib/ui/Card.svelte';
	import Copy from '#lib/ui/Copy.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Page from '#lib/ui/Page.svelte';

	let { data } = $props();

	let problem = $state('');
	let choosing: Dialog;
	let connecting: Dialog;
	let disconnecting: Dialog;
	let key = $state('');
	let keyProblem = $state('');
	let trying = $state(false);

	const example = $derived(t.settings.choosing.diskExample(data.backups.place));

	async function backUpEvery(hours: number) {
		problem = '';
		try {
			await ask(api.PUT('/api/v1/backup-settings/hours', { body: { hours } }));
			live.refresh();
		} catch (failure) {
			problem = (failure as Error).message;
		}
		await invalidateAll();
	}

	function askForKey() {
		key = '';
		keyProblem = '';
		connecting.open();
	}

	async function connect(event: SubmitEvent) {
		event.preventDefault();
		trying = true;
		keyProblem = '';
		const path = { source: 'CURSEFORGE' as const };
		try {
			await ask(api.PUT('/api/v1/mod-sources/{source}/key', { params: { path }, body: { key } }));
			connecting.close();
			await invalidateAll();
		} catch (failure) {
			keyProblem = (failure as Error).message;
		}
		key = '';
		trying = false;
	}

	async function disconnect() {
		disconnecting.close();
		const path = { source: 'CURSEFORGE' as const };
		await ask(api.DELETE('/api/v1/mod-sources/{source}/key', { params: { path } }));
		await invalidateAll();
	}
</script>

<Page icon="settings" name={t.settings.page}>
	<Card title={t.settings.backups}>
		{#if problem}<p class="warning" role="alert">{problem}</p>{/if}
		<dl>
			<div>
				<dt>{t.settings.place}</dt>
				<dd class="muted">
					{#if data.backups.besideWorlds}
						<span class="warning">{t.settings.placeBesideWorlds}</span>
					{:else}
						{data.backups.place}
					{/if}
				</dd>
				<Button main={data.backups.besideWorlds} onclick={() => choosing.open()}>
					{t.settings.choosePlace}
				</Button>
			</div>
			<div>
				<dt><label for="interval">{t.settings.interval}</label></dt>
				<dd class="muted">{t.settings.intervalText}</dd>
				<select
					id="interval"
					value={data.backups.hours}
					onchange={(event) => backUpEvery(Number(event.currentTarget.value))}
				>
					{#each data.backups.possibleHours as hours (hours)}
						<option value={hours}>{t.settings.every(hours)}</option>
					{/each}
				</select>
			</div>
			<div>
				<dt>{t.settings.kept}</dt>
				<dd class="muted">{t.settings.keptText}</dd>
			</div>
		</dl>
	</Card>

	<Card title={t.settings.sources}>
		<dl>
			{#each data.sources as { source, needsKey, connected } (source)}
				<div>
					<dt>{t.modpacks.sources[source]}</dt>
					<dd class="muted">
						{#if !needsKey}
							{t.settings.withoutSetup}
						{:else}
							{connected ? t.settings.keyStored : t.settings.keyMissing}
						{/if}
					</dd>
					<div class="source">
						{#if connected}
							<span class="connected"><Icon name="done" size={16} />{t.settings.connected}</span>
						{/if}
						{#if needsKey && connected}
							<Button quiet onclick={() => disconnecting.open()}>{t.settings.disconnect}</Button>
						{/if}
						{#if needsKey}
							<Button onclick={askForKey}>
								{connected ? t.settings.replaceKey : t.settings.connect}
							</Button>
						{/if}
					</div>
				</div>
			{/each}
		</dl>
	</Card>

	<Card title={t.settings.about}>
		<dl>
			<div>
				<dt>{t.settings.version(data.installation.version)}</dt>
				<dd class="muted">{t.settings.versionText}</dd>
			</div>
			<div>
				<dt>{t.settings.signIn}</dt>
				<dd class="muted">{t.settings.signInText(data.installation.signInProvider)}</dd>
			</div>
		</dl>
	</Card>

	<About />
</Page>

<Dialog bind:this={connecting} title={t.settings.connecting.title}>
	<p>{t.settings.connecting.text}</p>
	<ol>
		{#each t.settings.connecting.steps as step (step)}<li>{step}</li>{/each}
	</ol>
	<p>
		<a href="https://console.curseforge.com" target="_blank" rel="noreferrer">
			{t.settings.connecting.console}
		</a>
	</p>
	<form id="connect" onsubmit={connect}>
		<label for="key">{t.settings.connecting.key}</label>
		<input
			id="key"
			class="text"
			type="password"
			bind:value={key}
			required
			autocomplete="off"
			spellcheck="false"
		/>
	</form>
	{#if keyProblem}<p class="warning" role="alert">{keyProblem}</p>{/if}
	{#snippet actions()}
		<Button onclick={() => connecting.close()}>{t.settings.connecting.later}</Button>
		<Button main submit form="connect" disabled={trying}>{t.settings.connect}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={disconnecting} title={t.settings.disconnecting.title}>
	<p>{t.settings.disconnecting.text}</p>
	{#snippet actions()}
		<Button onclick={disconnect}>{t.settings.disconnect}</Button>
		<Button main onclick={() => disconnecting.close()}>{t.settings.disconnecting.stay}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={choosing} title={t.settings.choosing.title}>
	<h3>{t.settings.choosing.disk}</h3>
	<p class="muted">{t.settings.choosing.diskText}</p>
	<div class="example"><code>{example}</code><Copy text={example} /></div>
	<h3>{t.settings.choosing.bucket}</h3>
	<p class="muted">{t.settings.choosing.bucketText}</p>
	<p>{t.settings.choosing.old}</p>
	{#snippet actions()}
		<Button main onclick={() => choosing.close()}>{t.dialog.close}</Button>
	{/snippet}
</Dialog>

<style>
	dl {
		margin: 14px 0 -6px;
	}

	dl > div {
		display: grid;
		grid-template-columns: 1fr auto;
		align-items: center;
		gap: 0 24px;
		padding: 16px 0;
		border-top: 1px solid var(--line);
	}

	dt {
		font-weight: 500;
	}

	dd {
		grid-row: 2;
		margin: 0;
		font-size: 13px;
	}

	dl :global(button),
	select,
	.source {
		grid-row: 1 / 3;
		grid-column: 2;
	}

	.source {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 10px 16px;
	}

	.connected {
		display: flex;
		align-items: center;
		gap: 6px;
		color: var(--good);
		font-size: 13px;
		font-weight: 500;
	}

	ol {
		margin: 0;
		padding-left: 18px;
	}

	form {
		display: flex;
		flex-direction: column;
		gap: 8px;
	}

	label {
		font-weight: 500;
	}

	h3 {
		margin: 8px 0 0;
		font-size: 14px;
		font-weight: 500;
	}

	.warning {
		color: var(--warning);
	}

	.example {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 8px;
		padding: 6px 6px 6px 14px;
		border-radius: 12px;
		background: #141414;
	}

	code {
		font: 13px var(--mono);
		overflow-wrap: anywhere;
	}

	@media (max-width: 760px) {
		dl > div {
			grid-template-columns: 1fr;
			gap: 4px;
		}

		dl :global(button),
		select,
		.source {
			grid-row: 3;
			grid-column: 1;
			justify-self: start;
			margin-top: 8px;
		}
	}
</style>
