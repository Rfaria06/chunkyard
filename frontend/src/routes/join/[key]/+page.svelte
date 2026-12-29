<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { t } from '#lib/i18n/index.ts';
	import About from '#lib/ui/About.svelte';
	import Copy from '#lib/ui/Copy.svelte';
	import Dot from '#lib/ui/Dot.svelte';
	import World from '#lib/worlds/World.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	const title = $derived(t.join.title(data.server));

	$effect(() => {
		const timer = setInterval(() => {
			if (document.visibilityState === 'visible') {
				invalidate('app:join');
			}
		}, 15_000);
		return () => clearInterval(timer);
	});
</script>

<svelte:head>
	<title>{title}</title>
</svelte:head>

<div class="page">
	<header style:--glow={worlds[data.picture].glow}>
		<World picture={data.picture} width={216} />
		<h1>{title}</h1>
		<div class="status">
			<span class="badge">
				<Dot color={data.online ? 'var(--good)' : '#6e6e6e'} />
				{data.online ? t.join.online : t.join.offline}
			</span>
			{#if data.playing}<b>{t.server.playingCount(data.playing)}</b>{/if}
		</div>
	</header>
	<main>
		<ol>
			<li>
				<h2>{t.join.install(data.version)}</h2>
				<p>{t.join.installText(data.version)}</p>
			</li>
			<li>
				<h2>{t.join.add}</h2>
				<p>{t.join.addText}</p>
				<div class="address"><b>{data.address}</b><Copy main text={data.address} /></div>
			</li>
			<li>
				<h2>{data.open ? t.join.open : t.join.getAdded}</h2>
				<p>{data.open ? t.join.openText : t.join.getAddedText(data.owner)}</p>
			</li>
		</ol>
	</main>
	<footer><About /></footer>
</div>

<style>
	/* Friends open this on their phone, so everything is a bit larger here. */
	.page {
		--target: 44px;

		max-width: 480px;
		min-height: 100vh;
		margin: 0 auto;
		font-size: 16px;
	}

	header {
		display: flex;
		flex-direction: column;
		align-items: center;
		gap: 10px;
		padding: 22px 20px 16px;
		background: radial-gradient(75% 75% at 50% 34%, var(--glow) 0%, var(--card) 100%);
		box-shadow: inset 0 0 0 1px #282828;
	}

	h1 {
		font-size: 36px;
		text-align: center;
		overflow-wrap: anywhere;
	}

	.status {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: center;
		gap: 12px 16px;
	}

	.badge {
		display: inline-flex;
		align-items: center;
		gap: 7px;
		padding: 3px 9px;
		border-radius: 7px;
		background: #222;
		box-shadow: inset 0 0 0 1px #303030;
		font-size: 14px;
	}

	b {
		font-weight: 500;
	}

	main {
		padding: 14px 20px 20px;
	}

	ol {
		margin: 0;
		padding: 0;
		list-style: none;
	}

	li {
		padding: 14px 0;
		border-top: 1px solid var(--line);
	}

	h2 {
		margin-bottom: 4px;
		font-size: 17px;
	}

	p {
		color: var(--text-muted);
		font-size: 15px;
		line-height: 1.5;
	}

	.address {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 8px;
		margin-top: 10px;
		padding: 6px 6px 6px 14px;
		border-radius: 12px;
		background: #1b1b1b;
	}

	.address b {
		overflow-wrap: anywhere;
	}

	footer {
		padding: 0 20px 24px;
	}

	@media (min-width: 761px) {
		.page {
			display: flex;
			flex-direction: column;
			justify-content: center;
		}

		header {
			border-radius: 14px;
		}
	}
</style>
