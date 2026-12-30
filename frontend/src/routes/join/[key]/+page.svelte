<script lang="ts">
	import { invalidate } from '$app/navigation';
	import { t } from '#lib/i18n/index.ts';
	import { page } from '$app/state';
	import { shortDay } from '#lib/time.svelte.ts';
	import About from '#lib/ui/About.svelte';
	import Button from '#lib/ui/Button.svelte';
	import Copy from '#lib/ui/Copy.svelte';
	import Dot from '#lib/ui/Dot.svelte';
	import Island from '#lib/worlds/Island.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	let explaining = $state(false);
	let glow = $state<string>();

	const title = $derived(t.join.title(data.server));
	const others = $derived(data.versions.filter((version) => version !== data.version));
	const modpack = $derived(data.pack?.modpack);
	const needed = $derived(data.pack?.needed.length || modpack ? data.pack : undefined);
	const onCurseForge = $derived(modpack?.source === 'CURSEFORGE');
	/** Whoever makes a modpack should also be the one that friends get it from, unless something was added to it. */
	const pack = $derived(
		modpack && onCurseForge
			? { href: `curseforge://install?addonId=${modpack.project}&fileId=${modpack.release}` }
			: modpack?.whole
				? { href: modpack.page, target: '_blank' }
				: { href: `/api/v1/join/${page.params.key}/pack`, download: `${data.server}.mrpack` }
	);
	const onTheirOwn = $derived(data.pack?.onTheirOwn ?? []);
	const added = $derived(
		[...(data.pack?.needed ?? []), ...(data.pack?.extras ?? [])].filter(
			(name) => !onTheirOwn.some((mod) => mod.name === name)
		)
	);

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

{#snippet getPack(main: boolean)}
	<div class="pack">
		<Button {main} {...pack}>{t.join.getPack}</Button>
		<Button onclick={() => (explaining = !explaining)}>{t.join.howTo}</Button>
	</div>
	{#if explaining}
		<ol class="steps">
			{#each onCurseForge ? t.join.curseForgeSteps : t.join.packSteps as step (step)}
				<li>{step}</li>
			{/each}
		</ol>
		<p>
			{#if onCurseForge}
				<a href="https://www.curseforge.com/download/app" target="_blank" rel="noreferrer">
					{t.join.curseForgeApp}
				</a>
			{:else}
				<a href="https://modrinth.com/app" target="_blank" rel="noreferrer">{t.join.modrinthApp}</a>
			{/if}
		</p>
	{/if}
{/snippet}

<div class="page">
	<header style:--glow={glow ?? worlds[data.picture].glow}>
		<div class="island">
			<!-- Who is playing is nobody's business here, only how many. -->
			<Island
				picture={data.picture}
				width={216}
				mood={data.paused ? 'PAUSED' : data.online ? 'AWAKE' : 'ASLEEP'}
				names={Array.from({ length: data.playing }, (_, index) => `${index} friend`)}
				madeUp
				bind:glow
			/>
		</div>
		<h1>{title}</h1>
		<div class="status">
			<span class="badge">
				{#if data.paused}
					<Dot color="var(--warning)" />{t.join.paused}
				{:else}
					<Dot color={data.online ? 'var(--good)' : '#6e6e6e'} />
					{data.online ? t.join.online : t.join.offline}
				{/if}
			</span>
			{#if data.paused}<b>{t.join.pausedText}</b>{/if}
			{#if data.playing}<b>{t.server.playingCount(data.playing)}</b>{/if}
		</div>
	</header>
	<main>
		<ol>
			{#if needed}
				<li>
					<h2>{t.join.pack}</h2>
					<p>
						{#if modpack}
							{t.join.modpackText(modpack.name, modpack.number)}
							{#if added.length}{t.join.modpackAdded(added)}{/if}
						{:else}
							{t.join.packText(data.version, data.server)}
						{/if}
						{#if needed.changed}{t.join.packChanged(shortDay(needed.changed))}{/if}
					</p>
					{@render getPack(true)}
					{#if modpack && onCurseForge}
						<p>
							<a href={modpack.page} target="_blank" rel="noreferrer">{t.join.onCurseForge}</a>
						</p>
					{/if}
					{#if needed.without.length}<p>{t.join.without(needed.without)}</p>{/if}
					{#if onTheirOwn.length}
						<p>{t.join.onTheirOwn}</p>
						<ul>
							{#each onTheirOwn as mod (mod.name)}
								<li>
									{#if mod.page}
										<a href={mod.page} target="_blank" rel="noreferrer">{mod.name}</a>
									{:else}{mod.name}{/if}
								</li>
							{/each}
						</ul>
					{/if}
				</li>
			{:else}
				<li>
					<h2>{t.join.install(data.version)}</h2>
					<p>
						{t.join.installText(data.version)}
						{#if others.length}{t.join.others(others)}{/if}
					</p>
				</li>
			{/if}
			<li>
				<h2>{t.join.add}</h2>
				<p>{needed && !modpack?.whole ? t.join.addTextPack : t.join.addText}</p>
				<div class="address"><b>{data.address}</b><Copy main text={data.address} /></div>
			</li>
			<li>
				<h2>{data.open ? t.join.open : t.join.getAdded}</h2>
				<p>{data.open ? t.join.openText : t.join.getAddedText(data.owner)}</p>
			</li>
			{#if data.pack && !needed}
				<li>
					<h2>{t.join.extras}</h2>
					<p>{t.join.extrasText(data.pack.extras)}</p>
					{@render getPack(false)}
				</li>
			{/if}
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
		overflow: clip;
		padding: 22px 20px 16px;
		background: radial-gradient(75% 75% at 50% 34%, var(--glow) 0%, var(--card) 100%);
		box-shadow: inset 0 0 0 1px #282828;
	}

	.island {
		margin: 16px 0 34px;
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

	.pack {
		display: flex;
		gap: 10px;
		margin-top: 10px;
	}

	.steps {
		margin: 12px 0;
		padding-left: 20px;
		list-style: decimal;
	}

	.steps li {
		padding: 4px 0;
		border: 0;
		color: var(--text-muted);
		font-size: 15px;
	}

	ul {
		margin: 8px 0;
		padding-left: 20px;
	}

	ul li {
		padding: 4px 0;
		border: 0;
		font-size: 15px;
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
