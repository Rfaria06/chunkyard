<script lang="ts">
	import { api, ask, type ModOffer, type Server, type Source } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import Button from '#lib/ui/Button.svelte';
	import Choice from '#lib/ui/Choice.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import ModPicture from './ModPicture.svelte';

	type Props = {
		server: Server;
		/** Where mods can come from. */
		sources: Source[];
		/** Shows what many people use as long as nobody looks for something. */
		suggest: boolean;
		/** Which projects the server has or gets. */
		there: Set<string>;
		/** The project that is being added right now. */
		adding?: string;
		onadd: (offer: ModOffer) => void;
	};

	let { server, sources, suggest, there, adding, onadd }: Props = $props();

	const typingPause = 350;
	const page = 20;

	let words = $state('');
	let source = $state<Source>('MODRINTH');
	/** What the offers are for, or nothing while none are shown. */
	let shown = $state<string>();
	let offers = $state.raw<ModOffer[]>([]);
	let hasMore = $state(false);
	let problem = $state('');
	let pause: ReturnType<typeof setTimeout> | undefined;

	async function look(wanted: string, skip = 0) {
		const from = source;
		problem = '';
		try {
			const found = await ask(
				api.GET('/api/v1/servers/{id}/mods/search', {
					params: { path: { id: server.id }, query: { source: from, words: wanted, skip } }
				})
			);
			// Somebody may have typed on or chosen another place meanwhile.
			if (wanted === words.trim() && from === source) {
				offers = skip ? [...offers, ...found] : found;
				hasMore = found.length === page;
				shown = wanted;
			}
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	function type() {
		clearTimeout(pause);
		const wanted = words.trim();
		if (wanted || suggest) {
			pause = setTimeout(() => look(wanted), typingPause);
		} else {
			close();
		}
	}

	function choose(value: string) {
		source = value as Source;
		look(words.trim());
	}

	function close() {
		clearTimeout(pause);
		words = '';
		shown = undefined;
		offers = [];
	}

	$effect(() => {
		if (suggest && shown === undefined && !words) {
			look('');
		}
	});
</script>

<section>
	<div class="head">
		<label for="find">{t.mods.find}</label>
		{#if sources.length > 1}
			<Choice
				label={t.modpacks.source}
				choices={sources.map((value) => ({ value, name: t.modpacks.sources[value] }))}
				value={source}
				onchange={choose}
			/>
		{/if}
	</div>
	<div class="field">
		<span class="muted"><Icon name="search" size={16} /></span>
		<input
			id="find"
			class="text"
			type="search"
			bind:value={words}
			oninput={type}
			placeholder={t.mods.findExample[server.kind]}
			autocomplete="off"
			spellcheck="false"
		/>
	</div>
	<p class="small muted">{t.mods.onlyFitting(server.name)}</p>
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}

	{#if shown !== undefined}
		<div class="offers" aria-live="polite">
			<header>
				<h2>{shown ? t.mods.found(shown) : t.mods.popular}</h2>
				{#if shown && !suggest}<Button quiet onclick={close}>{t.mods.close}</Button>{/if}
			</header>
			<ul>
				{#each offers as offer (offer.project)}
					<li>
						<ModPicture name={offer.name} project={offer.project} size={40} />
						<div class="about">
							<h3>
								<a href={offer.page} target="_blank" rel="noreferrer">{offer.name}</a>
							</h3>
							<p class="small">{offer.text}</p>
							<p class="small muted">
								{#if offer.friends}{t.mods.friends[offer.friends]} ·
								{/if}{t.mods.downloads(offer.downloads)}
							</p>
						</div>
						{#if there.has(offer.project)}
							<span class="there"><Icon name="done" size={16} />{t.mods.added}</span>
						{:else}
							<Button disabled={adding !== undefined} onclick={() => onadd(offer)}>
								{t.mods.add}
							</Button>
						{/if}
					</li>
				{:else}
					<li class="muted">{t.mods.nothing}</li>
				{/each}
			</ul>
			{#if hasMore}
				<div class="more">
					<Button onclick={() => look(shown ?? '', offers.length)}>{t.mods.more}</Button>
				</div>
			{/if}
		</div>
	{/if}
</section>

<style>
	section {
		display: flex;
		flex-direction: column;
		gap: 8px;
	}

	.head {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		justify-content: space-between;
		gap: 8px 16px;
	}

	label {
		font-weight: 500;
	}

	.field {
		position: relative;
	}

	.field span {
		position: absolute;
		top: 0;
		bottom: 0;
		left: 14px;
		display: grid;
		place-items: center;
		pointer-events: none;
	}

	.text {
		padding-left: 42px;
	}

	.small {
		font-size: 13px;
	}

	.problem {
		color: var(--warning);
	}

	.offers {
		margin-top: 8px;
		padding: 14px 22px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}

	header {
		display: flex;
		align-items: center;
		justify-content: space-between;
		gap: 12px;
		min-height: 32px;
	}

	ul {
		margin: 6px 0 0;
		padding: 0;
		list-style: none;
	}

	li {
		display: flex;
		align-items: center;
		gap: 10px 16px;
		padding: 12px 0;
		border-top: 1px solid var(--line);
	}

	.about {
		flex: 1;
		min-width: 0;
		overflow-wrap: anywhere;
	}

	h3 {
		margin: 0;
		font-size: 14px;
		font-weight: 500;
	}

	h3 a {
		text-decoration: none;
	}

	h3 a:hover {
		text-decoration: underline;
	}

	.there {
		display: flex;
		align-items: center;
		gap: 6px;
		color: var(--good);
		font-size: 13px;
		font-weight: 500;
	}

	.more {
		display: flex;
		justify-content: center;
		padding: 12px 0 4px;
		border-top: 1px solid var(--line);
	}
</style>
