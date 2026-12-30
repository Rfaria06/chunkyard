<script lang="ts">
	import { t } from '#lib/i18n/index.ts';

	let { accepted = $bindable() }: { accepted: boolean } = $props();
</script>

<label>
	<input type="checkbox" bind:checked={accepted} required />
	<span>
		{t.newServer.licence.before}<a
			href="https://www.minecraft.net/en-us/eula"
			target="_blank"
			rel="noreferrer"
		>
			{t.newServer.licence.link}
		</a>{t.newServer.licence.after}
	</span>
</label>

<style>
	label {
		display: flex;
		align-items: flex-start;
		gap: 12px;
	}

	input {
		flex: none;
		width: 24px;
		height: 24px;
		margin: 0;
		accent-color: var(--text);
	}
</style>
