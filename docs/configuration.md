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
| Pocket ID | Set `CHUNKYARD_OIDC_SCOPES=profile,email,groups`. The "Name" of the group has to be `chunkyard-admins`, the "Friendly name" can be anything. |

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
| `CHUNKYARD_BACKUPS` | `disk` | Where backups are kept: `disk` or `s3` |
| `CHUNKYARD_S3_ENDPOINT` | Amazon | Address of your S3 storage, such as `https://s3.example.com` |
| `CHUNKYARD_S3_REGION` | `us-east-1` | Most storages other than Amazon ignore it |
| `CHUNKYARD_S3_BUCKET` | `chunkyard` | Created if it does not exist. Every Chunkyard needs a bucket of its own |
| `CHUNKYARD_S3_ACCESS_KEY` | needed for `s3` | The name of the key that may use the bucket |
| `CHUNKYARD_S3_SECRET_KEY` | needed for `s3` | The secret part of that key |
| `TZ` | `UTC` | Your time zone, such as `Europe/Zurich`. Nightly tasks run by it |
| `CHUNKYARD_TRUSTED_PROXIES` | private networks | Addresses of reverse proxies whose `X-Forwarded-*` headers count |

## Your Minecraft servers

Chunkyard starts every server as a Docker container of its own, named `chunkyard-` and the server's id. It can only
use the memory you gave it, only sees its own folder, and has its own network, so it reaches neither the other servers
nor Chunkyard's database.

The worlds are in the volume `data`, in `servers/<id>`, and their backups in `backups`. To keep them in a folder of your choice, mount that folder at
`/data` in `compose.yaml` instead. It then belongs to the user 10001, which Chunkyard and the servers run as.

A server that crashes is started again right away. After the third crash within an hour Chunkyard leaves it off and says so.

You can change the files of a server under "Console and files". Chunkyard keeps what was in a file before, the last ten
times. If you edit them by hand instead, stop the server first, because a running server overwrites some of them. Settings
that you changed in Chunkyard while it was running are in `chunkyard.properties` until the next start.

Chunkyard asks Mojang for the names and skins of the players you add. That is the only place it sends them to.

Servers go on without Chunkyard, also after `docker compose down`. Stop them in Chunkyard first if you want to take
everything down. After a restart of the computer, Chunkyard starts the servers again that were running before.

Docker is used through `/var/run/docker.sock`. For another place, such as a Docker that runs without root, mount that
socket there instead, or set `DOCKER_HOST`.

## Helpers

Everyone who signs in and is not an admin sees nothing at first. On the page "Friends", an admin chooses the servers that
somebody helps on. A person shows up there after signing in for the first time.

A helper can start, stop and restart the server, use its console, and decide who can join and what they may do. Everything else
about it is there to read, such as the settings, the mods and the backups. Changing those, and the files of the server, is up to
admins. Whoever may use the console can do much with it, as in the game itself, so choose people you trust.

"Activity" shows what people and Chunkyard have done during the last year. Admins see everything, and helpers only what is about
their servers.

## Friends outside your home

Your router has to send the port of each server to this computer, as TCP. The first server has port 25565, and every further
one the next. "Can friends get through?" on the overview of a server that is online finds out whether it works. Nobody can tell
that from inside of your own network, so Chunkyard asks the free service [mcstatus.io](https://mcstatus.io) to have a look. It
learns the address of your server, and only when you press the button.

If friends need another name or address than the one you open Chunkyard with, set `CHUNKYARD_FRIENDS_HOST`.

## A server from somewhere else

"Import a server" on the page for a new server takes a zip of the whole folder of a server, or only of a world. Chunkyard finds
out which version and software it had, and which worlds, plugins or mods are in there. It gets the program of the server anew,
and brings along everything else, also who may join. A backup that you have downloaded from Chunkyard works as well.

Stop the server before you make the zip, or its world may not be complete.

## The archive

"Archive" at the end of the settings of a server backs it up one last time, reads that backup once more to be sure, and then
deletes the folder of the server. From there on, that backup is all that is left of it, together with those that have a name.
The others are cleaned up during the next night. Someone else can use its port, and it then gets another one when it returns.

"Delete" is for good, and takes the backups along.

If you ever lose the database, but not the backups, the servers show up in the archive as "found in the backups". Bring them back
from there. If their folders are still there as well, they go on with those and lose nothing.

## New versions of Minecraft

Chunkyard looks for new versions every 6 hours. For each server it finds out whether Paper or
Fabric, and every plugin or mod, have a version for it as well. "Needs you" on the start page says when a server is ready,
or what it is waiting for. If you do not want a version, choose to stay, and you only hear about the next one.

An upgrade needs one restart. Chunkyard backs the server up, exchanges Minecraft, its Java and all plugins or mods together,
and starts it. If the server ends before anybody could join, everything comes back from that backup, the world included.

Plugins or mods that have no version yet can stay behind. They are turned off, and their next update turns them on again. What
such a mod has added to the world is gone by then, so waiting is often better.

No older version can open a world that a newer one has played. So undoing an upgrade means going back to the backup from
right before, and Chunkyard says how long people have played since then. That works for as long as the backup is kept. Give
it a name on the page "World" to keep it for good. The other worlds of the server stay as they are, so one that was played
with the newer version has to wait until the server has that version again.

Only finished versions count for all this. If you want to try snapshots, or an early build of Paper, turn on "Versions that are
not finished yet" on the page with the versions of the server. A new server can have such a version too.

## Plugins and mods

A server with plugins runs on [Paper](https://papermc.io), and one with mods on [Fabric](https://fabricmc.net),
[NeoForge](https://neoforged.net) or [Forge](https://minecraftforge.net). Most mods are only made for one of these three, so
look at what the mods you want need before you create the server. "Change" on the page for a new server lets you choose. Forge
is there for older versions of Minecraft. Paper is ready for a new version of Minecraft a few weeks later than Fabric, and
Chunkyard only offers versions with a stable build, unless you want others.

NeoForge and Forge change Minecraft itself. That happens on your computer and takes a few minutes before the first start, and
again whenever one of them gets a newer build.

Every change counts from the next start of the server. Then Chunkyard backs it up, makes all changes together and starts it.
If the server ends before anybody could join, it gets back everything from that backup, the world included, and starts as
it was. Chunkyard shows what the server said, and tries the changes again when you say so. The very first start is
different, because there is nothing to go back to yet.

Chunkyard looks for updates every 6 hours. Whenever you add or update something, Paper, Fabric, NeoForge or
Forge gets its newest build too.

You can also put files into `plugins` or `mods` by hand while the server is off. Chunkyard finds out what they are by
their checksum. A file that Modrinth does not know works as well, but has no updates. One that you turned off has `.disabled`
at the end of its name.

Friends only need something for a server with mods. The join page then has a file for them that ends in `.mrpack`. The
Modrinth App, Prism and other launchers install the game with all the mods from it, and the server is in the list already.

Many mods need more memory. Chunkyard suggests how much would suit the server, on the page with its mods and in its settings.

"Save them as a modpack" puts all mods of a server into one `.mrpack` file. Others can play with it or make a server from it, and
it does not say where your server is. Mods that only their author may pass on are not in there.

For all this, Chunkyard talks to `fill.papermc.io`, `fill-data.papermc.io`, `meta.fabricmc.net`, `maven.fabricmc.net`,
`maven.neoforged.net`, `files.minecraftforge.net`, `maven.minecraftforge.net`, `api.modrinth.com` and `cdn.modrinth.com`.
They learn which plugins and mods you use, but nothing about you or your friends. If one of them does not answer, your
servers still start.

## Modpacks

A modpack is a set of mods that somebody has put together, with settings that make them fit. A server made from one follows
it: the modpack decides about the version of Minecraft, the software that loads the mods, and the mods themselves. Chunkyard
offers new versions of the modpack in place of new versions of Minecraft.

Modpacks are made for the game of a player, so many of them have mods that a server cannot load. Chunkyard leaves out those
that Modrinth knows about. If the server still ends during its very first start because a mod looks for a screen, Chunkyard
leaves that one out as well and tries again, up to 15 times. The page "Mods" lists what the server goes without.

You can add mods of your own, turn off mods of the modpack, and change its settings. An update keeps the settings that you
changed, as long as the modpack does not change the same file. Like every change, it begins with a backup and is taken back
if the server does not start. Mods of your own that have no version for the new Minecraft are turned off.

Friends need exactly the version of the modpack that the server has, and the join page leads them to it. Once you add or
turn off a mod that friends need, the join page has a changed copy of the modpack for them instead.

Modpacks need a lot of memory. Chunkyard suggests 4 GB, and 1 GB more for every 70 mods, up to 12 GB. If your computer cannot
give a server that much, it says so before you create the server.

Some modpacks also name files on `github.com` or `gitlab.com`, and Chunkyard gets them from there. If a file is anywhere
else, it asks you to download it.

## CurseForge

Mods and modpacks can also come from [CurseForge](https://www.curseforge.com), once you have given Chunkyard a key of your
own. CurseForge does not allow to share keys, so Chunkyard cannot bring one along. A key is free:

1. Sign in to the [console of CurseForge](https://console.curseforge.com), and give your organisation any name.
2. Open "API keys" and copy the key.
3. In Chunkyard, open "Chunkyard settings" and press "Connect" next to CurseForge.

Chunkyard tries the key out, encrypts it and never shows it again. What opens it is made from the client secret of your
sign-in provider, which is not in the database. After you change that secret, enter the key once more. The key only goes to
`api.curseforge.com` and to `forgecdn.net`, where CurseForge has its files.

CurseForge forbids to keep what it says. So Chunkyard asks it anew every time, and only writes down the numbers of what you
have installed. Names and versions come from the files themselves.

Some authors want that you download their files yourself. Chunkyard lists these with a link, and you drop them in. On the
join page, friends find the same links, because Chunkyard does not pass on such a file either.

For a modpack from CurseForge, friends need the CurseForge App. The join page opens the right version in it. If you have
added mods, friends have to put them into the modpack themselves, and the join page lists them.

## Backups

While people play, every server is backed up every 2 hours. It stays online for that and only saves its world a little
later than usual. Chunkyard keeps the last 12 backups, then one a day for 7 days and one a week for 4 weeks. "Chunkyard
settings" lets you choose a week, a month, three months or a year instead, and every how many hours. Backups with a name are
kept until you delete them. Files that did not change are stored once, however many backups they are in.

A backup holds the whole folder of the server with all its worlds, except its logs. Going back changes the world that was
in use at that moment and the settings. Other worlds stay as they are, and so do the lists of who may join, who is an
operator and who is banned.

**On another disk.** Backups are in `backups` inside the data folder, so mount a folder of the other disk or the NAS at
`/data/backups` in `compose.yaml`. It then belongs to the user 10001. Chunkyard always leaves 1 GB of that disk free.

**In S3.** Set `CHUNKYARD_BACKUPS=s3` and the settings that start with `CHUNKYARD_S3_`. Any storage that speaks S3 works,
such as RustFS.

Backups you already have do not move by themselves. Stop Chunkyard, copy everything in `/data/backups` to the new place
under the same names, and start it again.

**Without Chunkyard.** The download of a backup is an ordinary zip, and `java -jar server.jar` runs what is in it, or
`java -jar fabric-server-launch.jar` for a server with mods. If
nothing is left but the backup folder: each file in `servers/<id of the server>` is one backup. It is plain text, says
which server and moment it is about, and lists the checksum, size, time and name of every file. The content of a file is
in `files`, under its checksum.

## Without a container

Every [release](https://github.com/Rfaria06/chunkyard/releases) also has Chunkyard as a single jar. It needs Java 25,
Postgres 18, and Docker for the Minecraft servers. Set at least these, and start it as a user who may use Docker:

```bash
export CHUNKYARD_DATA_DIR=/srv/chunkyard
export CHUNKYARD_DATABASE_URL=jdbc:postgresql://localhost:5432/chunkyard
export CHUNKYARD_OIDC_ISSUER=https://auth.example.com
export CHUNKYARD_OIDC_CLIENT_ID=chunkyard
export CHUNKYARD_OIDC_CLIENT_SECRET="$(cat oidc-client-secret)"
java -jar chunkyard-*.jar
```

## Behind a reverse proxy

Chunkyard listens on port 8080 and speaks plain HTTP. A reverse proxy in front of it has to send
`X-Forwarded-Proto` and `X-Forwarded-Host`, or the redirect address will not match the one at your provider. It must
not buffer the answers of `/api/v1/events`, because news from the servers arrives there live. nginx, Caddy and Traefik
need no setting for that.

nginx refuses uploads above 1 MB, such as worlds and mods, until you set `client_max_body_size 0;`.

Minecraft itself does not go through the reverse proxy. Friends reach port 25565 and the ones after it directly.

Port 9000 answers health checks at `/q/health` and is not meant to be reachable from outside.
