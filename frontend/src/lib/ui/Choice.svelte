<script lang="ts">
	type Props = {
		label: string;
		choices: { value: string; name: string }[];
		value: string;
		disabled?: boolean;
		onchange: (value: string) => void;
	};

	let { label, choices, value, disabled = false, onchange }: Props = $props();

	const group = $props.id();
</script>

<div role="radiogroup" aria-label={label}>
	{#each choices as choice (choice.value)}
		<label>
			<input
				type="radio"
				name={group}
				value={choice.value}
				checked={choice.value === value}
				{disabled}
				onchange={() => onchange(choice.value)}
			/>{choice.name}
		</label>
	{/each}
</div>

<style>
	div {
		display: inline-flex;
		flex-wrap: wrap;
		overflow: hidden;
		border: 1px solid #303030;
		border-radius: 10px;
	}

	label {
		position: relative;
		display: grid;
		place-items: center;
		min-height: var(--target);
		padding: 0 16px;
		font-size: 13px;
		font-weight: 500;
	}

	label:has(:checked) {
		background: #333;
		color: #fff;
	}

	label:has(:focus-visible) {
		outline: 3px solid var(--text);
		outline-offset: -3px;
	}

	@media (max-width: 760px) {
		label {
			padding: 0 14px;
		}
	}

	input {
		position: absolute;
		inset: 0;
		width: 100%;
		height: 100%;
		margin: 0;
		opacity: 0;
		cursor: pointer;
	}
</style>
