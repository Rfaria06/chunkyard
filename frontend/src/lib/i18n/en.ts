const people = (count: number) => (count === 1 ? '1 person' : `${count} people`);
const backups = (count: number) => (count === 1 ? '1 backup' : `${count} backups`);
const every = (hours: number) => (hours === 1 ? 'Every hour' : `Every ${hours} hours`);

export const en = {
	/** For dates and numbers. */
	locale: 'en-GB',

	app: 'Chunkyard',

	time: {
		today: 'Today',
		yesterday: 'Yesterday',
		tomorrow: 'Tomorrow',
		dayAndClock: (day: string, clock: string) => `${day}, ${clock}`,
		justNow: 'Just now',
		minutesAgo: 'min ago',
		hoursAgo: (hours: number) => (hours === 1 ? 'hour ago' : 'hours ago'),
		daysAgo: 'days ago',
		underASecond: 'under a second',
		seconds: (seconds: number) => (seconds === 1 ? '1 second' : `${seconds} seconds`),
		minutes: (minutes: number) => `${minutes} minutes`
	},

	dialog: {
		cancel: 'Cancel',
		close: 'Close'
	},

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

	about: {
		version: (version: string) => `Chunkyard ${version}`,
		sourceCode: 'Source code',
		licences: 'Licences'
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
		off: 'off',
		lastPlayed: (day: string) => `Last played ${day}`
	},

	attention: {
		title: 'Needs you',
		backupFailed: (server: string) => `The last backup of ${server} failed.`,
		backupOverdue: (server: string) => `${server} should have been backed up by now.`,
		backupOverdueText: 'Chunkyard keeps trying. Restart the server if this does not go away.',
		damaged: (count: number) =>
			count === 1 ? '1 backup is damaged.' : `${count} backups are damaged.`,
		checkAgain: 'Check again',
		taskFailed: (task: string) => `“${task}” did not work.`,
		besideWorlds: 'Backups are on the same disk as your worlds.',
		besideWorldsText: 'If that disk fails, both are gone.',
		choosePlace: 'Choose a place'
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
		world: 'World',
		console: 'Console',
		vanilla: 'Just Minecraft',
		state: {
			OFF: 'Off',
			PREPARING: 'Getting ready',
			STARTING: 'Starting',
			ONLINE: 'Online',
			STOPPING: 'Stopping',
			GOING_BACK: 'Going back',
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
			saveCurrent: 'Save the current world',
			goBack: 'Bring back the earlier one',
			percent: (percent: number) => `${percent}%`
		},
		lastBackup: 'Last backup',
		noBackup: 'None yet',
		noBackupText: 'The first one is made as soon as someone plays.',
		goBackInTime: 'Go back in time',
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

	world: {
		title: 'Go back to any of these moments',
		text: 'The current world is saved first, so you can always return.',
		empty: 'No backups yet',
		emptyText: (hours: number) =>
			`The first one is made as soon as someone plays, and then ${every(hours).toLowerCase()} while people play.`,
		backUpNow: 'Back up now',
		backingUp: 'Backing up. Everyone can keep playing.',
		stop: 'Stop',
		playing: (count: number) => `While ${people(count)} ${count === 1 ? 'was' : 'were'} playing`,
		played: 'After the last person left',
		asked: (name: string) => `Made by ${name}`,
		beforeGoingBack: (moment: string) => `Before going back to ${moment}`,
		kept: 'Kept forever',
		damaged: 'Damaged',
		goBack: 'Go back to this',
		wentBack: (server: string, moment: string) => `${server} went back to ${moment}.`,
		undo: 'Undo',
		more: (moment: string) => `More for ${moment}`,
		download: 'Download',
		downloadName: (server: string, day: string, clock: string) =>
			`${server}, ${day}, ${clock.replace(':', '.')}.zip`,
		keep: 'Keep forever',
		rename: 'Rename',
		stopKeeping: 'Stop keeping it',
		delete: 'Delete',
		confirm: {
			title: (moment: string) => `Go back to ${moment}?`,
			text: 'Everything built after that moment disappears from the world. The world of right now is saved first, so you can come back to it.',
			playing: (count: number) =>
				`${people(count)} ${count === 1 ? 'is' : 'are'} playing. They get a warning and can join again in about a minute.`,
			online: 'The server restarts for this, which takes about a minute.',
			people: 'Who can join, and who is banned, stays as it is.',
			stay: 'Stay here',
			go: 'Go back'
		},
		naming: {
			title: 'Keep this moment forever',
			text: 'Give it a name. It stays until you delete it.',
			name: 'Name',
			example: 'The castle is finished',
			save: 'Keep it'
		},
		deleting: {
			title: (moment: string) => `Delete the backup of ${moment}?`,
			text: 'Nobody can bring it back.',
			keep: 'Keep it',
			delete: 'Delete'
		}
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
		textNow: (running: number, failed: number) =>
			[
				running && `${running} ${running === 1 ? 'is' : 'are'} running now`,
				failed && `${failed} ${failed === 1 ? 'needs' : 'need'} a look`
			]
				.filter(Boolean)
				.join(', and ') + '.',
		empty: 'Nothing is scheduled yet',
		emptyText:
			'As soon as you have a server, its backups show up here with their next run and last result.',
		columns: {
			task: 'Task',
			target: 'For',
			rhythm: 'When',
			next: 'Next run',
			result: 'Progress or last result',
			action: 'Action'
		},
		names: {
			BACK_UP: 'Back up',
			GO_BACK: 'Go back',
			CLEAN_UP: 'Clean up old backups',
			CHECK: 'Check that backups are intact'
		},
		allServers: 'All servers',
		everyWhilePlayed: (hours: number) => `${every(hours)} while people play`,
		daily: (clock: string) => `Every day at ${clock}`,
		weekly: (weekday: string, clock: string) => `${weekday}s at ${clock}`,
		now: 'Now',
		whenPlayed: 'When someone plays',
		running: 'Running',
		notYet: 'Has not run yet',
		skipped: 'Skipped',
		notPlayedSince: (day: string) => `Nobody has played since ${day}`,
		done: 'Done',
		freed: (size: string) => `Freed ${size}`,
		nothingToFree: 'Nothing to clean up',
		allFine: (count: number) =>
			count === 0
				? 'Nothing to check yet'
				: count === 1
					? 'The only one is fine'
					: `All ${count} are fine`,
		someDamaged: (damaged: number, count: number) => `${damaged} of ${count} are damaged`,
		failed: 'Failed',
		stopped: 'Stopped',
		took: (moment: string, time: string) => `${moment}, took ${time}`,
		runNow: 'Run now',
		tryAgain: 'Try again',
		stop: 'Stop',
		earlierToday: 'Earlier today',
		history: {
			backUp: (server: string, size: string, fresh: string) =>
				`Backed up ${server}, ${size}, of which ${fresh} were new`,
			backUpSame: (server: string) => `Backed up ${server}, nothing had changed`,
			goBack: (server: string, by: string) => `${by} took ${server} back to an earlier backup`,
			cleanUp: (count: number, size: string) =>
				count ? `Cleaned up ${backups(count)} and freed ${size}` : `Cleaned up and freed ${size}`,
			nothingToCleanUp: 'Looked for old backups, nothing to clean up',
			check: (count: number) => `Checked ${backups(count)}, all fine`,
			damaged: (damaged: number, count: number) =>
				`Checked ${backups(count)}, ${damaged} ${damaged === 1 ? 'is' : 'are'} damaged`,
			failed: (task: string, target: string) => `${task}, ${target}: failed`,
			stopped: (task: string, target: string) => `${task}, ${target}: stopped`
		},
		aServer: 'a server'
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
		backups: 'Backups',
		place: 'Where backups are kept',
		placeBesideWorlds: 'On the same disk as your worlds. If it fails, both are gone.',
		choosePlace: 'Choose another place',
		choosing: {
			title: 'Keep backups somewhere else',
			disk: 'Another disk or a NAS',
			diskText:
				'Add this line to the volumes of Chunkyard in compose.yaml, with a folder of the other disk in front. Then run “docker compose up -d”.',
			diskExample: (place: string) => `- /mnt/other-disk/chunkyard:${place}`,
			bucket: 'S3 storage',
			bucketText:
				'Set CHUNKYARD_BACKUPS to s3 and add the address, bucket and keys, as docs/configuration.md explains.',
			old: 'Backups you already have stay where they are. Copy their folder over to keep using them.'
		},
		interval: 'How often',
		intervalText: 'Only while people play. Nothing changes on an empty server.',
		every,
		kept: 'How long they are kept',
		keptText:
			'The last 12, then one a day for a week and one a week for a month. Backups you name stay forever.',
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
