# Development

mise installs Java, Gradle and bun in the right versions. Docker has to be running.

| Command | What it does |
| --- | --- |
| `mise run dev` | Starts everything for development. Open http://localhost:5173 |
| `mise run check` | Builds everything and runs all tests, as the build on GitHub does |
| `mise run format` | Formats the web app |
| `mise run api` | Updates `openapi.yaml` after a change to the REST API. The web app's client is generated from it |
| `mise run image` | Builds the Docker image `chunkyard:dev`, which `docker compose up` then uses |

Development and tests start their own Postgres and Keycloak in Docker. Two people can sign in there, each with
their name as the password: `alex` is an admin, `robin` is not.

In development you create real Minecraft servers. They run in your Docker, their folders are in `data` in the build
output, and they go on when you stop `mise run dev`. The database does not, so stop the servers first. To remove what
is left of them:

```bash
docker rm --force $(docker ps --all --quiet --filter label=chunkyard.server)
```

Tests use the Docker of this computer too, but run the small program in `stand-in-server` in place of Minecraft. It
prints what Minecraft would print, and knows commands such as `join mika`, `build a castle` or `crash` for what players
and bugs do. The tests for S3 start RustFS.

## How the code is organised

| Module | Holds |
| --- | --- |
| `core` | All rules and use cases. Knows only the JDK |
| `adapters/login` | Sign-in through OIDC, and the sessions |
| `adapters/rest` | The REST API under `/api/v1` |
| `adapters/persistence` | Postgres |
| `adapters/docker` | Runs the Minecraft servers in Docker |
| `adapters/files` | The folder of each server, and the backups, on disk |
| `adapters/s3` | The backups in an S3 storage |
| `adapters/mojang` | Minecraft's versions and server downloads |
| `frontend` | The web app, a SvelteKit single-page app |
| `bootstrap` | Wires everything together and is the program that runs |
| `stand-in-server` | Takes the place of Minecraft in tests |

An adapter depends on the core and never on another adapter. `ArchitectureTest` enforces that, together with these
rules:

- Inbound adapters (`login`, `rest`) call use cases and never an outbound port.
- Every public method of a use case takes the `Actor` who is asking, so the permission check sits in the core and
  is the same for every interface. Only the join page takes the key from its link instead.
- The core reaches Docker, a database, the network or a disk only through its outbound ports, not even with the
  JDK's own classes, and no name in it mentions Docker, containers, Kubernetes or Postgres.

The port `ServerRuntime` starts, stops and watches the Minecraft servers, and `ServerFleet` in the core decides when. To
run servers some other way, such as with Kubernetes, add an adapter that implements the port, give it a name with
`@Identifier`, and choose it with `CHUNKYARD_RUNTIME`.

What a server is doing comes from what it prints: `LogReader` recognises that it is online, who joins and why it
ended. That works the same for every Minecraft version since 1.12.2. The web app hears about every change through one
stream of server-sent events, `/api/v1/events`.

Whatever takes longer than a request is a job: `JobRunner` runs it, tells the web app how far it is, keeps its result in
the database, and does it again from the start if Chunkyard went down in the middle. `Timetable` knows which jobs run on
their own and when.

`BackupVault` holds the backups. The port `BackupStorage` only keeps things under a name, and `CHUNKYARD_BACKUPS` picks
the adapter behind it. The storage is the only place that knows which backups exist, so losing the database loses none
of them. Work that needs the files of a server goes through `ServerFleet`: `whileFilesStandStill` lets the server stay
online, and `whileDown` stops it and starts it again. Take a backup in there before you change a world.

To add a use case, write a class with `@UseCase` in the core and build it in `CoreBeans`. To add an interface such
as MCP, add a module under `adapters`, add it to `settings.gradle.kts` and `bootstrap`, and list it as inbound in
`ArchitectureTest`. The signed-in `Actor` is an attribute of Quarkus' `SecurityIdentity`, named after its class.

Database changes are Flyway scripts in the adapter that owns the table. Their numbers count across all modules.

Texts live in `frontend/src/lib/i18n`, one file per language, and the sentences for failed requests in
`errors.properties` in `adapters/rest`.

## The build on GitHub

`.github/workflows/build.yaml` tests every pull request and every change on `main`, and builds the image for amd64 and
arm64. It needs no secrets.

Changes on `main` are published to `ghcr.io/rfaria06/chunkyard` as `edge`, and a tag such as `v1.0.0` as `1.0.0` and
`latest`. The image is private as long as its package on GitHub is, so a computer that runs it has to sign in first
with `docker login ghcr.io` and a token that may read packages.

## On an exFAT disk

macOS puts a hidden `._` twin next to every file there, and compilers trip over them in the build output. Move the
output to another disk with a `mise.local.toml` in the repository:

```toml
[env]
CHUNKYARD_BUILD_DIR = "{{env.HOME}}/Library/Caches/chunkyard/build"
```
