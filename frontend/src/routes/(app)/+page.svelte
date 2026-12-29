<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import Page from '#lib/ui/Page.svelte';
	import meadow from '#lib/ui/meadow.svg';

	let { data } = $props();
</script>

<Page icon="servers" name={t.servers.page} title={t.servers.title}>
	<section>
		<div>
			<h2>{t.servers.empty}</h2>
			<p class="muted">{data.me.admin ? t.servers.emptyAdmin : t.servers.emptyHelper}</p>
		</div>
		<img src={meadow} alt="" width="210" height="250" />
	</section>
</Page>

<style>
	section {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 24px;
		min-height: 316px;
		padding: 22px 48px 22px 24px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: radial-gradient(60% 95% at 85% 52%, #26381b 0%, var(--card) 100%);
	}

	div {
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

	img {
		height: auto;
		max-width: 100%;
	}

	@media (max-width: 760px) {
		section {
			padding: 22px 24px;
		}

		img {
			margin: 0 auto;
		}
	}
</style>
