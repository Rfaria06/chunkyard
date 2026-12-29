# Configuration

## Your sign-in provider

Create a client (some call it an application) for Chunkyard at your provider:

- **Type:** confidential, with the authorization code flow and PKCE (S256).
- **Redirect address:** the address of your Chunkyard followed by `/login`, such as
  `https://chunkyard.example.com/login`.
- **Groups:** the provider has to send the person's groups in a claim named `groups`, in the ID token or in the
  user info.

Then create the group `chunkyard-admins` and add yourself. Everyone in it is an admin. Everyone else who can sign
in sees only the servers an admin gives them.

Chunkyard keeps people signed in for a month without a visit if the provider hands out refresh tokens. Without
them, it asks the provider again whenever the session runs out, which usually happens unnoticed.

| Provider | What to know |
| --- | --- |
| Keycloak | Add a mapper of the type "Group Membership" to the client, with the claim name `groups` and "Full group path" turned off. |
| Authelia | Allow the scopes `openid`, `profile`, `email`, `groups` and `offline_access` for the client, and set `CHUNKYARD_OIDC_SCOPES=profile,email,groups,offline_access`. |
| authentik | Select the `offline_access` scope in the provider's settings, and set `CHUNKYARD_OIDC_SCOPES=profile,email,offline_access`. |

If you signed in and are not an admin, look at Chunkyard's log. It says after every sign-in whether the person was
in the admin group.

## Settings

Set each one as an environment variable, or as a file of the same name in `/run/secrets`. An environment variable
wins if both are there. With `compose.yaml`, the variables come from `.env` and the client secret from the file
`secrets/oidc-client-secret`. That file has to be readable for every user, because Chunkyard does not run as root.

| Setting | Default | Meaning |
| --- | --- | --- |
| `CHUNKYARD_OIDC_ISSUER` | needed | Address of your sign-in provider, the part before `/.well-known/openid-configuration` |
| `CHUNKYARD_OIDC_CLIENT_ID` | needed | Client id of Chunkyard at the provider |
| `CHUNKYARD_OIDC_CLIENT_SECRET` | needed | The secret that belongs to it. It also encrypts the stored sessions, so a new one signs everyone out |
| `CHUNKYARD_ADMIN_GROUP` | `chunkyard-admins` | The group whose members are admins |
| `CHUNKYARD_OIDC_GROUPS_CLAIM` | `groups` | The claim that holds a person's groups |
| `CHUNKYARD_OIDC_SCOPES` | `profile,email` | What Chunkyard asks the provider for, besides `openid` |
| `CHUNKYARD_DATABASE_URL` | `jdbc:postgresql://postgres:5432/chunkyard` | Postgres 18 or newer |
| `CHUNKYARD_DATABASE_USERNAME` | `chunkyard` | |
| `CHUNKYARD_DATABASE_PASSWORD` | `chunkyard` | |
| `CHUNKYARD_FRIENDS_HOST` | the name you opened Chunkyard with | The name or address friends type into Minecraft to reach this computer |
| `CHUNKYARD_RUNTIME` | `docker` | What runs the Minecraft servers. Docker is the only one so far |
| `CHUNKYARD_DATA_DIR` | `/data` | Where Chunkyard keeps the servers and their worlds. A volume or folder has to be mounted there |
| `CHUNKYARD_TRUSTED_PROXIES` | private networks | Addresses of reverse proxies whose `X-Forwarded-*` headers count |

## Your Minecraft servers

Chunkyard starts every server as a Docker container of its own, named `chunkyard-` and the server's id. It can only
use the memory you gave it, only sees its own folder, and has its own network, so it reaches neither the other servers
nor Chunkyard's database.

The worlds are in the volume `data`, in `servers/<id>`. To keep them in a folder of your choice, mount that folder at
`/data` in `compose.yaml` instead. It then belongs to the user 10001, which Chunkyard and the servers run as.

Servers go on without Chunkyard, also after `docker compose down`. Stop them in Chunkyard first if you want to take
everything down. After a restart of the computer, Chunkyard starts the servers again that were running before.

Docker is used through `/var/run/docker.sock`. For another place, such as a Docker that runs without root, mount that
socket there instead, or set `DOCKER_HOST`.

## Behind a reverse proxy

Chunkyard listens on port 8080 and speaks plain HTTP. A reverse proxy in front of it has to send
`X-Forwarded-Proto` and `X-Forwarded-Host`, or the redirect address will not match the one at your provider. It must
not buffer the answers of `/api/v1/events`, because news from the servers arrives there live. nginx, Caddy and Traefik
need no setting for that.

Minecraft itself does not go through the reverse proxy. Friends reach port 25565 and the ones after it directly.

Port 9000 answers health checks at `/q/health` and is not meant to be reachable from outside.
