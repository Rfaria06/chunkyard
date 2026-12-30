<script lang="ts">
	import type { Activity } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { serverOf } from '#lib/tasks/words.ts';
	import { clock } from '#lib/time.svelte.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dot from '#lib/ui/Dot.svelte';
	import Face from '#lib/ui/Face.svelte';
	import Logo from '#lib/ui/Logo.svelte';
	import PlayerFace from '#lib/ui/PlayerFace.svelte';
	import { pageOf } from '#lib/ui/navigation.ts';
	import { worlds } from '#lib/worlds/worlds.ts';
	import { eventOf, storyOf } from './words.ts';

	type Props = {
		activity: Activity;
		/** Whether it is on the page of the server, where nobody has to say which one it is about. */
		short?: boolean;
		/** Takes it back, if that is possible. */
		onundo?: () => void;
	};

	let { activity, short = false, onundo }: Props = $props();

	const event = $derived(eventOf(activity));
	const server = $derived(serverOf(activity.server));
	const isPlayer = $derived(activity.what === 'JOINED' || activity.what === 'LEFT');
	const story = $derived(event ?? `${activity.by ?? t.app} ${storyOf(activity)}`);
</script>

<li>
	<time class="mono" datetime={activity.at}>{clock(activity.at)}</time>
	{#if !short}
		<span class="face">
			{#if isPlayer && activity.by}
				<PlayerFace name={activity.by} size={24} />
			{:else if activity.by}
				<Face id={activity.by} size={24} />
			{:else}
				<Logo size={24} />
			{/if}
		</span>
	{/if}
	<p class={{ bad: event }}>
		{#if event}
			{event}
		{:else}
			<b>{activity.by ?? t.app}</b> {storyOf(activity)}
		{/if}
	</p>
	{#if !short}
		<span class="server">
			{#if server}
				<Dot color={worlds[server.picture].dot} size={8} /><a href={pageOf(server)}>
					{server.name}
				</a>
			{:else}
				{activity.serverName ?? t.app}
			{/if}
		</span>
		<span class="undo">
			{#if onundo}
				<Button quiet label={t.activity.undoFor(story)} onclick={onundo}>{t.activity.undo}</Button>
			{/if}
		</span>
	{/if}
</li>

<style>
	li {
		display: flex;
		align-items: center;
		gap: 6px 16px;
		padding: 10px 0;
		border-top: 1px solid var(--line);
	}

	time {
		flex: 0 0 44px;
	}

	.face {
		display: flex;
	}

	p {
		flex: 1 1 200px;
		min-width: 0;
		overflow-wrap: anywhere;
	}

	b {
		font-weight: 500;
	}

	.bad {
		color: var(--warning);
	}

	.server {
		display: flex;
		flex: 0 1 170px;
		align-items: center;
		gap: 8px;
		min-width: 0;
		color: var(--text-soft);
		overflow-wrap: anywhere;
	}

	.server a {
		text-decoration: none;
	}

	.undo {
		flex: 0 0 44px;
		margin: -8px 0;
		text-align: right;
	}

	@media (max-width: 760px) {
		li:has(.face) {
			display: grid;
			grid-template-columns: auto auto 1fr auto;
			gap: 4px 12px;
		}

		.server {
			grid-row: 2;
			grid-column: 3;
		}

		.undo {
			grid-row: 1 / 3;
			grid-column: 4;
		}
	}
</style>
