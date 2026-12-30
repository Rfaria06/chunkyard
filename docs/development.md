# Development

`mise install` installs Java, Gradle, bun and the checks for commits in the right versions. Docker has to be running.

| Command | What it does |
| --- | --- |
| `mise run dev` | Starts everything for development. Open http://localhost:5173 |
| `mise run check` | Builds everything and runs all tests, as the build on GitHub does |
| `mise run format` | Formats the web app |
| `mise run api` | Updates `openapi.yaml` after a change to the REST API. The web app's client is generated from it |
| `mise run image` | Builds the Docker image `chunkyard:dev`. Start it with `CHUNKYARD_IMAGE=chunkyard:dev docker compose up` |

Development and tests start their own Postgres and Keycloak in Docker. Two people can sign in there, each with
their name as the password: `alex` is an admin, `robin` is not.

In development you create real Minecraft servers. They run in your Docker, their folders are in `data` in the build
output, and they go on when you stop `mise run dev`. The database does not, so stop the servers first. To remove what
is left of them:

```bash
docker rm --force $(docker ps --all --quiet --filter label=chunkyard.server)
```

Tests use the Docker of this computer too, but run the small program in `stand-in-server` in place of Minecraft. It
prints what Minecraft would print, keeps the same lists of people, and knows commands such as `join mika`,
`build a castle`, `pause`, `struggle` or `crash` for what players, time and bugs do. With a mod whose file starts with
`broken`, it does not start. The tests for S3 start RustFS.

## How the code is organised

| Module | Holds |
| --- | --- |
| `core` | All rules and use cases. Knows only the JDK |
| `adapters/login` | Sign-in through OIDC, and the sessions |
| `adapters/rest` | The REST API under `/api/v1` |
| `adapters/persistence` | Postgres |
| `adapters/docker` | Runs the Minecraft servers in Docker |
| `adapters/papermc`, `adapters/fabric`, `adapters/forge` | What makes Minecraft take plugins or mods. The last one is for NeoForge as well |
| `adapters/curseforge` | The same from CurseForge, for whoever has a key |
| `adapters/modrinth` | Plugins, mods, modpacks and their updates, and the pack for friends |
| `adapters/formats` | Reads what a mod says about itself, and finds mistakes in config files |
| `adapters/files` | The folder of each server, and the backups, on disk |
| `adapters/s3` | The backups in an S3 storage |
| `adapters/mcstatus` | Somebody outside who looks whether friends can reach a server |
| `adapters/minecraft` | What Minecraft itself defines: the files with people, and the protocol to change a running server |
| `adapters/mojang` | Minecraft's versions and server downloads, and the names and skins of players |
| `internet` | How adapters ask services on the internet, and remember the answers |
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

Since 1.21.2, a server that nobody plays on pauses after a minute and says so, except for Paper. That is no state of its
own but part of being online, as everything still works and whoever joins wakes it. Minecraft says nothing about waking,
so it lasts until somebody joins. After Chunkyard was away, it reads all of this again in the log.

`HealthWatch` looks at every server that is online four times a minute. `HealthMeter` works out how well it runs:

- The processor is measured for the one thread that runs the game, "Server thread", because Minecraft can only use one core
  for most of its work. That is as good as the length of a tick, 100% being the 50 ms that a tick may take, and works for
  every version and without asking the server. The runtime reads it from Linux.
- Whether the game keeps up has to be asked with `time query gametime`, and every question ends up in the server's own log.
  So only a server is asked that is busy or has complained in the last 90 seconds. "Can't keep up!" is not enough by itself:
  if it goes on, it is repeated only after more than a minute, or not at all.
- Java keeps the memory it once had, so a high number means little. A server is short of memory if the threads that make room
  in it need as much as a whole core, or if it is about to be ended for using too much.

A server struggles when time in its game goes by with less than 90% of its speed. None of this is written down, so what it
did in the last 24 hours begins with the start of Chunkyard, and who played with the start of the server.

A running server keeps its settings and lists in its memory, so changing its files is not enough. `ServerProperties`
collects changes for the next start, and there are two ways to reach a server before that. The console works with every
version. Since 1.21.9 there is also `ServerControl`, Minecraft's management protocol, which can change most of
`server.properties` and tell moderators from operators. It only listens inside of the server's container, and the runtime
passes the connection on.

To add a setting, add it to `Setting` in the core, which says where each version of Minecraft keeps it, and give it words
in `frontend/src/lib/i18n`. Game rules belong to a world, and only a running server can say or change them. So
`GameRules` asks on the console, hides the answers from it, and keeps the last ones with the world.

`ServerKind` says what a server is made of. For all but the normal game, an adapter implements the port `ServerSoftware`
and says which files that takes. Everything is downloaded by Chunkyard and compared with its checksum before a server
starts. Forge and NeoForge are the exception: they change Minecraft itself, and nobody may pass that on. So their installer
runs once in the folder of the server, next to where the server runs later, and checks its downloads itself. To add another
kind, add it to `ServerKind`, write such an adapter, and tell `ModrinthCatalog` what it can load.

Plugins and mods are the same thing in the code, and called mods there. `ModPlan` works out what a change brings along and
what speaks against it. The result waits in the folder `.chunkyard` of the server until its next start. There, the fleet
calls `StartChanges`: `ModChanges` makes a backup, exchanges all files at once, and brings back the backup if the server
ends before it is online. Whatever else has to be tried out with a start belongs in there as well. What is known about the
mods of a server is in its folder, so it goes back in time with them. A mod can write into that folder, so nothing in there
is trusted: downloads only come from Modrinth, whatever the notes say.

A modpack is a wish in that folder too, until the server starts. `ModpackInstaller` then works out what the modpack brings
along, and hands it to `ModChanges` as one more change. It leaves out what only does something in the game of a player, and
what a modpack has no business with, such as the list of operators. Its mods are marked as `packed`, so they only change
together. If the very first start fails, `ModpackRepair` reads from the log which mod is to blame and leaves that one out.
`chunkyard-modpack.properties` says which version a server has, and the checksums of its files. So an update only touches
files that the makers of the modpack have changed. `ModpackNews` knows whether there is a newer version, and forgets it with
the next restart of Chunkyard, because not every source allows to keep it. To add a source, add it to `Source` and
implement the ports `ModCatalog` and `ModpackCatalog`.

CurseForge is different from Modrinth in two ways. It needs a key, which `ManageSources` checks and `SourceKeys` keeps
encrypted. `Web` asks for every address whether the key may go there, because an answer can lead somewhere else. And nobody
may write down or remember what it says, apart from the numbers of what is installed. So `ModFetch` gets the file of a mod as
soon as somebody wants it, and from then on only goes by that file. The projects of CurseForge have `curseforge:` in front of
their number, and by that `ModCatalogs` knows whom to ask. Keep it that way: no `Memory` in that adapter, and nothing else of
it in a file, in the database or in the log.

Another version of Minecraft takes the same way, together with the mods for it. `UpgradeScout` finds out which version a
server could get, and `ModPlan.move` what becomes of its mods. `ManageUpgrades` hands the result to `ModChanges` and lets the
fleet restart the server. Which version a server has is in the database, but it belongs to its files. So whatever exchanges
them says so to the fleet by returning the server as it is afterwards, as going back to a backup does. `SettingMove` takes
along what Minecraft itself forgets: some lines of `server.properties` are game rules since 1.21.9.

Versions of the game understand each other if they have the same protocol number. Mojang only writes it into the server's
program, so `RemoteZip` reads that one file out of it without downloading the rest.

Paper has its own ways. It prints its log in another format, keeps game rules for every dimension, and has the Nether and
the End in folders of their own up to Minecraft 1.21. Plugins can replace commands, so Chunkyard writes `minecraft:` in front
of its own. `LogReader`, `GameRules`, `WorldShelf` and `ServerFleet` take care of that.

Every world is a folder in the server's own, and `chunkyard.properties` in there holds its name and picture, so both go
wherever the world goes. Going back to a backup only changes the world that was in use then.

Whatever takes longer than a request is a job: `JobRunner` runs it, tells the web app how far it is, keeps its result in
the database, and does it again from the start if Chunkyard went down in the middle. `Timetable` knows which jobs run on
their own and when.

`BackupVault` holds the backups. The port `BackupStorage` only keeps things under a name, and `CHUNKYARD_BACKUPS` picks
the adapter behind it. The storage is the only place that knows which backups exist, so losing the database loses none
of them. Work that needs the files of a server goes through `ServerFleet`: `whileFilesStandStill` lets the server stay
online, and `whileDown` stops it and starts it again. Take a backup in there before you change a world.

An `Actor` is an admin, or knows the servers that they help on. `requireHelper(server)` in a use case lets both in, and
`requireAdmin()` only admins. To everybody else, a server does not exist. `AccessBook` tells whoever is watching when that
changes, so the web app follows without loading the page again.

Whatever people do goes into the `Diary`, and use cases write it there themselves. What happens on its own comes from
`Chronicle`, which listens to servers and jobs. Writing never fails what somebody wanted to do. To add something, add it to
`Activity.What` and give it words in `frontend/src/lib/i18n`.

A zip from somewhere else waits in the folder of the new server until its first start. `Arrival` finds out what is in it, and
`Unpacking` puts it in place before all other changes. `ArchiveWork` holds the jobs that archive a server, bring it back and
delete it. Each can begin again at any point: the backup is checked before the folder goes, and the database hears about it in
between. That last backup also has the folder `.chunkyard`, which others leave out.

To add a use case, write a class with `@UseCase` in the core and build it in `CoreBeans`. To add an interface such
as MCP, add a module under `adapters`, add it to `settings.gradle.kts` and `bootstrap`, and list it as inbound in
`ArchitectureTest`. The signed-in `Actor` is an attribute of Quarkus' `SecurityIdentity`, named after its class.

Database changes are Flyway scripts in the adapter that owns the table. Their numbers count across all modules.

The floating islands are drawn in the browser with WebGL and without a library, in `frontend/src/lib/worlds/island`. `plans.ts`
holds the same blocks as the still pictures next to it. `Island.svelte` turns what is known about a server into a `Mood`, and
`feelOf` in `island.ts` says what that looks like. A day on the islands takes 20 minutes, as in Minecraft. One hidden canvas draws
all of them one after the other, because browsers only allow a few 3D canvases. An island stands still while its server is paused
or off, and nothing is drawn that cannot be seen. Small pictures use `World.svelte`, which also takes over if a browser has no
WebGL 2 or somebody prefers less motion.

Texts live in `frontend/src/lib/i18n`, one file per language, and the sentences for failed requests in
`errors.properties` in `adapters/rest`.

## Commits

Every commit starts with its type, as in [Conventional Commits](https://www.conventionalcommits.org). The type decides the
next version, and the text of the first three becomes a line in the notes of the release. So write those for the person
who runs Chunkyard.

| Type | For | Raises |
| --- | --- | --- |
| `feat` | Something new | 1.4.2 to 1.5.0 |
| `fix` | Something that works again | 1.4.2 to 1.4.3 |
| `perf` | Something that got faster | 1.4.2 to 1.4.3 |
| `docs`, `refactor`, `test`, `build`, `ci`, `chore` | Everything that nobody notices who runs Chunkyard | Nothing |

Put a `!` behind the type, as in `feat!: need Postgres 19`, if an update needs work by hand or breaks scripts that use the
REST API. That raises 1.4.2 to 2.0.0, and 0.4.2 to 0.5.0. Say in a last paragraph that starts with `BREAKING CHANGE: ` what
has to be done.

`mise install` sets up [lefthook](https://lefthook.dev), which checks the message and the format of the web app at every
commit. GitHub checks the messages again.

## Licences of libraries

A library may only have a licence from `licenses/allowed.json`, or else the build fails. All of these can be combined with
the AGPL. Before you add one to the list, check that this is true for it as well.

`bootstrap` writes `licenses.txt`, with the licence and the notices of everything Chunkyard is built on. It is part of the
image and the jar, and the app links to it. If a library forgot to put its licence into its jar, the build asks for the
text. Put it into `licenses/texts`.

## The build on GitHub

`.github/workflows/build.yaml` tests every pull request and every change on `main`, and builds the image for amd64 and
arm64 and the jar. It needs no secrets, but in the settings of the repository, GitHub Actions has to be allowed to create
pull requests.

Changes on `main` are published to `ghcr.io/rfaria06/chunkyard` as `edge`. The image is private as long as its package on
GitHub is, so a computer that runs it has to sign in first with `docker login ghcr.io` and a token that may read packages.

## Releases

[release-please](https://github.com/googleapis/release-please) keeps a pull request open that holds the next version and
its notes. Merge it to publish the release:

1. GitHub tests the release once more and builds it.
2. The image gets the tags `1.4.2`, `1.4` and `latest`.
3. The release appears on GitHub with its notes and the jar.

You can change the notes right before, in the text of the pull request. `CHANGELOG.md` is changed on its branch.

If a step fails, the release stays a draft that only you can see. Open the failed run and choose "Re-run failed jobs". A
new run would not know about the release any more.

## On an exFAT disk

macOS puts a hidden `._` twin next to every file there, and compilers trip over them in the build output. Move the
output to another disk with a `mise.local.toml` in the repository:

```toml
[env]
CHUNKYARD_BUILD_DIR = "{{env.HOME}}/Library/Caches/chunkyard/build"
```
