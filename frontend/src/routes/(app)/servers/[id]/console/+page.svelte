<script lang="ts">
	import { api, ask, type ConsoleLine } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Button from '#lib/ui/Button.svelte';

	let { data } = $props();

	const id = $derived(data.server.id);
	const server = $derived(live.servers.find((server) => server.id === id) ?? data.server);
	const listening = $derived(['STARTING', 'ONLINE'].includes(server.status.state));

	const time = new Intl.DateTimeFormat(undefined, {
		hour: '2-digit',
		minute: '2-digit',
		second: '2-digit',
		hourCycle: 'h23'
	});
	const isProblem = ({ kind }: ConsoleLine) => kind === 'WARNING' || kind === 'ERROR';

	let onlyProblems = $state(false);
	let command = $state('');
	let problem = $state('');
	let log: HTMLElement;
	let atEnd = true;

	const lines = $derived(onlyProblems ? live.lines.filter(isProblem) : live.lines);

	$effect(() => live.watchConsole(id));

	// Follows the newest line, unless somebody scrolled up to read.
	$effect(() => {
		if (lines && atEnd) {
			log.scrollTop = log.scrollHeight;
		}
	});

	function explain({ text }: ConsoleLine) {
		const lag = /^Can't keep up!.* (\d+)ms/.exec(text);
		return lag && t.console.lag(Number(lag[1]) / 1000);
	}

	async function send(event: SubmitEvent) {
		event.preventDefault();
		problem = '';
		atEnd = true;
		// Emptied at once, because some people type the next command before this one has arrived.
		const body = { command };
		command = '';
		try {
			await ask(api.POST('/api/v1/servers/{id}/console', { params: { path: { id } }, body }));
		} catch (failure) {
			command ||= body.command;
			problem = (failure as Error).message;
		}
	}
</script>

<section>
	<header>
		<h1>{t.server.console}</h1>
		<label><input type="checkbox" bind:checked={onlyProblems} />{t.console.onlyProblems}</label>
	</header>

	<!-- Can be focused, so that people without a mouse can scroll it as well. -->
	<!-- svelte-ignore a11y_no_noninteractive_tabindex -->
	<div
		class="log"
		role="log"
		tabindex="0"
		aria-label={t.console.log}
		bind:this={log}
		onscroll={() => (atEnd = log.scrollHeight - log.scrollTop - log.clientHeight < 40)}
	>
		{#each lines as line (line)}
			<p class={line.kind.toLowerCase()}>
				<time datetime={line.at}>{time.format(new Date(line.at))}</time>
				<span>{line.kind === 'COMMAND' ? '› ' : ''}{line.text}</span>
			</p>
			{#if explain(line)}<p class="explanation">{explain(line)}</p>{/if}
		{:else}
			<p>{onlyProblems ? t.console.noProblems : t.console.empty}</p>
		{/each}
	</div>

	<form onsubmit={send}>
		<input
			class="text"
			bind:value={command}
			aria-label={t.console.command}
			placeholder={listening ? t.console.example : t.console.off}
			disabled={!listening}
			required
			autocomplete="off"
			autocapitalize="off"
			spellcheck="false"
		/>
		<Button main submit disabled={!listening}>{t.console.send}</Button>
	</form>
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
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
		justify-content: space-between;
		gap: 12px 16px;
	}

	h1 {
		font-size: 24px;
	}

	label {
		display: flex;
		align-items: center;
		gap: 10px;
		min-height: var(--target);
		font-size: 13px;
		font-weight: 500;
	}

	[type='checkbox'] {
		width: 22px;
		height: 22px;
		margin: 0;
		accent-color: var(--text);
	}

	.log {
		overflow-y: auto;
		height: max(300px, calc(100vh - 400px));
		padding: 16px 18px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: #1b1b1b;
		color: var(--text-muted);
		font: 13px/1.7 var(--mono);
	}

	.log p {
		display: flex;
		gap: 20px;
		padding: 3px 0;
	}

	time {
		flex: 0 0 64px;
		color: var(--text-muted);
	}

	.log span {
		min-width: 0;
		overflow-wrap: anywhere;
		white-space: pre-wrap;
	}

	.chat,
	.command {
		color: var(--text);
	}

	.joined {
		color: var(--good);
	}

	.advancement {
		color: #8fc7ff;
	}

	.warning {
		color: var(--warning);
	}

	.error {
		color: var(--bad);
	}

	.log .explanation {
		margin: 6px 0 6px 84px;
		padding: 8px 12px;
		border-radius: 8px;
		background: var(--line);
		color: var(--text);
		font-family: var(--sans);
	}

	form {
		display: flex;
		gap: 10px;
	}

	.problem {
		color: var(--warning);
	}

	@media (max-width: 760px) {
		.log p {
			flex-direction: column;
			gap: 0;
		}

		time {
			flex-basis: auto;
		}

		.log .explanation {
			margin-left: 0;
		}
	}
</style>
