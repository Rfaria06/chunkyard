<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { api, ask, type Job, type ScheduledTask } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import {
		nextOf,
		resultOf,
		rhythmOf,
		serverOf,
		skippedOf,
		storyOf,
		targetOf
	} from '#lib/tasks/words.ts';
	import { clock, isToday, lasted, moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Card from '#lib/ui/Card.svelte';
	import Dot from '#lib/ui/Dot.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Page from '#lib/ui/Page.svelte';
	import Progress from '#lib/ui/Progress.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	const refreshEvery = 30_000;

	const runningFor = (task: ScheduledTask) =>
		live.jobs.find((job) => job.kind === task.kind && job.server === task.server);
	const isBad = (job: Job | undefined) => job?.end?.outcome === 'FAILED';

	const tasks = $derived(live.tasks.map((task) => ({ task, running: runningFor(task) })));
	const running = $derived(tasks.filter((one) => one.running).length);
	const failed = $derived(tasks.filter((one) => !one.running && isBad(one.task.last)).length);
	const today = $derived(data.jobs.filter((job) => job.end && isToday(job.startedAt)));

	let problem = $state('');

	$effect(() => {
		if (live.ended) {
			invalidate('app:jobs');
		}
	});

	// The next run also moves when somebody starts to play.
	$effect(() => {
		live.refresh();
		const timer = setInterval(() => live.refresh(), refreshEvery);
		return () => clearInterval(timer);
	});

	async function run(task: ScheduledTask) {
		problem = '';
		try {
			const path = { params: { path: { id: task.id } } };
			live.putJob(await ask(api.POST('/api/v1/scheduled-tasks/{id}/run', path)));
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	async function stop(job: Job) {
		problem = '';
		try {
			await ask(api.POST('/api/v1/jobs/{id}/stop', { params: { path: { id: job.id } } }));
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}
</script>

{#snippet result(task: ScheduledTask)}
	{const skipped = $derived(skippedOf(task))}
	{#if skipped}
		<p class="result">
			<span class="mark"></span><span>{t.tasks.skipped}<small>{skipped}</small></span>
		</p>
	{:else if task.last?.end}
		{const { startedAt } = $derived(task.last)}
		{const end = $derived(task.last.end)}
		<p class={['result', { bad: isBad(task.last) }]}>
			<span class="mark"><Icon name={isBad(task.last) ? 'warning' : 'done'} size={16} /></span>
			<span>
				{resultOf(task.last)}
				<small>
					{end.problem && !end.damaged
						? t.time.dayAndClock(moment(startedAt), end.problem.message)
						: t.tasks.took(moment(startedAt), lasted(startedAt, end.at))}
				</small>
			</span>
		</p>
	{:else}
		<p class="result muted"><span class="mark"></span>{t.tasks.notYet}</p>
	{/if}
{/snippet}

<Page
	icon="tasks"
	name={t.tasks.page}
	count={tasks.length}
	text={running || failed ? `${t.tasks.text} ${t.tasks.textNow(running, failed)}` : t.tasks.text}
>
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{#if tasks.length}
		<div class="table">
			<table>
				<thead>
					<tr>
						{#each Object.values(t.tasks.columns).slice(0, -1) as column (column)}
							<th scope="col" class="mono">{column}</th>
						{/each}
						<th scope="col"><span class="hidden">{t.tasks.columns.action}</span></th>
					</tr>
				</thead>
				<tbody>
					{#each tasks as { task, running } (task.id)}
						{const server = $derived(serverOf(task.server))}
						<tr>
							<th scope="row">{t.tasks.names[task.kind]}</th>
							<td data-label={t.tasks.columns.target}>
								<span class="target">
									{#if server}
										<Dot color={worlds[server.picture].dot} size={8} />
									{:else}
										<span class="muted"><Icon name="servers" size={16} /></span>
									{/if}
									{targetOf(task)}
								</span>
							</td>
							<td data-label={t.tasks.columns.rhythm}>{rhythmOf(task)}</td>
							<td data-label={t.tasks.columns.next}>{running ? t.tasks.now : nextOf(task)}</td>
							<td>
								{#if running}
									<div class="running">
										<p>
											<b>{t.tasks.running}</b>
											<span class="muted">{t.server.steps.percent(running.percent)}</span>
										</p>
										<Progress percent={running.percent} label={t.tasks.names[task.kind]} />
									</div>
								{:else}
									{@render result(task)}
								{/if}
							</td>
							<td class="action">
								{#if !isAdmin()}
									<!-- Helpers can only watch. -->
								{:else if running}
									<Button quiet onclick={() => stop(running)}>{t.tasks.stop}</Button>
								{:else if isBad(task.last)}
									<Button onclick={() => run(task)}>{t.tasks.tryAgain}</Button>
								{:else}
									<Button quiet onclick={() => run(task)}>{t.tasks.runNow}</Button>
								{/if}
							</td>
						</tr>
					{/each}
				</tbody>
			</table>
		</div>
		{#if today.length}
			<Card title={t.tasks.earlierToday}>
				<ul>
					{#each today as job (job.id)}
						<li>
							<time class="mono" datetime={job.startedAt}>{clock(job.startedAt)}</time>
							<span class={{ bad: isBad(job) }}>{storyOf(job)}</span>
						</li>
					{/each}
				</ul>
			</Card>
		{/if}
	{:else}
		<Card title={t.tasks.empty}><p class="muted">{t.tasks.emptyText}</p></Card>
	{/if}
</Page>

<style>
	.table {
		overflow-x: auto;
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

	tbody th {
		width: 22%;
		font-weight: 500;
	}

	td:nth-child(5) {
		width: 27%;
	}

	tbody tr:last-child > * {
		border-bottom: 0;
	}

	.hidden {
		position: absolute;
		overflow: hidden;
		width: 1px;
		height: 1px;
		clip-path: inset(50%);
	}

	.target,
	.result {
		display: flex;
		align-items: center;
		gap: 10px;
	}

	.target span,
	.mark {
		display: flex;
		flex: none;
	}

	.result {
		align-items: flex-start;
		gap: 8px;
	}

	.mark {
		width: 16px;
		padding-top: 2px;
		color: var(--good);
	}

	small {
		display: block;
		color: var(--text-muted);
		font-size: 13px;
	}

	.bad,
	.bad .mark,
	.problem {
		color: var(--warning);
	}

	.running {
		display: flex;
		flex-direction: column;
		gap: 6px;
	}

	.running p {
		display: flex;
		justify-content: space-between;
		gap: 8px;
	}

	b {
		font-weight: 500;
	}

	.action {
		padding-right: 0;
		text-align: right;
	}

	ul {
		margin: 12px 0 -10px;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		gap: 16px;
		padding: 9px 0;
		border-top: 1px solid var(--line);
	}

	time {
		flex: 0 0 56px;
	}

	/* A table does not fit on a phone, so every task becomes a block of its own. */
	@media (max-width: 900px) {
		thead {
			display: none;
		}

		tr {
			display: flex;
			flex-wrap: wrap;
			gap: 6px 24px;
			padding: 14px 0;
			border-bottom: 1px solid var(--line);
		}

		tbody tr:last-child {
			border-bottom: 0;
		}

		th,
		td,
		tbody th,
		td:nth-child(5) {
			width: auto;
			padding: 0;
			border: 0;
		}

		tbody th,
		td:nth-child(5) {
			flex: 1 1 100%;
		}

		td[data-label]::before {
			display: block;
			color: var(--text-muted);
			content: attr(data-label);
			font-size: 13px;
		}

		.mark:empty {
			display: none;
		}
	}
</style>
