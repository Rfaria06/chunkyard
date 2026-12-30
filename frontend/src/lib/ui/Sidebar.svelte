<script lang="ts">
	import { page } from '$app/state';
	import { signOut, type Me } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import Face from './Face.svelte';
	import Icon from './Icon.svelte';
	import Logo from './Logo.svelte';
	import Search from './Search.svelte';
	import Dot from './Dot.svelte';
	import { destinations, pageOf } from './navigation.ts';
	import { live } from '#lib/live.svelte.ts';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { me }: { me: Me } = $props();

	const remembered = 'chunkyard.sidebar.minimized';
	let minimized = $state(localStorage.getItem(remembered) === 'true');
	let signOutFailed = $state(false);
	let search: Search;

	const pages = $derived(destinations(me));
	const searchable = $derived([
		...pages,
		...live.servers.map((server) => ({
			href: pageOf(server),
			name: server.name,
			icon: 'servers' as const
		}))
	]);
	const counts: Record<string, number> = $derived({
		'/': live.servers.length,
		'/scheduled-tasks': live.tasks.length
	});
	const here = $derived(
		['/servers/new', '/servers/import'].includes(page.url.pathname) ? '/' : page.url.pathname
	);
	const toggleName = $derived(minimized ? t.nav.expand : t.nav.minimize);
	const commandKey = navigator.platform.startsWith('Mac') ? '⌘' : 'Ctrl';

	function toggle() {
		minimized = !minimized;
		localStorage.setItem(remembered, String(minimized));
	}
</script>

<aside class={{ minimized }}>
	<div class="brand">
		<a href="/" aria-label={t.app}><Logo /><span class="word">{t.app}</span></a>
		<button
			type="button"
			class="toggle wide"
			onclick={toggle}
			aria-label={toggleName}
			title={toggleName}
		>
			<Icon name={minimized ? 'expand' : 'minimize'} />
		</button>
	</div>

	<div class="search wide">
		<button type="button" onclick={() => search.open()} aria-label={t.search.open}>
			<Icon name="search" size={16} />
			<span class="word">{t.search.open}</span>
			<kbd class="word">{commandKey}</kbd><kbd class="word">K</kbd>
		</button>
	</div>

	<div class="pages">
		<p class="mono word">{t.nav.label}</p>
		<nav aria-label={t.nav.main}>
			{#each pages as { href, name, icon } (href)}
				<a {href} title={name} aria-label={name} aria-current={here === href ? 'page' : undefined}>
					<Icon name={icon} /><span class="word">{name}</span>
					{#if counts[href]}<span class="mono word count">{counts[href]}</span>{/if}
				</a>
			{/each}
		</nav>
	</div>

	{#if live.servers.length}
		<div class="pages wide">
			<p class="mono word">{t.servers.page}</p>
			<nav aria-label={t.servers.title}>
				{#each live.servers as server (server.id)}
					<a
						href={pageOf(server)}
						title={server.name}
						aria-label={server.name}
						aria-current={here.startsWith(pageOf(server)) ? 'page' : undefined}
					>
						<span class="dot"><Dot color={worlds[server.picture].dot} size={8} /></span>
						<span class="word">{server.name}</span>
						<span class="mono word count">
							{#if server.status.paused}
								{t.servers.paused}
							{:else if server.status.state === 'ONLINE'}
								{server.status.players.length}
							{:else}
								{t.servers.off}
							{/if}
						</span>
					</a>
				{/each}
			</nav>
		</div>
	{/if}

	<div class="account">
		<button
			type="button"
			popovertarget="account"
			aria-label={t.nav.account(me.name)}
			title={me.name}
		>
			<Face id={me.name} /><span class="word">{me.name}</span>
		</button>
		<div id="account" popover>
			<p class="muted">{signOutFailed ? t.nav.signOutFailed : me.name}</p>
			<button type="button" onclick={async () => (signOutFailed = !(await signOut()))}>
				<Icon name="signOut" />{t.nav.signOut}
			</button>
		</div>
	</div>
</aside>

<Search bind:this={search} destinations={searchable} />

<style>
	aside {
		position: sticky;
		top: 0;
		display: flex;
		flex: none;
		flex-direction: column;
		width: 240px;
		height: 100vh;
		overflow-y: auto;
		border-right: 1px solid var(--line);
		background: var(--ground-side);
	}

	a {
		text-decoration: none;
	}

	button {
		border: 0;
		background: none;
		cursor: pointer;
	}

	.word {
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}

	.brand {
		display: flex;
		align-items: center;
		justify-content: space-between;
		gap: 6px;
		padding: 16px 12px 12px 14px;
	}

	.brand a {
		display: flex;
		align-items: center;
		gap: 10px;
		min-height: 36px;
		font-size: 15px;
		font-weight: 500;
	}

	.toggle {
		display: grid;
		place-items: center;
		width: 36px;
		height: 36px;
		padding: 0;
		border-radius: 8px;
		color: var(--text-muted);
	}

	.toggle:hover {
		color: var(--text);
	}

	.search {
		padding: 0 10px 18px;
	}

	.search button {
		display: flex;
		align-items: center;
		gap: 4px;
		width: 100%;
		min-height: var(--target);
		padding: 0 9px 0 12px;
		border: 1px solid #242424;
		border-radius: 9px;
		background: var(--ground-field);
		color: var(--text-soft);
	}

	.search span {
		flex: 1;
		margin-left: 8px;
		text-align: left;
	}

	kbd {
		display: grid;
		place-items: center;
		min-width: 20px;
		height: 20px;
		padding: 0 4px;
		border-radius: 5px;
		background: #2b2b2b;
		color: var(--text-muted);
		font: 13px var(--mono);
	}

	.pages {
		padding: 18px 10px;
		border-top: 1px solid var(--line-side);
	}

	.pages p {
		margin-bottom: 8px;
		padding: 0 12px;
	}

	nav {
		display: flex;
		flex-direction: column;
		gap: 2px;
	}

	nav a {
		display: flex;
		align-items: center;
		gap: 12px;
		min-height: var(--target);
		padding: 0 12px;
		border-radius: 8px;
		color: var(--text-soft);
	}

	nav a:hover {
		color: var(--text);
	}

	nav a[aria-current='page'] {
		background: linear-gradient(#2e2e2e, #232323);
		box-shadow: inset 0 0 0 1px #363636;
		color: #f5f5f5;
	}

	.count {
		flex: none;
		margin-left: auto;
	}

	.dot {
		display: grid;
		flex: none;
		place-items: center;
		width: 18px;
	}

	.account {
		margin-top: auto;
		padding: 12px 10px;
		border-top: 1px solid var(--line-side);
	}

	.account button {
		display: flex;
		align-items: center;
		gap: 12px;
		width: 100%;
		min-height: var(--target);
		padding: 0 8px;
		border-radius: 8px;
	}

	.account button:hover {
		background: var(--card);
	}

	[popovertarget] {
		anchor-name: --account;
	}

	#account {
		position-anchor: --account;
		position-area: top span-right;
		min-width: 219px;
		margin: 0 0 8px;
		padding: 8px;
		border: 1px solid #333;
		border-radius: 12px;
		background: var(--card);
		color: var(--text);
	}

	#account p {
		padding: 4px 8px 8px;
	}

	#account button:hover {
		background: var(--line);
	}

	@media (min-width: 761px) {
		.minimized {
			width: 63px;
		}

		.minimized .word {
			display: none;
		}

		.minimized .brand {
			flex-direction: column;
		}
	}

	@media (max-width: 760px) {
		aside {
			z-index: 1;
			flex-direction: row;
			align-items: center;
			width: 100%;
			height: auto;
			overflow: visible;
			border-right: 0;
			border-bottom: 1px solid var(--line);
		}

		.wide,
		.word {
			display: none;
		}

		.brand {
			padding: 10px 14px;
		}

		.pages {
			margin-left: auto;
			padding: 6px 0;
			border: 0;
		}

		nav {
			flex-direction: row;
			gap: 0;
		}

		.account {
			margin: 0;
			padding: 6px 8px 6px 0;
			border: 0;
		}

		#account {
			position-area: bottom span-left;
			margin: 8px 0 0;
		}
	}
</style>
