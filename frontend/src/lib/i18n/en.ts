export const en = {
	app: 'Chunkyard',

	nav: {
		label: 'Navigation',
		main: 'Main',
		minimize: 'Minimize the sidebar',
		expand: 'Expand the sidebar',
		account: (name: string) => `Your account, ${name}`,
		signOut: 'Sign out',
		signOutFailed: 'Signing out did not work. Try again.'
	},

	search: {
		open: 'Search',
		placeholder: 'Where do you want to go?',
		nothing: 'Nothing found'
	},

	signIn: {
		title: 'Your Minecraft servers, without the work.',
		text: 'Sign in to see your servers.',
		failed:
			'Signing in did not work. Try again, and check the sign-in settings if it keeps happening.',
		unavailable: 'Your sign-in provider does not answer right now. Try again in a moment.',
		reason: (reason: string) => `Your sign-in provider said: ${reason}`,
		button: 'Sign in'
	},

	connection: {
		lost: 'Chunkyard does not answer right now, so this page may be out of date. Trying again…'
	},

	copy: {
		button: 'Copy',
		done: 'Copied'
	},

	servers: {
		page: 'Servers',
		title: 'Your servers',
		new: 'New server',
		empty: 'No servers yet',
		emptyAdmin: 'Name your first one and start it. Chunkyard takes care of the rest.',
		emptyHelper: 'As soon as someone gives you access to a server, it shows up here.',
		off: 'off'
	},

	newServer: {
		title: 'What do you want to play?',
		kind: 'Kind of server',
		kinds: {
			vanilla: 'Just Minecraft',
			vanillaText: 'The normal game. Friends install nothing.',
			plugins: 'With plugins',
			pluginsText: 'Extras such as homes and land claims. Friends install nothing.',
			mods: 'With mods',
			modsText: 'You choose new things for the game. Friends install the same mods.',
			modpack: 'A modpack',
			modpackText: 'A ready-made adventure. Friends install one pack.',
			later: 'Comes later'
		},
		name: 'Name',
		nameExample: 'Winter break',
		licence: {
			before: 'I accept the ',
			link: 'Minecraft licence terms',
			after: '. Mojang asks this of everyone who runs a server.'
		},
		create: 'Create and start',
		wait: 'Ready to join in about a minute.',
		chosen: 'Chosen for you',
		change: 'Change',
		version: 'Version',
		newest: (version: string) => `${version}, the newest`,
		world: 'World',
		worldNew: 'New and random',
		memory: 'Memory',
		whoCanJoin: 'Who can join',
		onlyAdded: 'Only people you add'
	},

	server: {
		overview: 'Overview',
		console: 'Console',
		vanilla: 'Just Minecraft',
		state: {
			OFF: 'Off',
			PREPARING: 'Getting ready',
			STARTING: 'Starting',
			ONLINE: 'Online',
			STOPPING: 'Stopping',
			FAILED: 'Needs you'
		},
		joinAt: 'Friends join at',
		start: 'Start',
		stop: 'Stop',
		restart: 'Restart',
		tryAgain: 'Try again',
		openJoinPage: 'Open join page',
		openConsole: 'Open the console',
		steps: {
			label: 'Progress',
			minecraft: (version: string) => `Get Minecraft ${version}`,
			java: (version: number) => `Get Java ${version}`,
			start: 'Start the server',
			percent: (percent: number) => `${percent}%`
		},
		playing: 'Playing now',
		playingOf: (most: number) => `of ${most}`,
		playingCount: (count: number) => `${count} playing now`,
		nobody: 'Nobody is playing',
		allowlist: 'Only people you add can join. To add someone, type this into the console:',
		allowlistCommand: 'whitelist add name',
		memory: 'Memory',
		gigabytes: (megabytes: number) => `${megabytes / 1024} GB`,
		memoryText: (java: number) => `Runs on Java ${java}`,
		joinPage: 'Join page',
		joinPageValue: 'For friends',
		joinPageText: 'Shows how to join and needs no sign-in.',
		copyLink: 'Copy link'
	},

	console: {
		log: 'Server log',
		onlyProblems: 'Only problems',
		command: 'Command',
		example: 'Type a command, for example time set day',
		off: 'Start the server to type commands',
		send: 'Send',
		empty: 'What the server prints shows up here.',
		noProblems: 'No problems here.',
		lag: (seconds: number) =>
			seconds < 5
				? 'A short hiccup, for example while new land was created. Nothing to do.'
				: 'The server was stuck for a while. If this happens often, this computer has too much to do.'
	},

	join: {
		title: (server: string) => `Join ${server}`,
		online: 'Online',
		offline: 'Off right now',
		install: (version: string) => `Get Minecraft ${version}`,
		installText: (version: string) =>
			`You need Minecraft Java Edition. In the launcher, open Installations, make a new one with version ${version}, and play it.`,
		add: 'Add the server',
		addText: 'In Minecraft, open Multiplayer and add this address.',
		getAdded: 'Get added',
		getAddedText: (owner: string) =>
			`Only people on the list can join. Send ${owner} your Minecraft name.`
	},

	tasks: {
		page: 'Scheduled tasks',
		text: 'What Chunkyard does on its own.',
		empty: 'Nothing is scheduled yet',
		emptyText:
			'Backups, clean-ups and version checks show up here with their next run and last result.'
	},

	friends: {
		page: 'Friends',
		text: 'Everyone who plays on any of your servers.',
		empty: 'No friends yet',
		emptyText: 'Everyone who can join one of your servers shows up here.'
	},

	activity: {
		page: 'Activity',
		empty: 'Nothing has happened yet',
		emptyText: 'Everything people and Chunkyard do on your servers shows up here.'
	},

	settings: {
		page: 'Chunkyard settings',
		about: 'This Chunkyard',
		version: (version: string) => `Version ${version}`,
		versionText: 'Your servers stay online while Chunkyard updates.',
		signIn: 'Sign-in',
		signInText: (provider: string) =>
			`Set when Chunkyard was installed. Signed in through ${provider}.`
	},

	errors: {
		title: 'That did not work',
		notFound: 'This page does not exist.',
		unreachable: 'Chunkyard does not answer right now. Check that it is running, then try again.',
		unexpected: 'Something went wrong on this page. Reload it to continue.',
		retry: 'Try again',
		home: 'Go to your servers'
	}
};
