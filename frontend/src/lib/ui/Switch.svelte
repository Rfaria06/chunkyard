<script lang="ts">
	type Props = {
		label: string;
		checked: boolean;
		disabled?: boolean;
		onchange: (on: boolean) => void;
	};

	let { label, checked, disabled = false, onchange }: Props = $props();
</script>

<input
	type="checkbox"
	role="switch"
	aria-label={label}
	{checked}
	{disabled}
	onchange={(event) => onchange(event.currentTarget.checked)}
/>

<style>
	input {
		position: relative;
		width: 44px;
		height: 24px;
		margin: 8px 0;
		border-radius: 12px;
		background: #3a3a3a;
		appearance: none;
		cursor: pointer;
	}

	input::after {
		position: absolute;
		top: 4px;
		left: 4px;
		width: 16px;
		height: 16px;
		border-radius: 50%;
		background: #fff;
		content: '';
		transition: left 0.12s;
	}

	input:checked {
		background: var(--text);
	}

	input:checked::after {
		left: 24px;
		background: var(--ground);
	}

	input:disabled {
		opacity: 0.6;
		cursor: default;
	}

	@media (prefers-reduced-motion: reduce) {
		input::after {
			transition: none;
		}
	}
</style>
