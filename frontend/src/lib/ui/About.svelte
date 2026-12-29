<!--
	Everyone who uses a changed Chunkyard has a right to its code. So this also belongs on the pages that open without
	signing in.
-->
<script lang="ts">
	import { version } from '$app/env';
	import { t } from '#lib/i18n/index.ts';
</script>

<p>
	<span>{t.about.version(version)}</span>
	<a href={SOURCE_CODE} target="_blank" rel="noreferrer">{t.about.sourceCode}</a>
	<a href="/licenses.txt" target="_blank">{t.about.licences}</a>
</p>

<style>
	p {
		display: flex;
		flex-wrap: wrap;
		gap: 4px 16px;
		color: var(--text-dim);
		font-size: 13px;
	}

	a {
		color: inherit;
	}
</style>
