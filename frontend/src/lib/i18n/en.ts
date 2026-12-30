/** What a kind of server takes, one of them and several. */
type Words = readonly [one: string, many: string];

const people = (count: number) => (count === 1 ? '1 person' : `${count} people`);
const backups = (count: number) => (count === 1 ? '1 backup' : `${count} backups`);
const things = (count: number, [one, many]: Words) => `${count} ${count === 1 ? one : many}`;
const tenths = (number: number) => String(Math.round(number * 10) / 10);
const list = (names: string[]) => new Intl.ListFormat('en-GB').format(names);
const oneOf = (names: string[]) =>
	new Intl.ListFormat('en-GB', { type: 'disjunction' }).format(names);
const lots = (minutes: number) =>
	minutes < 100
		? minutes === 1
			? '1 minute'
			: `${minutes} minutes`
		: `about ${Math.round(minutes / 60)} hours`;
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
		emptyHelper: 'As soon as someone gives you access to a server, it shows up here.',
		off: 'off',
		paused: 'paused',
		lastPlayed: (day: string) => `Last played ${day}`
	},

	/** Until there is a server. */
	welcome: {
		title: (name: string) => `Welcome, ${name}. You can start playing.`,
		ready: 'Chunkyard has checked this computer, and will take care of the rest.',
		checking: 'Chunkyard is checking this computer.',
		notReady: 'Chunkyard has checked this computer, and one thing needs your help first.',
		canRun: 'Servers can run here',
		cannotRun: 'Servers cannot run here yet',
		computer: (gigabytes: number, free: string) => `${gigabytes} GB memory, ${free} free`,
		little: (free: string) =>
			`Only ${free} are free on the disk, which is little for worlds and backups.`,
		backups: 'Worlds and backups have a home',
		besideWorlds: 'They are on the same disk. Another one for the backups is safer.',
		apart: 'In different places, so that one broken disk does not take both.',
		noBackups: 'Backups have no home yet',
		noBackupsText: 'Chunkyard cannot reach the place where they should go.',
		router: 'Friends outside your home',
		routerText: (port: number) => `Your router has to let port ${port} through.`,
		showMe: 'Show me how',
		curseForge: 'CurseForge',
		curseForgeText: 'Optional, for its mods and modpacks. Needs a free key.',
		addKey: 'Add a key',
		create: 'Create the first server',
		how: {
			text: 'Friends in the same Wi-Fi can join without this. For everybody else:',
			steps: (port: number) => [
				'Open the page of your router. Its address is often written on the back of it.',
				'Look for “port forwarding”. Some routers call it port sharing or virtual server.',
				`Send port ${port}, as TCP, to this computer. Every further server has the next port.`,
				'If this computer has a firewall, let the same port in there.'
			],
			after: 'As soon as a server is online, its overview can find out whether friends get through.'
		}
	},

	attention: {
		title: 'Needs you',
		serverFailed: (server: string) => `${server} is not running.`,
		diskLow: 'The disk with your servers is almost full.',
		diskLowText:
			'Without space, worlds cannot be saved anymore. Archive or delete what nobody plays on, or make some room.',
		backupFailed: (server: string) => `The last backup of ${server} failed.`,
		backupOverdue: (server: string) => `${server} should have been backed up by now.`,
		backupOverdueText: 'Chunkyard keeps trying. Restart the server if this does not go away.',
		damaged: (count: number) =>
			count === 1 ? '1 backup is damaged.' : `${count} backups are damaged.`,
		checkAgain: 'Check again',
		taskFailed: (task: string) => `“${task}” did not work.`,
		updates: (server: string, count: number) =>
			count === 1 ? `${server} has an update.` : `${server} has ${count} updates.`,
		updatesText: 'They are tried out together, with a backup first.',
		setBack: (server: string) => `${server} did not start with its last changes.`,
		look: 'Have a look',
		details: 'Details',
		upgradeReady: (server: string, version: string) =>
			`Minecraft ${version} is out, and ${server} is ready for it.`,
		upgradeReadyText: 'A backup is made first, and you can undo it.',
		upgradeWaiting: (server: string, version: string, waitsFor: string) =>
			`Minecraft ${version} is out. ${server} is waiting for ${waitsFor}.`,
		upgradeWaitingText: 'You will hear from Chunkyard when everything is ready.',
		upgradeSetBack: (server: string, version: string) =>
			`${server} could not move to Minecraft ${version}.`,
		modpackUpdate: (server: string, number: string) =>
			`Version ${number} of the modpack on ${server} is out.`,
		modpackUpdateText: 'A backup is made first, and you can undo it.',
		modpackSetBack: (server: string, number: string) =>
			`${server} could not get version ${number} of its modpack.`,
		besideWorlds: 'Backups are on the same disk as your worlds.',
		besideWorldsText: 'If that disk fails, both are gone.',
		choosePlace: 'Choose a place'
	},

	modpacks: {
		page: 'Modpacks',
		title: 'Pick a modpack',
		text: 'Chunkyard installs it, updates it and tells friends what to download.',
		search: 'Search',
		searchExample: 'Name, or something like magic or factories',
		source: 'Where to look',
		sources: { MODRINTH: 'Modrinth', CURSEFORGE: 'CurseForge' },
		topic: 'What it is about',
		topics: {
			ALL: 'All',
			ADVENTURE: 'Adventure',
			BUILDING: 'Building',
			MAGIC: 'Magic',
			MACHINES: 'Machines'
		},
		needs: (minecraft: string | undefined, memory: number | undefined) =>
			[
				minecraft ? `Minecraft ${minecraft}` : 'Minecraft',
				memory && `needs about ${memory / 1024} GB`
			]
				.filter(Boolean)
				.join(', '),
		fits: { FITS: 'Fits this computer', TIGHT: 'Tight on this computer' },
		use: 'Use this pack',
		nothing: 'Nothing fits that. Try another word.',
		more: 'Show more'
	},

	/** The one that a server is made from. */
	modpack: {
		label: 'Modpack',
		text: (mods: number) =>
			`${mods} mods are part of this pack and change together with it. You can still add your own.`,
		notYet: 'The server gets it with its first start.',
		leftOut: (names: string[]) =>
			`The server goes without ${list(names.length > 6 ? [...names.slice(0, 5), `${names.length - 5} others`] : names)}, because ${names.length === 1 ? 'that only does' : 'those only do'} something in the game of a player.`,
		done: (by: string, from: string, moment: string) =>
			`${by} updated it from ${from}, ${moment}. The backup from right before is still there.`,
		undo: 'Undo the update',
		update: (number: string) => `Update to ${number}`,
		stay: (number: string) => `Stay on ${number}`,
		missing: (count: number) =>
			count === 1
				? 'One file has to come from you, because its author wants that you download it yourself:'
				: `${count} files have to come from you, because their authors want that you download them yourself:`,
		updating: {
			title: (name: string, number: string) => `Update ${name} to ${number}?`,
			text: 'The server is backed up, gets everything it needs and starts again. If it does not start, it goes back on its own.',
			minecraft: (before: string, after: string) =>
				`With it, the server moves from Minecraft ${before} to ${after}.`,
			left: (names: string[]) =>
				names.length === 1
					? `${names[0]}, which you have added, has no version for that. It is turned off, and what it added disappears from the world.`
					: `${list(names)}, which you have added, have no version for that. They are turned off, and what they added disappears from the world.`,
			friends: (number: string) =>
				`From then on, friends need version ${number} of the pack as well.`
		},
		undoing: {
			title: (number: string) => `Go back to ${number}?`,
			friends: (number: string) => `Friends need version ${number} of the pack again.`
		},
		setback: {
			takenBack: (server: string, number: string, now: string) =>
				`${server} did not start with version ${number} of its modpack, so it went back to ${now}.`,
			notMade: (server: string, now: string) =>
				`${server} stays on version ${now} of its modpack for now.`,
			close: 'Alright'
		}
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
			unreachable: 'Not possible right now'
		},
		name: 'Name',
		nameExample: 'Winter break',
		licence: {
			before: 'I accept the ',
			link: 'Minecraft licence terms',
			after: '. Mojang asks this of everyone who runs a server.'
		},
		browse: 'Browse modpacks',
		import: 'Import a server',
		modpack: 'Modpack',
		decidedByModpack: (version: string) => `${version}, as the pack needs it`,
		memoryTight: 'This computer does not have more to spare, so it may not run well.',
		createWithFiles: 'Create and get the files',
		waitForFiles: (count: number) =>
			count === 1
				? 'One file has to come from you. The next page shows which.'
				: `${count} files have to come from you. The next page shows which.`,
		waitForModpack: 'Ready to join in a few minutes. Large packs take longer.',
		create: 'Create and start',
		wait: 'Ready to join in about a minute.',
		createAndChoose: 'Create and choose mods',
		waitForMods: 'The world is made with the mods you choose, so they come first.',
		chosen: 'Chosen for you',
		change: 'Change',
		modsFor: 'Takes mods made for',
		modsForText:
			'Many mods only exist for one of them. If you do not have a certain mod in mind, Fabric is a good start. Forge is mostly for older versions of Minecraft.',
		version: 'Version',
		newest: (version: string) => `${version}, the newest`,
		newestReady: (version: string) => `${version}, the newest that is ready for this`,
		unfinished: 'Not finished yet',
		unfinishedText:
			'Its makers still work on this version, so things can break. You can move to the finished one later.',
		world: 'World',
		worldNew: 'New and random',
		memory: 'Memory',
		whoCanJoin: 'Who can join',
		onlyAdded: 'Only people you add'
	},

	/** From another computer or another program. */
	importing: {
		page: 'Import a server',
		title: 'Bring a server you already have',
		text: 'Upload a zip with the folder of the server, whatever ran it before. A zip with only a world works as well. Your own copy stays as it is.',
		choose: 'Choose a zip',
		drop: 'Drop the zip here',
		where: 'A world you have played alone is in “saves”, inside the folder of Minecraft.',
		uploading: 'Uploading',
		looking: 'Having a look at what is in there. This can take a moment.',
		found: (what: string) => `Found ${what}`,
		aServer: 'a server',
		aWorld: 'a world',
		worlds: (count: number) => (count === 1 ? '1 world' : `${count} worlds`),
		mods: (count: number, words: Words) => things(count, words),
		played: (version: string) => `Last played with Minecraft ${version}`,
		kind: 'Kind of server',
		size: 'Size',
		exact: (version: string) => `${version}, as before`,
		newer: (version: string) => `${version}, because older ones cannot open it here`,
		noVersion: (software: string, version: string) =>
			`${software} is not ready for ${version} yet, and older versions cannot open this world.`,
		upgrades: 'A newer version changes the world for good. Your zip stays as it is.',
		lacksMods:
			'This world was played with mods, and they are not in the zip. Add the same mods before the first start, or everything they added disappears. Better still, zip the whole folder of the server.',
		start: 'Import and start',
		chooseMods: 'Import and choose mods',
		wait: 'Takes a minute or two. A large world takes longer.',
		other: 'Take another zip'
	},

	server: {
		overview: 'Overview',
		players: 'Players',
		world: 'World',
		settings: 'Settings',
		console: 'Console and files',
		kinds: {
			VANILLA: 'Just Minecraft',
			PAPER: 'With plugins',
			FABRIC: 'With mods',
			NEOFORGE: 'With mods',
			FORGE: 'With mods'
		},
		state: {
			OFF: 'Off',
			PREPARING: 'Getting ready',
			STARTING: 'Starting',
			ONLINE: 'Online',
			STOPPING: 'Stopping',
			GOING_BACK: 'Going back',
			LEAVING: 'Packing up',
			FAILED: 'Needs you'
		},
		paused: 'Paused',
		pausedText: 'Nobody is there, so it takes a break. It goes on as soon as someone joins.',
		pausedShort: 'Goes on when someone joins',
		runningWell: 'running well',
		struggling: 'struggling',
		trouble: {
			PROCESSOR: {
				why: (speed: number) =>
					`The game only runs at ${speed}% of its speed, because it has more to do than the processor can get done.`,
				help: 'Let people see less far, or keep fewer things going far away from them.'
			},
			MEMORY: {
				why: (speed: number) =>
					`The game only runs at ${speed}% of its speed, because it is short of memory.`,
				help: 'Give it more, and restart it.'
			},
			COMPUTER: {
				why: (speed: number) =>
					`The game only runs at ${speed}% of its speed, although it has little to do. It waits for the disk, or for other programs on this computer.`,
				help: 'See what else is running there.'
			}
		},
		openSettings: 'Open the settings',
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
			install: (software: string) => `Set up ${software}`,
			start: 'Start the server',
			unpack: 'Unpack your files',
			modpack: 'Get the modpack',
			modpackMods: 'Get its mods and Minecraft',
			leaveOut: 'It did not start, so leave out what only works for players',
			backUp: 'Back up the server',
			change: 'Make the changes',
			takeBack: 'It did not start, so bring back what it had',
			moveTo: (version: string) => `Move to Minecraft ${version}`,
			javaForIt: 'Get the right Java',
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
		playingShort: (count: number) => `${count} playing`,
		playingCount: (count: number) => `${count} playing now`,
		nobody: 'Nobody is playing',
		nobodyNow: 'Friends can join as soon as you have added them.',
		whoCanJoin: 'Who can join',
		port: 'Port',
		portShort: (port: number) => `Port ${port}`,
		portText: 'For friends outside your home, let it through your router or firewall, as TCP.',
		reach: {
			open: 'Can friends get through?',
			text: (address: string) =>
				`Only somebody outside your home can tell. The free service mcstatus.io has a look at ${address}, and gets to know nothing else.`,
			offline: 'Start the server first. Nobody can reach it while it is off.',
			check: 'Have a look',
			checking: 'Looking…',
			again: 'Look again',
			title: {
				REACHED: 'Friends get through',
				NOT_REACHED: 'Friends do not get through yet',
				ONLY_AT_HOME: 'This address only works at home'
			},
			reached: (address: string) =>
				`Your server answers at ${address} from outside. If somebody still cannot join, add them to the players first.`,
			notReached: (address: string) =>
				`Nobody answers at ${address} from outside. Go through this:`,
			router: (port: number) =>
				`Your router has to send port ${port}, as TCP, to this computer. Look for “port forwarding” on its page.`,
			firewall: (port: number) => `If this computer has a firewall, it has to let port ${port} in.`,
			leadsTo: (host: string, number: string) =>
				`${host} leads to ${number}. That has to be the address your router has on the internet, which its page shows.`,
			leadsNowhere: (host: string) =>
				`${host} leads nowhere right now. Check how it is written, and where you got the name.`,
			shared:
				'Some internet providers let many homes share one address, and then nothing gets through. Ask yours for an address of your own.',
			wait: 'After a change, wait a minute before you look again.',
			onlyAtHome: (host: string) =>
				`${host} means something else, or nothing, outside your home. Friends there need a name or address that your router has on the internet.`,
			change:
				'Once you have one, set CHUNKYARD_FRIENDS_HOST to it, as docs/configuration.md explains. It then shows up here and on the join page.'
		},
		memory: 'Memory',
		gigabytes: (megabytes: number) => `${tenths(megabytes / 1024)} GB`,
		memoryUsed: (megabytes: number) => tenths(megabytes / 1024),
		memoryOf: (megabytes: number) => `of ${tenths(megabytes / 1024)} GB`,
		memoryFine: 'Enough',
		memoryShort: 'Give it more',
		processor: 'Processor',
		processorOf: 'of its limit',
		processorFine: 'Enough',
		processorNearly: 'Close to its limit',
		processorFull: 'At its limit',
		processorText: (speed: number, ofComputer: number) =>
			`The game runs at ${speed === 100 ? 'full' : `${speed}% of its`} speed. Most of it has to share one core. All in all, the server uses ${ofComputer}% of the computer.`,
		processorPaused: 'While it is paused, it has next to nothing to do.',
		percent: (percent: number) => `${percent}%`,
		measuring: 'Chunkyard is still finding out.',
		day: 'Last 24 hours',
		dayMost: (count: number) => `${count === 1 ? 'player' : 'players'} at most`,
		dayEmpty: 'This fills up while the server is online.',
		dayTime: 'Time',
		dayNow: 'Now',
		dayAt: (time: string, players: number, load?: { processor: string; memory: string }) =>
			`${time}: ${players} playing${load ? `, processor ${load.processor}, memory ${load.memory}` : ''}`,
		memoryText: (java: number) => `Runs on Java ${java}`,
		joinPage: 'Join page',
		joinPageValue: 'For friends',
		joinPageText: 'The page shows how to join and needs no sign-in.',
		modpack: 'Modpack',
		modpackNewer: (number: string) => `${number} is out`,
		modpackMinecraft: (version: string) => `For Minecraft ${version}`,
		friendsNeed: (versions: string[]) =>
			versions.length === 1
				? `Friends need Minecraft ${versions[0]}.`
				: `Friends can use Minecraft ${oneOf(versions)}.`,
		minecraft: 'Minecraft',
		newest: 'The newest there is.',
		versions: 'Other versions',
		nextVersion: 'Next version',
		nextReady: 'Ready',
		nextWaits: (waitsFor: string) => `Waiting for ${waitsFor}`,
		nextUnknown: 'See if it is ready',
		copyLink: 'Copy link',
		newLink: 'Make a new link',
		renewing: {
			title: 'Make a new link?',
			text: 'The old one stops working at once, so only people with the new link can open the page. Everyone who can join stays on the list.',
			go: 'Make a new link',
			stay: 'Keep this one'
		},
		whatHappened: 'What happened',
		allActivity: 'See everything',
		nothingYet: 'Nothing has happened yet.'
	},

	upgrade: {
		page: 'Upgrade',
		version: 'Version',
		ready: (server: string, version: string) => `${server} can move to ${version}.`,
		readyText:
			'Everything is ready. The server is backed up first, and goes back on its own if it does not start.',
		missing: (count: number, version: string, [one, many]: Words) =>
			count === 1
				? `Not yet. One ${one} is missing for ${version}.`
				: `Not yet. ${count} ${many} are missing for ${version}.`,
		missingText:
			'Everything else is ready. Chunkyard keeps checking and tells you when you can upgrade with one click.',
		software: (software: string, version: string) =>
			`Not yet. ${software} is not ready for ${version}.`,
		softwareText:
			'That often takes a few weeks after a new Minecraft. Chunkyard keeps checking and tells you when you can upgrade with one click.',
		noRoom: 'Almost. There is not enough space on the disk.',
		noRoomText: 'Everything else is ready. Make some room, then check again.',
		newest: (server: string) => `${server} has the newest Minecraft.`,
		newestText:
			'As soon as there is a new version, Chunkyard finds out whether everything is ready for it and tells you.',
		notFinished: (version: string) =>
			`The makers of ${version} still work on it, so things can break.`,
		unfinished: {
			title: 'Versions that are not finished yet',
			text: 'For whoever wants to try new things early. Chunkyard then offers them like all others, but they can break something.',
			label: 'Show versions that are not finished yet'
		},
		moving: (server: string, version: string) => `${server} moves to ${version}.`,
		movingText: 'You can leave this page. If it does not start, it goes back on its own.',
		returning: (server: string) => `${server} goes back.`,
		returningText: 'You can leave this page. That usually takes a minute.',
		upgrade: 'Upgrade',
		without: (count: number) => (count === 1 ? 'Upgrade without it' : 'Upgrade without them'),
		keepWaiting: 'Keep waiting',
		stay: (version: string) => `Stay on ${version}`,
		checkAgain: 'Check again',
		silence: (version: string) => `Do not remind me of ${version}`,
		silent: (version: string) => `Chunkyard does not remind you of ${version}.`,
		remind: 'Remind me again',
		columns: {
			what: 'What was checked',
			result: 'Result',
			meaning: 'What it means'
		},
		isReady: 'Ready',
		fits: {
			NO_VERSION: (version: string) => `No version for ${version} yet`,
			NEEDS_OTHERS: (others: string[]) =>
				`Needs ${list(others)}, which ${others.length === 1 ? 'is' : 'are'} missing`,
			CONFLICT: (others: string[]) => `Does not work together with ${list(others)} there`,
			UNKNOWN: 'Nobody can say'
		},
		loses: 'What it added to the world would disappear',
		turnedOff: 'It would be turned off until it is ready',
		unknownText: 'It is not on Modrinth, so only the first start will tell',
		others: (count: number, all: boolean, words: Words) =>
			all ? things(count, words) : `${count} other ${count === 1 ? words[0] : words[1]}`,
		together: 'They are updated together',
		softwareAndJava: (software: string) => `${software} and Java`,
		handled: 'Handled for you',
		newJava: (before: number, after: number) => `Moves from Java ${before} to ${after} as well`,
		softwareLate: 'Its makers need some time after every Minecraft',
		disk: 'Disk space',
		free: (size: string) => `${size} free`,
		full: 'Not enough',
		needs: (needed: string, free: string) => `Needs ${needed}, and ${free} is free`,
		games: 'Friends’ games',
		gamesTold: 'Told on the join page',
		gamesMove: (before: string, after: string) => `They switch from ${before} to ${after}`,
		confirm: {
			title: (version: string) => `Move to ${version}?`,
			text: 'The server is backed up, gets everything it needs and starts again. That usually takes a minute or two.',
			friends: (version: string) => `From then on, friends need Minecraft ${version}.`,
			without: (names: string[]) =>
				names.length === 1
					? `${names[0]} is turned off until there is a version for it.`
					: `${list(names)} are turned off until there are versions for them.`,
			loses: (names: string[]) =>
				`Everything ${list(names)} added disappears from the world, such as blocks and items.`,
			undo: 'You can undo it afterwards.',
			later: 'Not now'
		},
		later: 'If you change your mind later',
		laterText:
			'A backup is made right before the upgrade. Undo brings back that moment, and tells you first how much play time would be lost.',
		done: (by: string, from: string, to: string, moment: string) =>
			`${by} moved it from ${from} to ${to}, ${moment}. The backup from right before is still there.`,
		undo: 'Undo the upgrade',
		undoing: {
			title: (version: string) => `Go back to ${version}?`,
			played: (minutes: number) =>
				`People have played for ${lots(minutes)} since then. All of that disappears from the world.`,
			notPlayed: 'Nobody has played since then, so nothing gets lost.',
			text: 'The current world is saved first, so you can come back to it.',
			friends: (version: string) => `Friends need Minecraft ${version} again.`
		},
		setback: {
			takenBack: (server: string, version: string, now: string) =>
				`${server} did not start on ${version}, so it went back to ${now}.`,
			notMade: (server: string, now: string) => `${server} stays on ${now} for now.`,
			console: 'The console still shows the whole attempt.',
			close: 'Alright'
		}
	},

	world: {
		title: 'Go back to any of these moments',
		text: 'The current world is saved first, so you can always return.',
		titleHelper: 'Backups',
		textHelper: 'An admin can take the server back to any of these moments.',
		empty: 'No backups yet',
		emptyText: (hours: number) =>
			`The first one is made as soon as someone plays, and then ${every(hours).toLowerCase()} while people play.`,
		backUpNow: 'Back up now',
		backingUp: 'Backing up. Everyone can keep playing.',
		stop: 'Stop',
		playing: (count: number) => `While ${people(count)} ${count === 1 ? 'was' : 'were'} playing`,
		played: 'After the last person left',
		asked: (name: string) => `Made by ${name}`,
		beforeDeletingWorld: 'Before a world was deleted',
		beforeChangingMods: 'Before mods or plugins were changed',
		beforeUpgrade: (version: string) => `Before the upgrade from ${version}`,
		beforeModpackUpdate: (number: string | undefined) =>
			`Before the modpack was updated${number ? ` from ${number}` : ''}`,
		beforeArchiving: 'Before it went into the archive',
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
			otherWorld: (then: string, now: string) =>
				`The server plays “${then}” again. “${now}” stays as it is, and you can switch back to it.`,
			otherVersion: (then: string) =>
				`The server runs Minecraft ${then} again, and friends need that as well.`,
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

	worlds: {
		title: 'Worlds',
		first: 'First world',
		inUse: (size: string) => `In use, ${size}`,
		next: 'Used from the next start',
		notInUse: (size: string) => `Not in use, ${size}`,
		fresh: 'New, nobody has played it yet',
		switch: 'Switch',
		more: (world: string) => `More for ${world}`,
		rename: 'Rename',
		delete: 'Delete',
		add: 'New or uploaded world',
		adding: {
			title: 'Another world',
			kind: 'Where it comes from',
			new: 'A new one',
			upload: 'Upload one',
			name: 'Name',
			example: 'The north',
			seed: 'Seed',
			seedText: 'The same seed always makes the same land. Leave it empty for a surprise.',
			file: 'A zip with the world',
			fileText:
				'Zip the folder of your world. On a computer it is in “saves”, inside the folder of Minecraft.',
			create: 'Create',
			send: 'Upload',
			sending: 'Uploading',
			unpacking: 'Unpacking. This can take a moment.'
		},
		switching: {
			title: (world: string) => `Switch to ${world}?`,
			text: (now: string) =>
				`“${now}” stays exactly as it is, and you can switch back at any time.`,
			off: 'The server opens it when you start it.',
			go: 'Switch',
			stay: 'Not now'
		},
		naming: {
			title: 'Rename this world',
			save: 'Save'
		},
		deleting: {
			title: (world: string) => `Delete ${world}?`,
			text: 'The server is backed up first. Going back to that backup brings the world back.',
			delete: 'Delete',
			keep: 'Keep it'
		},
		savingBefore: 'Backing up before the world is deleted.'
	},

	mods: {
		/** By the kind of server. */
		words: {
			VANILLA: ['mod', 'mods'],
			PAPER: ['plugin', 'plugins'],
			FABRIC: ['mod', 'mods'],
			NEOFORGE: ['mod', 'mods'],
			FORGE: ['mod', 'mods']
		} satisfies Record<string, Words>,
		software: {
			VANILLA: 'Minecraft',
			PAPER: 'Paper',
			FABRIC: 'Fabric',
			NEOFORGE: 'NeoForge',
			FORGE: 'Forge'
		},
		tab: ([, many]: Words) => many.charAt(0).toUpperCase() + many.slice(1),
		count: (count: number, words: Words) => things(count, words),
		none: ([, many]: Words) => `No ${many} yet`,
		haveUpdates: (count: number) => (count === 1 ? '1 has an update' : `${count} have updates`),
		text: 'Changes are tried out together, with a backup first.',
		noneText: 'Choose what you want to play with. Whatever something needs comes along on its own.',
		upToDate: (moment: string) => `Everything is up to date. Checked ${moment}.`,
		updateAll: (count: number) => (count === 1 ? 'Update' : `Update all ${count}`),
		find: 'Find something new',
		findExample: {
			VANILLA: '',
			PAPER: 'Try homes, land claims or maps',
			FABRIC: 'Try maps, backpacks or furniture',
			NEOFORGE: 'Try machines, magic or backpacks',
			FORGE: 'Try machines, magic or backpacks'
		},
		onlyFitting: (server: string) => `Shows only what works with ${server}.`,
		popular: 'What many people use',
		found: (words: string) => `For “${words}”`,
		nothing: 'Nothing fits that. Try another word.',
		more: 'Show more',
		close: 'Close the search',
		moreMemory: (memory: string, words: string) =>
			`With ${words}, ${memory} of memory would suit this server better.`,
		moreMemoryText: 'It counts after a restart.',
		giveIt: (memory: string) => `Give it ${memory}`,
		share: 'Save them as a modpack',
		shareText: 'For whoever wants to play the same. It does not say where your server is.',
		upload: 'Use a file you have',
		uploading: 'Uploading',
		drop: 'Drop the file here',
		add: 'Add',
		added: 'Added',
		about: 'Read about it',
		downloads: (count: number) =>
			`${new Intl.NumberFormat('en-GB', { notation: 'compact' }).format(count)} downloads`,
		columns: {
			installed: 'Installed',
			friends: 'Who needs it',
			version: 'Version',
			action: 'Action'
		},
		friends: {
			NEED_IT: 'Friends need it too',
			CAN_ADD_IT: 'Better if friends have it too',
			NOTHING: 'Only the server',
			ONLY_THEY_USE_IT: 'Only friends'
		},
		loads: ([, many]: Words) => `Loads the ${many}`,
		neededBy: (names: string[]) =>
			`Needed by ${list(names.length > 3 ? [...names.slice(0, 2), `${names.length - 2} others`] : names)}`,
		updateReady: 'Update ready',
		current: 'Up to date',
		unknown: 'From a file, so without updates',
		packed: 'Part of the modpack',
		turnedOff: 'Turned off',
		outdated: (version: string) => `Waits for a version for ${version}`,
		tryAnyway: 'Try it anyway',
		waiting: {
			ADD: 'New',
			UPDATE: (number: string) => `Gets ${number}`,
			REMOVE: 'Goes away',
			TURN_ON: 'Turns on',
			TURN_OFF: 'Turns off'
		},
		afterRestart: 'after a restart',
		withNextStart: 'with the next start',
		update: 'Update',
		undo: 'Undo',
		turnOff: 'Turn off',
		turnOn: 'Turn on',
		remove: 'Remove',
		whatIsNew: 'What is new',
		menu: (name: string) => `More for ${name}`,
		showMore: (count: number) => `Show ${count} more`,
		changes: (count: number, off: boolean) =>
			`${count === 1 ? '1 change counts' : `${count} changes count`} ${off ? 'with the next start' : 'after a restart'}.`,
		changesText: 'If the server does not start with that, it goes back on its own.',
		firstText: 'The world is made with everything you have chosen until then.',
		restart: 'Restart now',
		start: 'Start now',
		leaveAll: 'Leave everything as it is',
		setback: {
			takenBack: (server: string) =>
				`${server} did not start with the changes, so it went back to how it was.`,
			notStarted: (server: string) => `${server} did not start.`,
			notMade: (server: string) => `${server} started without the changes.`,
			said: 'This is what the server said:',
			whatNow: 'Undo what does not fit, or add what is missing.',
			whatNowNew: 'Remove what does not fit, or add what is missing. Then start it again.',
			tryAgain: 'Try again with the next start'
		},
		notLoaded: (server: string, words: Words) =>
			`${server} runs, but could not load some ${words[1]}:`,
		news: {
			title: (name: string, number: string) => `${name} ${number}`,
			empty: 'Its makers do not say what is new.',
			later: 'Not now'
		},
		removing: {
			title: (name: string) => `Remove ${name}?`,
			text: 'Everything it added disappears from the world, such as its blocks and items. The server is backed up first.',
			keep: 'Keep it',
			remove: 'Remove'
		},
		byHand: {
			title: (name: string) => `Get ${name} yourself`,
			text: (count: number) =>
				count === 1
					? 'The author of this file wants that you download it yourself. Get it, and bring it here:'
					: 'The authors of these files want that you download them yourself. Get them, and bring them here:',
			choose: 'Choose what you downloaded',
			later: 'Not now'
		},
		conflict: {
			title: (name: string) => `${name} does not fit`,
			text: (name: string, others: string[]) =>
				`${name} does not work together with ${list(others)}. Remove ${others.length === 1 ? 'that' : 'those'} first if you want it.`,
			close: 'Alright'
		}
	},

	files: {
		title: 'Files',
		text: 'Most of this is easier under Settings. What was in a file before is kept with every change.',
		/** What is in the most important ones, by their path. */
		about: {
			'server.properties': 'Main settings',
			config: 'Settings of the server and its mods',
			mods: 'Mods and what belongs to them',
			plugins: 'Plugins and their settings',
			logs: 'What happened earlier',
			'crash-reports': 'What Minecraft wrote about crashes',
			'bukkit.yml': 'Settings of Paper',
			'spigot.yml': 'Settings of Paper',
			'paper.yml': 'Settings of Paper'
		} as Record<string, string>,
		all: 'Show everything',
		count: (count: number) => (count === 1 ? '1 file' : `${count} files`),
		open: 'Open',
		edit: 'Edit',
		download: 'Download',
		back: 'Back',
		empty: 'Nothing in here',
		upload: 'Upload a file',
		uploading: 'Uploading',
		more: (name: string) => `More for ${name}`,
		delete: 'Delete',
		deleting: {
			title: (name: string) => `Delete ${name}?`,
			text: 'Many mods and plugins write their file anew with the next start.',
			keep: 'Keep it',
			delete: 'Delete'
		},
		content: (name: string) => `Text in ${name}`,
		readOnly: 'You can only read this one.',
		cut: 'It is very long, so this is only the end.',
		running: 'Most changes count after a restart.',
		save: 'Save',
		saved: 'Saved',
		saveAnyway: 'Save anyway',
		mistake: (line: number) => `The server could not read this anymore. Look at line ${line}.`,
		showLine: 'Show the line',
		close: 'Close',
		earlier: 'Bring back',
		earlierNone: 'an earlier text',
		earlierText: 'This is the earlier text. Save it to use it again.',
		unsaved: 'Leave without saving?'
	},

	players: {
		title: 'Who can join',
		open: 'Everyone can join',
		openText: 'Whoever knows the address gets in, not only the people you added.',
		close: 'Only let in people I add',
		add: 'Add a friend by Minecraft name',
		addButton: 'Add',
		found: 'found',
		onTheList: 'can join already',
		columns: {
			name: 'Name',
			seen: 'Last seen',
			role: 'Role in the game',
			action: 'Action'
		},
		empty: 'Nobody can join yet',
		emptyText: 'Add yourself first, and then your friends.',
		playing: 'Playing now',
		never: 'Not yet',
		role: (name: string) => `Role of ${name}`,
		roles: {
			PLAYER: 'Player',
			MODERATOR: 'Moderator',
			OPERATOR: 'Operator'
		},
		moderators: 'Moderators',
		moderatorsCan: 'can kick, ban and teleport people.',
		operators: 'Operators',
		operatorsCan: 'can use every command.',
		remove: 'Remove',
		more: (name: string) => `More for ${name}`,
		kick: 'Throw out for now',
		ban: 'Ban',
		banned: (count: number) => `${people(count)} ${count === 1 ? 'is' : 'are'} banned`,
		before: (count: number) => `${people(count)} used to join`,
		show: 'Show',
		hide: 'Hide',
		addAgain: 'Add again',
		endBan: 'End the ban',
		bannedForever: 'Until you end it',
		bannedUntil: (moment: string) => `Until ${moment}`,
		removing: {
			title: (name: string) => `Remove ${name}?`,
			text: (name: string) => `${name} is playing right now and has to leave.`,
			remove: 'Remove',
			keep: 'Keep'
		},
		banning: {
			title: (name: string) => `Ban ${name}?`,
			text: (name: string) => `${name} cannot join until the ban is over.`,
			reason: 'Reason',
			reasonExample: 'What they read when they try to join',
			length: 'For how long',
			lengths: { hour: 'An hour', day: 'A day', week: 'A week', forever: 'Until I end it' },
			ban: 'Ban',
			cancel: 'Cancel'
		}
	},

	serverSettings: {
		title: 'Settings',
		onlyAdmins: 'Only an admin can change these.',
		find: 'Find a setting',
		findExample: 'For example keep items, fly or distance',
		nothing: 'No setting fits that. Try another word.',
		groups: {
			GAME: 'How it plays',
			PEOPLE: 'Who plays',
			PERFORMANCE: 'Performance and size',
			SERVER: 'This server'
		},
		applies: {
			RIGHT_AWAY: 'Changes right away',
			AFTER_RESTART: 'After a restart',
			WITH_NEXT_START: 'With the next start'
		},
		normally: (value: string) =>
			`${value.charAt(0).toUpperCase()}${value.slice(1)} is the normal Minecraft way.`,
		usualMemory: (value: string) => `${value} is enough for most groups with what is on it.`,
		custom: (value: string) => `It is ${value} right now, set in the game or in a file.`,
		on: 'on',
		off: 'off',
		save: 'Save',
		waiting: (names: string[]) =>
			`${new Intl.ListFormat('en-GB').format(names.map((name) => `“${name}”`))} ${names.length === 1 ? 'counts' : 'count'} after a restart.`,
		waitingPlaying: (count: number) =>
			`${people(count)} ${count === 1 ? 'is' : 'are'} playing and would get a warning first.`,
		restart: 'Restart now',
		changes: 'Who changed what',
		changed: (by: string, name: string, before: string, after: string) =>
			`${by} changed “${name}” from ${before} to ${after}`,
		turned: (by: string, name: string, on: boolean) =>
			`${by} turned ${on ? 'on' : 'off'} “${name}”`,
		back: (value: string) => `Back to ${value}`,
		nothingWritten: 'nothing',
		showAll: 'Show all',
		minutes: (count: string) => (count === '0' ? 'Never' : `${count} min`),
		memoryText: (most: string) => `This computer can give it up to ${most}.`,
		/** By the names of the settings in the backend. The words are only for finding them. */
		all: {
			DIFFICULTY: {
				name: 'Difficulty',
				text: 'Hard means more damage and hungrier nights.',
				choices: { peaceful: 'Peaceful', easy: 'Easy', normal: 'Normal', hard: 'Hard' },
				words: 'monsters damage'
			},
			KEEP_INVENTORY: {
				name: 'Keep your things when you die',
				text: '',
				words: 'inventory items death'
			},
			PVP: { name: 'Players can hurt each other', text: '', words: 'pvp fight kill' },
			SLEEPING: {
				name: 'Skip the night',
				text: 'How many people have to sleep.',
				choices: { 1: 'One', 50: 'Half', 100: 'Everyone' },
				words: 'bed sleep percentage'
			},
			MONSTERS: {
				name: 'Monsters appear',
				text: 'Without them, the nights are quiet.',
				words: 'mobs zombies spawn'
			},
			GRIEFING: {
				name: 'Creatures can break blocks',
				text: 'Such as a creeper next to your house. Without this, villagers do not farm either.',
				words: 'mob griefing creeper explosion enderman'
			},
			FIRE: { name: 'Fire spreads', text: '', words: 'burn' },
			PHANTOMS: {
				name: 'Phantoms come at night',
				text: 'They attack people who have not slept for three nights.',
				words: 'insomnia sleep'
			},
			DAYLIGHT: {
				name: 'Day and night pass',
				text: 'Without this, it stays the time of day it is now.',
				words: 'time daylight sun'
			},
			WEATHER: { name: 'The weather changes', text: '', words: 'rain snow thunder' },
			GAME_MODE: {
				name: 'New people start in',
				text: 'Only counts for someone who joins for the first time.',
				choices: { survival: 'Survival', creative: 'Creative', adventure: 'Adventure' },
				words: 'game mode'
			},
			FLYING: {
				name: 'Flying is allowed',
				text: 'Minecraft throws out people who float in the air. Turn this on if that happens by mistake, for example with mods.',
				words: 'fly flight kick'
			},
			COMMAND_BLOCKS: {
				name: 'Command blocks work',
				text: 'Adventure maps often need them.',
				words: 'map'
			},
			ALLOWLIST: {
				name: 'Only people you add can join',
				text: 'Without this, everyone who knows the address gets in.',
				words: 'whitelist allowlist public open'
			},
			MAX_PLAYERS: {
				name: 'How many people can play at once',
				text: '',
				words: 'max players slots'
			},
			IDLE_KICK: {
				name: 'Throw out people who do nothing',
				text: 'So that they do not take up a place.',
				words: 'afk idle timeout kick'
			},
			SPAWN_PROTECTION: {
				name: 'Protect the place where everyone starts',
				text: 'Only operators can build there, as soon as there is one.',
				words: 'spawn protection build'
			},
			VIEW_DISTANCE: {
				name: 'How far people can see',
				text: 'Far looks better and needs a stronger computer.',
				choices: { 6: 'Near', 10: 'Normal', 16: 'Far' },
				words: 'view render distance chunks'
			},
			SIMULATION_DISTANCE: {
				name: 'How far away things keep going',
				text: 'Plants, animals and machines further away stand still until someone comes closer.',
				choices: { 5: 'Near', 10: 'Normal', 15: 'Far' },
				words: 'simulation distance farm redstone chunks'
			},
			MEMORY: { name: 'Memory', text: '', words: 'ram gigabytes lag' },
			NAME: { name: 'Name', text: 'Your friends see it on the join page.', words: 'rename title' },
			MESSAGE: {
				name: 'Message in the list of servers',
				text: 'What people read in Minecraft before they join.',
				words: 'motd description'
			}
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
		title: 'Console',
		downloadLog: 'Download log',
		lag: (seconds: number) =>
			seconds < 5
				? 'A short hiccup, for example while new land was created. Nothing to do.'
				: 'The server was stuck for a while. If this happens often, this computer has too much to do.'
	},

	join: {
		title: (server: string) => `Join ${server}`,
		online: 'Online',
		offline: 'Off right now',
		paused: 'Paused',
		pausedText: 'Just join, and it goes on.',
		install: (version: string) => `Get Minecraft ${version}`,
		installText: (version: string) =>
			`You need Minecraft Java Edition. In the launcher, open Installations, make a new one with version ${version}, and play it.`,
		others: (versions: string[]) => `Minecraft ${oneOf(versions)} works too.`,
		pack: 'Install the pack',
		packText: (version: string, server: string) =>
			`Minecraft ${version} with everything ${server} needs, in one file.`,
		packChanged: (day: string) => `It changed ${day}. Get it again if yours is older.`,
		getPack: 'Get the pack',
		modpackText: (name: string, number: string) =>
			`This server plays ${name}. You need exactly version ${number}.`,
		modpackAdded: (names: string[]) =>
			`Someone has added ${list(names)}, which is in the file as well.`,
		onTheirOwn: 'These are not in the pack. Get them, and put them into its folder “mods”:',
		without: (names: string[]) =>
			`Turn off ${list(names)} in the pack, because the server does not have ${names.length === 1 ? 'it' : 'them'}.`,
		onCurseForge: 'Look at it on CurseForge',
		howTo: 'How to',
		packSteps: [
			'Get the Modrinth App, or use another launcher that opens .mrpack files, such as Prism.',
			'Open the pack with it. It downloads the game and all mods.',
			'Press play.'
		],
		modrinthApp: 'Get the Modrinth App',
		curseForgeSteps: [
			'Get the CurseForge App.',
			'Press “Get the pack”, and let your browser open the app. It downloads the game and all mods.',
			'Press play.'
		],
		curseForgeApp: 'Get the CurseForge App',
		extras: 'Get a bit more',
		extrasText: (names: string[]) =>
			`This is up to you. With the pack for your launcher, you also have ${list(names)}.`,
		add: 'Add the server',
		addText: 'In Minecraft, open Multiplayer and add this address.',
		addTextPack: 'In Minecraft, open Multiplayer. The server is in your list, with this address.',
		getAdded: 'Get added',
		open: 'Come in',
		openText: 'Everyone who has the address can join.',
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
			DELETE_WORLD: 'Delete a world',
			LOOK_FOR_UPDATES: 'Look for updates',
			LOOK_FOR_VERSIONS: 'Look for new Minecraft versions',
			CLEAN_UP: 'Clean up old backups',
			CHECK: 'Check that backups are intact',
			ARCHIVE: 'Archive a server',
			BRING_BACK: 'Bring a server back',
			DELETE_SERVER: 'Delete a server'
		},
		allServers: 'All servers',
		everyWhilePlayed: (hours: number) => `${every(hours)} while people play`,
		allDay: every,
		daily: (clock: string) => `Every day at ${clock}`,
		weekly: (weekday: string, clock: string) => `${weekday}s at ${clock}`,
		now: 'Now',
		whenPlayed: 'When someone plays',
		running: 'Running',
		notYet: 'Has not run yet',
		skipped: 'Skipped',
		notPlayedSince: (day: string) => `Nobody has played since ${day}`,
		done: 'Done',
		found: (count: number) => (count === 0 ? 'Nothing new' : `Found ${count}`),
		foundVersions: (count: number) =>
			count === 0
				? 'Nothing new'
				: `Something new for ${count === 1 ? '1 server' : `${count} servers`}`,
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
			deleteWorld: (server: string, by: string) =>
				`${by} deleted a world of ${server}, after a backup`,
			archive: (server: string, by: string) => `${by} put ${server} into the archive`,
			bringBack: (server: string, by: string) => `${by} brought ${server} back`,
			deleteServer: (by: string) => `${by} deleted a server`,
			lookedForUpdates: (server: string, count: number) =>
				`Looked for updates on ${server}, ${count === 0 ? 'nothing new' : `found ${count}`}`,
			lookedForVersions: (count: number) =>
				`Looked for new Minecraft versions, ${count === 0 ? 'nothing new' : `something new for ${count === 1 ? '1 server' : `${count} servers`}`}`,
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
		emptyText: 'Everyone who can join one of your servers shows up here.',
		add: 'Add a friend',
		columns: { name: 'Name', servers: 'Can join', seen: 'Last seen' },
		never: 'Not yet',
		playing: 'Playing now',
		adding: {
			title: 'Add a friend',
			name: 'Minecraft name',
			servers: 'Which servers can they join?',
			add: 'Add'
		},
		helpers: {
			title: 'Who can help you',
			text: 'Friends can look after servers for you. They sign in to Chunkyard the same way as you, and show up here after that.',
			nobody:
				'Nobody but you has signed in so far. Give your friend an account at your sign-in provider, and send them the address of this page.',
			everything: 'Everything',
			you: 'Everything, this is you',
			nothing: 'Does not help',
			helpsOn: (servers: string[]) => `Helps on ${list(servers)}`,
			lastHere: (moment: string) => `Last here ${moment}`,
			choose: 'Choose servers',
			choosing: (name: string) => `Where can ${name} help?`,
			save: 'Save',
			can: 'Helpers can',
			canText:
				'Start, stop and restart their servers, add and remove players, and use the console.',
			cannot: 'Only admins can',
			cannotText:
				'Change settings and mods, upgrade, go back to a backup, archive or delete a server and choose helpers.'
		}
	},

	activity: {
		page: 'Activity',
		empty: 'Nothing has happened yet',
		emptyText: 'Everything people and Chunkyard do on your servers shows up here.',
		nothing: 'Nothing fits that.',
		who: 'Who',
		everyone: 'Everyone',
		server: 'Server',
		allServers: 'All servers',
		what: 'What',
		topics: { ALL: 'Everything', CHANGES: 'Changes', PLAYERS: 'Players', BACKUPS: 'Backups' },
		older: 'Show older',
		undo: 'Undo',
		undoFor: (story: string) => `Undo: ${story}`,
		/** A sentence of its own. */
		happened: {
			failed: 'The server stopped on its own, or did not start.',
			takenBack: 'The server did not start with a change, so it went back to how it was.',
			backupFailed: 'A backup did not work.',
			damaged: (count: number) =>
				count === 1
					? '1 backup turned out to be damaged.'
					: `${count} backups turned out to be damaged.`
		},
		/** Stands behind the name of whoever did it. */
		did: {
			simple: {
				SERVER_CREATED: 'created the server',
				SERVER_IMPORTED: 'imported the server',
				SERVER_ARCHIVED: 'put the server into the archive',
				SERVER_BROUGHT_BACK: 'brought the server back',
				SERVER_DELETED: 'deleted the server',
				STARTED: 'started the server',
				STOPPED: 'stopped the server',
				RESTARTED: 'restarted the server',
				JOIN_LINK_RENEWED: 'made a new link to the join page',
				UNFINISHED_WANTED: 'turned on versions that are not finished yet',
				UNFINISHED_UNWANTED: 'turned off versions that are not finished yet',
				JOINED: 'joined',
				LEFT: 'left',
				BACKED_UP: 'made a backup'
			},
			typed: (command: string) => `typed “${command}” into the console`,
			setting: (name: string, before: string, after: string) =>
				`changed “${name}” from ${before} to ${after}`,
			turned: (name: string, on: boolean) => `turned ${on ? 'on' : 'off'} “${name}”`,
			worldCreated: (name: string) => `added the new world “${name}”`,
			worldUploaded: (name: string) => `uploaded the world “${name}”`,
			worldRenamed: (before: string, after: string) =>
				`renamed the world “${before}” to “${after}”`,
			worldUsed: (name: string) => `switched to the world “${name}”`,
			worldDeleted: (name: string) => `deleted the world “${name}”, after a backup`,
			modAdded: (word: string, name: string) => `added the ${word} ${name}`,
			modUpdated: (name: string) => `updated ${name}`,
			modsUpdated: (words: string) => `updated all ${words}`,
			modRemoved: (word: string, name: string) => `removed the ${word} ${name}`,
			upgraded: (before: string, after: string) => `moved it from Minecraft ${before} to ${after}`,
			modpackUpdated: (name: string, before: string, after: string) =>
				`updated ${name} from ${before} to ${after}`,
			fileChanged: (path: string) => `changed the file ${path}`,
			fileUploaded: (path: string) => `uploaded the file ${path}`,
			fileDeleted: (path: string) => `deleted the file ${path}`,
			helperAdded: (name: string) => `made ${name} a helper`,
			helperRemoved: (name: string) => `made ${name} a helper no more`,
			connected: (source: string) => `connected ${source}`,
			disconnected: (source: string) => `disconnected ${source}`,
			playerAdded: (name: string) => `let ${name} join`,
			playerRemoved: (name: string) => `took ${name} off the list of who can join`,
			role: {
				PLAYER: (name: string) => `made ${name} a normal player`,
				MODERATOR: (name: string) => `made ${name} a moderator`,
				OPERATOR: (name: string) => `made ${name} an operator`
			},
			kicked: (name: string) => `threw out ${name} for now`,
			banned: (name: string) => `banned ${name}`,
			banEnded: (name: string) => `ended the ban of ${name}`,
			wentBack: (moment: string) => `went back to the backup of ${moment}`,
			backupNamed: (moment: string, name: string) => `named the backup of ${moment} “${name}”`,
			backupUnnamed: (moment: string) => `took the name off the backup of ${moment}`,
			backupDeleted: (moment: string) => `deleted the backup of ${moment}`,
			cleanedUp: (count: number) =>
				`cleaned up ${count === 1 ? '1 old backup' : `${count} old backups`}`,
			hours: (hours: number) =>
				`changed how often backups are made to ${every(hours).toLowerCase()}`,
			keeping: (time: string) => `changed how long backups are kept to ${time.toLowerCase()}`
		}
	},

	/** Servers that nobody plays on for now. */
	archive: {
		archived: 'archived',
		found: 'found in the backups',
		text: 'Its world is safe and can come back any time.',
		foundText: 'Chunkyard does not know this server, but has a backup of it.',
		unreadable: 'Chunkyard cannot reach its backup right now.',
		since: (day: string, size: string) => `Since ${day}, ${size}`,
		bringBack: 'Bring back',
		returning: 'Coming back',
		more: (name: string) => `More for ${name}`,
		download: 'Download',
		delete: 'Delete',
		showAll: (count: number) => `Show all ${count} archived servers`,
		returningDialog: {
			title: (name: string) => `Bring ${name} back?`,
			text: 'It comes back as it was in its last backup, with its worlds, mods and players. Nobody knows anymore who accepted the Minecraft licence terms for it, so that is up to you.',
			later: 'Not now'
		},
		/** At the end of the settings of a server. */
		title: 'When you are done playing',
		about:
			'The archive keeps the whole server as one last backup and frees its place on the disk. You can bring it back years later.',
		archive: 'Archive',
		deleteServer: 'Delete',
		archiving: {
			title: (name: string) => `Put ${name} into the archive?`,
			text: 'The server stops, and everything about it is backed up one last time. Then its folder goes away. You find it on the page with your servers, and can bring it back from there.',
			backups:
				'Backups you have named stay as well. The others are cleaned up during the next night.',
			playing: (count: number) =>
				`${people(count)} ${count === 1 ? 'is' : 'are'} playing and will get a warning first.`,
			go: 'Archive',
			stay: 'Not now'
		},
		deleting: {
			title: (name: string) => `Delete ${name} for good?`,
			text: 'All of its worlds, its settings and its backups are gone after that, and nobody can bring them back.',
			instead: 'If you may want it again one day, archive it.',
			type: (name: string) => `Type “${name}” to delete it`,
			go: 'Delete for good',
			keep: 'Keep it'
		},
		archivingNow: 'Being archived',
		deletingNow: 'Being deleted'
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
		keeping: { WEEK: 'A week', MONTH: 'A month', QUARTER: 'Three months', YEAR: 'A year' },
		keptText: {
			WEEK: 'The last 12, then one a day for a week.',
			MONTH: 'The last 12, then one a day for a week and one a week for a month.',
			QUARTER: 'The last 12, then one a day for two weeks and one a week for three months.',
			YEAR: 'The last 12, then one a day for a month and one a week for a year.'
		},
		keptForever: 'Backups you name stay forever.',
		keepLess: {
			title: 'Keep backups for less time?',
			text: 'The ones that are older go during the next night, and nobody can bring them back. Those with a name stay.',
			go: 'Keep them for less time',
			stay: 'Leave it as it is'
		},
		sources: 'Mods and modpacks',
		withoutSetup: 'Works without setup.',
		connected: 'Connected',
		keyMissing: 'Needs a key of your own, which is free.',
		keyStored: 'Your key is stored safely and never shown again.',
		connect: 'Connect',
		replaceKey: 'Replace key',
		disconnect: 'Disconnect',
		connecting: {
			title: 'Connect CurseForge',
			text: 'CurseForge only answers with a key, and does not allow to share one. So you need your own:',
			steps: [
				'Sign in to the console of CurseForge, and give your organisation any name.',
				'Open “API keys” and copy the key.'
			],
			console: 'Open the console of CurseForge',
			key: 'Your key',
			later: 'Not now'
		},
		disconnecting: {
			title: 'Disconnect CurseForge?',
			text: 'Chunkyard forgets your key. What you have installed from there stays, but gets no updates anymore.',
			stay: 'Stay connected'
		},
		friends: 'How friends reach you',
		address: 'Address',
		addressText: (host: string) =>
			`Friends type ${host} into Minecraft, with a port behind it for all but one server. Set CHUNKYARD_FRIENDS_HOST if that has to be another name.`,
		connection: 'Connection',
		connectionText:
			'The overview of a server that is online can find out whether friends get through.',
		whatIsNew: 'What is new',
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
