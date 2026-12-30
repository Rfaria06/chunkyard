<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { api, ask, type Friend } from '#lib/api/client.ts';
	import Helpers from '#lib/friends/Helpers.svelte';
	import ServerChoice from '#lib/friends/ServerChoice.svelte';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { serverOf } from '#lib/tasks/words.ts';
	import { ago } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Card from '#lib/ui/Card.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Dot from '#lib/ui/Dot.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Page from '#lib/ui/Page.svelte';
	import PlayerFace from '#lib/ui/PlayerFace.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	let name = $state('');
	let chosen = $state<string[]>([]);
	let problem = $state('');
	let busy = $state(false);
	let adding: Dialog;

	$effect(() => {
		if (live.happened?.topic === 'PLAYERS') {
			invalidate('app:friends');
		}
	});

	function startAdding() {
		name = '';
		problem = '';
		chosen = live.servers.length === 1 ? live.servers.map(({ id }) => id) : [];
		adding.open();
	}

	async function add(event: SubmitEvent) {
		event.preventDefault();
		problem = '';
		busy = true;
		try {
			for (const id of chosen) {
				const path = { params: { path: { id } } };
				await ask(api.POST('/api/v1/servers/{id}/players', { ...path, body: { name } }));
			}
			adding.close();
		} catch (failure) {
			problem = (failure as Error).message;
		} finally {
			busy = false;
			await invalidate('app:friends');
		}
	}

	function lastSeen(friend: Friend) {
		if (!friend.lastSeen) return t.friends.never;
		const { value, unit } = ago(friend.lastSeen);
		return unit ? `${value} ${unit}` : value;
	}
</script>

{#snippet addFriend()}
	{#if live.servers.length}
		<Button main onclick={startAdding}><Icon name="add" size={16} />{t.friends.add}</Button>
	{/if}
{/snippet}

<Page
	icon="friends"
	name={t.friends.page}
	count={data.friends.length}
	text={t.friends.text}
	action={addFriend}
>
	{#if data.friends.length}
		<div class="table">
			<table>
				<thead>
					<tr>
						<th scope="col" class="mono">{t.friends.columns.name}</th>
						<th scope="col" class="mono">{t.friends.columns.servers}</th>
						<th scope="col" class="mono">{t.friends.columns.seen}</th>
					</tr>
				</thead>
				<tbody>
					{#each data.friends as friend (friend.id)}
						<tr>
							<th scope="row">
								<span class="person">
									<PlayerFace name={friend.name} size={30} />{friend.name}
								</span>
							</th>
							<td>
								<span class="servers">
									{#each friend.servers as id (id)}
										{const server = $derived(serverOf(id))}
										{#if server}
											<a href="/servers/{id}/players">
												<Dot color={worlds[server.picture].dot} size={8} />{server.name}
											</a>
										{/if}
									{/each}
								</span>
							</td>
							<td>
								{#if friend.playing}
									<span class="now"><Dot color="var(--good)" />{t.friends.playing}</span>
								{:else}
									{lastSeen(friend)}
								{/if}
							</td>
						</tr>
					{/each}
				</tbody>
			</table>
		</div>
	{:else}
		<Card title={t.friends.empty}><p class="muted">{t.friends.emptyText}</p></Card>
	{/if}

	{#if data.people}
		<Helpers people={data.people} me={data.me} onchange={() => invalidate('app:friends')} />
	{/if}
</Page>

<Dialog bind:this={adding} title={t.friends.adding.title}>
	<form id="adding" onsubmit={add}>
		<label>
			{t.friends.adding.name}
			<input
				class="text"
				bind:value={name}
				maxlength="16"
				required
				autocomplete="off"
				autocapitalize="off"
				spellcheck="false"
			/>
		</label>
		<ServerChoice label={t.friends.adding.servers} bind:chosen />
	</form>
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	{#snippet actions()}
		<Button onclick={() => adding.close()}>{t.dialog.cancel}</Button>
		<Button main submit form="adding" disabled={busy || !chosen.length}>
			{t.friends.adding.add}
		</Button>
	{/snippet}
</Dialog>

<style>
	.table {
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

	tbody tr:last-child > * {
		border-bottom: 0;
	}

	th:first-child {
		width: 32%;
	}

	th:last-child {
		width: 22%;
	}

	.person,
	.now,
	.servers,
	.servers a {
		display: flex;
		align-items: center;
	}

	.person {
		gap: 12px;
		font-weight: 500;
		overflow-wrap: anywhere;
	}

	.now {
		gap: 8px;
	}

	.servers {
		flex-wrap: wrap;
		gap: 4px 18px;
	}

	.servers a {
		gap: 8px;
		min-height: 28px;
		text-decoration: none;
	}

	.servers a:hover {
		text-decoration: underline;
		text-underline-offset: 4px;
	}

	form,
	label {
		display: flex;
		flex-direction: column;
	}

	form {
		gap: 18px;
	}

	label {
		gap: 6px;
		font-weight: 500;
	}

	.problem {
		color: var(--warning);
	}

	/* A table does not fit on a phone, so everybody becomes a block of their own. */
	@media (max-width: 760px) {
		thead {
			display: none;
		}

		tr {
			display: grid;
			grid-template-columns: 1fr auto;
			align-items: center;
			gap: 6px 16px;
			padding: 14px 0;
			border-bottom: 1px solid var(--line);
		}

		tbody tr:last-child {
			border-bottom: 0;
		}

		th,
		td {
			padding: 0;
			border: 0;
		}

		tbody th:first-child {
			width: auto;
		}

		td:nth-child(2) {
			grid-row: 2;
			grid-column: 1 / 3;
		}
	}
</style>
