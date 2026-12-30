const skins = ['#E8B48C', '#F0C8A0', '#8A5A3C', '#C68A5E', '#F3CFB0'];
const hairs = ['#3B2A20', '#D9A238', '#23232B', '#8C4A20', '#A33A45', '#6B6B72'];
const eyes = ['#4A3A2E', '#2F56A8', '#3F7A5A', '#3E3E46'];
const shirts = ['#2FA7A4', '#7FB04A', '#D9564A', '#8D63C9', '#D8923A', '#5A7FD0'];
const trousers = ['#3B47A0', '#6A4A32', '#39424E', '#2F5F58'];

const pick = (from: string[], number: number) => from[number % from.length]!;

/** What somebody looks like whose skin is unknown. The same person always looks the same. */
export function looksOf(id: string) {
	const number = [...id].reduce((sum, char) => (sum * 31 + char.charCodeAt(0)) >>> 0, 7);
	return {
		skin: pick(skins, number),
		hair: pick(hairs, number >>> 4),
		eye: pick(eyes, number >>> 9),
		shirt: pick(shirts, number >>> 2),
		trousers: pick(trousers, number >>> 6)
	};
}
