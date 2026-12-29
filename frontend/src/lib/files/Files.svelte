<script lang="ts">
	import { api, ask, upload, type FileEntry } from '#lib/api/client.ts';
	import { t } from '#lib/i18n/index.ts';
	import { sizeOf } from '#lib/size.ts';
	import Button from '#lib/ui/Button.svelte';
	import Dialog from '#lib/ui/Dialog.svelte';
	import Icon from '#lib/ui/Icon.svelte';
	import Menu, { type MenuItem } from '#lib/ui/Menu.svelte';
	import { folderOf, isKnown, nameOf, sort } from './files.ts';

	type Props = {
		server: string;
		/** Empty for the folder of the server itself. */
		folder: string;
		/** The file that is open. */
		open?: string;
		/** Changes whenever a file was saved. */
		saved: number;
		onfolder: (folder: string) => void;
		onopen: (path: string) => void;
	};

	let { server, folder, open, saved, onfolder, onopen }: Props = $props();

	let entries = $state.raw<FileEntry[]>();
	let everything = $state(false);
	let problem = $state('');
	let percent = $state<number>();
	let chosen = $state.raw<FileEntry>();
	let deletion: Dialog;
	let picker = $state<HTMLInputElement>();

	const shown = $derived(
		sort(entries ?? []).filter((entry) => folder || everything || isKnown(entry))
	);
	const canUpload = $derived(!/^(logs|crash-reports)(\/|$)/.test(folder));

	async function load(wanted: string) {
		try {
			const query = { folder: wanted };
			const found = await ask(
				api.GET('/api/v1/servers/{id}/files', { params: { path: { id: server }, query } })
			);
			if (wanted === folder) entries = found;
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	$effect(() => {
		void saved;
		problem = '';
		load(folder);
	});

	async function run(request: () => Promise<unknown>) {
		problem = '';
		try {
			await request();
			await load(folder);
		} catch (failure) {
			problem = (failure as Error).message;
		}
	}

	async function send(file: File | undefined) {
		if (!file) return;
		percent = 0;
		const query = `?folder=${encodeURIComponent(folder)}&name=${encodeURIComponent(file.name)}`;
		await run(() =>
			upload(
				`/api/v1/servers/${server}/files/upload${query}`,
				'application/octet-stream',
				file,
				(sent) => (percent = sent)
			)
		);
		percent = undefined;
		if (picker) picker.value = '';
	}

	const remove = (entry: FileEntry) =>
		run(() => {
			deletion.close();
			const params = { path: { id: server }, query: { path: entry.path } };
			return ask(api.DELETE('/api/v1/servers/{id}/files', { params }));
		});

	const about = (entry: FileEntry) =>
		entry.kind === 'FOLDER'
			? [t.files.about[entry.path], t.files.count(entry.files)].filter(Boolean).join(', ')
			: (t.files.about[entry.path] ?? sizeOf(entry.size));

	const menu = (entry: FileEntry): MenuItem[] => [
		{
			name: t.files.download,
			icon: 'download',
			href: `/api/v1/servers/${server}/files/download?path=${encodeURIComponent(entry.path)}`,
			download: nameOf(entry.path)
		},
		...(entry.kind === 'READ_ONLY' || entry.path === 'server.properties'
			? []
			: [
					{
						name: t.files.delete,
						icon: 'delete' as const,
						run: () => {
							chosen = entry;
							deletion.open();
						}
					}
				])
	];
</script>

<aside>
	<h2>{t.files.title}</h2>
	{#if folder}
		<p class="where">
			<Button quiet onclick={() => onfolder(folderOf(folder))}>
				<Icon name="back" size={16} />{t.files.back}
			</Button>
			<b>{folder}</b>
		</p>
	{:else}
		<p class="small muted">{t.files.text}</p>
	{/if}
	{#if problem}<p class="problem" role="alert">{problem}</p>{/if}
	<ul>
		{#each shown as entry (entry.path)}
			<li>
				<span class="muted">
					<Icon name={entry.kind === 'FOLDER' ? 'folder' : 'file'} size={16} />
				</span>
				<span class="name">
					<b>{nameOf(entry.path)}</b>
					<small>{about(entry)}</small>
				</span>
				{#if entry.kind === 'FOLDER'}
					<Button quiet onclick={() => onfolder(entry.path)}>{t.files.open}</Button>
				{:else}
					{#if entry.kind !== 'OTHER' && entry.path !== open}
						<Button quiet onclick={() => onopen(entry.path)}>
							{entry.kind === 'TEXT' ? t.files.edit : t.files.open}
						</Button>
					{/if}
					<Menu label={t.files.more(nameOf(entry.path))} items={menu(entry)} />
				{/if}
			</li>
		{:else}
			{#if entries}<li class="muted">{t.files.empty}</li>{/if}
		{/each}
	</ul>
	{#if !folder && !everything && shown.length < (entries?.length ?? 0)}
		<div><Button quiet onclick={() => (everything = true)}>{t.files.all}</Button></div>
	{/if}
	{#if canUpload}
		<input
			bind:this={picker}
			type="file"
			tabindex="-1"
			aria-hidden="true"
			onchange={() => send(picker?.files?.[0])}
		/>
		<Button disabled={percent !== undefined} onclick={() => picker?.click()}>
			{#if percent === undefined}
				<Icon name="add" size={16} />{t.files.upload}
			{:else}
				{t.files.uploading} {t.server.steps.percent(percent)}
			{/if}
		</Button>
	{/if}
</aside>

<Dialog bind:this={deletion} title={chosen ? t.files.deleting.title(nameOf(chosen.path)) : ''}>
	<p>{t.files.deleting.text}</p>
	{#snippet actions()}
		<Button onclick={() => chosen && remove(chosen)}>{t.files.deleting.delete}</Button>
		<Button main onclick={() => deletion.close()}>{t.files.deleting.keep}</Button>
	{/snippet}
</Dialog>

<style>
	aside {
		display: flex;
		flex-direction: column;
		gap: 10px;
	}

	h2 {
		font-size: 16px;
	}

	.where {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 4px 14px;
		overflow-wrap: anywhere;
	}

	b {
		font-weight: 500;
	}

	.small,
	small {
		font-size: 13px;
	}

	.problem {
		color: var(--warning);
	}

	ul {
		margin: 0;
		padding: 0;
		border-bottom: 1px solid var(--line);
		list-style: none;
	}

	li {
		display: flex;
		align-items: center;
		gap: 12px;
		min-height: 52px;
		padding: 6px 0;
		border-top: 1px solid var(--line);
	}

	li > .muted {
		display: flex;
	}

	.name {
		flex: 1;
		min-width: 0;
		overflow-wrap: anywhere;
	}

	small {
		display: block;
		color: var(--text-muted);
	}

	input {
		display: none;
	}
</style>
