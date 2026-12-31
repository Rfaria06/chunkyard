import type { Server } from '#lib/api/client.ts';

export type Picture = Server['picture'];
export type Kind = 'PLAIN' | 'WATER' | 'LEAF' | 'WINDOW' | 'CRYSTAL';

/** How many blocks an island is wide and deep. */
export const size = 9;

type Plan = {
	/** How far the lowest layer is below the ground. */
	bottom: number;
	/** What the letters in the layers stand for. The third one is what people walk on. */
	blocks: Record<string, [color: string, kind: Kind]>;
	/** From the bottom up. Each holds nine rows of nine blocks, and a dot is air. */
	layers: string[];
};

/** The same blocks that the still pictures next to this folder show. */
export const plans: Record<Picture, Plan> = {
	MEADOW: {
		bottom: -2,
		blocks: {
			a: ['#8e9490', 'PLAIN'],
			b: ['#8c6a48', 'PLAIN'],
			c: ['#7db648', 'PLAIN'],
			d: ['#5aa5d8', 'WATER'],
			e: ['#6b4a30', 'PLAIN'],
			f: ['#5c9e42', 'LEAF'],
			g: ['#c9a06b', 'PLAIN'],
			h: ['#ffe08a', 'WINDOW'],
			i: ['#4e8f3a', 'LEAF'],
			j: ['#b4482f', 'PLAIN']
		},
		layers: [
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaabaaaaaaaabaaaaaaaabaaaaabbbbaaaabbbbbaaaabbbbbaaaabbbbbaaaaabbbbababbbbbb',
			'aaaaaaabcaaaaaaabcaaaaaaabcaaaaadddcaaaadddddaaaadddddaaaadddddaabbbdddcbcbcccccc',
			'aaaaabbc.aaaaaabc.aaaaabbc.aaaaa....aaaa.....baab.....bbbb.....bbccc....c.c......',
			'aaabbcc..aaaabbc..aaaabcc..aaaab....bbbb.....cbbc.....cccc.....cc................',
			'bbbcc....aaabcce..babbc....bbbbc....cccc......cc.................................',
			'ccc......bbbc..e..cbcc.....cccc...............e..................................',
			'.....fff.cggg.fff..ggg.fff..ghg...............e..................................',
			'......f...ggg.fff..ggh..f...ggg.....iii......iii......iii........................',
			'..........jjj..f...jjj......jjj......i.......iii.......i.........................',
			'...........j........j........j................i..................................'
		]
	},
	SNOW: {
		bottom: -2,
		blocks: {
			a: ['#8e97a3', 'PLAIN'],
			b: ['#8c6f57', 'PLAIN'],
			c: ['#f7fbfe', 'PLAIN'],
			d: ['#8cc4e8', 'WATER'],
			e: ['#5e4634', 'PLAIN'],
			f: ['#3a7b63', 'LEAF'],
			g: ['#a87b52', 'PLAIN'],
			h: ['#ffd166', 'WINDOW'],
			i: ['#2f6b57', 'LEAF']
		},
		layers: [
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaabaaaaaaaabaaaaaaaabaaaaabbbbaaaabbbbbaaaabbbbbaaaabbbbbaaaaabbbbaaabbbbbb',
			'aaaaaaabcaaaaaaabcaaaaaabbcaaaaadddcaaaadddddaaaadddddaaaadddddbbbbbdddcbbbcccccc',
			'aaaaabbc.aaaaaabc.aaaaabcc.aaaaa....aaaa.....aaab.....bbbb.....ccccc....ccc......',
			'aaabbcc..aaaabbc..aaaabc...aaabb....bbab.....bbbc.....cccc.......................',
			'bbbcc....babbcc...baabc....babcc....ccbc.....ccc.................................',
			'ccc......cbcc.e...cbbc.....cbc........c.......e..................................',
			'..........c...e....cc.......c.................e..................................',
			'....fff...gggfff...gggfff...ghg.....iii......iii......iii........................',
			'.....f....gggfff...ggh.f....ggg......i.......iii.......i.........................',
			'..........ccc.f....ccc......ccc...............i..................................',
			'...........c........c........c...................................................'
		]
	},
	DESERT: {
		bottom: -2,
		blocks: {
			a: ['#a84b32', 'PLAIN'],
			b: ['#c9623a', 'PLAIN'],
			c: ['#e58b4a', 'PLAIN'],
			d: ['#5fb5b0', 'WATER'],
			e: ['#4f8a4b', 'PLAIN']
		},
		layers: [
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaabaaaaaaaaaaaaaaaaaaaaaaabbbbaaaabbbbbaaaabbbbbaaaabbbbbaaaaabbbbabbbbbbbb',
			'aaaaaaabcaaaaaaabbaaaaaaabbaaaaadddcaaaadddddaaaadddddaaaadddddbbbbbdddcbcccccccc',
			'aaaaabbc.aaaaaabccaaaaaabccaaaaa....aaaa.....aabb.....bbbb.....ccccc....c........',
			'aaaabcc..aaaabbc..aaaabbc..aaabb....baab.....bbcc.....cccc.......................',
			'bbbbc....aaabcce..aaabcc...babcc....cbbc.....cc........e.........................',
			'cccc.....bbbc..e..bbbc.....cbc.e.....cc................e.........................',
			'.........ccc...e..ccc.......c..e.......................e.........................',
			'...............................e.................................................'
		]
	},
	CRYSTAL: {
		bottom: -2,
		blocks: {
			a: ['#5d5678', 'PLAIN'],
			b: ['#5d4c8c', 'PLAIN'],
			c: ['#7f69b8', 'PLAIN'],
			d: ['#e9a6d8', 'WATER'],
			e: ['#c79bf2', 'CRYSTAL'],
			f: ['#6b6580', 'PLAIN'],
			g: ['#7de3d0', 'WINDOW'],
			h: ['#e0a33b', 'PLAIN']
		},
		layers: [
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
			'aaaaaaaaaaaaaaaaabaaaaaaaabaaaaabbbbaaaabbbbbaaaabbbbbaaaabbbbbaaaaabbbbbaabbbbbb',
			'aaaaaabbbaaaaaabbcaaaaaaabcaaaaadddcaaaadddddaaaadddddaaaadddddbabbbdddccbbcccccc',
			'aaaaabcccaaaaabcc.aaaaabbc.aaaaa....aaaa.....aaab.....bbbb.....cbccc.....cc......',
			'aaaabc...aaaabce..aaaabcc..aaaab....babb.....bbbc.....cccc......c................',
			'bbbbc....aabbc.e..babbc....bbbbc....cbcc.....ccc.......e.........................',
			'cccc.....bbcce.e..cbcc.....cccc......c.........e.......e.........................',
			'.........cfffe.e...fff......fgf................e.......e.........................',
			'..........fffe.e...ffg......fff........................e.........................',
			'..........hhh......hhh......hhh..................................................',
			'...........h........h........h...................................................'
		]
	}
};
