<script lang="ts">
	import Archive from '#lib/archive/Archive.svelte';
	import { t } from '#lib/i18n/index.ts';
	import { live } from '#lib/live.svelte.ts';
	import ServerCard from '#lib/servers/ServerCard.svelte';
	import Welcome from '#lib/servers/Welcome.svelte';
	import NeedsYou from '#lib/tasks/NeedsYou.svelte';
	import Button from '#lib/ui/Button.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Page from '#lib/ui/Page.svelte';
	import Island from '#lib/worlds/Island.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	let glow = $state<string>();
</script>

{#snippet newServer()}
	{#if data.me.admin && live.servers.length}
		<Button main href="/servers/new"><Icon name="add" size={16} />{t.servers.new}</Button>
	{/if}
{/snippet}

<Page
	icon="servers"
	name={t.servers.page}
	title={t.servers.title}
	count={live.servers.length}
	action={newServer}
>
	{#if live.servers.length}
		<div class="servers">
			{#each live.servers as server (server.id)}
				<ServerCard {server} />
			{/each}
		</div>
		<NeedsYou />
	{:else if data.me.admin}
		<Welcome name={data.me.name} />
	{:else}
		<section style:--glow={glow ?? worlds.MEADOW.glow}>
			<div class="words">
				<h2>{t.servers.empty}</h2>
				<p class="muted">{t.servers.emptyHelper}</p>
			</div>
			<div class="island"><Island picture="MEADOW" width={210} mood="AWAKE" bind:glow /></div>
		</section>
	{/if}
	{#if data.me.admin}<Archive />{/if}
</Page>

<style>
	.servers {
		display: grid;
		grid-template-columns: repeat(auto-fit, minmax(min(100%, 400px), 1fr));
		gap: 16px;
	}

	section {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		overflow: clip;
		gap: 24px;
		min-height: 316px;
		padding: 22px 48px 22px 24px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: radial-gradient(60% 95% at 85% 52%, var(--glow) 0%, var(--card) 100%);
	}

	.words {
		position: relative;
		z-index: 1;
		display: flex;
		flex: 1 1 200px;
		flex-direction: column;
		gap: 8px;
	}

	h2 {
		font-size: 28px;
		font-weight: 400;
		letter-spacing: -0.02em;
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
