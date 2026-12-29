<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import Card from '#lib/ui/Card.svelte';
	import Page from '#lib/ui/Page.svelte';
</script>

<Page icon="friends" name={t.friends.page} text={t.friends.text}>
	<Card title={t.friends.empty}><p class="muted">{t.friends.emptyText}</p></Card>
</Page>
