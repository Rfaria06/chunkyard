<script lang="ts">
	import { goto, invalidate } from '$app/navigation';
	import { page } from '$app/state';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import { isAdmin } from '#lib/me.ts';
	import Controls from '#lib/servers/Controls.svelte';
	import Leaving from '#lib/servers/Leaving.svelte';
	import Status from '#lib/servers/Status.svelte';
	import Steps from '#lib/servers/Steps.svelte';
	import Button from '#lib/ui/Button.svelte';
	import Copy from '#lib/ui/Copy.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';
	import Island, { moodOf } from '#lib/worlds/Island.svelte';
	import World from '#lib/worlds/World.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data, children } = $props();

	let glow = $state<string>();

	const server = $derived(live.servers.find(({ id }) => id === data.server.id) ?? data.server);
	const status = $derived(server.status);
	const overview = $derived(pageOf(server));
	const tabs = $derived([
		{ href: overview, name: t.server.overview },
		{ href: `${overview}/players`, name: t.server.players },
		...(server.kind === 'VANILLA'
			? []
			: [{ href: `${overview}/mods`, name: t.mods.tab(t.mods.words[server.kind]) }]),
		{ href: `${overview}/world`, name: t.server.world },
		{ href: `${overview}/settings`, name: t.server.settings },
		{ href: `${overview}/console`, name: isAdmin() ? t.server.console : t.console.title }
	]);
	/** Without the ones that are turned off, or still to come. */
	const about = $derived.by(() => {
		const mods = data.mods?.mods.filter(({ on, waiting }) => on && waiting !== 'ADD').length;
		return mods ? t.mods.count(mods, t.mods.words[server.kind]) : t.server.kinds[server.kind];
	});
	/** The page about upgrades has no tab of its own, because nobody needs it on most days. */
	const current = $derived(
		page.url.pathname === `${overview}/upgrade` ? overview : page.url.pathname
	);
	// The server changes its mods when it starts, and then says whether that worked.
	let before: { id: string; state: string } | undefined;
	$effect(() => {
		const now = { id: server.id, state: status.state };
		if (
			before?.id === now.id &&
			before.state !== now.state &&
			['STARTING', 'ONLINE', 'OFF', 'FAILED'].includes(now.state)
		) {
			invalidate('app:mods');
		}
		before = now;
	});
	// It was archived or deleted, or whoever is here does not help on it anymore.
	let known: string | undefined;
	$effect(() => {
		if (live.servers.some(({ id }) => id === data.server.id)) {
			known = data.server.id;
		} else if (known === data.server.id) {
			goto('/');
		}
	});
	const tab = $derived(tabs.find(({ href }) => href === current));
</script>

<svelte:head>
	<title>{server.name}, {tab?.name} · {t.app}</title>
</svelte:head>

<p class="where">
	<span class="muted"><Icon name="servers" size={16} /></span>
	<a href="/" class="muted">{t.servers.page}</a><span class="slash">/</span>{server.name}
</p>

{#if page.url.pathname === overview}
	<div class="wide">
		<div class="hero" style:--glow={glow ?? worlds[server.picture].glow}>
			<div class="words">
				<Status {server} />
				<h1>{server.name} <span>{server.version}</span></h1>
				{#if ['PREPARING', 'STARTING', 'GOING_BACK'].includes(status.state)}
					<Steps {server} />
				{:else if status.state === 'LEAVING'}
					<Leaving {server} />
				{:else if status.problem}
					<p class="problem">{status.problem.message}</p>
				{:else}
					{#if status.paused}<p class="muted">{t.server.pausedText}</p>{/if}
					<p class="muted">{about}. {t.server.joinAt}</p>
					<div class="address">
						<span>{server.address}</span><Copy
							text={server.address}
							main={status.state === 'ONLINE'}
						/>
					</div>
				{/if}
				{#if server.health?.trouble}
					{const { why, help } = $derived(t.server.trouble[server.health.trouble])}
					<div class="trouble">
						<p>{why(server.health.speed)} {help}</p>
						{#if server.health.trouble !== 'COMPUTER'}
							<Button quiet href="{overview}/settings">{t.server.openSettings}</Button>
						{/if}
					</div>
				{/if}
				<Controls {server} main>
					{#if status.state === 'FAILED'}
						<Button href="{overview}/console">{t.server.openConsole}</Button>
					{:else if status.state === 'ONLINE' || status.state === 'OFF'}
						<Button href={server.joinPage} target="_blank">{t.server.openJoinPage}</Button>
					{/if}
				</Controls>
			</div>
			<div class="island">
				<Island
					picture={server.picture}
					width={230}
					mood={moodOf(server)}
					names={status.players}
					bind:glow
				/>
			</div>
		</div>
	</div>
{:else}
	<div class="wide small">
		<World picture={server.picture} width={56} />
		<div class="name">
			<p>{server.name} <span>{server.version}</span></p>
			<Status {server} counting />
		</div>
		{#if status.state === 'GOING_BACK' || status.step}<Steps {server} />{/if}
		{#if status.state === 'LEAVING'}<Leaving {server} />{/if}
		<Controls {server} />
	</div>
{/if}

<div class="tabs">
	<nav aria-label={server.name}>
		{#each tabs as { href, name } (href)}
			<a {href} aria-current={href === current ? 'page' : undefined}>{name}</a>
		{/each}
	</nav>
</div>

<main>{@render children()}</main>

<style>
	.where,
	.wide,
	nav,
	main {
		max-width: 1200px;
		margin: 0 auto;
		padding: 0 28px;
	}

	.where {
		display: flex;
		align-items: center;
		gap: 10px;
		padding-top: 20px;
	}

	.where span {
		display: flex;
	}

	.where a {
		text-decoration: none;
	}

	.where .slash {
		color: var(--text-dim);
	}

	.wide {
		padding-top: 16px;
		padding-bottom: 8px;
	}

	.hero {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 40px;
		overflow: clip;
		min-height: 336px;
		padding: 24px 40px 24px 28px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: radial-gradient(48% 100% at 82% 50%, var(--glow) 0%, var(--card) 100%);
	}

	.words {
		position: relative;
		z-index: 1;
		display: flex;
		flex: 1 1 380px;
		flex-direction: column;
		align-items: flex-start;
		gap: 14px;
		min-width: 0;
	}

	h1 {
		font-size: 40px;
		overflow-wrap: anywhere;
	}

	h1 span,
	.name span {
		color: var(--text-dim);
	}

	.problem {
		max-width: 60ch;
	}

	.trouble {
		max-width: 60ch;
		padding: 10px 16px;
		border-radius: 12px;
		background: #141414;
		box-shadow: inset 0 0 0 1px #2e2e2e;
	}

	.address {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 8px 12px;
		padding: 5px 5px 5px 16px;
		border-radius: 12px;
		background: #141414;
		box-shadow: inset 0 0 0 1px #2e2e2e;
		font: 13px var(--mono);
	}

	.small {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 12px 16px;
		padding-bottom: 16px;
	}

	.name {
		flex: 1 1 240px;
		min-width: 0;
	}

	.name > p:first-child {
		font-size: 24px;
		line-height: 1.2;
		letter-spacing: -0.015em;
		overflow-wrap: anywhere;
	}

	.tabs {
		border-bottom: 1px solid var(--line);
	}

	nav {
		display: flex;
		flex-wrap: wrap;
		gap: 0 26px;
	}

	nav a {
		padding: 12px 0;
		color: var(--text-muted);
		text-decoration: none;
	}

	nav a:hover {
		color: var(--text);
	}

	nav a:last-child {
		margin-left: auto;
	}

	nav a[aria-current] {
		box-shadow: inset 0 -2px 0 var(--text);
		color: var(--text);
	}

	main {
		padding-top: 20px;
		padding-bottom: 56px;
	}

	@media (max-width: 760px) {
		.hero {
			padding: 24px;
		}

		.words {
			flex-basis: 260px;
		}

		nav {
			gap: 0 16px;
		}

		.island {
			margin: 20px auto 30px;
		}
	}
</style>
