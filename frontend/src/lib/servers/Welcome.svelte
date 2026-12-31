<!-- What an admin sees until there is a server: whether everything is there to run one. -->
<script lang="ts">
	import { api, type Readiness } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { sizeOf } from '#lib/size.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Island from '#lib/worlds/Island.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { name }: { name: string } = $props();

	const words = t.welcome;
	const usualPort = 25565;
	/** In bytes. A server with its backups quickly needs more than this. */
	const enough = 10 * 1024 ** 3;

	let readiness = $state.raw<Readiness>();
	const problem = $derived.by(() => {
		if (!readiness) return '';
		if (readiness.problem) return readiness.problem.message;
		return readiness.freeSpace < enough ? words.little(sizeOf(readiness.freeSpace)) : '';
	});

	let router: Dialog;
	let glow = $state<string>();

	$effect(() => {
		api
			.GET('/api/v1/installation/readiness')
			.then(({ data }) => (readiness = data))
			.catch(() => undefined);
	});
</script>

{#snippet mark(state: 'done' | 'warning' | 'optional')}
	<span class={['mark', state]}>
		<Icon name={state === 'done' ? 'done' : state === 'warning' ? 'warning' : 'add'} size={18} />
	</span>
{/snippet}

<section style:--glow={glow ?? worlds.MEADOW.glow}>
	<div class="words">
		<div>
			<h2>{words.title(name)}</h2>
			<p class="muted">
				{#if readiness}{readiness.problem
						? words.notReady
						: words.ready}{:else}{words.checking}{/if}
			</p>
		</div>
		{#if readiness}
			<ul>
				<li>
					{@render mark(problem ? 'warning' : 'done')}
					<div>
						<p>{readiness.problem ? words.cannotRun : words.canRun}</p>
						<p class={problem ? 'problem' : 'muted'}>
							{problem ||
								words.computer(
									Math.round((readiness.memory ?? 0) / 1024),
									sizeOf(readiness.freeSpace)
								)}
						</p>
					</div>
				</li>
				<li>
					{@render mark(readiness.besideWorlds === undefined ? 'warning' : 'done')}
					<div>
						<p>{readiness.besideWorlds === undefined ? words.noBackups : words.backups}</p>
						<p class="muted">
							{readiness.besideWorlds === undefined
								? words.noBackupsText
								: readiness.besideWorlds
									? words.besideWorlds
									: words.apart}
						</p>
					</div>
					{#if readiness.besideWorlds !== false}
						<Button quiet href="/settings">{t.attention.choosePlace}</Button>
					{/if}
				</li>
				<li>
					{@render mark('optional')}
					<div>
						<p>{words.router}</p>
						<p class="muted">{words.routerText(usualPort)}</p>
					</div>
					<Button quiet onclick={() => router.open()}>{words.showMe}</Button>
				</li>
				{#if !readiness.curseForge}
					<li>
						{@render mark('optional')}
						<div>
							<p>{words.curseForge}</p>
							<p class="muted">{words.curseForgeText}</p>
						</div>
						<Button quiet href="/settings">{words.addKey}</Button>
					</li>
				{/if}
			</ul>
		{/if}
		<div class="buttons">
			<Button main href="/servers/new">{words.create}</Button>
			<Button href="/servers/import">{t.newServer.import}</Button>
		</div>
	</div>
	<div class="island"><Island picture="MEADOW" width={210} mood="AWAKE" bind:glow /></div>
</section>

<Dialog bind:this={router} title={words.router}>
	<p>{words.how.text}</p>
	<ol>
		{#each words.how.steps(usualPort) as step (step)}<li>{step}</li>{/each}
	</ol>
	<p class="muted">{words.how.after}</p>
	{#snippet actions()}
		<Button main onclick={() => router.close()}>{t.dialog.close}</Button>
	{/snippet}
</Dialog>

<style>
	section {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		overflow: clip;
		gap: 24px 48px;
		padding: 28px 48px 28px 28px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: radial-gradient(60% 95% at 85% 52%, var(--glow) 0%, var(--card) 100%);
	}

	.words {
		position: relative;
		z-index: 1;
		display: flex;
		flex: 1 1 380px;
		flex-direction: column;
		gap: 22px;
		max-width: 640px;
		min-width: 0;
	}

	h2 {
		margin-bottom: 6px;
		font-size: 28px;
		font-weight: 400;
		letter-spacing: -0.02em;
		text-wrap: balance;
	}

	ul {
		margin: 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 4px 14px;
		padding: 12px 0;
		border-top: 1px solid var(--line);
	}

	li > div {
		flex: 1 1 200px;
		min-width: 0;
	}

	li p:first-child {
		font-weight: 500;
	}

	li p:last-child {
		font-size: 13px;
	}

	.mark {
		display: flex;
		color: var(--text-dim);
	}

	.done {
		color: var(--good);
	}

	.warning,
	.problem {
		color: var(--warning);
	}

	ol {
		display: flex;
		flex-direction: column;
		gap: 8px;
		margin: 0;
		padding-left: 18px;
	}

	ol li {
		display: list-item;
		padding: 0;
		border: 0;
	}

	.buttons {
		display: flex;
		flex-wrap: wrap;
		gap: 12px;
	}

	@media (max-width: 760px) {
		section {
			padding: 22px 24px;
		}

		.island {
			margin: 20px auto 30px;
		}
	}
</style>
