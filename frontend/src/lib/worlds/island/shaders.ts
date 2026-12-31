/** Shared by everything that is drawn. The camera is the one of the still pictures. */
const common = `#version 300 es
precision highp float;
precision highp sampler3D;
precision highp sampler2DArray;

uniform vec4 uFrame; // How much of the picture a unit takes, across and down, then its middle and how high all floats.
uniform vec3 uGrade; // How colourful, how bright, and how much of it is amber.
uniform vec3 uSun, uSunlight, uSkylight;
uniform float uFlash;
uniform sampler3D uSolid;

vec4 project(vec3 at) {
	float across = (at.x - at.y) * 14.0;
	float down = (at.x + at.y - 9.0) * 8.0 - (at.z + uFrame.w) * 15.0;
	return vec4(across * uFrame.x, (uFrame.z - down) * uFrame.y, -(at.x + at.y + at.z) / 60.0, 1.0);
}

vec3 grade(vec3 color) {
	color = mix(vec3(dot(color, vec3(0.3, 0.59, 0.11))), color, uGrade.x) * uGrade.y;
	color = mix(color, dot(color, vec3(0.34)) * vec3(1.35, 1.05, 0.57), uGrade.z);
	return color * (1.0 + uFlash);
}

// Whether the sun reaches a place, found by walking there block by block.
float sunAt(vec3 at) {
	vec3 block = floor(at), way = sign(uSun), pace = 1.0 / max(abs(uSun), 1e-4);
	vec3 next = (way * (block - at) + way * 0.5 + 0.5) * pace;
	for (int i = 0; i < 26; i++) {
		vec3 nearest = next.x < next.y && next.x < next.z ? vec3(1, 0, 0)
			: next.y < next.z ? vec3(0, 1, 0) : vec3(0, 0, 1);
		block += nearest * way;
		next += nearest * pace;
		if (min(block.x, block.y) < -1.0 || max(block.x, block.y) > 9.0 || block.z > 14.0) return 1.0;
		if (texelFetch(uSolid, ivec3(block) + ivec3(3, 3, 12), 0).r > 0.5) return 0.0;
	}
	return 1.0;
}

vec3 daylight(vec3 side, float sun) {
	return uSkylight * (0.8 + 0.2 * side.z) + uSunlight * max(dot(side, uSun), 0.0) * sun;
}
`;

export const blocks = {
	vertex: `${common}
uniform float uTime;
layout(location = 0) in vec3 aAt;
layout(location = 1) in vec3 aSide;
layout(location = 2) in vec3 aColor;
layout(location = 3) in vec3 aMore; // How open it is, its kind, and whether it goes up and down with the water.
out vec3 vAt, vColor;
out float vOpen;
flat out vec3 vSide;
flat out int vKind;

void main() {
	vec3 at = aAt;
	vKind = int(aMore.y + 0.5);
	at.z -= aMore.z * (0.16 + 0.05 * sin(uTime * 1.7 + at.x * 1.3 + at.y * 0.9));
	if (vKind == 2) at.xy += vec2(sin(uTime * 1.1 + at.z * 0.5), cos(uTime * 0.9 + at.z * 0.4)) * 0.06;
	vAt = at;
	vColor = aColor;
	vOpen = aMore.x;
	vSide = aSide;
	gl_Position = project(at);
}`,
	fragment: `${common}
uniform float uTime, uGlow, uLamp;
uniform vec3 uLamps[2], uLampColor;
in vec3 vAt, vColor;
in float vOpen;
flat in vec3 vSide;
flat in int vKind;
out vec4 oColor;

float chance(vec2 at) {
	return fract(sin(dot(at, vec2(127.1, 311.7))) * 43758.5453);
}

float ripple(vec2 at) {
	vec2 cell = floor(at), part = fract(at);
	part = part * part * (3.0 - 2.0 * part);
	return mix(
		mix(chance(cell), chance(cell + vec2(1, 0)), part.x),
		mix(chance(cell + vec2(0, 1)), chance(cell + vec2(1, 1)), part.x),
		part.y
	);
}

void main() {
	vec3 color = vColor;
	if (vKind == 1 && vSide.z > 0.5) {
		vec2 at = floor(vAt.xy * 5.0) / 5.0;
		float wave = ripple(at * 1.5 + vec2(uTime * 0.35, uTime * 0.22)) * 0.6
			+ ripple(at * 2.6 - vec2(uTime * 0.3, uTime * 0.5)) * 0.4;
		color = mix(color, vec3(1), step(0.62, wave) * 0.22 + step(0.72, wave) * 0.3);
		color *= 1.0 - 0.12 * step(wave, 0.36);
	}
	vec3 light = daylight(vSide, sunAt(vAt + vSide * 0.02)) * (0.7 + 0.3 * vOpen);
	for (int i = 0; i < 2; i++) {
		vec3 way = uLamps[i] - vAt;
		float facing = max(dot(vSide, normalize(way)) * 0.7 + 0.3, 0.0);
		light += uLampColor * uLamp * facing / (1.0 + dot(way, way) * 0.55);
	}
	vec3 lit = grade(color * light);
	if (vKind == 3) lit = mix(lit, vColor * 1.2, uGlow);
	if (vKind == 4) {
		float pulse = 0.5 + 0.5 * sin(uTime * 1.6 - vAt.z * 0.9 + floor(vAt.x));
		lit = mix(lit, vColor * (0.95 + 0.4 * pulse) + 0.06, uGlow * (0.35 + 0.5 * pulse));
	}
	oColor = vec4(lit, 1);
}`
};

/** Single boxes that move, such as drops, clouds and the sun. */
export const boxes = {
	vertex: `${common}
layout(location = 0) in vec3 aAt;
layout(location = 1) in vec3 aSide;
layout(location = 2) in vec4 iAtTurn;
layout(location = 3) in vec4 iSizeGlow;
layout(location = 4) in vec3 iColor;
out vec3 vColor;
flat out vec3 vSide;
flat out float vGlow;

void main() {
	float s = sin(iAtTurn.w), c = cos(iAtTurn.w);
	mat2 turn = mat2(c, s, -s, c);
	vec3 at = aAt * iSizeGlow.xyz;
	at.xy = turn * at.xy;
	vSide = vec3(turn * aSide.xy, aSide.z);
	vColor = iColor;
	vGlow = iSizeGlow.w;
	gl_Position = project(at + iAtTurn.xyz);
}`,
	fragment: `${common}
in vec3 vColor;
flat in vec3 vSide;
flat in float vGlow;
out vec4 oColor;

void main() {
	float shape = vSide.z > 0.5 ? 1.0 : 0.88 + 0.04 * (vSide.y - vSide.x);
	oColor = vec4(mix(grade(vColor * daylight(vSide, 1.0)), vColor * shape, vGlow), 1);
}`
};

/** The parts of people, which wear pictures of skins. All sizes are in pixels of these. */
export const figures = {
	vertex: `${common}
layout(location = 0) in vec3 aAt;
layout(location = 1) in vec3 aSide;
layout(location = 2) in vec4 iJointTurn;
layout(location = 3) in vec4 iSizeSwing; // How deep, wide and high it is.
layout(location = 4) in vec4 iSkin; // Where it is in the picture, in which picture, and how much it is blown up.
layout(location = 5) in vec2 iScaleHang; // How large a pixel is, and how far up from its joint the part has its middle.
out vec2 vPixel;
out vec3 vAt;
flat out vec4 vArea;
flat out vec3 vSide;
flat out vec2 vSkin;

void main() {
	vec3 size = iSizeSwing.xyz;
	vec3 at = aAt * (size + iSkin.w);
	at.z += iScaleHang.y;
	float s = sin(iSizeSwing.w), c = cos(iSizeSwing.w);
	at.xz = vec2(at.x * c - at.z * s, at.x * s + at.z * c);
	s = sin(iJointTurn.w);
	c = cos(iJointTurn.w);
	mat2 turn = mat2(c, s, -s, c);
	at.xy = turn * at.xy;
	vAt = iJointTurn.xyz + at * iScaleHang.x;
	vSide = vec3(turn * aSide.xy, aSide.z);

	// The picture has the right side, the front, the left side and the back next to each other, and the top above the front.
	vec2 from, area, share = vec2(0.5 - aAt.y, 0.5 - aAt.z);
	if (aSide.z > 0.5) { from = vec2(size.x, 0); area = size.yx; share.y = 0.5 + aAt.x; }
	else if (aSide.z < -0.5) { from = vec2(size.x + size.y, 0); area = size.yx; share.y = 0.5 + aAt.x; }
	else if (aSide.x > 0.5) { from = size.xx; area = size.yz; }
	else if (aSide.x < -0.5) { from = vec2(size.x * 2.0 + size.y, size.x); area = size.yz; share.x = 0.5 + aAt.y; }
	else if (aSide.y > 0.5) { from = vec2(0, size.x); area = size.xz; share.x = 0.5 + aAt.x; }
	else { from = vec2(size.x + size.y, size.x); area = size.xz; share.x = 0.5 - aAt.x; }
	vArea = vec4(iSkin.xy + from, iSkin.xy + from + area - 1.0);
	vPixel = iSkin.xy + from + share * area;
	vSkin = iSkin.zw;
	gl_Position = project(vAt);
}`,
	fragment: `${common}
uniform sampler2DArray uSkins;
in vec2 vPixel;
in vec3 vAt;
flat in vec4 vArea;
flat in vec3 vSide;
flat in vec2 vSkin;
out vec4 oColor;

void main() {
	vec2 pixel = clamp(floor(vPixel), vArea.xy, vArea.zw);
	vec4 color = texelFetch(uSkins, ivec3(pixel, vSkin.x), 0);
	if (vSkin.y > 0.0 && color.a < 0.5) discard;
	// A bit brighter than their surroundings, so that they are easy to find.
	oColor = vec4(grade(color.rgb * (daylight(vSide, 0.3 + 0.7 * sunAt(vAt)) * 0.9 + 0.16)), 1);
}`
};
