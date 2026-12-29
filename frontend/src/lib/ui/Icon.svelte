<script lang="ts" module>
	const paths = {
		servers: 'M4 5h16v6H4zM4 13h16v6H4zM8 8v.01M8 16v.01',
		tasks: 'M12 7v5l3 2M12 3a9 9 0 100 18 9 9 0 000-18z',
		friends:
			'M9 11a3.5 3.5 0 100-7 3.5 3.5 0 000 7zM2.5 20c0-4 3-6 6.5-6s6.5 2 6.5 6M16 4.5a3.5 3.5 0 010 6.5M18 14.5c2 .8 3.5 2.5 3.5 5.5',
		activity: 'M3 12h4l3-7 4 14 3-7h4',
		settings: 'M4 7h9M17 7h3M4 17h3M11 17h9M15 4.5v5M9 14.5v5',
		search: 'M11 5a6 6 0 100 12 6 6 0 000-12zM15.5 15.5L20 20',
		minimize: 'M4 4h16v16H4zM9 4v16M15.5 9.5L13 12l2.5 2.5',
		expand: 'M4 4h16v16H4zM9 4v16M13.5 9.5L16 12l-2.5 2.5',
		signOut: 'M14 4h5v16h-5M10 8l-4 4 4 4M6 12h9',
		add: 'M12 5v14M5 12h14',
		copy: 'M9 9h11v11H9zM5 15H4V4h11v1',
		done: 'M5 12.5l4.5 4.5L19 7.5',
		more: 'M4.5 12h1M11.5 12h1M18.5 12h1',
		download: 'M12 4v11M7 10.5l5 5 5-5M4 20h16',
		keep: 'M7 4h10v16l-5-4-5 4z',
		edit: 'M4 20h4L19 9l-4-4L4 16zM13 7l4 4',
		ban: 'M12 3a9 9 0 100 18 9 9 0 000-18zM5.8 5.8l12.4 12.4',
		delete: 'M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13',
		off: 'M12 3v9M6.3 7.5a8 8 0 1011.4 0',
		news: 'M5 4h11l3 3v13H5zM9 10h6M9 14h6',
		open: 'M14 4h6v6M20 4l-9 9M18 14v6H4V6h6',
		undo: 'M8 5L4 9l4 4M4 9h10a6 6 0 010 12h-3',
		file: 'M6 3h8l4 4v14H6zM14 3v5h4',
		folder: 'M3 6h6l2 2h10v11H3z',
		back: 'M14 6l-6 6 6 6',
		warning: 'M12 4l9 16H3zM12 10v4M12 17v.01'
	};

	export type IconName = keyof typeof paths;
</script>

<script lang="ts">
	let { name, size = 18 }: { name: IconName; size?: number } = $props();
</script>

<svg
	aria-hidden="true"
	viewBox="0 0 24 24"
	width={size}
	height={size}
	fill="none"
	stroke="currentColor"
	stroke-width="2"
	stroke-linecap="round"
	stroke-linejoin="round"
>
	<path d={paths[name]} />
</svg>

<style>
	svg {
		flex: none;
	}
</style>
