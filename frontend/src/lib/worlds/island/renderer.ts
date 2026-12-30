import { Boxes, Figures, type Batch } from './batch.ts';
import { solidSize, vertexParts, vertexSize, type Landscape } from './landscape.ts';
import type { Triple } from './numbers.ts';
import * as shaders from './shaders.ts';
import { Skins } from './skins.ts';

/** How much of the world a picture shows. An island is 254 units wide, as in the still pictures. */
export const view = { width: 364, height: 410 };

/** How everything looks at one moment, apart from the boxes and figures. */
export type Light = {
	/** Where the sun or the moon is. */
	sun: Triple;
	sunlight: Triple;
	skylight: Triple;
	/** How colourful and how bright it is, and how much of it is amber. */
	grade: Triple;
	/** Windows and crystals. */
	glow: number;
	/** What the lamps throw on the blocks around them. */
	lamp: number;
	lampColor: Triple;
	flash: number;
};

type Program = { program: WebGLProgram; places: Record<string, WebGLUniformLocation> };
type Stage = { program: Program; shape: WebGLVertexArrayObject; buffer: WebGLBuffer };

/** Draws one island after the other, because browsers only allow a few 3D canvases on a page. */
export class Renderer {
	readonly boxes = new Boxes();
	readonly figures = new Figures();
	readonly skins: Skins;
	private readonly canvas = document.createElement('canvas');
	private readonly gl: WebGL2RenderingContext;
	private readonly blocks: Program;
	private readonly boxStage: Stage;
	private readonly figureStage: Stage;
	private readonly landscapes = new Map<
		Landscape,
		{ shape: WebGLVertexArrayObject; solid: WebGLTexture }
	>();

	/** Fails if the browser cannot draw in 3D. */
	constructor(onLost: () => void) {
		const gl = this.canvas.getContext('webgl2', { antialias: true });
		if (!gl) throw new Error('This browser has no WebGL 2');
		this.gl = gl;
		this.canvas.addEventListener('webglcontextlost', onLost);
		this.blocks = this.compile(shaders.blocks);
		const cube = this.fill(new Float32Array(cubeMesh()));
		this.boxStage = this.stage(shaders.boxes, cube, this.boxes);
		this.figureStage = this.stage(shaders.figures, cube, this.figures);
		gl.enable(gl.DEPTH_TEST);
		gl.enable(gl.SCISSOR_TEST);
		this.skins = new Skins(gl);
	}

	/** Draws the island with everything that is in the batches. `lift` is how many blocks higher it floats than usual. */
	draw(
		target: CanvasRenderingContext2D,
		landscape: Landscape,
		light: Light,
		time: number,
		lift: number
	) {
		const { gl, canvas } = this;
		const { width, height } = target.canvas;
		canvas.width = Math.max(canvas.width, width);
		canvas.height = Math.max(canvas.height, height);
		gl.viewport(0, 0, width, height);
		gl.scissor(0, 0, width, height);
		gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

		const { shape, solid } = this.prepare(landscape);
		gl.activeTexture(gl.TEXTURE0);
		gl.bindTexture(gl.TEXTURE_3D, solid);
		gl.activeTexture(gl.TEXTURE1);
		gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.skins.texture);

		const use = ({ program, places }: Program) => {
			const place = (name: string) => places[name] ?? null;
			gl.useProgram(program);
			gl.uniform4f(place('uFrame'), 2 / view.width, 2 / view.height, landscape.middle, lift);
			gl.uniform3fv(place('uGrade'), light.grade);
			gl.uniform3fv(place('uSun'), light.sun);
			gl.uniform3fv(place('uSunlight'), light.sunlight);
			gl.uniform3fv(place('uSkylight'), light.skylight);
			gl.uniform1f(place('uFlash'), light.flash);
			gl.uniform1f(place('uTime'), time);
			gl.uniform1f(place('uGlow'), light.glow);
			gl.uniform1f(place('uLamp'), light.lamp);
			gl.uniform3fv(place('uLamps'), landscape.lamps.flat());
			gl.uniform3fv(place('uLampColor'), light.lampColor);
			gl.uniform1i(place('uSolid'), 0);
			gl.uniform1i(place('uSkins'), 1);
		};
		use(this.blocks);
		gl.bindVertexArray(shape);
		gl.drawArrays(gl.TRIANGLES, 0, landscape.mesh.length / vertexSize);
		for (const [stage, batch] of [
			[this.boxStage, this.boxes],
			[this.figureStage, this.figures]
		] as const) {
			use(stage.program);
			gl.bindVertexArray(stage.shape);
			gl.bindBuffer(gl.ARRAY_BUFFER, stage.buffer);
			gl.bufferSubData(gl.ARRAY_BUFFER, 0, batch.numbers, 0, batch.count * batch.size);
			gl.drawArraysInstanced(gl.TRIANGLES, 0, 36, batch.count);
			batch.count = 0;
		}

		target.clearRect(0, 0, width, height);
		target.drawImage(canvas, 0, canvas.height - height, width, height, 0, 0, width, height);
	}

	private prepare(landscape: Landscape) {
		const { gl } = this;
		const before = this.landscapes.get(landscape);
		if (before) return before;
		const shape = gl.createVertexArray();
		gl.bindVertexArray(shape);
		this.fill(landscape.mesh);
		this.describe(vertexParts, 0, 0);
		const solid = gl.createTexture();
		gl.bindTexture(gl.TEXTURE_3D, solid);
		gl.texStorage3D(gl.TEXTURE_3D, 1, gl.R8, ...solidSize);
		gl.texSubImage3D(
			gl.TEXTURE_3D,
			0,
			0,
			0,
			0,
			...solidSize,
			gl.RED,
			gl.UNSIGNED_BYTE,
			landscape.solid
		);
		gl.texParameteri(gl.TEXTURE_3D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
		const prepared = { shape, solid };
		this.landscapes.set(landscape, prepared);
		return prepared;
	}

	private stage(shader: { vertex: string; fragment: string }, cube: WebGLBuffer, batch: Batch) {
		const { gl } = this;
		const shape = gl.createVertexArray();
		gl.bindVertexArray(shape);
		gl.bindBuffer(gl.ARRAY_BUFFER, cube);
		this.describe([3, 3], 0, 0);
		const buffer = this.fill(batch.numbers);
		this.describe(batch.parts, 2, 1);
		return { program: this.compile(shader), shape, buffer };
	}

	private fill(numbers: Float32Array) {
		const { gl } = this;
		const buffer = gl.createBuffer();
		gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
		gl.bufferData(gl.ARRAY_BUFFER, numbers, gl.STATIC_DRAW);
		return buffer;
	}

	/** Says what the numbers in the current buffer are. */
	private describe(parts: number[], first: number, perInstance: 0 | 1) {
		const { gl } = this;
		const size = parts.reduce((sum, part) => sum + part);
		let before = 0;
		parts.forEach((part, index) => {
			gl.enableVertexAttribArray(first + index);
			gl.vertexAttribPointer(first + index, part, gl.FLOAT, false, size * 4, before * 4);
			gl.vertexAttribDivisor(first + index, perInstance);
			before += part;
		});
	}

	private compile({ vertex, fragment }: { vertex: string; fragment: string }): Program {
		const { gl } = this;
		const program = gl.createProgram();
		for (const [type, text] of [
			[gl.VERTEX_SHADER, vertex],
			[gl.FRAGMENT_SHADER, fragment]
		] as const) {
			const shader = gl.createShader(type)!;
			gl.shaderSource(shader, text);
			gl.compileShader(shader);
			if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
				throw new Error(gl.getShaderInfoLog(shader) ?? 'A shader does not compile');
			}
			gl.attachShader(program, shader);
		}
		gl.linkProgram(program);
		if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
			throw new Error(gl.getProgramInfoLog(program) ?? 'The shaders do not fit together');
		}
		const places: Program['places'] = {};
		const count: number = gl.getProgramParameter(program, gl.ACTIVE_UNIFORMS);
		for (let index = 0; index < count; index++) {
			const { name } = gl.getActiveUniform(program, index)!;
			places[name.replace('[0]', '')] = gl.getUniformLocation(program, name)!;
		}
		return { program, places };
	}
}

/** Six sides around the middle, each with the direction it looks in. */
function cubeMesh() {
	const mesh: number[] = [];
	for (const axis of [0, 1, 2]) {
		for (const way of [-0.5, 0.5]) {
			for (const [a, b] of [
				[-0.5, -0.5],
				[0.5, -0.5],
				[0.5, 0.5],
				[-0.5, -0.5],
				[0.5, 0.5],
				[-0.5, 0.5]
			] as const) {
				const at = [0, 0, 0];
				at[axis] = way;
				at[(axis + 1) % 3] = a;
				at[(axis + 2) % 3] = b;
				const side = [0, 0, 0];
				side[axis] = way * 2;
				mesh.push(...at, ...side);
			}
		}
	}
	return mesh;
}
