<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { api, ask, type MinecraftPlayer, type Player, type Players } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import { ago, moment } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Dot from '#lib/ui/Dot.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Menu, { type MenuItem } from '#lib/ui/Menu.svelte';
	import PlayerFace from '#lib/ui/PlayerFace.svelte';

	let { data } = $props();

	const roles = ['PLAYER', 'MODERATOR', 'OPERATOR'] as const;
	const hour = 3_600_000;
	const lengths = { hour, day: 24 * hour, week: 7 * 24 * hour, forever: 0 };
	const typingPause = 350;

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const id = $derived(data.server.id);
	/** The newest answer, until the page is loaded again. */
	let list = $derived(data.list);
	const isPlaying = (player: Player) => server.status.players.includes(player.name);

	const canJoin = $derived(
		list.players
			.filter(
				(player) =>
					!player.ban &&
					(player.allowed || player.role !== 'PLAYER' || isPlaying(player) || list.open)
			)
			.sort((one, other) => Number(isPlaying(other)) - Number(isPlaying(one)))
	);
	const banned = $derived(list.players.filter((player) => player.ban));
	const before = $derived(
		list.players.filter((player) => !player.ban && !canJoin.includes(player))
	);

	let problem = $state('');
	let busy = $state(false);
	let showingBanned = $state(false);
	let showingBefore = $state(false);

	let name = $state('');
	let found = $state.raw<MinecraftPlayer>();
	let unknown = $state('');
	let search: ReturnType<typeof setTimeout> | undefined;

	let chosen = $state.raw<Player>();
	let reason = $state('');
	let length = $state<keyof typeof lengths>('forever');
	let removal: Dialog;
	let banning: Dialog;

	// Whoever joins for the first time is new on the list.
	const playing = $derived(server.status.players.join());
	let known: string | undefined;
	$effect(() => {
		if (known !== undefined && known !== playing) {
			invalidate('app:players');
		}
		known = playing;
	});

	/** Looks the name up as soon as nobody types for a moment. */
	function lookUp() {
		clearTimeout(search);
		found = undefined;
		unknown = '';
		const wanted = name.trim();
		if (wanted) {
			search = setTimeout(async () => {
				const path = { params: { path: { name: wanted } } };
				try {
					const player = await ask(api.GET('/api/v1/minecraft-players/{name}', path));
					if (wanted === name.trim()) found = player;
				} catch (failure) {
					if (wanted === name.trim()) unknown = (failure as Error).message;
				}
			}, typingPause);
		}
	}

	async function run(request: () => Promise<Players>) {
		problem = '';
		busy = true;
		try {
			list = await request();
			// The page may be loading what was there before, and that must not have the last word.
			invalidate('app:players');
			return true;
		} catch (failure) {
			problem = (failure as Error).message;
			// What the page shows can differ from what the server did.
			await invalidate('app:players');
			return false;
		} finally {
			busy = false;
		}
	}

	const add = (wanted: string) =>
		run(() =>
			ask(
				api.POST('/api/v1/servers/{id}/players', {
					params: { path: { id } },
					body: { name: wanted }
				})
			)
		);

	async function addTyped(event: SubmitEvent) {
		event.preventDefault();
		clearTimeout(search);
		if (await add(name)) {
			name = '';
			found = undefined;
			unknown = '';
		}
	}

	const pathTo = (player: Player) => ({ params: { path: { id, player: player.id } } });

	const setRole = (player: Player, role: Player['role']) =>
		run(() =>
			ask(
				api.PUT('/api/v1/servers/{id}/players/{player}/role', {
					...pathTo(player),
					body: { role }
				})
			)
		);

	const remove = (player: Player) => {
		removal.close();
		return run(() => ask(api.DELETE('/api/v1/servers/{id}/players/{player}', pathTo(player))));
	};

	const kick = (player: Player) =>
		run(() =>
			ask(api.POST('/api/v1/servers/{id}/players/{player}/kick', { ...pathTo(player), body: {} }))
		);

	const ban = (player: Player) => {
		banning.close();
		const until = lengths[length] && new Date(Date.now() + lengths[length]).toISOString();
		const body = { reason, until: until || undefined };
		return run(() =>
			ask(api.PUT('/api/v1/servers/{id}/players/{player}/ban', { ...pathTo(player), body }))
		);
	};

	const endBan = (player: Player) =>
		run(() => ask(api.DELETE('/api/v1/servers/{id}/players/{player}/ban', pathTo(player))));

	const closeToOthers = () =>
		run(async () => {
			await ask(
				api.PUT('/api/v1/servers/{id}/settings/{setting}', {
					params: { path: { id, setting: 'ALLOWLIST' } },
					body: { value: 'true' }
				})
			);
			return ask(api.GET('/api/v1/servers/{id}/players', { params: { path: { id } } }));
		});

	function choose(player: Player, dialog: Dialog) {
		chosen = player;
		reason = '';
		length = 'forever';
		dialog.open();
	}

	function lastSeen(player: Player) {
		if (!player.lastSeen) return t.players.never;
		const { value, unit } = ago(player.lastSeen);
		return unit ? `${value} ${unit}` : value;
	}

	const menu = (player: Player): MenuItem[] => [
		...(isPlaying(player)
			? [{ name: t.players.kick, icon: 'signOut' as const, run: () => kick(player) }]
			: []),
		{ name: t.players.ban, icon: 'ban', run: () => choose(player, banning) }
	];
</script>

{#snippet person(player: Player)}
	<span class="person"><PlayerFace name={player.name} size={30} />{player.name}</span>
{/snippet}

<div class="page">
	<header>
		<h1>
			{list.open ? t.players.open : t.players.title}
			{#if !list.open && canJoin.length}<span>{canJoin.length}</span>{/if}
		</h1>
		{#if list.open}
			<p class="muted">{t.players.openText}</p>
			{#if isAdmin()}
				<Button disabled={busy} onclick={closeToOthers}>{t.players.close}</Button>
			{/if}
		{/if}
	</header>

	<form onsubmit={addTyped}>
		<label for="add">{t.players.add}</label>
		<div>
			<input
				id="add"
				class="text"
				bind:value={name}
				oninput={lookUp}
				maxlength="16"
				required
				autocomplete="off"
				autocapitalize="off"
				spellcheck="false"
			/>
			<Button main submit disabled={busy}>{t.players.addButton}</Button>
		</div>
		<p class="found" aria-live="polite">
			{#if found}
				<PlayerFace name={found.name} size={32} />
				<span>
					<b>{found.name}</b>
					{canJoin.some((player) => player.id === found?.id)
						? t.players.onTheList
						: t.players.found}
				</span>
				<span class="good"><Icon name="done" /></span>
			{:else if unknown}
				<span class="muted">{unknown}</span>
			{/if}
		</p>
	</form>

	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}

	{#if canJoin.length}
		<div class="table">
			<table>
				<thead>
					<tr>
						<th scope="col" class="mono">{t.players.columns.name}</th>
						<th scope="col" class="mono">{t.players.columns.seen}</th>
						<th scope="col" class="mono">{t.players.columns.role}</th>
						<th scope="col"><span class="hidden">{t.players.columns.action}</span></th>
					</tr>
				</thead>
				<tbody>
					{#each canJoin as player (player.id)}
						<tr>
							<th scope="row">{@render person(player)}</th>
							<td>
								{#if isPlaying(player)}
									<span class="now"><Dot color="var(--good)" />{t.players.playing}</span>
								{:else}
									{lastSeen(player)}
								{/if}
							</td>
							<td>
								<select
									aria-label={t.players.role(player.name)}
									disabled={busy}
									bind:value={() => player.role, (role) => setRole(player, role as Player['role'])}
								>
									{#each roles as role (role)}
										<option value={role}>{t.players.roles[role]}</option>
									{/each}
								</select>
							</td>
							<td>
								<span class="actions">
									{#if player.allowed || player.role !== 'PLAYER'}
										<Button
											quiet
											disabled={busy}
											onclick={() => (isPlaying(player) ? choose(player, removal) : remove(player))}
										>
											{t.players.remove}
										</Button>
									{/if}
									<Menu label={t.players.more(player.name)} items={menu(player)} />
								</span>
							</td>
						</tr>
					{/each}
				</tbody>
			</table>
		</div>
		<p class="muted small">
			<b>{t.players.moderators}</b>
			{t.players.moderatorsCan} <b>{t.players.operators}</b>
			{t.players.operatorsCan}
		</p>
	{:else}
		<section>
			<h2>{t.players.empty}</h2>
			<p class="muted">{t.players.emptyText}</p>
		</section>
	{/if}

	{#if banned.length}
		<div class="more">
			<h2>{t.players.banned(banned.length)}</h2>
			<Button onclick={() => (showingBanned = !showingBanned)}>
				{showingBanned ? t.players.hide : t.players.show}
			</Button>
			{#if showingBanned}
				<ul>
					{#each banned as player (player.id)}
						<li>
							{@render person(player)}
							<p class="muted">
								{player.ban?.until
									? t.players.bannedUntil(moment(player.ban.until))
									: t.players.bannedForever}{#if player.ban?.reason}<br />“{player.ban.reason}”{/if}
							</p>
							<Button disabled={busy} onclick={() => endBan(player)}>{t.players.endBan}</Button>
						</li>
					{/each}
				</ul>
			{/if}
		</div>
	{/if}

	{#if before.length}
		<div class="more">
			<h2>{t.players.before(before.length)}</h2>
			<Button onclick={() => (showingBefore = !showingBefore)}>
				{showingBefore ? t.players.hide : t.players.show}
			</Button>
			{#if showingBefore}
				<ul>
					{#each before as player (player.id)}
						<li>
							{@render person(player)}
							<p class="muted">{lastSeen(player)}</p>
							<Button disabled={busy} onclick={() => add(player.name)}>
								{t.players.addAgain}
							</Button>
						</li>
					{/each}
				</ul>
			{/if}
		</div>
	{/if}
</div>

<Dialog bind:this={removal} title={chosen ? t.players.removing.title(chosen.name) : ''}>
	<p>{chosen && t.players.removing.text(chosen.name)}</p>
	{#snippet actions()}
		<Button onclick={() => chosen && remove(chosen)}>{t.players.removing.remove}</Button>
		<Button main onclick={() => removal.close()}>{t.players.removing.keep}</Button>
	{/snippet}
</Dialog>

<Dialog bind:this={banning} title={chosen ? t.players.banning.title(chosen.name) : ''}>
	<p>{chosen && t.players.banning.text(chosen.name)}</p>
	<label class="field">
		{t.players.banning.length}
		<select bind:value={length}>
			{#each Object.entries(t.players.banning.lengths) as [value, words] (value)}
				<option {value}>{words}</option>
			{/each}
		</select>
	</label>
	<label class="field">
		{t.players.banning.reason}
		<input
			class="text"
			bind:value={reason}
			placeholder={t.players.banning.reasonExample}
			maxlength="100"
			autocomplete="off"
		/>
	</label>
	{#snippet actions()}
		<Button onclick={() => chosen && ban(chosen)}>{t.players.banning.ban}</Button>
		<Button main onclick={() => banning.close()}>{t.players.banning.cancel}</Button>
	{/snippet}
</Dialog>

<style>
	.page {
		display: flex;
		flex-direction: column;
		gap: 22px;
	}

	header {
		display: flex;
		flex-direction: column;
		align-items: flex-start;
		gap: 10px;
	}

	h1 {
		font-size: 24px;
	}

	h1 span {
		color: var(--text-dim);
	}

	form {
		display: flex;
		flex-direction: column;
		gap: 8px;
		max-width: 560px;
	}

	form label {
		font-weight: 500;
	}

	form div {
		display: flex;
		gap: 10px;
	}

	.found {
		display: flex;
		align-items: center;
		gap: 10px;
		min-height: 40px;
	}

	b {
		font-weight: 500;
	}

	.good {
		display: flex;
		color: var(--good);
	}

	.problem {
		color: var(--warning);
	}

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

	th:nth-child(2) {
		width: 24%;
	}

	.hidden {
		position: absolute;
		overflow: hidden;
		width: 1px;
		height: 1px;
		clip-path: inset(50%);
	}

	.person,
	.now,
	.actions {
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

	.actions {
		justify-content: flex-end;
		gap: 12px;
	}

	.small {
		font-size: 13px;
	}

	section {
		display: flex;
		flex-direction: column;
		gap: 6px;
		padding: 20px 22px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	.more {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 12px;
		padding-top: 18px;
		border-top: 1px solid var(--line);
	}

	ul {
		width: 100%;
		margin: 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 8px 24px;
		padding: 12px 0;
		border-top: 1px solid var(--line);
	}

	li .person {
		flex: 0 1 220px;
	}

	li p {
		flex: 1 1 200px;
		overflow-wrap: anywhere;
	}

	.field {
		display: flex;
		flex-direction: column;
		gap: 6px;
		font-weight: 500;
	}

	.field select {
		align-self: flex-start;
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
			gap: 8px 16px;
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
	}
</style>
