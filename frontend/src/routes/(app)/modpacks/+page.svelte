<script lang="ts">
	import { api, ask, type ModpackOffer, type Source } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import ModpackPicture from '#lib/modpacks/ModpackPicture.svelte';
	import Button from '#lib/ui/Button.svelte';
	import Choice from '#lib/ui/Choice.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Page from '#lib/ui/Page.svelte';
	import { worlds } from '#lib/worlds/worlds.ts';

	let { data } = $props();

	const typingPause = 350;
	const page = 20;
	const glows = Object.values(worlds).map(({ glow }) => glow);

	type Topic = keyof typeof t.modpacks.topics;
	const topics = Object.entries(t.modpacks.topics).map(([value, name]) => ({ value, name }));

	let words = $state('');
	let topic = $state<Topic>('ALL');
	let source = $state<Source>('MODRINTH');
	let offers = $derived<ModpackOffer[]>(data.popular);
	let hasMore = $derived(data.popular.length === page);
	let problem = $state('');
	let busy = $state(false);
	let pause: ReturnType<typeof setTimeout> | undefined;

	async function look(skip = 0) {
		clearTimeout(pause);
		const wanted = { source, topic, words: words.trim() };
		problem = '';
		busy = true;
		try {
			const query = { ...wanted, skip };
			const found = await ask(api.GET('/api/v1/catalog/modpacks', { params: { query } }));
			// Somebody may have typed on or chosen something else meanwhile.
			if (wanted.words === words.trim() && wanted.topic === topic && wanted.source === source) {
				offers = skip ? [...offers, ...found] : found;
				hasMore = found.length === page;
				busy = false;
			}
		} catch (failure) {
			problem = (failure as Error).message;
			busy = false;
		}
	}

	function type() {
		clearTimeout(pause);
		pause = setTimeout(() => look(), typingPause);
	}

	function choose(value: string) {
		topic = value as Topic;
		look();
	}

	function chooseSource(value: string) {
		source = value as Source;
		look();
	}

	/** Always the same one for the same modpack. */
	const glowOf = ({ project }: ModpackOffer) =>
		glows[[...project].reduce((sum, letter) => sum + letter.codePointAt(0)!, 0) % glows.length];
</script>

<Page icon="servers" name={t.modpacks.page} title={t.modpacks.title} text={t.modpacks.text}>
	<div class="wishes">
		<div class="field">
			<label for="words">{t.modpacks.search}</label>
			<input
				id="words"
				class="text"
				type="search"
				bind:value={words}
				oninput={type}
				placeholder={t.modpacks.searchExample}
				autocomplete="off"
				spellcheck="false"
			/>
		</div>
		{#if data.sources.length > 1}
			<Choice
				label={t.modpacks.source}
				choices={data.sources.map((value) => ({ value, name: t.modpacks.sources[value] }))}
				value={source}
				onchange={chooseSource}
			/>
		{/if}
		<Choice label={t.modpacks.topic} choices={topics} value={topic} onchange={choose} />
	</div>
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}

	<div class="offers" aria-live="polite" aria-busy={busy}>
		{#each offers as offer (offer.source + offer.project)}
			<article style:--glow={glowOf(offer)}>
				<div class="picture"><ModpackPicture modpack={offer} size={132} /></div>
				<h2><a href={offer.page} target="_blank" rel="noreferrer">{offer.name}</a></h2>
				<p class="about">{offer.text}</p>
				<p>{t.modpacks.needs(offer.minecraft, offer.memory)}</p>
				{#if offer.fit}
					<p class={['fit', { tight: offer.fit === 'TIGHT' }]}>
						<Icon name={offer.fit === 'FITS' ? 'done' : 'warning'} size={16} />
						{t.modpacks.fits[offer.fit]}
					</p>
				{/if}
				<Button href="/servers/new?modpack={offer.source}:{encodeURIComponent(offer.project)}">
					{t.modpacks.use}
				</Button>
			</article>
		{:else}
			{#if !problem}<p class="muted">{t.modpacks.nothing}</p>{/if}
		{/each}
	</div>
	{#if hasMore}
		<div class="more">
			<Button disabled={busy} onclick={() => look(offers.length)}>{t.modpacks.more}</Button>
		</div>
	{/if}
</Page>

<style>
	.wishes {
		display: flex;
		flex-wrap: wrap;
		align-items: flex-end;
		gap: 14px 20px;
	}

	.field {
		display: flex;
		flex: 1 1 320px;
		flex-direction: column;
		gap: 8px;
	}

	label {
		font-weight: 500;
	}

	.problem {
		color: var(--warning);
	}

	.offers {
		display: grid;
		grid-template-columns: repeat(auto-fill, minmax(min(100%, 280px), 1fr));
		gap: 18px;
	}

	.offers[aria-busy='true'] {
		opacity: 0.6;
	}

	article {
		display: flex;
		flex-direction: column;
		gap: 10px;
		min-width: 0;
		padding: 20px 22px 22px;
		border-radius: 16px;
		background: radial-gradient(75% 75% at 50% 34%, var(--glow) 0%, var(--card) 100%);
		box-shadow: inset 0 0 0 1px #282828;
	}

	.picture {
		display: grid;
		place-items: center;
		height: 164px;
	}

	h2 {
		font-size: 16px;
		line-height: 1.25;
		overflow-wrap: anywhere;
	}

	h2 a {
		text-decoration: none;
	}

	h2 a:hover {
		text-decoration: underline;
	}

	article p {
		font-size: 13px;
	}

	.about {
		display: -webkit-box;
		flex: 1;
		overflow: hidden;
		overflow-wrap: anywhere;
		-webkit-box-orient: vertical;
		-webkit-line-clamp: 4;
		line-clamp: 4;
	}

	.fit {
		display: flex;
		align-items: center;
		gap: 8px;
	}

	.fit:not(.tight) > :global(svg) {
		color: var(--good);
	}

	.tight {
		color: var(--warning);
	}

	.more {
		display: flex;
		justify-content: center;
	}
</style>
