<script lang="ts">
	let { percent, label }: { percent: number; label: string } = $props();
</script>

<progress max="100" value={percent} aria-label={label}></progress>

<style>
	progress {
		width: 100%;
		height: 6px;
		border: 0;
		border-radius: 3px;
		overflow: hidden;
		background: #2c2c2c;
		appearance: none;
	}

	progress::-webkit-progress-bar {
		background: #2c2c2c;
	}

	progress::-webkit-progress-value {
		background: var(--good);
	}

	progress::-moz-progress-bar {
		background: var(--good);
	}
</style>
