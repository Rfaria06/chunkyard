<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import Card from '#lib/ui/Card.svelte';
	import Page from '#lib/ui/Page.svelte';

	let { data } = $props();
</script>

<Page icon="settings" name={t.settings.page}>
	<Card title={t.settings.about}>
		<dl>
			<div>
				<dt>{t.settings.version(data.installation.version)}</dt>
				<dd class="muted">{t.settings.versionText}</dd>
			</div>
			<div>
				<dt>{t.settings.signIn}</dt>
				<dd class="muted">{t.settings.signInText(data.installation.signInProvider)}</dd>
			</div>
		</dl>
	</Card>
</Page>

<style>
	dl {
		margin: 14px 0 -6px;
	}

	dl div {
		padding: 16px 0;
		border-top: 1px solid var(--line);
	}

	dt {
		font-weight: 500;
	}

	dd {
		margin: 0;
		font-size: 13px;
	}
</style>
