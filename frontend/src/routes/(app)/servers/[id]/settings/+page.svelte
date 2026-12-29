<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { api, ask, type Setting, type SettingChange } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { dayOf, moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Choice from '#lib/ui/Choice.svelte';
	import Switch from '#lib/ui/Switch.svelte';

	let { data } = $props();

	type Words = { name: string; text: string; words: string; choices?: Record<string, string> };

	const all: Record<Setting['name'], Words> = t.serverSettings.all;
	const groups = ['GAME', 'PEOPLE', 'PERFORMANCE', 'SERVER'] as const;
	const fewChanges = 5;
	/** One is not Minecraft's own way, and the others say what is normal by themselves. */
	const withoutNormal: Setting['name'][] = ['ALLOWLIST', 'VIEW_DISTANCE', 'SIMULATION_DISTANCE'];

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const id = $derived(data.server.id);
	/** The newest answer, until the page is loaded again. */
	let settings = $derived(data.settings);
	const waiting = $derived(settings.filter((setting) => setting.waiting));
	const now = $derived(server.status.state);

	let wanted = $state('');
	const found = $derived.by(() => {
		const parts = wanted.toLowerCase().split(/\s+/).filter(Boolean);
		return settings.filter(({ name, group }) => {
			const { name: title, text, words } = all[name];
			const about = `${title} ${text} ${words} ${t.serverSettings.groups[group]}`.toLowerCase();
			return parts.every((part) => about.includes(part));
		});
	});

	let problem = $state('');
	/** Next to the setting it is about. */
	let failed = $state<Setting['name']>();
	let changing = $state<Setting['name']>();
	let showingAll = $state(false);
	/** Counts up after a failure, so that a switch goes back to what is true. */
	let tries = $state(0);

	const changes = $derived(showingAll ? data.changes : data.changes.slice(0, fewChanges));

	// Afterwards, nothing waits for a restart anymore, and somebody may have changed something in the game.
	let before: string | undefined;
	$effect(() => {
		if (before !== undefined && before !== now && ['ONLINE', 'OFF'].includes(now)) {
			invalidate('app:settings');
		}
		before = now;
	});

	async function change(name: Setting['name'], value: string) {
		problem = '';
		failed = undefined;
		changing = name;
		try {
			const path = { params: { path: { id, setting: name } } };
			settings = await ask(
				api.PUT('/api/v1/servers/{id}/settings/{setting}', { ...path, body: { value } })
			);
			await invalidate('app:settings');
		} catch (failure) {
			problem = (failure as Error).message;
			failed = name;
			tries++;
		} finally {
			changing = undefined;
		}
	}

	async function restart() {
		problem = '';
		failed = undefined;
		try {
			const path = { params: { path: { id } } };
			live.put(await ask(api.POST('/api/v1/servers/{id}/restart', path)));
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	/** How people say a value, inside of a sentence. */
	function say(name: Setting['name'], value: string) {
		if (value === 'true') return t.serverSettings.on;
		if (value === 'false') return t.serverSettings.off;
		if (name === 'MEMORY') return t.server.gigabytes(Number(value));
		if (name === 'IDLE_KICK') return t.serverSettings.minutes(value);
		return all[name].choices?.[value] ?? (value || t.serverSettings.nothingWritten);
	}

	function explain({ name, kind, value, normal, choices, max }: Setting) {
		const sentences = [all[name].text];
		if (name === 'MEMORY') {
			sentences.push(t.serverSettings.memoryText(t.server.gigabytes(max)));
		}
		if (kind === 'CHOICE' && !choices.includes(value)) {
			sentences.push(t.serverSettings.custom(value));
		} else if (value !== normal && name === 'MEMORY') {
			sentences.push(t.serverSettings.usualMemory(say(name, normal)));
		} else if (value !== normal && kind !== 'TEXT' && !withoutNormal.includes(name)) {
			sentences.push(t.serverSettings.normally(say(name, normal)));
		}
		return sentences.filter(Boolean).join(' ');
	}

	const choicesOf = ({ name, choices }: Setting) =>
		choices.map((value) => ({
			value,
			name:
				name === 'IDLE_KICK'
					? t.serverSettings.minutes(value)
					: (all[name].choices?.[value] ?? value)
		}));

	/** The usual sizes, and the one it has. */
	const amounts = ({ value, min, max }: Setting) =>
		[2, 3, 4, 5, 6, 8, 10, 12, 16, 20, 24, 32, 48, 64]
			.map((gigabytes) => gigabytes * 1024)
			.concat(Number(value))
			.filter((amount, index, list) => list.indexOf(amount) === index)
			.filter((amount) => (amount >= min && amount <= max) || amount === Number(value))
			.sort((one, other) => one - other);

	const story = ({ setting, by, before, after }: SettingChange) =>
		['true', 'false'].includes(after)
			? t.serverSettings.turned(by, all[setting].name, after === 'true')
			: t.serverSettings.changed(by, all[setting].name, say(setting, before), say(setting, after));

	const canGoBack = ({ setting, before }: SettingChange) =>
		settings.some(({ name, value }) => name === setting && value !== before);

	function submit(event: SubmitEvent, { name, value }: Setting) {
		event.preventDefault();
		const typed = String(new FormData(event.currentTarget as HTMLFormElement).get('value'));
		if (typed.trim() !== value) {
			change(name, typed);
		}
	}
</script>

{#snippet control(setting: Setting)}
	{const label = $derived(all[setting.name].name)}
	{const disabled = $derived(changing !== undefined)}
	{#if setting.kind === 'SWITCH'}
		<Switch
			{label}
			{disabled}
			checked={setting.value === 'true'}
			onchange={(on) => change(setting.name, String(on))}
		/>
	{:else if setting.kind === 'CHOICE'}
		<Choice
			{label}
			{disabled}
			choices={choicesOf(setting)}
			value={setting.value}
			onchange={(value) => change(setting.name, value)}
		/>
	{:else if setting.name === 'MEMORY'}
		<select
			aria-label={label}
			{disabled}
			value={setting.value}
			onchange={(event) => change(setting.name, event.currentTarget.value)}
		>
			{#each amounts(setting) as amount (amount)}
				<option value={String(amount)}>{t.server.gigabytes(amount)}</option>
			{/each}
		</select>
	{:else}
		<form class={{ long: setting.kind === 'TEXT' }} onsubmit={(event) => submit(event, setting)}>
			<input
				class="text"
				name="value"
				type={setting.kind === 'NUMBER' ? 'number' : 'text'}
				aria-label={label}
				value={setting.value}
				min={setting.kind === 'NUMBER' ? setting.min : undefined}
				max={setting.kind === 'NUMBER' ? setting.max : undefined}
				minlength={setting.kind === 'TEXT' ? setting.min : undefined}
				maxlength={setting.kind === 'TEXT' ? setting.max : undefined}
				required={setting.kind === 'NUMBER' || setting.min > 0}
				autocomplete="off"
			/>
			<Button submit {disabled}>{t.serverSettings.save}</Button>
		</form>
	{/if}
{/snippet}

<div class="page">
	<h1>{t.serverSettings.title}</h1>

	{#if waiting.length}
		<section class="notice">
			<div>
				<p>{t.serverSettings.waiting(waiting.map(({ name }) => all[name].name))}</p>
				{#if server.status.players.length}
					<p class="muted">{t.serverSettings.waitingPlaying(server.status.players.length)}</p>
				{/if}
			</div>
			<Button disabled={now !== 'ONLINE'} onclick={restart}>{t.serverSettings.restart}</Button>
		</section>
	{/if}

	<div class="find">
		<label for="find">{t.serverSettings.find}</label>
		<input
			id="find"
			class="text"
			type="search"
			bind:value={wanted}
			placeholder={t.serverSettings.findExample}
			autocomplete="off"
		/>
	</div>

	{#if problem && !failed}<p class="problem" role="alert">{problem}</p>{/if}

	{#each groups as group (group)}
		{const inGroup = $derived(found.filter((setting) => setting.group === group))}
		{#if inGroup.length}
			<section>
				<h2>{t.serverSettings.groups[group]}</h2>
				<ul>
					{#each inGroup as setting (setting.name)}
						<li>
							<div class="about">
								<h3>{all[setting.name].name}</h3>
								<p class="muted">{explain(setting)}</p>
								{#if failed === setting.name}<p class="problem" role="alert">{problem}</p>{/if}
							</div>
							{#key `${setting.value} ${tries}`}{@render control(setting)}{/key}
							<p class={['applies', { problem: setting.applies === 'AFTER_RESTART' }]}>
								{t.serverSettings.applies[setting.applies]}
							</p>
						</li>
					{/each}
				</ul>
			</section>
		{/if}
	{/each}
	{#if !found.length}<p class="muted">{t.serverSettings.nothing}</p>{/if}

	{#if data.changes.length && !wanted}
		<section>
			<h2>{t.serverSettings.changes}</h2>
			<ul>
				{#each changes as change_, index (index)}
					<li class="change">
						<time class="mono" datetime={change_.at} title={dayOf(change_.at)}>
							{moment(change_.at)}
						</time>
						<p>{story(change_)}</p>
						{#if canGoBack(change_)}
							<Button
								quiet
								disabled={changing !== undefined}
								onclick={() => change(change_.setting, change_.before)}
							>
								{t.serverSettings.back(say(change_.setting, change_.before))}
							</Button>
						{/if}
					</li>
				{/each}
			</ul>
			{#if data.changes.length > changes.length}
				<p class="all">
					<Button quiet onclick={() => (showingAll = true)}>{t.serverSettings.showAll}</Button>
				</p>
			{/if}
		</section>
	{/if}
</div>

<style>
	.page {
		display: flex;
		flex-direction: column;
		gap: 22px;
	}

	h1 {
		font-size: 24px;
	}

	.find {
		display: flex;
		flex-direction: column;
		gap: 8px;
		max-width: 560px;
	}

	.find label,
	h3 {
		font-weight: 500;
	}

	section {
		padding: 20px 22px 6px;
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

	.notice div {
		flex: 1 1 300px;
	}

	ul {
		margin: 12px 0 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 10px 24px;
		padding: 16px 0;
		border-top: 1px solid var(--line);
	}

	.about {
		flex: 1 1 320px;
	}

	h3 {
		margin: 0;
		font-size: 14px;
	}

	.about p,
	.applies {
		font-size: 13px;
		text-wrap: pretty;
	}

	.applies {
		flex: 0 0 150px;
		color: var(--text-muted);
	}

	.applies.problem,
	.about .problem,
	.problem {
		color: var(--warning);
	}

	form {
		display: flex;
		gap: 10px;
		width: 170px;
	}

	.long {
		width: min(100%, 380px);
	}

	.change {
		gap: 4px 20px;
		padding: 10px 0;
	}

	time {
		flex: 0 0 170px;
	}

	.change p {
		flex: 1 1 260px;
		overflow-wrap: anywhere;
	}

	.all {
		padding-bottom: 12px;
	}

	@media (max-width: 760px) {
		.applies {
			flex: 1 1 130px;
		}
	}
</style>
