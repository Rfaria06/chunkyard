<script lang="ts">
	import { t } from '#lib/i18n/index.ts';

	type Props = {
		/** What somebody has to download, and where they can do that. */
		files: { file: string; page: string }[];
		/** How much of a file has arrived, or nothing while none is on its way. */
		percent?: number;
		disabled?: boolean;
		onchoose: (files: File[]) => void;
	};

	let { files, percent, disabled = false, onchoose }: Props = $props();

	const id = $props.id();
	let input: HTMLInputElement;

	function choose() {
		onchoose([...(input.files ?? [])]);
		input.value = '';
	}
</script>

<ol>
	{#each files as { file, page } (file)}
		<li>
			{#if page}
				<a href={page} target="_blank" rel="noreferrer">{file}</a>
			{:else}{file}{/if}
		</li>
	{/each}
</ol>
<div class="choose">
	<input bind:this={input} type="file" {id} accept=".jar" multiple {disabled} onchange={choose} />
	<label for={id}>
		{#if percent === undefined}
			{t.mods.byHand.choose}
		{:else}
			{t.mods.uploading} <span class="mono">{t.server.steps.percent(percent)}</span>
		{/if}
	</label>
</div>

<style>
	ol {
		margin: 0;
		padding-left: 18px;
	}

	li {
		padding: 3px 0;
		overflow-wrap: anywhere;
	}

	.choose {
		position: relative;
	}

	input {
		position: absolute;
		width: 1px;
		height: 1px;
		opacity: 0;
	}

	label {
		display: inline-block;
		padding: 8px 14px;
		border: 1px solid #333;
		border-radius: 9px;
		background: linear-gradient(#262626, #1f1f1f);
		font-size: 13px;
		font-weight: 500;
		cursor: pointer;
	}

	input:focus-visible + label {
		outline: 3px solid var(--text);
		outline-offset: 2px;
	}
</style>
