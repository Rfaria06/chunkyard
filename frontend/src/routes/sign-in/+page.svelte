<script lang="ts">
	import { page } from '$app/state';
	import { t } from '#lib/i18n/index.ts';
	import About from '#lib/ui/About.svelte';
	import Button from '#lib/ui/Button.svelte';
	import meadow from '#lib/worlds/meadow.svg';

	const query = page.url.searchParams;
	const failure = query.get('error');
	const reason = query.get('error_description');
	const login = `/login?to=${encodeURIComponent(query.get('to') ?? '/')}`;
</script>

<svelte:head>
	<title>{t.signIn.button} · {t.app}</title>
</svelte:head>

<main>
	<div class="world"><img src={meadow} alt="" width="420" height="499" /></div>
	<div class="words">
		<h1>{t.signIn.title}</h1>
		{#if failure}
			<div role="alert">
				<p>{failure === 'provider_unavailable' ? t.signIn.unavailable : t.signIn.failed}</p>
				{#if reason}<p class="muted">{t.signIn.reason(reason)}</p>{/if}
			</div>
		{:else}
			<p class="muted">{t.signIn.text}</p>
		{/if}
		<!-- The backend answers this address, not the app. -->
		<Button main href={login} data-sveltekit-reload>{t.signIn.button}</Button>
		<About />
	</div>
</main>

<style>
	main {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		align-content: center;
		gap: 32px 72px;
		max-width: 1200px;
		min-height: 100vh;
		margin: 0 auto;
		padding: 40px 28px;
	}

	.world {
		display: flex;
		flex: 1 1 320px;
		justify-content: center;
	}

	img {
		height: auto;
		max-width: 100%;
	}

	.words {
		display: flex;
		flex: 1 1 460px;
		flex-direction: column;
		align-items: flex-start;
		gap: 16px;
	}

	h1 {
		font-size: 34px;
	}

	p {
		font-size: 15px;
	}

	@media (max-width: 760px) {
		img {
			width: 220px;
		}

		.words {
			flex-basis: 100%;
		}
	}
</style>
