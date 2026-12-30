import { invalidateAll } from '$app/navigation';
import {
	api,
	type Activity,
	type Attention,
	type ConsoleLine,
	type Job,
	type ScheduledTask,
	type Server
} from './api/client.ts';

const mostLines = 1000;
const retryAfter = 3000;
/** The stream ends now and then on purpose and is back within seconds, which nobody has to know. */
const worryAfter = 8000;

/** Keeps everything on screen up to date through the event stream of the backend, so that no page has to ask again. */
class Live {
	servers = $state.raw<Server[]>([]);
	/** The console of the server that is being watched. */
	lines = $state.raw<ConsoleLine[]>([]);
	connected = $state(true);
	/** Everything that is running right now. */
	jobs = $state.raw<Job[]>([]);
	/** The job that ended last while this page was open. */
	ended = $state.raw<Job>();
	tasks = $state.raw<ScheduledTask[]>([]);
	attention = $state.raw<Attention[]>([]);
	/** What somebody or Chunkyard has just done. */
	happened = $state.raw<Activity>();

	#over = new Set<string>();
	#started = false;
	#console?: string;
	#stream?: EventSource;
	#retry?: ReturnType<typeof setTimeout>;
	#worry?: ReturnType<typeof setTimeout>;

	/** Returns what ends it, so that an effect can be this one call. */
	start(servers: Server[]) {
		this.servers = servers;
		this.#started = true;
		this.#connect();
		return () => {
			this.#started = false;
			this.#disconnect();
		};
	}

	/** One stream carries everything, because browsers only allow a few connections to the same address. */
	watchConsole(id: string) {
		this.#console = id;
		this.lines = [];
		this.#connect();
		return () => {
			this.#console = undefined;
			this.#connect();
		};
	}

	/** The answer to a request can arrive after the news about what became of it, and must not take their place. */
	add(server: Server) {
		if (!this.servers.some(({ id }) => id === server.id)) {
			this.#put(server);
		}
	}

	#put(server: Server) {
		const before = this.servers.find(({ id }) => id === server.id)?.status.state;
		if (
			before &&
			before !== server.status.state &&
			[before, server.status.state].includes('FAILED')
		) {
			this.refresh();
		}
		this.servers = this.servers.some(({ id }) => id === server.id)
			? this.servers.map((known) => (known.id === server.id ? server : known))
			: [...this.servers, server];
	}

	/** The answer to a request can arrive after the news that the job it started is already over. */
	putJob(job: Job) {
		if (this.#over.has(job.id)) {
			return;
		}
		const others = this.jobs.filter(({ id }) => id !== job.id);
		this.jobs = job.end ? others : [...others, job];
		if (job.end) {
			this.#over.add(job.id);
			this.ended = job;
			this.refresh();
		}
	}

	/** What is due next changes too rarely to have events of its own. */
	async refresh() {
		const [tasks, attention] = await Promise.all([
			api.GET('/api/v1/scheduled-tasks').catch(() => undefined),
			api.GET('/api/v1/attention').catch(() => undefined)
		]);
		this.tasks = tasks?.data ?? this.tasks;
		this.attention = attention?.data ?? this.attention;
	}

	#connect() {
		this.#disconnect();
		if (!this.#started) {
			return;
		}
		const query = this.#console ? `?console=${this.#console}` : '';
		const stream = new EventSource(`/api/v1/events${query}`);
		stream.onopen = () => {
			clearTimeout(this.#worry);
			this.#worry = undefined;
			this.connected = true;
			// All that are still running follow right away.
			this.jobs = [];
			this.refresh();
		};
		stream.onerror = () => {
			this.#worry ??= setTimeout(() => (this.connected = false), worryAfter);
			// Otherwise the browser is already connecting again by itself.
			if (stream.readyState === EventSource.CLOSED) {
				this.#retry = setTimeout(() => this.#recover(), retryAfter);
			}
		};
		stream.addEventListener('server', ({ data }) => this.#put(JSON.parse(data)));
		stream.addEventListener('gone', ({ data }) => {
			const { id } = JSON.parse(data);
			this.servers = this.servers.filter((server) => server.id !== id);
			this.refresh();
		});
		stream.addEventListener('activity', ({ data }) => (this.happened = JSON.parse(data)));
		stream.addEventListener('job', ({ data }) => this.putJob(JSON.parse(data)));
		stream.addEventListener('console', ({ data }) => (this.lines = JSON.parse(data)));
		stream.addEventListener('line', ({ data }) => {
			this.lines = [...this.lines.slice(1 - mostLines), JSON.parse(data)];
		});
		this.#stream = stream;
	}

	async #recover() {
		const answer = await api.GET('/api/v1/me').catch(() => undefined);
		if (answer?.response.status === 401) {
			// Loading the page again leads to the sign-in.
			await invalidateAll();
		} else {
			this.#connect();
		}
	}

	#disconnect() {
		clearTimeout(this.#retry);
		this.#stream?.close();
		this.#stream = undefined;
	}
}

export const live = new Live();
