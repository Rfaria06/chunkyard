import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';

// Keeps the address of the dev server, so that signing in leads back to it.
const backend = { target: 'http://localhost:8080', changeOrigin: false };
const buildDir = process.env.CHUNKYARD_BUILD_DIR
	? `${process.env.CHUNKYARD_BUILD_DIR}/frontend/web`
	: 'build/web';

export default defineConfig({
	plugins: [
		sveltekit({
			// The backend serves this one page for every address of the app.
			adapter: adapter({ pages: buildDir, assets: buildDir, fallback: 'index.html' }),
			csp: {
				mode: 'hash',
				directives: {
					'default-src': ['self'],
					'img-src': ['self', 'data:'],
					'style-src': ['self', 'unsafe-inline'],
					'object-src': ['none'],
					'base-uri': ['self'],
					'form-action': ['self']
				}
			}
		})
	],
	server: {
		proxy: {
			'/api': backend,
			'/login': backend
		}
	}
});
