<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import Card from '#lib/ui/Card.svelte';
	import Page from '#lib/ui/Page.svelte';
</script>

<Page icon="activity" name={t.activity.page}>
	<Card title={t.activity.empty}><p class="muted">{t.activity.emptyText}</p></Card>
</Page>
