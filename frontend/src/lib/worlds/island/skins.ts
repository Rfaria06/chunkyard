import { looksOf } from '#lib/ui/face.ts';

const size = 64;
/** How many skins fit at once. */
const places = 64;

type Skin = {
	place: number;
	/** The higher, the more recently it was drawn. */
	used: number;
	/** Whether it is made for narrow arms. */
	slim: boolean;
};

/** What people wear, for the graphics card. Until a skin is loaded, and if there is none, it is made up. */
export class Skins {
	readonly texture: WebGLTexture;
	private readonly known = new Map<string, Skin>();
	private now = 0;

	constructor(private readonly gl: WebGL2RenderingContext) {
		this.texture = gl.createTexture();
		gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.texture);
		gl.texStorage3D(gl.TEXTURE_2D_ARRAY, 1, gl.RGBA8, size, size, places);
		gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
	}

	/** With `madeUp`, the name is not known to anybody, so there is no skin to look for. */
	of(name: string, madeUp: boolean, onLoaded: () => void): Skin {
		const key = `${madeUp} ${name}`;
		let skin = this.known.get(key);
		if (!skin) {
			skin = { place: this.freePlace(), used: 0, slim: false };
			this.known.set(key, skin);
			this.put(skin, paintMadeUp(name));
			if (!madeUp) this.load(name, skin, onLoaded);
		}
		skin.used = ++this.now;
		return skin;
	}

	private freePlace() {
		if (this.known.size < places) return this.known.size;
		const [key, oldest] = [...this.known].reduce((a, b) => (a[1].used < b[1].used ? a : b));
		this.known.delete(key);
		return oldest.place;
	}

	private load(name: string, skin: Skin, onLoaded: () => void) {
		const picture = new Image();
		picture.onload = () => {
			// Somebody else may have got the place in the meantime.
			if (this.known.get(`false ${name}`) !== skin) return;
			const paper = paintSkin(picture);
			// Narrow arms leave the last two columns next to the right one empty.
			const beside = paper.getImageData(54, 20, 2, 12).data;
			skin.slim = beside.every((part, index) => index % 4 !== 3 || part === 0);
			this.put(skin, paper);
			onLoaded();
		};
		picture.src = `/api/v1/minecraft-players/${encodeURIComponent(name)}/skin`;
	}

	private put({ place }: Skin, paper: CanvasRenderingContext2D) {
		const { gl } = this;
		gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.texture);
		gl.texSubImage3D(
			gl.TEXTURE_2D_ARRAY,
			0,
			0,
			0,
			place,
			size,
			size,
			1,
			gl.RGBA,
			gl.UNSIGNED_BYTE,
			paper.canvas
		);
	}
}

function newPaper() {
	const canvas = document.createElement('canvas');
	canvas.width = canvas.height = size;
	return canvas.getContext('2d', { willReadFrequently: true })!;
}

function paintSkin(picture: HTMLImageElement) {
	const paper = newPaper();
	paper.drawImage(picture, 0, 0);
	if (picture.naturalHeight < picture.naturalWidth) {
		// Skins from before 2014 have one arm and one leg for both sides, and often a black box where newer ones have a hat.
		const hat = paper.getImageData(32, 0, 32, 16).data;
		if (hat.every((part, index) => index % 4 !== 3 || part === 255)) paper.clearRect(32, 0, 32, 16);
		paper.drawImage(picture, 0, 16, 16, 16, 16, 48, 16, 16);
		paper.drawImage(picture, 40, 16, 16, 16, 32, 48, 16, 16);
	}
	return paper;
}

/** The same face that stands for them everywhere else, with clothes. */
function paintMadeUp(name: string) {
	const { skin, hair, eye, shirt, trousers } = looksOf(name);
	const paper = newPaper();
	const paint = (
		color: string,
		...areas: [x: number, y: number, width: number, height: number][]
	) => {
		paper.fillStyle = color;
		for (const area of areas) paper.fillRect(...area);
	};
	paint(skin, [0, 0, 32, 16], [40, 16, 16, 16], [32, 48, 16, 16]);
	// On top, at the back, at the sides and above the forehead.
	paint(
		hair,
		[8, 0, 8, 8],
		[24, 8, 8, 7],
		[0, 8, 5, 5],
		[5, 8, 3, 3],
		[16, 8, 3, 3],
		[19, 8, 5, 5]
	);
	paint(hair, [8, 8, 8, 2], [8, 10, 1, 1], [15, 10, 1, 3]);
	paint('#fff', [9, 12, 1, 1], [14, 12, 1, 1]);
	paint(eye, [10, 12, 1, 1], [13, 12, 1, 1]);
	paint('#0000004d', [11, 14, 2, 1]);
	paint(shirt, [16, 16, 24, 16], [40, 16, 16, 8], [32, 48, 16, 8]);
	paint(trousers, [0, 16, 16, 16], [16, 48, 16, 16], [16, 30, 24, 2]);
	paint('#33333a', [0, 29, 16, 3], [16, 61, 16, 3]);
	return paper;
}
