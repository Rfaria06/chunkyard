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

	servers: {
		page: 'Servers',
		title: 'Your servers',
		empty: 'No servers yet',
		emptyAdmin: 'Your Minecraft servers will live here.',
		emptyHelper: 'As soon as someone gives you access to a server, it shows up here.'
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
