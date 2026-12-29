<script lang="ts">
	import { api, ask, type TextFile } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import { nameOf } from './files.ts';

	type Props = {
		server: string;
		path: string;
		running: boolean;
		onclose: () => void;
		onsave: () => void;
	};

	let { server, path, running, onclose, onsave }: Props = $props();

	let file = $state.raw<TextFile>();
	let text = $state('');
	let problem = $state('');
	let mistake = $state.raw<{ line: number; what: string }>();
	let saved = $state(false);
	let fromEarlier = $state(false);
	let earlier = $state('');
	let area = $state<HTMLTextAreaElement>();

	const changed = $derived(file !== undefined && text !== file.text);
	const params = $derived({ path: { id: server }, query: { path } });

	async function load() {
		try {
			file = await ask(api.GET('/api/v1/servers/{id}/files/text', { params }));
			text = file.text;
			earlier = '';
			fromEarlier = false;
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	$effect(() => {
		load();
	});

	async function save(anyway = false) {
		if (!file) return;
		problem = '';
		mistake = undefined;
		try {
			const body = { text, state: file.state, anyway };
			const answer = await ask(api.PUT('/api/v1/servers/{id}/files/text', { params, body }));
			if (answer.saved) {
				await load();
				saved = true;
				onsave();
			} else {
				mistake = answer.mistake;
			}
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	async function bringBack(moment: string) {
		if (!moment) return;
		try {
			const query = { path, changed: moment };
			const answer = await ask(
				api.GET('/api/v1/servers/{id}/files/earlier', {
					params: { path: { id: server }, query }
				})
			);
			text = answer.text;
			fromEarlier = true;
			mistake = undefined;
			saved = false;
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	function showLine(line: number) {
		if (!area) return;
		const lines = text.split('\n');
		const start = lines.slice(0, line - 1).reduce((sum, one) => sum + one.length + 1, 0);
		area.focus();
		area.setSelectionRange(start, start + (lines[line - 1]?.length ?? 0));
		area.scrollTop = ((line - 1) / lines.length) * area.scrollHeight - area.clientHeight / 2;
	}

	function close() {
		if (!changed || confirm(t.files.unsaved)) onclose();
	}
</script>

<svelte:window onbeforeunload={(event) => changed && event.preventDefault()} />

<section>
	<header>
		<h1>{nameOf(path)}</h1>
		{#if file && !file.readOnly && file.earlier.length}
			<label>
				{t.files.earlier}
				<select bind:value={earlier} onchange={() => bringBack(earlier)}>
					<option value="">{t.files.earlierNone}</option>
					{#each file.earlier as time (time)}
						<option value={time}>{moment(time)}</option>
					{/each}
				</select>
			</label>
		{/if}
		<Button onclick={close}>{t.files.close}</Button>
		{#if file && !file.readOnly}
			<Button main disabled={!changed} onclick={() => save()}>{t.files.save}</Button>
		{/if}
	</header>

	<div aria-live="polite">
		{#if problem}
			<p class="problem" role="alert">{problem}</p>
		{:else if mistake}
			{const { line, what } = $derived(mistake)}
			<div class="mistake">
				<p class="problem">
					{t.files.mistake(line)}
					<small>{what}</small>
				</p>
				<Button onclick={() => showLine(line)}>{t.files.showLine}</Button>
				<Button quiet onclick={() => save(true)}>{t.files.saveAnyway}</Button>
			</div>
		{:else if saved && !changed}
			<p class="good">{t.files.saved}. {running ? t.files.running : ''}</p>
		{:else if fromEarlier}
			<p>{t.files.earlierText}</p>
		{:else if file?.readOnly}
			<p class="muted">{t.files.readOnly} {file.cut ? t.files.cut : ''}</p>
		{:else}
			<p class="muted">{running ? t.files.running : path}</p>
		{/if}
	</div>

	{#if file}
		<textarea
			bind:this={area}
			bind:value={text}
			oninput={() => (saved = false)}
			readonly={file.readOnly}
			aria-label={t.files.content(nameOf(path))}
			spellcheck="false"
			autocapitalize="off"
			autocomplete="off"
			wrap="off"></textarea>
	{/if}
</section>

<style>
	section {
		display: flex;
		flex-direction: column;
		gap: 14px;
	}

	header {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 10px 14px;
	}

	h1 {
		flex: 1 1 200px;
		font-size: 24px;
		overflow-wrap: anywhere;
	}

	label {
		display: flex;
		align-items: center;
		gap: 10px;
		font-size: 13px;
	}

	.mistake {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 10px 16px;
	}

	.mistake p {
		flex: 1 1 260px;
	}

	small {
		display: block;
		color: var(--text-muted);
		font: 13px var(--mono);
		overflow-wrap: anywhere;
	}

	.problem {
		color: var(--warning);
	}

	.good {
		color: var(--good);
	}

	textarea {
		box-sizing: border-box;
		width: 100%;
		height: max(360px, calc(100vh - 380px));
		padding: 16px 18px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: #1b1b1b;
		color: var(--text);
		font: 13px/1.7 var(--mono);
		resize: vertical;
		tab-size: 4;
	}
</style>
