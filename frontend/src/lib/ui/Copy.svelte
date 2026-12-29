<script lang="ts">
	import { t } from '#lib/i18n/index.ts';
	import Button from './Button.svelte';
	import Icon from './Icon.svelte';

	type Props = { text: string; label?: string; main?: boolean };

	let { text, label = t.copy.button, main = false }: Props = $props();

	let copied = $state(false);
	let timer: ReturnType<typeof setTimeout>;

	async function copy() {
		if (navigator.clipboard) {
			await navigator.clipboard.writeText(text);
		} else {
			copyWithoutHttps();
		}
		copied = true;
		clearTimeout(timer);
		timer = setTimeout(() => (copied = false), 2000);
	}

	/** Browsers hide the clipboard on plain http, which is how Chunkyard is often opened at home. */
	function copyWithoutHttps() {
		const field = document.createElement('textarea');
		field.value = text;
		document.body.append(field);
		field.select();
		document.execCommand('copy');
		field.remove();
	}
</script>

<Button {main} onclick={copy}>
	<Icon name={copied ? 'done' : 'copy'} size={16} />
	<span aria-live="polite">{copied ? t.copy.done : label}</span>
</Button>
