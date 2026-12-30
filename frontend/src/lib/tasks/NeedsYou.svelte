<script lang="ts">
	import { api, ask, type Attention } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dot from '#lib/ui/Dot.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';
	import { worlds } from '#lib/worlds/worlds.ts';
	import { waitsFor } from '#lib/upgrades/words.ts';
	import { serverOf, targetOf } from './words.ts';

	let problem = $state('');

	// Some of it has no events of its own, such as a new version that somebody has just looked at.
	$effect(() => {
		live.refresh();
	});

	const isRunning = ({ task }: Attention) =>
		live.jobs.some((job) => job.kind === task?.kind && job.server === task?.server);

	const isUpgrade = ({ kind }: Attention) => kind.startsWith('UPGRADE_');

	function describe({ kind, server, task, problem, count, version = '' }: Attention) {
		const name = targetOf({ server });
		if (kind === 'SERVER_FAILED') {
			return { title: t.attention.serverFailed(name), text: problem?.message };
		}
		if (kind === 'DISK_LOW') {
			return { title: t.attention.diskLow, text: t.attention.diskLowText };
		}
		if (kind === 'UPGRADE_READY') {
			return {
				title: t.attention.upgradeReady(name, version),
				text: t.attention.upgradeReadyText
			};
		}
		if (kind === 'UPGRADE_WAITING') {
			const waiting = waitsFor(serverOf(server)?.kind ?? 'VANILLA', count ?? 0);
			return {
				title: t.attention.upgradeWaiting(name, version, waiting),
				text: t.attention.upgradeWaitingText
			};
		}
		if (kind === 'UPGRADE_SET_BACK') {
			return { title: t.attention.upgradeSetBack(name, version), text: undefined };
		}
		if (kind === 'MODPACK_UPDATE') {
			return {
				title: t.attention.modpackUpdate(name, version),
				text: t.attention.modpackUpdateText
			};
		}
		if (kind === 'MODPACK_SET_BACK') {
			return { title: t.attention.modpackSetBack(name, version), text: undefined };
		}
		if (kind === 'UPDATES') {
			return {
				title: t.attention.updates(name, count ?? 0),
				text: t.attention.updatesText
			};
		}
		if (kind === 'MODS_SET_BACK') {
			return { title: t.attention.setBack(name), text: undefined };
		}
		if (kind === 'BACKUPS_BESIDE_WORLDS' || !task) {
			return { title: t.attention.besideWorlds, text: t.attention.besideWorldsText };
		}
		const target = targetOf(task);
		if (kind === 'BACKUP_OVERDUE') {
			return { title: t.attention.backupOverdue(target), text: t.attention.backupOverdueText };
		}
		const damaged = task.last?.end?.damaged;
		if (damaged) {
			return { title: t.attention.damaged(damaged), text: problem?.message };
		}
		const title =
			task.kind === 'BACK_UP'
				? t.attention.backupFailed(target)
				: t.attention.taskFailed(t.tasks.names[task.kind]);
		return { title, text: problem?.message };
	}

	async function run(task: string) {
		problem = '';
		try {
			const path = { params: { path: { id: task } } };
			live.putJob(await ask(api.POST('/api/v1/scheduled-tasks/{id}/run', path)));
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}
</script>

{#if live.attention.length}
	<section>
		<h2>{t.attention.title} <span>{live.attention.length}</span></h2>
		{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
		<ul>
			{#each live.attention as attention (attention.kind + attention.server + attention.task?.id)}
				{const { title, text } = $derived(describe(attention))}
				{const server = $derived(serverOf(attention.server))}
				<li>
					<Dot color={server ? worlds[server.picture].dot : 'var(--warning)'} size={8} />
					<div>
						<p>{title}</p>
						{#if text}<p class="muted">{text}</p>{/if}
					</div>
					{#if attention.task}
						{const { id } = $derived(attention.task)}
						<Button disabled={isRunning(attention)} onclick={() => run(id)}>
							{attention.task.last?.end?.damaged ? t.attention.checkAgain : t.tasks.tryAgain}
						</Button>
					{:else if attention.kind === 'DISK_LOW'}
						<!-- There is no single place to go for that. -->
					{:else if server && attention.kind === 'SERVER_FAILED'}
						<Button href={pageOf(server)}>{t.attention.look}</Button>
					{:else if server && isUpgrade(attention)}
						<Button href="{pageOf(server)}/upgrade">{t.attention.details}</Button>
					{:else if server}
						<Button href="{pageOf(server)}/mods">{t.attention.look}</Button>
					{:else}
						<Button href="/settings">{t.attention.choosePlace}</Button>
					{/if}
				</li>
			{/each}
		</ul>
	</section>
{/if}

<style>
	section {
		padding: 20px 22px 6px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	h2 span {
		color: var(--text-dim);
	}

	ul {
		margin: 14px 0 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 10px 14px;
		padding: 14px 0;
		border-top: 1px solid var(--line);
	}

	div {
		flex: 1 1 220px;
	}

	.muted {
		font-size: 13px;
	}

	.problem {
		margin-top: 10px;
		color: var(--warning);
	}
</style>
