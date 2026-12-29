<script lang="ts">
	import { page } from '$app/state';
	import { t } from '#lib/i18n/index.ts';
	import Button from './Button.svelte';
</script>

<svelte:head>
	<title>{t.errors.title} · {t.app}</title>
</svelte:head>

<main>
	<h1>{t.errors.title}</h1>
	<p class="muted">{page.error?.message}</p>
	<div>
		{#if page.status >= 500}
			<Button main onclick={() => location.reload()}>{t.errors.retry}</Button>
		{:else}
			<Button main href="/">{t.errors.home}</Button>
		{/if}
	</div>
</main>

<style>
	main {
		display: flex;
		flex-direction: column;
		gap: 12px;
		max-width: 1200px;
		margin: 0 auto;
		padding: 64px 28px;
	}

	div {
		margin-top: 12px;
	}
</style>
