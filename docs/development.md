# Development

mise installs Java, Gradle and bun in the right versions. Docker has to be running.

| Command | What it does |
| --- | --- |
| `mise run dev` | Starts everything for development. Open http://localhost:5173 |
| `mise run check` | Builds everything and runs all tests, as the Forgejo build does |
| `mise run format` | Formats the web app |
| `mise run api` | Updates `openapi.yaml` after a change to the REST API. The web app's client is generated from it |
| `mise run image` | Builds the Docker image `chunkyard:dev`, which `docker compose up` then uses |

Development and tests start their own Postgres and Keycloak in Docker. Two people can sign in there, each with
their name as the password: `alex` is an admin, `robin` is not.

## How the code is organised

| Module | Holds |
| --- | --- |
| `core` | All rules and use cases. Knows only the JDK |
| `adapters/login` | Sign-in through OIDC, and the sessions |
| `adapters/rest` | The REST API under `/api/v1` |
| `adapters/persistence` | Postgres |
| `frontend` | The web app, a SvelteKit single-page app |
| `bootstrap` | Wires everything together and is the program that runs |

An adapter depends on the core and never on another adapter. `ArchitectureTest` enforces that, together with these
rules:

- Inbound adapters (`login`, `rest`) call use cases and never an outbound port.
- Every public method of a use case takes the `Actor` who is asking, so the permission check sits in the core and
  is the same for every interface.

- The core reaches Docker, a database, the network or a disk only through its outbound ports, not even with the
  JDK's own classes, and no name in it mentions Docker, containers, Kubernetes or Postgres.

Starting and running the Minecraft servers goes behind such a port, with Docker as the default adapter. Another way to
run them, such as Kubernetes, is then one more adapter that `bootstrap` can pick.

To add a use case, write a class with `@UseCase` in the core and build it in `CoreBeans`. To add an interface such
as MCP, add a module under `adapters`, add it to `settings.gradle.kts` and `bootstrap`, and list it as inbound in
`ArchitectureTest`. The signed-in `Actor` is an attribute of Quarkus' `SecurityIdentity`, named after its class.

Database changes are Flyway scripts in the adapter that owns the table. Their numbers count across all modules.

Texts live in `frontend/src/lib/i18n`, one file per language, and the sentences for failed requests in
`errors.properties` in `adapters/rest`.

## The Forgejo build

`.forgejo/workflows/build.yaml` tests every pull request and every change on `main`, and builds the image. It needs:

- a runner with the label `docker` whose jobs can use Docker, see
  [Utilizing Docker within Actions](https://forgejo.org/docs/latest/admin/actions/docker-access/),
- for publishing, the secrets `REGISTRY_USERNAME` and `REGISTRY_TOKEN`, the second one an access token of that user
  that may write packages. Without them, the image is built and not published.

Changes on `main` are published as `edge`, and a tag such as `v1.0.0` as `1.0.0` and `latest`.

## On an exFAT disk

macOS puts a hidden `._` twin next to every file there, and compilers trip over them in the build output. Move the
output to another disk with a `mise.local.toml` in the repository:

```toml
[env]
CHUNKYARD_BUILD_DIR = "{{env.HOME}}/Library/Caches/chunkyard/build"
```
