<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import Card from '#lib/ui/Card.svelte';
	import Page from '#lib/ui/Page.svelte';
</script>

<Page icon="tasks" name={t.tasks.page} text={t.tasks.text}>
	<Card title={t.tasks.empty}><p class="muted">{t.tasks.emptyText}</p></Card>
</Page>
